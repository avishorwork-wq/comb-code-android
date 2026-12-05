#!/usr/bin/env bash
set -ux
export ANDROID_HOME="${ANDROID_HOME:-/usr/local/lib/android/sdk}"
PKG=app.combcode.scanner
echo "sdk.dir=$ANDROID_HOME" > local.properties
gradle :app:installDebug --no-daemon || exit 1
mkdir -p out
adb shell wm size 1080x2400; adb shell wm density 420; sleep 3; adb shell pm grant $PKG android.permission.CAMERA
for M in no yes; do
  adb shell cmd uimode night $M; sleep 2
  adb shell am force-stop $PKG
  adb shell am start -n $PKG/app.combcode.MainActivity --ei demo_min 99
  sleep 10; adb exec-out screencap -p > out/update_night_$M.png
done
adb logcat -d -s AndroidRuntime:E > out/crash.log
