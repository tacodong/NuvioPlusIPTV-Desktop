//go:build nuvio_windows_vpn && !android && (darwin || linux)

package main

import (
	"bytes"
	"context"
	"crypto/rand"
	"crypto/rsa"
	"crypto/x509"
	"crypto/x509/pkix"
	"encoding/json"
	"encoding/pem"
	"fmt"
	"io"
	"math/big"
	"net"
	"net/http"
	"net/netip"
	"net/url"
	"os"
	"os/exec"
	"path/filepath"
	"strconv"
	"strings"
	"syscall"
	"testing"
	"time"

	"nuvio-vpn-http/internal/netstack"
)

const fixtureAddress = "10.253.77.1"

// OpenVPN's server runs this test binary as its network interface, so the test needs no TUN device
// and no administrator rights.
func TestMain(m *testing.M) {
	if os.Getenv("NUVIO_OPENVPN_FIXTURE") == "" {
		os.Exit(m.Run())
	}
	if err := serveOpenVPNFixture(); err != nil {
		fmt.Fprintln(os.Stderr, err)
		os.Exit(1)
	}
}

func serveOpenVPNFixture() error {
	fd, err := strconv.Atoi(os.Getenv("TUNTAP_SOCKET_FD"))
	if err != nil {
		return err
	}
	socket := os.NewFile(uintptr(fd), "openvpn")
	tun, network, err := netstack.CreateNetTUN([]netip.Addr{netip.MustParseAddr(fixtureAddress)}, nil, 1400)
	if err != nil {
		return err
	}
	listener, err := network.ListenTCPAddrPort(netip.MustParseAddrPort(fixtureAddress + ":8080"))
	if err != nil {
		return err
	}
	go http.Serve(listener, http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		http.ServeContent(w, r, "media.ts", time.Time{}, bytes.NewReader(fixtureMedia()))
	}))
	go func() {
		packets, sizes := [][]byte{make([]byte, 65536)}, []int{0}
		for {
			count, err := tun.Read(packets, sizes, 0)
			if err != nil {
				os.Exit(0)
			}
			if count > 0 {
				socket.Write(packets[0][:sizes[0]])
			}
		}
	}()
	// macOS reports no end of file here when the server is killed.
	parent := os.Getppid()
	go func() {
		for os.Getppid() == parent {
			time.Sleep(200 * time.Millisecond)
		}
		os.Exit(0)
	}()
	packet := make([]byte, 65536)
	for {
		count, err := socket.Read(packet)
		if err != nil || count == 0 {
			return nil
		}
		tun.Write([][]byte{packet[:count]}, 0)
	}
}

// Large enough to need many packets, and fragments in the OpenVPN 2 case.
func fixtureMedia() []byte { return bytes.Repeat([]byte("fixture-video-"), 40_000) }

func TestDesktopOpenVPNEngines(t *testing.T) {
	server, tools := os.Getenv("NUVIO_OPENVPN_TEST_SERVER"), os.Getenv("NUVIO_DESKTOP_VPN_TOOLS")
	if server == "" || tools == "" {
		t.Skip("run vpn-android/ci/test-desktop-vpn.sh")
	}
	for protocol, extra := range map[string]string{"openvpn": "", "openvpn2": "fragment 1200\nmssfix 1200\n"} {
		t.Run(protocol, func(t *testing.T) {
			t.Parallel()
			checkOpenVPNEngine(t, server, filepath.Join(tools, "nuvio-wireguard"), protocol, extra)
		})
	}
}

