#!/usr/bin/env bash
# Builds the Mac release of Nuvio + IPTV Desktop as a .dmg.
#
# Versions are homelessbrian's release plus a desktop build number, e.g. 1.1.1-beta.3.desktop.1:
# his part says which of his releases the build contains, and the in-app updater orders
# these correctly (his next release, or our next desktop build, counts as newer).
#
# Usage: scripts/build-mac-release.sh [mac-build-number]
#   The number defaults to one more than the latest .desktop.N (or older .mac.N) release on the fork
#   for the same base.
# With NUVIO_MAC_CERTIFICATE_P12 and NUVIO_MAC_CERTIFICATE_PASSWORD set, the app is signed with the fork's
# own certificate (scripts/sign-mac-app.sh); without them it keeps an ad hoc signature.
# Prints the version, the .dmg path and its SHA-256. Publishing is separate:
#   gh release create <version> <dmg> -R tacodong/NuvioPlusIPTV-Desktop --target <sha> --prerelease
set -euo pipefail

cd "$(dirname "$0")/.."
FORK=tacodong/NuvioPlusIPTV-Desktop

base=$(scripts/desktop-version.sh base)

if [ $# -ge 1 ]; then
  build=$1
else
  last=$(gh release list -R "$FORK" --limit 100 --json tagName -q '.[].tagName' \
    | scripts/desktop-version.sh last "$base")
  build=$(( last + 1 ))
fi
version="$base.desktop.$build"

# The build runs without the signing key.
env -u NUVIO_MAC_CERTIFICATE_P12 -u NUVIO_MAC_CERTIFICATE_PASSWORD \
  ./gradlew :composeApp:createDistributable -q "-Pnuvio.desktop.versionName=$version"

app="composeApp/build/compose/binaries/main/app/Nuvio+IPTV.app"
out="composeApp/build/compose/binaries/main/dmg/Nuvio+IPTV-macOS-arm64-$version.dmg"
# Without this, macOS refuses the microphone and never asks, so voice search cannot work.
codesign --display --entitlements - --xml "$app" 2>/dev/null | grep com.apple.security.device.audio-input >/dev/null \
  || { echo "The app is missing its audio-input entitlement" >&2; exit 1; }
# The VPN cannot start if packaging dropped these permissions.
for tool in nuvio-wireguard nuvio-openvpn2; do
  [ -x "$app/Contents/app/resources/vpn-tools/$tool" ] || { echo "$tool is missing or cannot run" >&2; exit 1; }
done
codesign --verify --deep --strict "$app"
if [ -n "${NUVIO_MAC_CERTIFICATE_P12:-}" ]; then
  scripts/sign-mac-app.sh "$app"
fi
staging=$(mktemp -d)
trap 'rm -rf "$staging"' EXIT
ditto "$app" "$staging/Nuvio+IPTV.app"
ln -s /Applications "$staging/Applications"   # the drag-to-install target
mkdir -p "$(dirname "$out")"
rm -f "$out"
hdiutil create -quiet -volname "Nuvio+IPTV" -srcfolder "$staging" -fs HFS+ -format UDZO -imagekey zlib-level=9 "$out"

echo "version: $version"
echo "dmg: $out"
echo "sha256: $(shasum -a 256 "$out" | cut -d' ' -f1)"
