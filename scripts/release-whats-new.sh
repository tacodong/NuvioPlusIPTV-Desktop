#!/usr/bin/env bash
# Prints the "What's new" section of a desktop release's notes.
#
# Usage: scripts/release-whats-new.sh <new version> <target sha>
# Needs gh (GH_TOKEN, GH_REPO). Lists this repository's pull requests merged
# since the previous desktop release, and links homelessbrian's release when
# the upstream version changed. Upstream pull requests that arrive through
# sync merges are left out: their numbers belong to his repository.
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

commits=$(gh api --paginate "repos/$repo/compare/$previous...$sha?per_page=100" -q '.commits[].sha')

found=0
for number in $(gh api --paginate "repos/$repo/compare/$previous...$sha?per_page=100" \
  -q '.commits[].commit.message | split("\n")[0]' |
  sed -nE 's/^Merge pull request #([0-9]+)([^0-9].*)?$/\1/p; s/.*\(#([0-9]+)\)$/\1/p' | sort -un); do
  pr=$(gh api "repos/$repo/pulls/$number" -q '[.merged_at // "", .merge_commit_sha // "", .title, .html_url] | @tsv' 2>/dev/null) || continue
  IFS=$'\t' read -r merged merge_sha title url <<<"$pr"
  [ -n "$merged" ] || continue
  grep -qxF "$merge_sha" <<<"$commits" || continue
  echo "- $title ([#$number]($url))"
  found=1
done
[ "$found" = 1 ] || echo "- No desktop changes; rebuilt from the same code."

base=${version%.desktop.*}
previous_base=$previous
previous_base=${previous_base%.desktop.*}
previous_base=${previous_base%.mac.*}
if [ "$base" != "$previous_base" ]; then
  echo "- Updated to homelessbrian's [$base](https://github.com/$upstream/releases/tag/$base) (was $previous_base). See his release notes for what changed in Live TV and Sports."
fi

echo
echo "Full list of changes: [$previous...$version](https://github.com/$repo/compare/$previous...$sha)"
