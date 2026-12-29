#!/usr/bin/env bash
# Downloads an emulator image before the emulator action needs it: a cut download would fail the whole
# run without opening the app. Usage: install-emulator-image.sh API TARGET
set -u
sdkmanager="$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager"
yes | "$sdkmanager" --licenses > /dev/null
for attempt in 1 2 3; do
  "$sdkmanager" --install emulator "system-images;android-$1;$2;x86_64" > /dev/null && exit 0
  echo "Attempt $attempt to download the image of Android $1 failed"
  sleep $((attempt * 15))
done
exit 1
