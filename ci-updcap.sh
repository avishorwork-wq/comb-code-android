#!/usr/bin/env bash
set -ux
export ANDROID_HOME="${ANDROID_HOME:-/usr/local/lib/android/sdk}"
PKG=app.combcode.scanner
echo "sdk.dir=$ANDROID_HOME" > local.properties
gradle :app:installDebug --no-daemon || exit 1
mkdir -p out
adb shell wm size 804x1429; adb shell wm density 314; sleep 3
adb shell settings put global window_animation_scale 0; adb shell settings put global transition_animation_scale 0; adb shell settings put global animator_duration_scale 0
adb shell pm grant $PKG android.permission.CAMERA; adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS
adb shell settings put global sysui_demo_allowed 1
adb shell am broadcast -a com.android.systemui.demo -e command enter
adb shell am broadcast -a com.android.systemui.demo -e command clock -e hhmm 1049
for mode in no yes; do
  adb shell cmd uimode night $mode; sleep 2
  adb shell am force-stop $PKG
  adb shell am start -n $PKG/app.combcode.MainActivity --es demo_behind critical; sleep 9
  adb exec-out screencap -p > out/upd_night_$mode.png
done
adb logcat -d -s AndroidRuntime:E > out/crash.log
exit 0
