#!/usr/bin/env bash
# Builds the Mac release of Nuvio + IPTV Desktop as a .dmg.
#
# Versions are homelessbrian's release plus a Mac build number, e.g. 1.1.0-beta.3-iptv.3.mac.2:
# his part says which of his releases the build contains, and the in-app updater orders
# these correctly (his next release, or our next Mac build, counts as newer).
#
# Usage: scripts/build-mac-release.sh [mac-build-number]
#   The number defaults to one more than the latest .mac.N release on the fork for the same base.
# Prints the version, the .dmg path and its SHA-256. Publishing is separate:
#   gh release create <version> <dmg> -R tacodong/NuvioPlusIPTV-Desktop --target <sha> --prerelease
set -euo pipefail

cd "$(dirname "$0")/.."
FORK=tacodong/NuvioPlusIPTV-Desktop

# His releases are tagged like 1.1.0-beta.3-iptv.3; fetch them and take the newest this branch contains.
git fetch --quiet --tags https://github.com/homelessbrian/NuvioPlusIPTV-Mobile.git
base=$(git describe --tags --abbrev=0 --match '*-iptv.*' --exclude '*.mac.*' HEAD)

if [ $# -ge 1 ]; then
  build=$1
else
  last=$(gh release list -R "$FORK" --limit 100 --json tagName -q '.[].tagName' 2>/dev/null \
    | sed -n "s/^${base//./\\.}\.mac\.\([0-9][0-9]*\)$/\1/p" | sort -n | tail -1)
  build=$(( ${last:-0} + 1 ))
fi
version="$base.mac.$build"

./gradlew :composeApp:createDistributable -q "-Pnuvio.desktop.versionName=$version"

app="composeApp/build/compose/binaries/main/app/Nuvio+IPTV.app"
out="composeApp/build/compose/binaries/main/dmg/Nuvio+IPTV-macOS-arm64-$version.dmg"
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
