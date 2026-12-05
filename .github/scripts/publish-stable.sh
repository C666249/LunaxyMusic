#!/usr/bin/env bash
set -euo pipefail
export GH_REPO="$GITHUB_REPOSITORY"
manifest=stable-out/stable-update.json
code=$(jq -er .versionCode "$manifest")
name=$(jq -er .versionName "$manifest")
tag="$RELEASE_SLUG-stable-$code"
pointer="$RELEASE_SLUG-stable-channel"
apk="$RELEASE_APP-Stable-$code.apk"
test "$(gh api "repos/$GH_REPO/git/ref/heads/stable" --jq .object.sha)" = "$GITHUB_SHA"

tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
validate_download() {
  local metadata=$1 downloaded=$2
  jq -e --arg commit "$GITHUB_SHA" --arg pin "$SIGNER_SHA256" --arg package "$RELEASE_PACKAGE" --argjson code "$code"     '.sourceCommit==$commit and .sourceBranch=="stable" and .channel=="stable" and .packageName==$package and .certificateSha256==$pin and .versionCode==$code' "$metadata" >/dev/null
  test "$(stat -c%s "$downloaded")" = "$(jq -er .sizeBytes "$metadata")"
  printf '%s  %s\n' "$(jq -er .sha256 "$metadata")" "$downloaded" | sha256sum --check
}
if gh release view "$pointer" >/dev/null 2>&1; then
  gh release download "$pointer" --pattern stable-update.json --dir "$tmp/old"
  old="$tmp/old/stable-update.json"
  jq -e --arg package "$RELEASE_PACKAGE" --arg pin "$SIGNER_SHA256"     '.channel=="stable" and .sourceBranch=="stable" and .packageName==$package and .certificateSha256==$pin' "$old" >/dev/null
  previous=$(jq -er .versionCode "$old")
  test "$code" -ge "$previous"
  if [ "$code" -eq "$previous" ]; then
    test "$(jq -er .sourceCommit "$old")" = "$GITHUB_SHA"
  fi
fi

if ! gh release view "$tag" >/dev/null 2>&1; then
  gh release create "$tag" "stable-out/$apk" "$manifest" stable-out/signer.txt --target "$GITHUB_SHA"     --title "$RELEASE_APP Stable $name" --notes 'Fixed-signature Stable update.' --latest
fi
gh release download "$tag" --pattern "$apk" --pattern stable-update.json --dir "$tmp/version"
version_manifest="$tmp/version/stable-update.json"
validate_download "$version_manifest" "$tmp/version/$apk"
test "$(gh api "repos/$GH_REPO/git/ref/heads/stable" --jq .object.sha)" = "$GITHUB_SHA"
if ! gh release view "$pointer" >/dev/null 2>&1; then
  gh release create "$pointer" "$version_manifest" --target "$GITHUB_SHA"     --title "$RELEASE_APP Stable update channel" --notes 'Machine-readable Stable update manifest.' --prerelease --latest=false
elif [ "$code" -gt "$previous" ]; then
  gh release upload "$pointer" "$version_manifest" --clobber
fi
gh release download "$pointer" --pattern stable-update.json --dir "$tmp/current"
cmp "$version_manifest" "$tmp/current/stable-update.json"
