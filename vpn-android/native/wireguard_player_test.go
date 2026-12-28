//go:build nuvio_windows_vpn && !android

package main

import (
	"crypto/rand"
	"encoding/base64"
	"encoding/hex"
	"net/http"
	"net/netip"
	"os"
	"os/exec"
	"strconv"
	"strings"
	"sync/atomic"
	"testing"
	"time"

	"golang.org/x/crypto/curve25519"
	"golang.zx2c4.com/wireguard/conn"
	"golang.zx2c4.com/wireguard/device"
	"nuvio-vpn-http/internal/netstack"
)

// Serves a real video inside a WireGuard tunnel while the app's own player test runs. The address
// exists only in the tunnel, and /drop ends the tunnel. What had already arrived may still play, so
// this also checks that nothing followed. The app's side checks for direct connections and that playback ends.
func TestDesktopPlayerThroughWireGuard(t *testing.T) {
	video, command := os.Getenv("NUVIO_VPN_TEST_VIDEO"), os.Getenv("NUVIO_VPN_TEST_COMMAND")
	if video == "" || command == "" {
		t.Skip("run vpn-android/ci/test-desktop-player.sh")
	}
	serverKey, clientKey := make([]byte, 32), make([]byte, 32)
	rand.Read(serverKey)
	rand.Read(clientKey)
	serverPublic, _ := curve25519.X25519(serverKey, curve25519.Basepoint)
	clientPublic, _ := curve25519.X25519(clientKey, curve25519.Basepoint)
	tun, network, err := netstack.CreateNetTUN([]netip.Addr{netip.MustParseAddr("10.253.19.1")}, nil, 1280)
	if err != nil {
		t.Fatal(err)
	}
	quiet := func(string, ...any) {}
	peer := device.NewDevice(tun, conn.NewDefaultBind(), &device.Logger{Verbosef: quiet, Errorf: quiet})
	defer peer.Close()
	if peer.IpcSet("private_key="+hex.EncodeToString(serverKey)+"\nlisten_port=0\npublic_key="+
		hex.EncodeToString(clientPublic)+"\nallowed_ip=10.253.19.2/32\n") != nil || peer.Up() != nil {
		t.Fatal("test peer did not start")
	}
	state, _ := peer.IpcGet()
	port := ""
	for line := range strings.SplitSeq(state, "\n") {
		if value, found := strings.CutPrefix(line, "listen_port="); found {
			port = value
		}
	}
	listener, err := network.ListenTCPAddrPort(netip.MustParseAddrPort("10.253.19.1:8080"))
	if err != nil {
		t.Fatal(err)
	}
	sentBytes := func() int64 {
		state, _ := peer.IpcGet()
		for line := range strings.SplitSeq(state, "\n") {
			if value, found := strings.CutPrefix(line, "tx_bytes="); found {
				count, _ := strconv.ParseInt(value, 10, 64)
				return count
			}
		}
		return -1
	}
	var atDrop atomic.Int64
	go http.Serve(listener, http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if r.URL.Path == "/drop" {
			w.WriteHeader(http.StatusNoContent)
			time.AfterFunc(200*time.Millisecond, func() {
				peer.Down()
				atDrop.Store(sentBytes())
			})
			return
		}
		http.ServeFile(w, r, video)
	}))
	profile := t.TempDir() + "/test.conf"
	if err := os.WriteFile(profile, []byte("[Interface]\nPrivateKey="+base64.StdEncoding.EncodeToString(clientKey)+
		"\nAddress=10.253.19.2/32\nDNS=10.253.19.1\n[Peer]\nPublicKey="+base64.StdEncoding.EncodeToString(serverPublic)+
		"\nAllowedIPs=0.0.0.0/0\nEndpoint=127.0.0.1:"+port+"\n"), 0o600); err != nil {
		t.Fatal(err)
	}
	run := exec.Command("/bin/sh", "-c", command)
	run.Env = append(os.Environ(), "NUVIO_VPN_TEST_PROFILE="+profile, "NUVIO_VPN_TEST_MEDIA=http://10.253.19.1:8080/clip.ts")
	output, err := run.CombinedOutput()
	t.Logf("%s", output)
	if err != nil {
		t.Fatal(err)
	}
	if !strings.Contains(string(output), "VPN player check: ") {
		t.Fatal("the player test did not run")
	}
	sent, after := atDrop.Load(), sentBytes()
	t.Logf("the tunnel carried %d bytes before the drop and %d after", sent, after-sent)
	if sent <= 0 || after != sent {
		t.Fatalf("the tunnel carried %d more bytes after the drop", after-sent)
	}
}
