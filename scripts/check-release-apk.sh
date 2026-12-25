#!/usr/bin/env bash
# Checks the minified release APK for problems unit tests can't see. Run after assembleRelease.
set -uo pipefail
cd "$(dirname "$0")/.."
APK=$(ls app/build/outputs/apk/release/*.apk | head -1)
ANALYZER=$(ls "$ANDROID_HOME"/cmdline-tools/*/bin/apkanalyzer | head -1)
MAPPING=app/build/outputs/mapping/release/mapping.txt
DEX=$("$ANALYZER" dex packages --defined-only "$APK")
FILES=$(unzip -l "$APK")
status=0
# Navigation looks these up by reflection while the app starts: each needs its instance and serializer.
for route in HomeRoute SettingsRoute; do
  short=$(sed -n "s/^app\.materialbox\.tube\.ui\.$route -> \(.*\):$/\1/p" "$MAPPING")
  if [ -n "$short" ] && grep -qE "[[:space:]]${short//./\\.} .*INSTANCE" <<< "$DEX" && grep -qE "[[:space:]]${short//./\\.} .*serializer\(\)" <<< "$DEX"; then echo "route kept: $route"
  else echo "::error::R8 removed parts of $route; the app would crash at launch"; status=1; fi
done
if grep -qE "app\.materialbox\.tube\.ui\.WatchRoute\\\$Companion .*serializer\(\)" <<< "$DEX"; then echo "route kept: WatchRoute"
else echo "::error::R8 removed parts of WatchRoute; the app would crash at launch"; status=1; fi
# Android creates these by the name in the manifest.
for cls in TubeApp MainActivity update.InstallResult; do
  if grep -qE "^C .*app\.materialbox\.tube\.${cls//./\\.}$" <<< "$DEX"; then echo "class kept: $cls"
  else echo "::error::R8 removed or renamed $cls"; status=1; fi
done
# Without these two nothing plays.
for file in assets/core.apk lib/arm64-v8a/libj2v8.so; do
  if grep -q " $file$" <<< "$FILES"; then echo "file there: $file"; else echo "::error::$file is missing from the app"; status=1; fi
done
exit $status
