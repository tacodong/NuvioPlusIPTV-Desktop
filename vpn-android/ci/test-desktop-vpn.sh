#!/bin/bash
# Runs the helper's own tests, then sends media through real WireGuard and OpenVPN 2 and 3 tunnels on this
# computer. Usage: test-desktop-vpn.sh TOOLS_DIR (the output of build-desktop-vpn.sh)
set -euo pipefail

tools=$(cd "${1:?tools directory}" && pwd)
root=$(cd "$(dirname "$0")/.." && pwd)
work="$root/build/desktop"
PATH="$PATH:/opt/homebrew/bin:/usr/local/go/bin:/usr/local/bin"

# The packaged OpenVPN 2 engine is client only. Test it against the unmodified server.
server="$work/openvpn2-server"
if [ ! -x "$server/build/openvpn" ]; then
    rm -rf "$server"
    git clone -q --shared "$root"/build/openvpn-sources/openvpn2-* "$server"
    git -C "$server" apply --include=CMakeLists.txt "$root/openvpn2/desktop/unix-pipes.patch"
    settings=()
    while IFS= read -r line; do settings+=("-D$line"); done < <(
        grep -E '^(CMAKE_MAKE_PROGRAM|CMAKE_BUILD_TYPE|CMAKE_OSX_DEPLOYMENT_TARGET|UNSUPPORTED_BUILDS|MBED|MBED_INCLUDE_PATH|MBED_LIBRARY_PATH|BUILD_TESTING|ENABLE_LZ4|ENABLE_LZO|ENABLE_PKCS11|USE_WERROR|ENABLE_DNS_UPDOWN_BY_DEFAULT):' "$work/openvpn2-source/build/CMakeCache.txt")
    generator=$(sed -n 's/^CMAKE_GENERATOR:INTERNAL=//p' "$work/openvpn2-source/build/CMakeCache.txt")
    cmake=$(sed -n 's/^CMAKE_COMMAND:INTERNAL=//p' "$work/openvpn2-source/build/CMakeCache.txt")
    "$cmake" -S "$server" -B "$server/build" -G "$generator" "${settings[@]}" >/dev/null
    "$cmake" --build "$server/build" --target openvpn -j 3
fi

cd "$root/native"
NUVIO_DESKTOP_VPN_TOOLS="$tools" NUVIO_OPENVPN_TEST_SERVER="$server/build/openvpn" \
    NUVIO_WINDOWS_WIREGUARD_HELPER="$tools/nuvio-wireguard" go test -count=1 -tags nuvio_windows_vpn "${@:2}" .
