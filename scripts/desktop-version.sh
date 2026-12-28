#!/usr/bin/env bash
# Works out desktop versions from homelessbrian's release tags.
#
# He has tagged releases 1.1.0-beta.6-iptv.3 (until December 2026), 1.1.0 (final) and
# test-1.1.1-beta.3 (beta). Desktop builds are named after the release they contain, without
# "test-", plus a build number: 1.1.1-beta.3.desktop.1. Older ones end in .mac.N.
#
# Usage: scripts/desktop-version.sh base [commit]   his newest release contained in the commit
#        scripts/desktop-version.sh tag <base>      his tag for that release
#        scripts/desktop-version.sh last <base>     highest build number for the base (tags on stdin)
#        scripts/desktop-version.sh previous <version>   newest desktop build older than it (tags on stdin)
# The app orders the same names in VersionUtils.kt; keep the two in step.
set -euo pipefail

upstream=${UPSTREAM_URL:-https://github.com/homelessbrian/NuvioPlusIPTV-Mobile.git}

# Reads tags, drops anything that isn't a version, and prints the rest oldest first.
sorted() {
  awk '
    {
      v = $0; sub(/^test-/, "", v); desktop = 0; iptv = 0; stage = 3; number = 0; name = v
      if (match(v, /\.(desktop|mac)\.[0-9]+$/)) { desktop = substr(v, RSTART); sub(/.*\./, "", desktop); v = substr(v, 1, RSTART - 1) }
      if (match(v, /-iptv\.[0-9]+$/)) { iptv = substr(v, RSTART + 6); v = substr(v, 1, RSTART - 1) }
      if (match(v, /-(alpha|beta|rc)(\.?[0-9]+)?$/)) {
        label = substr(v, RSTART + 1); v = substr(v, 1, RSTART - 1)
        stage = label ~ /^alpha/ ? 0 : (label ~ /^beta/ ? 1 : 2)
        number = label; gsub(/[^0-9]/, "", number)
      }
      if (v !~ /^[0-9]+\.[0-9]+\.[0-9]+$/) next
      split(v, part, ".")
      print part[1] + 0, part[2] + 0, part[3] + 0, stage, number + 0, iptv + 0, desktop + 0, name
    }' | sort -n -k1,1 -k2,2 -k3,3 -k4,4 -k5,5 -k6,6 -k7,7 | cut -d' ' -f8
}

case ${1:-} in
  base)
    # Kept apart from refs/tags, where Nuvio Desktop and this fork have versions of their own.
    git fetch --quiet --no-tags --prune "$upstream" '+refs/tags/*:refs/iptv-releases/*'
    base=$(git for-each-ref --merged="${2:-HEAD}" --format='%(refname:lstrip=2)' refs/iptv-releases |
      { grep -vE '\.(desktop|mac)\.[0-9]+$' || true; } | sorted | tail -1)
    [ -n "$base" ] || { echo "No Nuvio + IPTV release found in ${2:-HEAD}" >&2; exit 1; }
    echo "$base" ;;
  tag)
    case $2 in
      *-iptv.*) echo "$2" ;;
      *-*) echo "test-$2" ;;
      *) echo "$2" ;;
    esac ;;
  last)
    awk -v base="$2" '{
      for (i = 1; i <= 2; i++) {
        prefix = base (i == 1 ? ".desktop." : ".mac.")
        n = substr($0, length(prefix) + 1)
        if (index($0, prefix) == 1 && n ~ /^[0-9]+$/ && n + 0 > last) last = n + 0
      }
    } END { print last + 0 }' ;;
  previous)
    { grep -E '\.(desktop|mac)\.[0-9]+$' || true; echo "$2"; } | sorted | awk -v version="$2" '$0 == version { print previous; exit } { previous = $0 }' ;;
  *) sed -n '2,14s/^# \{0,1\}//p' "$0" >&2; exit 2 ;;
esac
