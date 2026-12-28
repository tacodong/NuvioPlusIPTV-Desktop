#!/bin/bash
# Builds the playback VPN helper and its two OpenVPN engines for the macOS or Linux computer running it.
# Usage: build-desktop-vpn.sh OUTPUT_DIR
# Needs Go, git and a C++ compiler, and uses CMake and Ninja from the PATH or the Android SDK.
# A Mac without CMake gets a pinned copy inside the build folder. Without Ninja, make is used.
set -euo pipefail

out=${1:?output directory}
root=$(cd "$(dirname "$0")/.." && pwd)
work="$root/build/desktop"
sources="$root/build/openvpn-sources"
jobs=${NUVIO_VPN_BUILD_JOBS:-3}
mkdir -p "$out" "$work" "$sources"
out=$(cd "$out" && pwd)

find_tool() {
    command -v "$1" && return
    local sdk=${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}} found=
    [ -z "$sdk" ] || found=$(find "$sdk/cmake" -maxdepth 3 -path "*/bin/$1" 2>/dev/null | sort | tail -1)
    echo "$found"
}
PATH="$PATH:/opt/homebrew/bin:/usr/local/go/bin:/usr/local/bin"
go=$(command -v go) || { echo "Go is needed to build the playback VPN" >&2; exit 1; }
cmake=$(find_tool cmake)
if [ -z "$cmake" ] && [ "$(uname)" = Darwin ]; then
    version=3.31.6
    cmake="$root/build/cmake-$version-macos-universal/CMake.app/Contents/bin/cmake"
    if [ ! -x "$cmake" ]; then
        archive="$root/build/cmake-$version.tar.gz"
        curl -fsSL --retry 3 -o "$archive" "https://github.com/Kitware/CMake/releases/download/v$version/cmake-$version-macos-universal.tar.gz"
        echo "330b9514f5112e5ed4fb08b8b05803b776fd9b539a6ae12927d14dcc0ee2ba8d  $archive" | shasum -a 256 -c - >/dev/null
        tar -xzf "$archive" -C "$root/build"
        rm "$archive"
    fi
fi
[ -n "$cmake" ] || { echo "CMake is needed to build the playback VPN" >&2; exit 1; }
ninja=$(find_tool ninja)

fetch() { # name repository revision
    local dir="$sources/$1-$3"
    if [ ! -d "$dir/.git" ]; then
        rm -rf "$dir.partial"
        git init -q "$dir.partial"
        git -C "$dir.partial" fetch -q --depth 1 "https://github.com/$2.git" "$3"
        git -C "$dir.partial" checkout -q --detach "$3"
        mv "$dir.partial" "$dir"
    fi
    [ "$(git -C "$dir" rev-parse HEAD)" = "$3" ] || { echo "$1 is not at its pinned revision" >&2; exit 1; }
    [ -z "$(git -C "$dir" status --porcelain --untracked-files=no)" ] || { echo "$1 has local changes" >&2; exit 1; }
}
ovpn3=4f3bdef73245d4ee9e8216c5d65baccc9568f6ef
asio=231cb29bab30f82712fcd54faaea42424cc6e710
mbedtls=068ff080b369adfac81509f9b57b2afabaf82dc5
lz4=ebb370ca83af193212df4dcbadcc5d87bc0de2f0
ovpn2=7b60c2aa34992639691e3a2d651fe27301e2e9d5
fetch ovpn OpenVPN/openvpn3 $ovpn3
fetch asio chriskohlhoff/asio $asio
fetch mbedtls Mbed-TLS/mbedtls $mbedtls
[ -f "$sources/mbedtls-$mbedtls/framework/CMakeLists.txt" ] ||
    git -C "$sources/mbedtls-$mbedtls" submodule update -q --init --depth 1 -- framework
fetch lz4 lz4/lz4 $lz4
fetch openvpn2 OpenVPN/openvpn $ovpn2

generator="Unix Makefiles"
common=(-DCMAKE_BUILD_TYPE=Release)
if [ -n "$ninja" ]; then
    generator=Ninja
    common+=("-DCMAKE_MAKE_PROGRAM=$ninja")
