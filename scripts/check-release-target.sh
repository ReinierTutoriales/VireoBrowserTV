#!/usr/bin/env bash
set -euo pipefail

mode=${1:?Expected check or pin}
version=${2:?Expected a release version}
[[ "$mode" == check || "$mode" == pin ]]
[[ "$version" =~ ^[0-9]+[.][0-9]+[.][0-9]+$ ]]
repo="repos/${GITHUB_REPOSITORY:?}"
tag="v$version"

api_status() {
  curl -sS --proto '=https' --connect-timeout 10 --max-time 20 \
    --output /dev/null --write-out '%{http_code}' \
    --header "Authorization: Bearer ${GH_TOKEN:?}" \
    --header 'Accept: application/vnd.github+json' \
    "${GITHUB_API_URL:?}/$1"
}

# A missing release is meaningful only in a repository we can read.
if ! repo_status=$(api_status "$repo") || [[ "$repo_status" != 200 ]]; then
  echo 'Could not verify the release repository; stopping.' >&2
  exit 1
fi
if ! release_status=$(api_status "$repo/releases/tags/$tag"); then
  echo 'Could not query the release; stopping.' >&2
  exit 1
fi
case "$release_status" in
  404) ;;
  200) echo 'Release already exists; refusing to replace it.' >&2; exit 1 ;;
  *) echo "Unexpected response checking the release (HTTP $release_status); stopping." >&2; exit 1 ;;
esac
tag_status=0
git ls-remote --exit-code --refs --tags origin "refs/tags/$tag" >/dev/null || tag_status=$?
case "$tag_status" in
  2) ;;
  0) echo 'Tag already exists; refusing to move it.' >&2; exit 1 ;;
  *) echo "Could not verify the tag (Git exit $tag_status); stopping." >&2; exit 1 ;;
esac

if [[ "$mode" == pin ]]; then
  sha=$(git rev-parse HEAD)
  if [[ "$sha" != "${GITHUB_SHA:?}" ]]; then
    echo 'The APK checkout does not match the workflow commit; stopping.' >&2
    exit 1
  fi
  # Creating a reference cannot overwrite one created after the checks above.
  if ! pinned=$(gh api --method POST "$repo/git/refs" \
      -f "ref=refs/tags/$tag" -f "sha=$sha" --jq '.object.sha') || [[ "$pinned" != "$sha" ]]; then
    echo 'Could not pin the release tag to the verified build commit; stopping.' >&2
    exit 1
  fi
fi
