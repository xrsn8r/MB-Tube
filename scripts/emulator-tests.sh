#!/bin/bash
# Runs the tests on the emulator. If the emulator itself died, it says so, and the workflow tries once more.
LOG="${RUNNER_TEMP:-/tmp}/emulator.log"
# Recorded as it happens, because a dead emulator can't be asked afterwards.
adb logcat -s RealCoreTest:I PlaybackTest:I TestRunner:V AndroidRuntime:E > "$LOG" 2>&1 &
RECORDER=$!
timeout 900 ./gradlew :app:connectedDebugAndroidTest -Pemulator
RESULT=$?
STATE=$(timeout 10 adb get-state 2>/dev/null)
if [ "$STATE" = device ]; then
  mkdir -p shots
  for f in $(timeout 20 adb shell ls /data/local/tmp | tr -d "\r" | grep shot-); do timeout 20 adb pull "/data/local/tmp/$f" shots/ || true; done
elif [ $RESULT != 0 ]; then
  echo "::warning::The emulator died during the tests."
  echo "crashed=true" >> "$GITHUB_OUTPUT"
fi
kill $RECORDER 2>/dev/null
tail -200 "$LOG" | cut -c1-2500
exit $RESULT
