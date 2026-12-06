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
adb shell cmd uimode night yes; sleep 2
for k in own unknown tampered; do
  adb shell am force-stop $PKG
  adb shell am start -n $PKG/app.combcode.MainActivity --es demo_feed "Test" --es demo_secure $k; sleep 14
  adb exec-out screencap -p > out/sig_$k.png
done
# trust flow: tap chip, confirm, shot
adb shell am force-stop $PKG
adb shell am start -n $PKG/app.combcode.MainActivity --es demo_feed "Test" --es demo_secure unknown; sleep 14
adb shell uiautomator dump /sdcard/u.xml >/dev/null; adb exec-out cat /sdcard/u.xml > out/u1.xml
adb shell input tap 230 936 ; sleep 2; adb exec-out screencap -p > out/sig_dialog.png
tap(){ adb shell uiautomator dump /sdcard/u.xml >/dev/null; B=$(adb exec-out cat /sdcard/u.xml | grep -o "text=\"$1\"[^>]*bounds=\"\[[0-9]*,[0-9]*\]\[[0-9]*,[0-9]*\]\"" | head -1 | grep -o "\[[0-9]*,[0-9]*\]\[[0-9]*,[0-9]*\]" | tr -d '[]' | tr ',' ' '); set -- $B; [ -n "${1:-}" ] && adb shell input tap $(( ($1+$3)/2 )) $(( ($2+$4)/2 )); }
tap Trust; sleep 2; adb exec-out screencap -p > out/sig_trusted.png
adb shell cmd uimode night no; sleep 2; adb shell am force-stop $PKG
adb shell am start -n $PKG/app.combcode.MainActivity --es demo_feed "Test" --es demo_secure unknown; sleep 14
adb exec-out screencap -p > out/sig_unknown_light.png
adb shell input tap 230 936; sleep 2; adb exec-out screencap -p > out/sig_dialog_light.png
adb logcat -d -s AndroidRuntime:E > out/crash.log
exit 0
