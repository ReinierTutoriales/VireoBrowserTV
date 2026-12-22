#!/usr/bin/env bash
set -x
for i in 1 2 3 4 5 6; do timeout 15 adb root; sleep 3; timeout 15 adb wait-for-device; [ "$(adb shell id -u | tr -d '\r')" = 0 ] && break; done
adb shell wm size 1920x1080; adb shell wm density 320
adb shell settings put system accelerometer_rotation 0; adb shell settings put secure show_ime_with_hard_keyboard 1
adb shell dumpsys webviewupdate | head -8
adb install --no-incremental -g candidate/*.apk
adb shell am wait-for-broadcast-idle; sleep 5
python3 audit/run.py "$1"
