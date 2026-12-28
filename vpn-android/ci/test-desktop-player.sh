#!/bin/bash
# Plays a real video in the desktop app's own player through a real WireGuard tunnel, then drops the tunnel
# and checks that playback stops without a direct connection.
# Usage: test-desktop-player.sh TOOLS_DIR VIDEO (an MPEG-TS file of at least 40 seconds and 15 MB)
# Extra Gradle options go in NUVIO_GRADLE_OPTIONS.
set -euo pipefail

tools=$(cd "${1:?tools directory}" && pwd)
video=$(cd "$(dirname "${2:?video}")" && pwd)/$(basename "$2")
root=$(cd "$(dirname "$0")/.." && pwd)
PATH="$PATH:/opt/homebrew/bin:/usr/local/go/bin:/usr/local/bin"

cd "$root/native"
NUVIO_VPN_TEST_VIDEO="$video" NUVIO_VPN_TEST_HELPER="$tools/nuvio-wireguard" \
    NUVIO_VPN_TEST_COMMAND="cd '$root/..' && ./gradlew :composeApp:desktopTest --tests '*PlaybackVpnRealTunnelTest' --info ${NUVIO_GRADLE_OPTIONS:-}" \
    go test -count=1 -timeout 30m -tags nuvio_windows_vpn -run TestDesktopPlayerThroughWireGuard -v .
