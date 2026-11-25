#!/usr/bin/env bash

# Only the disposable GitHub runner AVD may use forced teardown. Never run on a user's AVD.
if [ "${GITHUB_ACTIONS:-}" != "true" ]; then
  echo 'This emulator teardown helper is for GitHub Actions only.' >&2
  exit 2
fi

test_status=0
bash gradlew :numeric-text:connectedDebugAndroidTest --stacktrace || test_status=$?

# Some API 26 emulator builds acknowledge emu kill but keep the action's output pipes open.
timeout 10s adb -s emulator-5554 emu kill || true
emulator_pattern='/emulator/qemu/.*/[q]emu-system'
for attempt in {1..10}; do
  pgrep -f "$emulator_pattern" >/dev/null || break
  sleep 1
done
pkill -TERM -f "$emulator_pattern" || true
for attempt in {1..5}; do
  pgrep -f "$emulator_pattern" >/dev/null || break
  sleep 1
done
if pgrep -f "$emulator_pattern" >/dev/null; then
  pkill -KILL -f "$emulator_pattern" || true
fi

exit "$test_status"
