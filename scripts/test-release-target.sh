#!/usr/bin/env bash
set -euo pipefail
test_dir=$(mktemp -d)
trap 'rm -rf "$test_dir"' EXIT
export PATH="$test_dir:$PATH" GITHUB_API_URL=https://api.github.test \
  GITHUB_REPOSITORY=owner/repo GH_TOKEN=test GITHUB_SHA=0123456789012345678901234567890123456789
export CALLS="$test_dir/calls"
cat > "$test_dir/curl" <<'MOCK'
#!/bin/bash
case "${!#}" in
  */releases/tags/v*) echo "$RELEASE_STATUS"; exit "${CURL_EXIT:-0}" ;;
  */repos/owner/repo) echo "$REPO_STATUS" ;;
  *) exit 64 ;;
esac
MOCK
cat > "$test_dir/git" <<'MOCK'
#!/bin/bash
case "$1" in
  ls-remote) exit "$TAG_STATUS" ;;
  rev-parse) echo "${CHECKOUT_SHA:-$GITHUB_SHA}" ;;
  *) exit 64 ;;
esac
MOCK
cat > "$test_dir/gh" <<'MOCK'
#!/bin/bash
test "$*" = "api --method POST repos/owner/repo/git/refs -f ref=refs/tags/v3.1.8 -f sha=$GITHUB_SHA --jq .object.sha" || exit 64
echo pin >> "$CALLS"
echo "${PIN_SHA:-$GITHUB_SHA}"
exit "${PIN_EXIT:-0}"
MOCK
chmod +x "$test_dir"/{curl,git,gh}
script=scripts/check-release-target.sh
if [[ ! -f "$script" ]]; then
  echo 'Missing release target guard' >&2
  exit 1
fi
cases=0
run_case() {
  local expected=$1 expected_pins=$2 mode=$3 repo=$4 release=$5 tag=$6
  shift 6
  rm -f "$CALLS"
  local result=ok pins=0
  env REPO_STATUS="$repo" RELEASE_STATUS="$release" TAG_STATUS="$tag" "$@" \
    bash "$script" "$mode" 3.1.8 > "$test_dir/output" 2>&1 || result=error
  [[ ! -f "$CALLS" ]] || pins=$(wc -l < "$CALLS")
  if [[ "$expected" != "$result" || "$pins" != "$expected_pins" ]]; then
    printf 'Expected %s/%s pins, got %s/%s: %s %s %s %s\n' "$expected" "$expected_pins" "$result" "$pins" "$mode" "$repo" "$release" "$tag" >&2
    cat "$test_dir/output" >&2
    exit 1
  fi
  cases=$((cases + 1))
}
run_case ok    0 check 200 404 2
run_case error 0 check 200 200 2
run_case error 0 check 200 403 2
run_case error 0 check 200 429 2
run_case error 0 check 200 503 2
run_case error 0 check 200 404 2 CURL_EXIT=28
run_case error 0 check 404 404 2
run_case error 0 check 200 404 0
run_case error 0 check 200 404 128
run_case ok    1 pin   200 404 2
run_case error 0 pin   200 404 2 CHECKOUT_SHA=other
run_case error 0 pin   200 404 0
run_case error 1 pin   200 404 2 PIN_EXIT=1
run_case error 1 pin   200 404 2 PIN_SHA=other
echo "Release target: $cases cases passed."
