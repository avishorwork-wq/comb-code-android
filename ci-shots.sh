#!/usr/bin/env bash
set -ux
export ANDROID_HOME="${ANDROID_HOME:-/usr/local/lib/android/sdk}"
PKG=app.combcode.scanner
echo "sdk.dir=$ANDROID_HOME" > local.properties
gradle :app:installDebug --no-daemon || exit 1
mkdir -p out
adb shell wm size 1080x2400; adb shell wm density 420; sleep 3; adb shell input keyevent KEYCODE_HOME; adb shell settings put global window_animation_scale 0
adb shell pm grant $PKG android.permission.CAMERA
adb shell am start -n $PKG/app.combcode.MainActivity
sleep 15; adb exec-out screencap -p > out/scan0.png; sleep 5; adb exec-out screencap -p > out/scan.png
adb shell am force-stop $PKG
adb shell am start -n $PKG/app.combcode.MainActivity --es demo_result "https://getcombcode.github.io/"
sleep 8; adb exec-out screencap -p > out/result.png
W=$(adb shell wm size | grep -o '[0-9]*x[0-9]*' | tail -1); X=$(( ${W%x*} * 62 / 100 )); Y=$(( ${W#*x} * 93 / 100 ))
adb shell input tap $X $Y; sleep 3; adb exec-out screencap -p > out/create_1.png
adb shell uiautomator dump /sdcard/u.xml; adb pull /sdcard/u.xml out/create.xml
adb logcat -d -s AndroidRuntime:E > out/crash.log
exit 0
