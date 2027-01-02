package main

import (
	"bytes"
	"errors"
	"net"
	"testing"
	"time"

	"golang.zx2c4.com/wireguard/conn"
)

func outboundServer(t *testing.T) *net.UDPConn {
	t.Helper()
	server, err := net.ListenUDP("udp4", &net.UDPAddr{IP: net.IPv4(127, 0, 0, 1)})
	if err != nil {
		t.Fatal(err)
	}
	t.Cleanup(func() { server.Close() })
	return server
}

func serverRead(t *testing.T, server *net.UDPConn) (string, *net.UDPAddr) {
	t.Helper()
	buffer := make([]byte, 100)
	_ = server.SetReadDeadline(time.Now().Add(5 * time.Second))
	n, from, err := server.ReadFromUDP(buffer)
	if err != nil {
		t.Fatal(err)
	}
	return string(buffer[:n]), from
}

func TestOutboundBindExchangesAndCloses(t *testing.T) {
	server, bind := outboundServer(t), newOutboundBind()
	receivers, _, err := bind.Open(0)
	if err != nil {
		t.Fatal(err)
	}
	if _, _, err = bind.Open(0); !errors.Is(err, conn.ErrBindAlreadyOpen) {
		t.Fatalf("second open: %v", err)
	}
	endpoint, err := bind.ParseEndpoint(server.LocalAddr().String())
	if err != nil {
		t.Fatal(err)
	}
	if err = bind.Send([][]byte{[]byte("one"), []byte("two")}, endpoint); err != nil {
		t.Fatal(err)
	}
	first, from := serverRead(t, server)
	second, again := serverRead(t, server)
	if first != "one" || second != "two" || from.Port != again.Port {
		t.Fatalf("got %q from %v and %q from %v", first, from, second, again)
	}
	if _, err = server.WriteToUDP([]byte("answer"), from); err != nil {
		t.Fatal(err)
	}
	bufs, sizes, eps := [][]byte{make([]byte, 100)}, make([]int, 1), make([]conn.Endpoint, 1)
	if n, err := receivers[0](bufs, sizes, eps); n != 1 || err != nil || !bytes.Equal(bufs[0][:sizes[0]], []byte("answer")) {
		t.Fatalf("received %d, %v: %q", n, err, bufs[0][:sizes[0]])
	}
	if eps[0].DstToString() != server.LocalAddr().String() {
		t.Fatalf("answer from %s", eps[0].DstToString())
	}

	ended := make(chan error, 1)
	go func() { _, err := receivers[0](bufs, sizes, eps); ended <- err }()
	if err = bind.Close(); err != nil {
		t.Fatal(err)
	}
	select {
	case err = <-ended:
		if !errors.Is(err, net.ErrClosed) {
			t.Fatalf("receive after close: %v", err)
		}
	case <-time.After(5 * time.Second):
		t.Fatal("close left the receiver waiting")
	}
	if err = bind.Send([][]byte{[]byte("late")}, endpoint); !errors.Is(err, net.ErrClosed) {
		t.Fatalf("send after close: %v", err)
	}
	if _, _, err = bind.Open(0); err != nil {
		t.Fatalf("open again: %v", err)
	}
	bind.Close()
}

// An unanswered handshake may mean that the computer moved to another network.
func TestOutboundBindStartsAgainOnlyWhenUnanswered(t *testing.T) {
	server, bind := outboundServer(t), newOutboundBind()
	receivers, _, err := bind.Open(0)
	if err != nil {
		t.Fatal(err)
	}
	defer bind.Close()
	endpoint, _ := bind.ParseEndpoint(server.LocalAddr().String())
	handshake := [][]byte{{handshakeInitiation, 0, 0, 0}}
	send := func(data [][]byte) *net.UDPAddr {
		if err := bind.Send(data, endpoint); err != nil {
			t.Fatal(err)
		}
		_, from := serverRead(t, server)
		return from
	}

	first := send(handshake)
	if _, err = server.WriteToUDP([]byte("answer"), first); err != nil {
		t.Fatal(err)
	}
	if _, err = receivers[0]([][]byte{make([]byte, 100)}, make([]int, 1), make([]conn.Endpoint, 1)); err != nil {
		t.Fatal(err)
	}
	if second := send(handshake); second.Port != first.Port {
		t.Fatal("an answered handshake changed the socket")
	}
	if data := send([][]byte{{4, 0, 0, 0}}); data.Port != first.Port {
		t.Fatal("data changed the socket")
	}
	if third := send(handshake); third.Port == first.Port {
		t.Fatal("an unanswered handshake kept the socket")
	}
}
