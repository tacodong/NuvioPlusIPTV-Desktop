//go:build nuvio_windows_vpn && !android && (darwin || linux)

package main

import (
	"os"
	"os/exec"
)

// The engine gets nothing from the app's environment: no paths, tokens or proxy settings.
func isolateCompatEngine(cmd *exec.Cmd) { cmd.Env = []string{"PATH=/usr/bin:/bin"} }

// The packet pipes become the engine's descriptors 3 and 4. It exits when they close, so it
// cannot outlive this helper.
func attachPacketPipes(cmd *exec.Cmd, incoming, outgoing *os.File) bool {
	cmd.ExtraFiles = []*os.File{incoming, outgoing}
	cmd.Env = append(cmd.Env, "NUVIO_PACKET_IN=3", "NUVIO_PACKET_OUT=4")
	return true
}
