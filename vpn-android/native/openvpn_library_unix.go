//go:build nuvio_windows_vpn && !android && (darwin || linux)

package main

/*
#cgo linux LDFLAGS: -ldl
#include <stdlib.h>
#include "openvpn_library_unix.h"
*/
import "C"

import (
	"bytes"
	"errors"
	"path/filepath"
	"runtime"
	"unsafe"
)

const openVPN2Program = "nuvio-openvpn2"

var (
	configureOpenVPN = uintptr(C.nuvio_configure_callback())
	receiveOpenVPN   = uintptr(C.nuvio_packet_callback())
	notifyOpenVPN    = uintptr(C.nuvio_event_callback())
)

type openVPNLibrary struct{ native C.nuvio_ovpn3_library }

func loadOpenVPNLibrary(path string) (*openVPNLibrary, error) {
	if !filepath.IsAbs(path) {
		return nil, errors.New("native OpenVPN engine path is not absolute")
	}
	name := C.CString(path)
	defer C.free(unsafe.Pointer(name))
	loaded := &openVPNLibrary{}
	if C.nuvio_library_open(name, &loaded.native) == 0 {
		return nil, errors.New("native OpenVPN engine unavailable")
	}
	return loaded, nil
}

func (l *openVPNLibrary) release() { C.nuvio_library_close(&l.native) }

func (l *openVPNLibrary) evaluate(opts openVPNOptions) uintptr {
	if len(opts.profile) == 0 || len(opts.profile) > windowsProfileLimit || bytes.IndexByte(opts.profile, 0) >= 0 {
		return 0
	}
	return uintptr(C.nuvio_library_eval(&l.native, (*C.uint8_t)(unsafe.Pointer(&opts.profile[0])), C.size_t(len(opts.profile)),
		C.int(abiBool(opts.certOptional)), C.int(abiBool(opts.legacyCBC))))
}

func (l *openVPNLibrary) create(opts openVPNOptions, callbacks openVPNCallbacks) uintptr {
	if len(opts.profile) == 0 || len(opts.profile) > windowsProfileLimit ||
		bytes.IndexByte(opts.profile, 0) >= 0 || bytes.IndexByte(opts.username, 0) >= 0 ||
		bytes.IndexByte(opts.password, 0) >= 0 {
		return 0
	}
	user := append(append([]byte(nil), opts.username...), 0)
	pass := append(append([]byte(nil), opts.password...), 0)
	defer clear(user)
	defer clear(pass)
	handle := C.nuvio_library_create(&l.native, (*C.uint8_t)(unsafe.Pointer(&opts.profile[0])), C.size_t(len(opts.profile)),
		C.int(abiBool(opts.certOptional)), C.int(abiBool(opts.legacyCBC)),
		(*C.char)(unsafe.Pointer(&user[0])), (*C.char)(unsafe.Pointer(&pass[0])),
		C.uintptr_t(callbacks.owner), C.uintptr_t(callbacks.configure), C.uintptr_t(callbacks.packet), C.uintptr_t(callbacks.event))
	runtime.KeepAlive(opts.profile)
	return uintptr(handle)
}

func (l *openVPNLibrary) run(handle uintptr)  { C.nuvio_library_run(&l.native, C.uintptr_t(handle)) }
func (l *openVPNLibrary) stop(handle uintptr) { C.nuvio_library_stop(&l.native, C.uintptr_t(handle)) }
func (l *openVPNLibrary) free(handle uintptr) { C.nuvio_library_free(&l.native, C.uintptr_t(handle)) }
func (l *openVPNLibrary) send(handle uintptr, packet []byte) bool {
	return C.nuvio_library_send(&l.native, C.uintptr_t(handle), (*C.uint8_t)(unsafe.Pointer(&packet[0])), C.size_t(len(packet))) != 0
}

//export nuvioOpenVPNConfigure
func nuvioOpenVPNConfigure(owner, addresses, addressCount, dns, dnsCount, mtu C.uintptr_t) C.int {
	return C.int(handleOpenVPNConfigure(uintptr(owner), uintptr(addresses), uintptr(addressCount), uintptr(dns), uintptr(dnsCount), uintptr(mtu)))
}

//export nuvioOpenVPNPacket
func nuvioOpenVPNPacket(owner, data, count C.uintptr_t) C.int {
	return C.int(handleOpenVPNPacket(uintptr(owner), uintptr(data), uintptr(count)))
}

//export nuvioOpenVPNEvent
func nuvioOpenVPNEvent(owner, event, generation C.uintptr_t) {
	handleOpenVPNEvent(uintptr(owner), uintptr(event), uintptr(generation))
}
