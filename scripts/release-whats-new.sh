#!/usr/bin/env bash
# Prints the "What's new" section of a desktop release's notes.
#
# Usage: scripts/release-whats-new.sh <new version> <target sha>
# Needs gh (GH_TOKEN, GH_REPO). Since the previous desktop release, lists:
# - Desktop: this repository's own pull requests (not upstream syncs);
# - From Nuvio + IPTV / From Nuvio Desktop: the commits each upstream sync
#   brought in, without maintenance or phone-only commits;
# and links homelessbrian's release when the upstream version changed.
set -euo pipefail

version=$1
sha=$2
repo=${GH_REPO:?GH_REPO is required}
upstream=homelessbrian/NuvioPlusIPTV-Mobile

# Previous release: the highest .desktop.N / .mac.N tag numbered below this one.
build=${version##*.}
previous=$(gh api --paginate "repos/$repo/tags?per_page=100" -q '.[].name' |
  grep -E '\.(desktop|mac)\.[0-9]+$' |
  awk -v build="$build" '{ n = $0; sub(/.*\./, "", n); if (n + 0 < build + 0) print n "\t" $0 }' |
  sort -n | tail -1 | cut -f2)

echo "## What's new"
echo

if [ -z "$previous" ]; then
  echo "- First desktop release."
  exit 0
fi

# One line per commit in the release: sha, parent count, first parent, second parent, subject.
range=$(gh api --paginate "repos/$repo/compare/$previous...$sha?per_page=100" \
  -q '.commits[] | [.sha, (.parents | length), .parents[0].sha, (.parents[1].sha // ""), (.commit.message | split("\n")[0])] | @tsv')

echo "### Desktop"
echo
found=0
for number in $(cut -f5 <<<"$range" |
  sed -nE 's/^Merge pull request #([0-9]+)([^0-9].*)?$/\1/p; s/.*\(#([0-9]+)\)$/\1/p' | sort -un); do
  pr=$(gh api "repos/$repo/pulls/$number" -q '[.merged_at // "", .merge_commit_sha // "", .head.ref, .title, .html_url] | @tsv' 2>/dev/null) || continue
  IFS=$'\t' read -r merged merge_sha head title url <<<"$pr"
  [ -n "$merged" ] || continue
  cut -f1 <<<"$range" | grep -qxF "$merge_sha" || continue
  # Upstream syncs are listed under their own projects below.
  case $head in sync/*) continue ;; esac
  echo "- $title ([#$number]($url))"
  found=1
done
[ "$found" = 1 ] || echo "- No desktop-only changes."

# Lists what a sync brought in from one upstream project: the non-merge commits
# reachable from the second parent of each "Merge <name> ..." commit and not
# from its first parent. Maintenance and phone-only commits are left out.
upstream_section() {
  local heading=$1 prefix=$2 merges subjects shown total
  merges=$(awk -F'\t' -v prefix="$prefix" '$2 == 2 && index($5, prefix) == 1 { print $3 "\t" $4 }' <<<"$range")
  [ -n "$merges" ] || return 0
  subjects=$(while IFS=$'\t' read -r first second; do
      gh api --paginate "repos/$repo/compare/$first...$second?per_page=100" \
        -q '.commits[] | select((.parents | length) == 1) | .commit.message | split("\n")[0]'
    done <<<"$merges" |
    grep -viE '^(bump version|test notes|chore|ci|build|docs|style|refactor|test)([(: ]|$)|translat|i18n|l10n|strings?( |$)|\b(ios|android|tablets?|landscape|picture in picture|for phones)\b' |
    sed -E 's/^[a-z]+(\([^)]*\))?!?: //' |
    awk '!seen[tolower($0)]++ { print toupper(substr($0, 1, 1)) substr($0, 2) }' |
    # "Area: change" lines (homelessbrian's own style) first, then the rest.
    awk '/^[A-Z][A-Za-z &+\/-]*: / { print; next } { rest[++n] = $0 } END { for (i = 1; i <= n; i++) print rest[i] }')
  [ -n "$subjects" ] || return 0
  total=$(wc -l <<<"$subjects" | tr -d ' ')
  echo
  echo "### $heading"
  echo
  head -n 30 <<<"$subjects" | sed 's/^/- /'
  shown=$((total < 30 ? total : 30))
  [ "$total" -le "$shown" ] || echo "- …and $((total - shown)) more"
}

upstream_section "From Nuvio + IPTV (homelessbrian)" "Merge Nuvio + IPTV"
upstream_section "From Nuvio Desktop" "Merge Nuvio Desktop"

base=${version%.desktop.*}
previous_base=$previous
previous_base=${previous_base%.desktop.*}
previous_base=${previous_base%.mac.*}
if [ "$base" != "$previous_base" ]; then
  echo
  echo "Now based on homelessbrian's [$base](https://github.com/$upstream/releases/tag/$base) (was $previous_base); see his release notes for everything in it."
fi

echo
echo "Full list of changes: [$previous...$version](https://github.com/$repo/compare/$previous...$sha)"
