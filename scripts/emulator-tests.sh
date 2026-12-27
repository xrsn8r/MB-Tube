#!/bin/bash
# Runs the tests on the emulator.
#  - A test that fails gets one more try, by itself. Only one that fails twice stops the build; the others are listed
#    as unsteady in the run's summary, so they aren't forgotten.
#  - If a run stopped halfway, everything runs again: a test that never ran doesn't count as passed.
#  - If the emulator itself died, it says so, and the workflow starts a new one.
# With --app-release, trouble reaching YouTube is only a warning: it says nothing about the app. A new core still needs it.
LOG="${RUNNER_TEMP:-/tmp}/emulator.log"
OUT="${GITHUB_OUTPUT:-/dev/null}"; SUMMARY="${GITHUB_STEP_SUMMARY:-/dev/null}"
RESULTS=app/build/outputs/androidTest-results/connected
# Recorded as it happens, because a dead emulator can't be asked afterwards.
adb logcat -s RealCoreTest:I PlaybackTest:I TestRunner:V AndroidRuntime:E > "$LOG" 2>&1 &
RECORDER=$!

run() { rm -rf "$RESULTS"; timeout "$1" ./gradlew :app:connectedDebugAndroidTest -Pemulator "${@:2}"; }
alive() { [ "$(timeout 10 adb get-state 2>/dev/null)" = device ]; }
failed() { python3 -I scripts/failed-tests.py "$RESULTS"; }

run 800; RESULT=$?
if [ $RESULT != 0 ] && alive; then
  # Nothing when the run stopped halfway or never started.
  if FIRST=$(failed) && [ -n "$FIRST" ]; then
    echo "::warning::Trying once more: $FIRST"
    # YouTube sometimes drops a request; it answers again a little later.
    sleep 20
    run 400 "-Pandroid.testInstrumentationRunnerArguments.class=$FIRST"; RESULT=$?
    if [ $RESULT = 0 ]; then
      echo "::warning::Unsteady, passed the second time: $FIRST"
      printf '### Unsteady tests\nThese failed once and passed the second time:\n%s\n' "$(tr , '\n' <<< "$FIRST" | sed 's/^/- /')" >> "$SUMMARY"
    elif [ "$1" = --app-release ] && alive && AGAIN=$(failed) && [ -n "$AGAIN" ] && ! tr , '\n' <<< "$AGAIN" | grep -qvE 'RealCoreTest#(opensAndSearches|givesPagesWithoutAnAccount|findsWhereToPlayAVideo)$'; then
      echo "::warning::YouTube couldn't be reached properly: $AGAIN"
      printf "### YouTube couldn't be reached\nReleased anyway, as it isn't about the app: %s\n" "$AGAIN" >> "$SUMMARY"
      RESULT=0
    fi
  else
    echo "::warning::The tests stopped halfway. Running all of them again."
    run 800; RESULT=$?
  fi
fi

if alive; then
  mkdir -p shots
  for f in $(timeout 20 adb shell ls /data/local/tmp | tr -d "\r" | grep shot-); do timeout 20 adb pull "/data/local/tmp/$f" shots/ || true; done
elif [ $RESULT != 0 ]; then
  echo "::warning::The emulator died during the tests."
  echo "crashed=true" >> "$OUT"
fi
kill $RECORDER 2>/dev/null
tail -200 "$LOG" | cut -c1-2500
exit $RESULT
