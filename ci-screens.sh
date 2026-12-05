#!/usr/bin/env bash
set -ux
export ANDROID_HOME="${ANDROID_HOME:-/usr/local/lib/android/sdk}"
PKG=app.combcode.scanner
echo "sdk.dir=$ANDROID_HOME" > local.properties
gradle :app:installDebug --no-daemon || exit 1
mkdir -p out; set +e
adb shell wm size 1080x2400; adb shell wm density 420; sleep 3
adb shell settings put global window_animation_scale 1; adb shell settings put global animator_duration_scale 1
adb shell pm grant $PKG android.permission.CAMERA; adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS
W=$(adb shell wm size | grep -o '[0-9]*x[0-9]*' | tail -1); X=$(( ${W%x*} * 62 / 100 )); Y=$(( ${W#*x} * 93 / 100 ))
create() { # $1 = prefix
  adb shell am force-stop $PKG; adb shell am start -n $PKG/app.combcode.MainActivity --es demo_result "https://getcombcode.github.io/"; sleep 8
  adb shell input tap $X $Y; sleep 4; adb exec-out screencap -p > out/$1_create.png
  python3 ui.py text "Lock with password"; sleep 1
  python3 ui.py text "^Password$"; adb shell input text "correct%shorse%sbattery"; sleep 5
  adb shell input keyevent KEYCODE_BACK; sleep 2; adb exec-out screencap -p > out/$1_create_pw.png
  adb shell input swipe 540 1800 540 600 300; sleep 2; adb exec-out screencap -p > out/$1_create_pw_scrolled.png
}
adb shell cmd uimode night no; sleep 2
create light
adb shell cmd uimode night yes; sleep 3
create dark
adb shell cmd uimode night no; sleep 2
adb shell am force-stop $PKG; adb shell input keyevent KEYCODE_HOME; sleep 2
adb shell am start -n $PKG/app.combcode.MainActivity --ez pin_widget true; sleep 5
adb exec-out screencap -p > out/pin_dialog.png
python3 ui.py text "add to home|add automatically|^add$"; sleep 4
adb shell input keyevent KEYCODE_HOME; sleep 8
adb exec-out screencap -p > out/home_with_widget.png
adb exec-out screencap -p > out/home_with_widget_b.png
adb shell uiautomator dump /sdcard/u.xml; adb pull /sdcard/u.xml out/home.xml
adb logcat -d -s AndroidRuntime:E > out/crash.log
exit 0