fi
common+=(-G "$generator")
configure() { # source build options
    # CMake refuses a build folder made with another generator.
    grep -qsx "CMAKE_GENERATOR:INTERNAL=$generator" "$2/CMakeCache.txt" || rm -rf "$2"
    "$cmake" -S "$1" -B "$2" "${common[@]}" "${@:3}" >/dev/null
}
library=libnuvio-openvpn3.so
if [ "$(uname)" = Darwin ]; then
    export MACOSX_DEPLOYMENT_TARGET=13.0
    export CGO_CFLAGS="-O2 -mmacosx-version-min=13.0" CGO_LDFLAGS="-mmacosx-version-min=13.0"
    common+=(-DCMAKE_OSX_DEPLOYMENT_TARGET=13.0)
    library=libnuvio-openvpn3.dylib
fi

configure "$root/openvpn/desktop" "$work/openvpn3" "-DNUVIO_OPENVPN_DEPS=$sources"
"$cmake" --build "$work/openvpn3" --target nuvio-openvpn3 -j "$jobs"

# Never patch the shared source checkout.
patched="$work/openvpn2-source"
patch="$root/openvpn2/desktop/unix-pipes.patch"
stamp=$(git hash-object "$patch")
if [ "$(cat "$patched/.nuvio-patch" 2>/dev/null)" != "$stamp" ]; then
    rm -rf "$patched"
    git clone -q --shared --no-checkout "$sources/openvpn2-$ovpn2" "$patched"
    git -C "$patched" -c advice.detachedHead=false checkout -q --detach $ovpn2
    git -C "$patched" apply "$patch"
    echo "$stamp" > "$patched/.nuvio-patch"
fi
# From inside the source, so its version text does not name this repository.
cd "$patched"
configure "$patched" "$patched/build" -DUNSUPPORTED_BUILDS=ON -DMBED=ON \
    "-DMBED_INCLUDE_PATH=$sources/mbedtls-$mbedtls/include" "-DMBED_LIBRARY_PATH=$work/openvpn3/mbedtls-build/library" \
    -DBUILD_TESTING=OFF -DENABLE_LZ4=OFF -DENABLE_LZO=OFF -DENABLE_PKCS11=OFF -DUSE_WERROR=OFF \
    -DENABLE_DNS_UPDOWN_BY_DEFAULT=OFF
"$cmake" --build "$patched/build" --target openvpn -j "$jobs"

(cd "$root/native" && CGO_ENABLED=1 "$go" build -tags nuvio_windows_vpn -trimpath -buildvcs=false -ldflags "-s -w" -o "$out/nuvio-wireguard" .)
install -m 755 "$work/openvpn3/$library" "$out/$library"
install -m 755 "$patched/build/openvpn" "$out/nuvio-openvpn2"

# Notices and the complete source of the GPL-2.0 engine travel with the binaries.
notices="$out/licenses"
rm -rf "$notices"
mkdir -p "$notices/openvpn2" "$notices/openvpn3" "$notices/mbedtls" "$notices/asio" "$notices/lz4" "$notices/go"
cp "$patched"/COPYING "$patched"/COPYRIGHT.GPL "$notices/openvpn2/"
cp "$root/openvpn2/desktop/README.md" "$patch" "$notices/openvpn2/"
git -C "$sources/openvpn2-$ovpn2" archive --format=tar.gz --prefix=openvpn-2.7.9/ -o "$notices/openvpn2/openvpn-2.7.9-source.tar.gz" $ovpn2
cp -R "$sources/ovpn-$ovpn3"/LICENSE* "$notices/openvpn3/"
cp "$sources/mbedtls-$mbedtls/LICENSE" "$notices/mbedtls/"
cp "$sources/asio-$asio"/asio/*LICENSE* "$notices/asio/" 2>/dev/null || cp "$sources/asio-$asio"/asio/COPYING "$notices/asio/"
cp "$sources/lz4-$lz4/lib/LICENSE" "$notices/lz4/"
for module in golang.zx2c4.com/wireguard gvisor.dev/gvisor golang.org/x/crypto golang.org/x/net golang.org/x/sys golang.org/x/time github.com/google/btree; do
    folder=$(cd "$root/native" && "$go" list -m -f '{{.Dir}}' "$module")
    cp "$folder/LICENSE" "$notices/go/$(echo "$module" | tr / _).txt"
done
chmod -R u+w "$notices"
