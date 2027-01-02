package main

import (
	"errors"
	"net"
	"net/netip"
	"sync"
	"sync/atomic"
	"time"

	"golang.zx2c4.com/wireguard/conn"
)

// outboundBind carries WireGuard over connected UDP sockets, one for each server address.
// WireGuard's own binds listen on every address, so Windows Firewall asks the user whether
// networks may reach the app. A client has no need of that: only its server answers it.
type outboundBind struct {
	mu      sync.Mutex
	sockets map[netip.AddrPort]*outboundSocket
	packets chan outboundPacket
	closed  chan struct{}
}

type outboundSocket struct {
	*net.UDPConn
	// Set by a handshake that is waiting for its answer, cleared by anything received.
	waiting atomic.Bool
}

type outboundPacket struct {
	data []byte
	from netip.AddrPort
}

type outboundEndpoint struct{ netip.AddrPort }

func (outboundEndpoint) ClearSrc()             {}
func (outboundEndpoint) SrcToString() string   { return "" }
func (outboundEndpoint) SrcIP() netip.Addr     { return netip.Addr{} }
func (e outboundEndpoint) DstToString() string { return e.String() }
func (e outboundEndpoint) DstIP() netip.Addr   { return e.Addr() }
func (e outboundEndpoint) DstToBytes() []byte  { b, _ := e.MarshalBinary(); return b }

const (
	outboundSocketBuffer = 4 << 20
	// The first byte of a WireGuard handshake initiation.
	handshakeInitiation = 1
)

func newOutboundBind() conn.Bind { return &outboundBind{} }

func (b *outboundBind) ParseEndpoint(s string) (conn.Endpoint, error) {
	address, err := netip.ParseAddrPort(s)
	if err != nil {
		return nil, err
	}
	return outboundEndpoint{netip.AddrPortFrom(address.Addr().Unmap(), address.Port())}, nil
}

func (b *outboundBind) SetMark(uint32) error { return nil }
func (b *outboundBind) BatchSize() int       { return 1 }

// Open has no port of its own to report. Each socket gets one when it first sends.
func (b *outboundBind) Open(port uint16) ([]conn.ReceiveFunc, uint16, error) {
	b.mu.Lock()
	defer b.mu.Unlock()
	if b.closed != nil {
		return nil, 0, conn.ErrBindAlreadyOpen
	}
	packets, closed := make(chan outboundPacket, 1024), make(chan struct{})
	b.sockets, b.packets, b.closed = map[netip.AddrPort]*outboundSocket{}, packets, closed
	receive := func(bufs [][]byte, sizes []int, eps []conn.Endpoint) (int, error) {
		select {
		case packet := <-packets:
			sizes[0] = copy(bufs[0], packet.data)
			eps[0] = outboundEndpoint{packet.from}
			return 1, nil
		case <-closed:
			return 0, net.ErrClosed
		}
	}
	return []conn.ReceiveFunc{receive}, port, nil
}

func (b *outboundBind) Close() error {
	b.mu.Lock()
	defer b.mu.Unlock()
	if b.closed == nil {
		return nil
	}
	close(b.closed)
	for _, socket := range b.sockets {
		socket.Close()
	}
	b.sockets, b.packets, b.closed = nil, nil, nil
	return nil
}

func (b *outboundBind) Send(bufs [][]byte, endpoint conn.Endpoint) error {
	to, ok := endpoint.(outboundEndpoint)
	if !ok {
		return conn.ErrWrongEndpointType
	}
	for _, data := range bufs {
		socket, err := b.socket(to.AddrPort, nil)
		if err != nil {
			return err
		}
		// A connected socket keeps the address of the network it began on. After a change of
		// network it fails, or goes unanswered, so a repeated handshake starts on a new one.
		if len(data) > 0 && data[0] == handshakeInitiation && socket.waiting.Swap(true) {
			if socket, err = b.socket(to.AddrPort, socket); err != nil {
				return err
			}
			socket.waiting.Store(true)
		}
		if _, err = socket.Write(data); err != nil {
			if socket, err = b.socket(to.AddrPort, socket); err != nil {
				return err
			}
			if _, err = socket.Write(data); err != nil {
				return err
			}
		}
	}
	return nil
}

// socket returns the one for an address, in place of stale if that is still the current one.
func (b *outboundBind) socket(to netip.AddrPort, stale *outboundSocket) (*outboundSocket, error) {
	b.mu.Lock()
	defer b.mu.Unlock()
	if b.closed == nil {
		return nil, net.ErrClosed
	}
	if current := b.sockets[to]; current != nil {
		if current != stale {
			return current, nil
		}
		current.Close()
		delete(b.sockets, to)
	}
	connection, err := net.DialUDP("udp", nil, net.UDPAddrFromAddrPort(to))
	if err != nil {
		return nil, err
	}
	_ = connection.SetReadBuffer(outboundSocketBuffer)
	_ = connection.SetWriteBuffer(outboundSocketBuffer)
	socket := &outboundSocket{UDPConn: connection}
	b.sockets[to] = socket
	go socket.receive(to, b.packets, b.closed)
	return socket, nil
}

func (s *outboundSocket) receive(from netip.AddrPort, packets chan<- outboundPacket, closed <-chan struct{}) {
	buffer := make([]byte, 1<<16)
	for {
		n, err := s.Read(buffer)
		if errors.Is(err, net.ErrClosed) {
			return
		}
		if err != nil {
			// Such as the server's computer saying that nothing listens there, yet.
			select {
			case <-closed:
				return
			case <-time.After(50 * time.Millisecond):
			}
			continue
		}
		s.waiting.Store(false)
		select {
		case packets <- outboundPacket{append([]byte(nil), buffer[:n]...), from}:
		case <-closed:
			return
		}
	}
}
