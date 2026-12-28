//go:build nuvio_windows_vpn

// Copyright (C) 2026 ghbarker
// Originally developed for Nuvio + IPTV
// SPDX-License-Identifier: GPL-3.0-only

package main

import (
	"os"
	"os/exec"
	"strconv"
	"syscall"

	"golang.org/x/sys/windows"
)

func isolateCompatEngine(cmd *exec.Cmd) {
	cmd.Env = []string{"SystemRoot=" + os.Getenv("SystemRoot"), "WINDIR=" + os.Getenv("WINDIR")}
	cmd.SysProcAttr = &syscall.SysProcAttr{HideWindow: true, CreationFlags: windows.CREATE_NO_WINDOW}
}

func attachPacketPipes(cmd *exec.Cmd, incoming, outgoing *os.File) bool {
	for _, pair := range []struct {
		name string
		f    *os.File
	}{{"NUVIO_PACKET_IN", incoming}, {"NUVIO_PACKET_OUT", outgoing}} {
		h := syscall.Handle(pair.f.Fd())
		if windows.SetHandleInformation(windows.Handle(h), windows.HANDLE_FLAG_INHERIT, windows.HANDLE_FLAG_INHERIT) != nil {
			return false
		}
		cmd.SysProcAttr.AdditionalInheritedHandles = append(cmd.SysProcAttr.AdditionalInheritedHandles, h)
		cmd.Env = append(cmd.Env, pair.name+"="+strconv.FormatUint(uint64(h), 10))
	}
	return true
}
