#!/usr/bin/env bash
# Signs a built Mac app with the fork's own release certificate instead of the build's ad hoc signature.
# macOS remembers permissions (drives, Keychain) by certificate, so they last from one update to the next.
# It isn't an Apple certificate: the first launch still needs Open Anyway.
#
# Usage: scripts/sign-mac-app.sh <path to the .app>
#   NUVIO_MAC_CERTIFICATE_P12       the certificate and its key, a base64 .p12
#   NUVIO_MAC_CERTIFICATE_PASSWORD  its password
# The key only exists in a temporary keychain that is deleted afterwards.
set -euo pipefail

app=$1
: "${NUVIO_MAC_CERTIFICATE_P12:?}" "${NUVIO_MAC_CERTIFICATE_PASSWORD:?}"

umask 077
work=$(mktemp -d)
keychain="$work/signing.keychain-db"
cleanup() {
  security delete-keychain "$keychain" >/dev/null 2>&1 || true
  rm -rf -- "$work"
}
trap cleanup EXIT

printf '%s' "$NUVIO_MAC_CERTIFICATE_P12" | base64 --decode > "$work/certificate.p12"
password=$(openssl rand -hex 24)
# Through standard input, so that no password shows up in the process list.
security -i >/dev/null 2>&1 <<EOF || true
create-keychain -p $password $keychain
set-keychain-settings $keychain
unlock-keychain -p $password $keychain
import $work/certificate.p12 -k $keychain -f pkcs12 -P $NUVIO_MAC_CERTIFICATE_PASSWORD -T /usr/bin/codesign
set-key-partition-list -S apple-tool:,apple: -s -k $password $keychain
EOF
identity=$(security find-identity -p codesigning "$keychain" | awk '$2 ~ /^[0-9A-F]+$/ && length($2) == 40 { print $2; exit }')
[ -n "$identity" ] || { echo "The signing certificate could not be read." >&2; exit 1; }

# Only the app itself: what is inside keeps the signatures the build gave it. The hardened runtime and
# the entitlements stay as they are; without them Java can't start.
codesign --force --timestamp=none --options runtime --preserve-metadata=identifier,entitlements \
  --keychain "$keychain" --sign "$identity" "$app"
codesign --verify --deep --strict "$app"
requirement=$(codesign --display --requirements - "$app" 2>/dev/null)
case "$requirement" in
  *"certificate leaf = H\"$(printf '%s' "$identity" | tr 'A-F' 'a-f')\""*) echo "signed: $requirement" ;;
  *) echo "The app was not signed with the release certificate." >&2; exit 1 ;;
esac
