#!/bin/bash
adb logcat > live.txt 2>&1 &
A=""; [ "$1" -gt 14 ] && A="-Pandroid.testInstrumentationRunnerArguments.class=app.materialbox.tube.PlaybackTest#survivesItsNotificationGoingAway"
for t in 1 2 3; do
  timeout 420 ./gradlew :app:connectedDebugAndroidTest -Pemulator $A > gradle.txt 2>&1; echo "RESULT $t exit $?"
  timeout 10 adb get-state | grep -q device || { echo "PHONE DIED at $t"; break; }
done
grep -a "TestRunner: \(failed\|run f\)\|AssertionError\|ComparisonFailure" live.txt | cut -c1-1500
true