func checkOpenVPNEngine(t *testing.T, server, helper, protocol, extra string) {
	ctx, cancel := context.WithTimeout(context.Background(), 70*time.Second)
	defer cancel()
	folder := t.TempDir()
	certificates := testCertificates(t)
	self, err := os.Executable()
	if err != nil {
		t.Fatal(err)
	}
	write := func(name, content string, mode os.FileMode) string {
		path := filepath.Join(folder, name)
		if err := os.WriteFile(path, []byte(content), mode); err != nil {
			t.Fatal(err)
		}
		return path
	}
	device := write("device.sh", "#!/bin/sh\nNUVIO_OPENVPN_FIXTURE=1 exec '"+self+"'\n", 0o700)
	reserved, err := net.ListenPacket("udp4", "127.0.0.1:0")
	if err != nil {
		t.Fatal(err)
	}
	port := reserved.LocalAddr().(*net.UDPAddr).Port
	reserved.Close()
	config := write("server.conf", fmt.Sprintf(`local 127.0.0.1
port %d
proto udp4
dev tun
dev-node unix:%s
topology subnet
server 10.253.77.0 255.255.255.0
push "dhcp-option DNS 10.253.77.1"
keepalive 1 4
dh none
data-ciphers AES-256-GCM:CHACHA20-POLY1305
script-security 2
disable-dco
verb 3
%s%s`, port, device, extra, certificates.server), 0o600)
	var serverLog bytes.Buffer
	peer := exec.CommandContext(ctx, server, "--config", config)
	peer.Stdout, peer.Stderr, peer.WaitDelay = &serverLog, &serverLog, time.Second
	if err := peer.Start(); err != nil {
		t.Fatal(err)
	}
	stopPeer := func() {
		if peer.ProcessState == nil {
			peer.Process.Kill()
			peer.Wait()
		}
	}
	defer stopPeer()

	profile := fmt.Sprintf("client\ndev tun\nproto udp\nremote 127.0.0.1 %d\nnobind\nremote-cert-tls server\n%s%s",
		port, extra, certificates.client)
	validation, _ := json.Marshal(windowsTunnelRequest{Protocol: protocol, Config: profile, Validate: true})
	check := exec.CommandContext(ctx, helper)
	check.Stdin = bytes.NewReader(append(validation, '\n'))
	if answer, err := check.Output(); err != nil || !strings.Contains(string(answer), `"valid"`) {
		t.Fatalf("profile refused: %s", answer)
	}

	child := exec.CommandContext(ctx, helper)
	stdin, _ := child.StdinPipe()
	stdout, _ := child.StdoutPipe()
	if err := child.Start(); err != nil {
		t.Fatal(err)
	}
	defer func() {
		stdin.Close()
		if child.ProcessState == nil {
			child.Process.Kill()
			child.Wait()
		}
	}()
	replies := json.NewDecoder(stdout)
	type reply struct {
		Status    string `json:"status"`
		Port      int    `json:"port"`
		Connected bool   `json:"connected"`
		RXBytes   int64  `json:"rxBytes"`
		TXBytes   int64  `json:"txBytes"`
	}
	read := func() (result reply) {
		t.Helper()
		if err := replies.Decode(&result); err != nil {
			t.Fatalf("no reply from the helper: %v", err)
		}
		return
	}
	json.NewEncoder(stdin).Encode(windowsTunnelRequest{Protocol: protocol, Config: profile, Token: testToken, TunnelHTTPS: true})
	ready := read()
	if ready.Status != "ready" || !ready.Connected {
		stopPeer()
		t.Fatalf("engine did not connect: %+v\n%s", ready, serverLog.String())
	}
	proxy, _ := url.Parse(fmt.Sprintf("http://127.0.0.1:%d", ready.Port))
	client := proxyClient(t, proxy, true)
	client.Timeout = 15 * time.Second
	media := "http://" + fixtureAddress + ":8080/clip"
	response, err := client.Get(media)
	if err != nil {
		stopPeer()
		t.Fatalf("media did not cross the tunnel: %v\n%s", err, serverLog.String())
	}
	content, err := io.ReadAll(response.Body)
	response.Body.Close()
	if err != nil || response.StatusCode != http.StatusOK || !bytes.Equal(content, fixtureMedia()) {
		t.Fatalf("the tunnel changed the media: status %d, %d bytes", response.StatusCode, len(content))
	}
	io.WriteString(stdin, "stats\n")
	if stats := read(); !stats.Connected || stats.RXBytes < int64(len(content)) || stats.TXBytes == 0 {
		t.Fatalf("the media did not come from the tunnel: %+v", stats)
	}

	engine := childProcess(child.Process.Pid)
	if protocol == "openvpn2" && engine == 0 {
		t.Fatal("no OpenVPN 2 process was running")
	}

	// A dropped tunnel must fail. The proxy may not reach for the normal connection.
	stopPeer()
	client.Timeout = 5 * time.Second
	if response, err := client.Get(media); err == nil {
		response.Body.Close()
		if response.StatusCode < 500 {
			t.Fatalf("playback continued without the tunnel: %d", response.StatusCode)
		}
	}

	stdin.Close()
	finished := make(chan struct{})
	go func() { child.Wait(); close(finished) }()
	select {
	case <-finished:
	case <-time.After(6 * time.Second):
		t.Fatal("the helper outlived the app")
	}
	if engineRunning(engine) {
		t.Fatal("the OpenVPN engine outlived the helper")
	}
}

func childProcess(parent int) int {
	output, _ := exec.Command("pgrep", "-P", strconv.Itoa(parent)).Output()
	id, _ := strconv.Atoi(strings.TrimSpace(string(output)))
	return id
}

func engineRunning(id int) bool { return id != 0 && syscall.Kill(id, 0) == nil }

type openVPNCertificates struct{ server, client string }

func testCertificates(t *testing.T) openVPNCertificates {
	t.Helper()
	newKey := func() *rsa.PrivateKey {
		key, err := rsa.GenerateKey(rand.Reader, 2048)
		if err != nil {
			t.Fatal(err)
		}
		return key
	}
	block := func(tag, kind string, data []byte) string {
		return "<" + tag + ">\n" + string(pem.EncodeToMemory(&pem.Block{Type: kind, Bytes: data})) + "</" + tag + ">\n"
	}
	sign := func(serial int64, name string, usage x509.ExtKeyUsage, issuer *x509.Certificate, key, issuerKey *rsa.PrivateKey) []byte {
		template := &x509.Certificate{SerialNumber: big.NewInt(serial), Subject: pkix.Name{CommonName: name},
			NotBefore: time.Now().Add(-time.Hour), NotAfter: time.Now().Add(24 * time.Hour), BasicConstraintsValid: true}
		if issuer == nil {
			template.IsCA, template.KeyUsage = true, x509.KeyUsageCertSign
			issuer = template
		} else {
			template.KeyUsage = x509.KeyUsageDigitalSignature | x509.KeyUsageKeyEncipherment
			template.ExtKeyUsage = []x509.ExtKeyUsage{usage}
		}
		der, err := x509.CreateCertificate(rand.Reader, template, issuer, &key.PublicKey, issuerKey)
		if err != nil {
			t.Fatal(err)
		}
		return der
	}
	caKey := newKey()
	caDER := sign(1, "Nuvio test CA", 0, nil, caKey, caKey)
	ca, _ := x509.ParseCertificate(caDER)
	identity := func(serial int64, name string, usage x509.ExtKeyUsage) string {
		key := newKey()
		return block("ca", "CERTIFICATE", caDER) + block("cert", "CERTIFICATE", sign(serial, name, usage, ca, key, caKey)) +
			block("key", "RSA PRIVATE KEY", x509.MarshalPKCS1PrivateKey(key))
	}
	return openVPNCertificates{identity(2, "server", x509.ExtKeyUsageServerAuth), identity(3, "client", x509.ExtKeyUsageClientAuth)}
}
