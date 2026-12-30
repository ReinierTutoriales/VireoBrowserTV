#!/usr/bin/env bash
# Runs the command given and keeps its result. The emulator sometimes accepts the order to close and never
# does, which holds a finished job until its time limit: whatever is left of it a while later is ended.
"$@"
result=$?
setsid bash -c "sleep ${EMULATOR_GRACE:-45}; pkill -9 qemu-system" > /dev/null 2>&1 < /dev/null &
exit $result
