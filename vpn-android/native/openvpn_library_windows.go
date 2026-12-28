//go:build nuvio_windows_vpn

package main

import (
	"bytes"
	"errors"
	"path/filepath"
	"runtime"
	"unsafe"

	"golang.org/x/sys/windows"
)

const (
	openVPN3Library = "nuvio-openvpn3-win.dll"
	openVPN2Program = "nuvio-openvpn2.exe"
)

var (
	configureOpenVPN = windows.NewCallback(handleOpenVPNConfigure)
	receiveOpenVPN   = windows.NewCallback(handleOpenVPNPacket)
	notifyOpenVPN    = windows.NewCallback(handleOpenVPNEvent)
)

func (l *openVPNLibrary) release() { l.library.Release() }

type openVPNLibrary struct {
	library                                                     *windows.DLL
	evalProc, createProc, runProc, stopProc, sendProc, freeProc *windows.Proc
}

func loadOpenVPNLibrary(path string) (*openVPNLibrary, error) {
	if !filepath.IsAbs(path) {
		return nil, errors.New("native OpenVPN engine path is not absolute")
	}
	// Limit dependency search to the packaged directory and Windows system DLLs.
	handle, err := windows.LoadLibraryEx(path, 0, windows.LOAD_LIBRARY_SEARCH_DLL_LOAD_DIR|windows.LOAD_LIBRARY_SEARCH_SYSTEM32)
	if err != nil {
		return nil, errors.New("native OpenVPN engine unavailable")
	}
	dll := &windows.DLL{Name: path, Handle: handle}
	native := &openVPNLibrary{library: dll}
	for name, target := range map[string]**windows.Proc{
		"nuvio_ovpn3_eval": &native.evalProc, "nuvio_ovpn3_create": &native.createProc, "nuvio_ovpn3_run": &native.runProc,
		"nuvio_ovpn3_stop": &native.stopProc, "nuvio_ovpn3_send": &native.sendProc, "nuvio_ovpn3_free": &native.freeProc,
	} {
		*target, err = dll.FindProc(name)
		if err != nil {
			dll.Release()
			return nil, errors.New("native OpenVPN ABI unavailable")
		}
	}
	return native, nil
}

func (l *openVPNLibrary) evaluate(opts openVPNOptions) uintptr {
	if len(opts.profile) == 0 || len(opts.profile) > windowsProfileLimit || bytes.IndexByte(opts.profile, 0) >= 0 {
		return 0
	}
	result, _, _ := l.evalProc.Call(uintptr(unsafe.Pointer(&opts.profile[0])), uintptr(len(opts.profile)),
		abiBool(opts.certOptional), abiBool(opts.legacyCBC))
	runtime.KeepAlive(opts.profile)
	return uintptr(uint32(result))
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
	handle, _, _ := l.createProc.Call(
		uintptr(unsafe.Pointer(&opts.profile[0])), uintptr(len(opts.profile)), abiBool(opts.certOptional),
		abiBool(opts.legacyCBC), uintptr(unsafe.Pointer(&user[0])), uintptr(unsafe.Pointer(&pass[0])),
		uintptr(unsafe.Pointer(&callbacks)),
	)
	runtime.KeepAlive(opts.profile)
	runtime.KeepAlive(callbacks)
	return handle
}
func (l *openVPNLibrary) run(handle uintptr)  { l.runProc.Call(handle) }
func (l *openVPNLibrary) stop(handle uintptr) { l.stopProc.Call(handle) }
func (l *openVPNLibrary) free(handle uintptr) { l.freeProc.Call(handle) }
func (l *openVPNLibrary) send(handle uintptr, packet []byte) bool {
	sent, _, _ := l.sendProc.Call(handle, uintptr(unsafe.Pointer(&packet[0])), uintptr(len(packet)))
	runtime.KeepAlive(packet)
	return uint32(sent) != 0
}
