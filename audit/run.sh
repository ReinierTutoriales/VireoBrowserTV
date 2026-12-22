#!/usr/bin/env bash
set -x
for i in 1 2 3 4 5 6; do timeout 15 adb root; sleep 3; timeout 15 adb wait-for-device; [ "$(adb shell id -u | tr -d '\r')" = 0 ] && break; done
adb shell wm size 1920x1080; adb shell wm density 320
adb shell settings put system accelerometer_rotation 0; adb shell settings put secure show_ime_with_hard_keyboard 1
adb shell dumpsys webviewupdate | head -8
adb install --no-incremental -g candidate/*.apk
adb shell am wait-for-broadcast-idle; sleep 5
mkdir -p audit/www/lib
curl -sSfL https://cdn.jsdelivr.net/npm/blockadblock@3.2.1/blockadblock.js -o audit/www/lib/blockadblock.js || echo "@@NOLIB blockadblock"
curl -sSfL https://cdn.jsdelivr.net/npm/fuckadblock@3.2.1/fuckadblock.js -o audit/www/lib/fuckadblock.js || echo "@@NOLIB fuckadblock"
python3 audit/server.py & sleep 1
python3 audit/run.py "$1"; kill %1 || true
