#!/bin/sh
# Puts a Chromium build of WebView in a disposable AOSP emulator started with -writable-system. The
# preinstalled one has the same name and another signature, so Android rejects the new one until it is gone.
set -ex
root() { for _ in 1 2 3 4 5; do adb root && break; sleep 5; done; sleep 5; adb wait-for-device; }
booted() { adb wait-for-device; until [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = 1 ]; do sleep 3; done; sleep 10; }
root
adb shell dumpsys webviewupdate | head -20
adb remount || true
adb reboot; booted; root
adb remount
for dir in $(adb shell pm path com.android.webview | tr -d '\r' | sed 's/package://;s#/[^/]*$##' | sort -u); do adb shell rm -rf "$dir"; done
adb reboot; booted; root
adb shell pm uninstall com.android.webview || true
adb install -d -r "$1"
adb shell cmd webviewupdate set-webview-implementation com.android.webview || true
adb shell dumpsys webviewupdate | head -20
