#!/usr/bin/env bash
set -ux
export ANDROID_HOME="${ANDROID_HOME:-/usr/local/lib/android/sdk}"
PKG=app.combcode.scanner
echo "sdk.dir=$ANDROID_HOME" > local.properties
gradle :app:installDebug --no-daemon || exit 1
mkdir -p out
adb shell settings put global window_animation_scale 0; adb shell settings put global animator_duration_scale 0
adb shell pm grant $PKG android.permission.CAMERA
shape() {
  N=$1
  adb shell wm size $2; adb shell wm density $3; sleep 2
  adb shell settings put system accelerometer_rotation 0; adb shell settings put system user_rotation $4; sleep 2
  adb shell input keyevent KEYCODE_HOME
  adb shell am force-stop $PKG; adb shell am start -n $PKG/app.combcode.MainActivity --es demo_theme light; sleep 9
  adb exec-out screencap -p > out/${N}_scan.png
  SZ=$(adb shell wm size | grep -o '[0-9]*x[0-9]*' | tail -1); W=${SZ%x*}; H=${SZ#*x}
  adb shell uiautomator dump /sdcard/u0.xml >/dev/null; adb pull /sdcard/u0.xml out/${N}_scan.xml >/dev/null
  TB=$(grep -o 'text="Create"[^>]*bounds="\[[0-9]*,[0-9]*\]\[[0-9]*,[0-9]*\]"' out/${N}_scan.xml | tail -1 | sed 's/[^0-9]/ /g')
  if [ -n "$TB" ]; then read TX1 TY1 TX2 TY2 <<< "$TB"; adb shell input tap $(( (TX1 + TX2) / 2 )) $(( (TY1 + TY2) / 2 )); else adb shell input tap $(( W * 62 / 100 )) $(( H * 93 / 100 )); fi; sleep 3
  adb exec-out screencap -p > out/${N}_create.png
  adb shell uiautomator dump /sdcard/u.xml >/dev/null; adb pull /sdcard/u.xml out/${N}_create.xml >/dev/null
  B=$(grep -o 'class="android.widget.EditText"[^>]*bounds="\[[0-9]*,[0-9]*\]\[[0-9]*,[0-9]*\]"' out/${N}_create.xml | head -1 | sed 's/[^0-9]/ /g')
  if [ -n "$B" ]; then
    read X1 Y1 X2 Y2 <<< "$B"
    adb shell input tap $(( (X1 + X2) / 2 )) $(( (Y1 + Y2) / 2 )); sleep 2; adb shell input text hello; sleep 2
    adb exec-out screencap -p > out/${N}_keyboard.png
    adb shell input tap $(( W / 2 )) $(( H / 12 )); sleep 2
    adb exec-out screencap -p > out/${N}_tapoff.png
  fi
}
shape phone 1080x2400 420 0
shape tablet 1600x2560 320 0
shape tablet_land 2560x1600 320 1
shape fold_inner 1812x2176 420 0
shape fold_outer 904x2316 420 0
shape phone_land 2400x1080 420 1
adb logcat -d -s AndroidRuntime:E > out/crash.log
exit 0
