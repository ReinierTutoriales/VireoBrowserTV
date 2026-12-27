#!/usr/bin/env bash
set -eu
adb root; sleep 5; adb wait-for-device
if [ "$MODE" = probe ]; then adb install sonda.apk; exec node scripts/sonda/run.cjs; fi
adb install -g app.apk
exec node scripts/audit-live-web.cjs "$1" "$2" "scripts/audit-sites-$TURN.txt"
