#!/usr/bin/env bash
# Runs a test on the emulator and keeps its result. A failure is the app's (app-verdict) unless the test blames
# the emulator (emulator-fault) or the emulator no longer answers; without a verdict, CI starts another one once.
rm -f app-verdict emulator-fault
"$@"
result=$?
if [ "$result" != 0 ] && [ ! -e emulator-fault ] && timeout 20 adb shell true; then touch app-verdict; fi
# The emulator sometimes accepts the order to close and never does, which holds a finished job until its
# time limit: this one is ended a while later, never another one started since.
emulators=$(pgrep qemu-system | tr '\n' ' ')
if [ -n "$emulators" ]; then
  setsid bash -c "sleep ${EMULATOR_GRACE:-45}; kill -9 $emulators" > /dev/null 2>&1 < /dev/null &
fi
exit $result
