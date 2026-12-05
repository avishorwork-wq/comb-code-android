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
W=$(adb shell wm size | grep -o '[0-9]*x[0-9]*' | tail -1); X=$(( ${W%x*} * 62 / 100 )); Y=$(( ${W#*x} * 93 / 100 )); XS=$(( ${W%x*} * 38 / 100 ))
shots() { # $1 = prefix
  adb shell am force-stop $PKG; adb shell am start -n $PKG/app.combcode.MainActivity; sleep 12
  adb exec-out screencap -p > out/$1_scan.png
  adb shell am force-stop $PKG; adb shell am start -n $PKG/app.combcode.MainActivity --es demo_result "https://getcombcode.github.io/"; sleep 8
  adb exec-out screencap -p > out/$1_result.png
  adb shell input tap $X $Y; sleep 3; adb exec-out screencap -p > out/$1_create.png
  python3 ui.py text "^20%$"; for i in 1 2 3 4 5; do adb exec-out screencap -p > out/$1_chip_$i.png; done
  python3 ui.py text "Lock with password"; for i in 1 2 3 4 5; do adb exec-out screencap -p > out/$1_toggle_$i.png; done
  python3 ui.py text "Black"; sleep 1; adb exec-out screencap -p > out/$1_create_bw.png
}
adb shell cmd uimode night no; sleep 2
shots light
adb shell cmd uimode night yes; sleep 3
shots dark
adb shell cmd uimode night no; sleep 2
# card slide frames
adb shell am force-stop $PKG; adb shell am start -n $PKG/app.combcode.MainActivity --es demo_result "https://getcombcode.github.io/"; sleep 1
for i in 1 2 3 4 5 6; do adb exec-out screencap -p > out/card_in_$i.png; done
# widget on the home screen
adb shell input keyevent KEYCODE_HOME; sleep 2
adb shell am start -n $PKG/app.combcode.MainActivity --ez pin_widget true; sleep 4
adb exec-out screencap -p > out/pin_dialog.png
python3 ui.py text "add to home|add automatically|^add$"; sleep 3
adb shell input keyevent KEYCODE_HOME; sleep 2
adb exec-out screencap -p > out/home_with_widget.png
adb logcat -d -s AndroidRuntime:E > out/crash.log
exit 0
