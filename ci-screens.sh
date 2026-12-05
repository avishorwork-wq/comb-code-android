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
  adb exec-out screencap -p > out/$1_create_buttons.png
  if [ "$1" = light ]; then python3 ui.py text "^Save$"; sleep 0.6; adb exec-out screencap -p > out/save_toast.png; sleep 2; adb shell ls -la '/sdcard/Pictures/Comb Code/' > out/saved_files.txt 2>&1; python3 ui.py text "^Share$"; sleep 2; adb exec-out screencap -p > out/share_sheet.png; adb shell input keyevent KEYCODE_BACK; sleep 1; fi
  python3 ui.py text "Lock with password"; sleep 1
  python3 ui.py text "^Password$"; adb shell input text "correct%shorse%sbattery"; sleep 5
  adb exec-out screencap -p > out/$1_create_pw_kb.png
  adb shell input tap 540 330; sleep 2; adb exec-out screencap -p > out/$1_create_pw.png
  adb shell input swipe 540 1800 540 900 300; sleep 2; adb exec-out screencap -p > out/$1_create_pw_scrolled.png
}
adb shell cmd uimode night no; sleep 2
create light
adb shell cmd uimode night yes; sleep 3
create dark
adb shell cmd uimode night no; sleep 2
adb logcat -d -s AndroidRuntime:E > out/crash.log
exit 0
