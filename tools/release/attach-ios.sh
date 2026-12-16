#!/usr/bin/env bash
# Append only to the release for this checkout. A retry may find one asset already uploaded.
set -euo pipefail
tag=${1:?Expected version tag}
folder=${2:?Expected directory containing the IPA}
repo=${GITHUB_REPOSITORY:?Expected repository}
python3 -B tools/release/version.py "$tag"
test "$(gh api "repos/$repo/commits/$tag" --jq .sha)" = "$(git rev-parse HEAD)"
release="repos/$repo/releases/tags/$tag"
test "$(gh api "$release" --jq .draft)" = false
cd "$folder"
ipa="Kotolia-$tag-unsigned.ipa"
unzip -tq "$ipa"
unzip -p "$ipa" Payload/Kotolia.app/VERSION.txt | grep -Fx "${tag#v}"
shasum -a 256 "$ipa" > "$ipa.sha256"
for file in "$ipa.sha256" "$ipa"; do
    expected="sha256:$(shasum -a 256 "$file" | cut -d' ' -f1)"
    query=".assets[] | select(.name == \"$file\") | (.digest // \"unknown\")"
    digest=$(gh api "$release" --jq "$query")
    if [[ -z "$digest" ]]; then
        gh release upload "$tag" "$file" --repo "$repo"
        digest=$(gh api "$release" --jq "$query")
    fi
    if [[ "$digest" != "$expected" ]]; then
        echo "Release asset checksum mismatch: $file" >&2
        exit 1
    fi
done
