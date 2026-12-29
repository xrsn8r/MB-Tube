#!/bin/bash
# Cold start times in ms until the first frame, of a released app next to a new build of it, in turns so both get the same phone.
# Usage: startup-times.sh PACKAGE OLD.apk NEW.apk
P=$1; declare -A all
one() { # name, file
  adb uninstall "$P" > /dev/null 2>&1; adb install -g "$2" > /dev/null || { echo "$1: couldn't be installed"; exit 1; }
  local s t x; s=$(adb shell cmd package resolve-activity --brief -c android.intent.category.LAUNCHER "$P" | tail -1 | tr -d '\r')
  adb shell am start -W -n "$s" > /dev/null; sleep 9; adb exec-out screencap -p > "shots/$1.png"
  adb shell am broadcast -a androidx.profileinstaller.action.INSTALL_PROFILE "$P/androidx.profileinstaller.ProfileInstallReceiver" > /dev/null
  sleep 2; adb shell cmd package compile -m speed-profile -f "$P" > /dev/null
  for i in $(seq 1 10); do
    adb shell am force-stop "$P"; sleep 1
    x=$(adb shell am start -W -n "$s" | grep -oE 'TotalTime: [0-9]+' | grep -oE '[0-9]+'); [ -n "$x" ] && all[$1]+="$x "; sleep 1.2
  done
}
for round in 1 2 3; do one old "$2"; one new "$3"; done
for n in old new; do echo "RESULT $P $n: $(tr ' ' '\n' <<< "${all[$n]}" | grep . | sort -n | awk '{a[NR]=$1} END {printf "median %d  best %d  worst %d  (%d runs)", a[int((NR+1)/2)], a[1], a[NR], NR}')"; done
