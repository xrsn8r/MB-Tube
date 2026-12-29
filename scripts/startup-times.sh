#!/bin/bash
# Cold start times of installed apps, in ms until the first frame: as freshly installed, and with their startup profile used.
# Usage: startup-times.sh NAME=PACKAGE=FILE.apk...
times() { # package, runs
  local t=() i x
  for i in $(seq 1 "$2"); do
    adb shell am force-stop "$1"; sleep 1.2
    x=$(adb shell am start -W -n "$3" | grep -oE 'TotalTime: [0-9]+' | grep -oE '[0-9]+'); [ -n "$x" ] && t+=("$x"); sleep 1.3
  done
  printf '%s\n' "${t[@]}" | sort -n | awk '{a[NR]=$1} END {printf "median %d  best %d  worst %d  (%d runs)", a[int((NR+1)/2)], a[1], a[NR], NR}'
}
for x in "$@"; do
  IFS== read -r name package file <<< "$x"
  adb install -r -g "$file" > /dev/null || { echo "$name: couldn't be installed"; continue; }
  start=$(adb shell cmd package resolve-activity --brief -c android.intent.category.LAUNCHER "$package" | tail -1 | tr -d '\r')
  adb shell am start -W -n "$start" > /dev/null; sleep 12
  adb exec-out screencap -p > "shots/$name.png"
  adb shell cmd package compile -m verify -f "$package" > /dev/null
  echo "RESULT $name plain:   $(times "$package" 15 "$start")"
  adb shell am broadcast -a androidx.profileinstaller.action.INSTALL_PROFILE "$package/androidx.profileinstaller.ProfileInstallReceiver" | tail -1
  sleep 2; adb shell cmd package compile -m speed-profile -f "$package" > /dev/null
  echo "RESULT $name profile: $(times "$package" 15 "$start")"
  adb shell dumpsys package dexopt | grep -A3 "\[$package\]" | head -4
done
