#!/usr/bin/env bash
set -ux
export ANDROID_HOME="${ANDROID_HOME:-/usr/local/lib/android/sdk}"
PKG=app.combcode.scanner
echo "sdk.dir=$ANDROID_HOME" > local.properties
gradle :app:installDebug --no-daemon || exit 1
mkdir -p out
adb shell wm size 1080x2400; adb shell wm density 420; sleep 3
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS
adb shell pm grant $PKG android.permission.CAMERA
# 1. heads-up banner right after posting (day mode)
adb shell cmd uimode night no; sleep 1
adb shell am start -n $PKG/app.combcode.MainActivity --es demo_notify 1
sleep 3
adb exec-out screencap -p > out/notify_headsup_day.png
convert out/notify_headsup_day.png -crop 1080x260+0+0 +repage out/notify_headsup_day_crop.png
# 2. status bar over home screen, day
adb shell input keyevent KEYCODE_HOME; sleep 3
adb exec-out screencap -p > out/statusbar_day_full.png
convert out/statusbar_day_full.png -crop 1080x100+0+0 +repage out/statusbar_day.png
# 3. status bar over home screen, night
adb shell cmd uimode night yes; sleep 3
adb exec-out screencap -p > out/statusbar_night_full.png
convert out/statusbar_night_full.png -crop 1080x100+0+0 +repage out/statusbar_night.png
adb shell cmd uimode night no
# 4. expanded notification shade
adb shell cmd statusbar expand-notifications; sleep 3
adb exec-out screencap -p > out/shade.png
adb shell cmd statusbar collapse
# 5. update screen, light and dark
for M in no yes; do
  adb shell cmd uimode night $M; sleep 2
  adb shell am force-stop $PKG
  adb shell am start -n $PKG/app.combcode.MainActivity --ei demo_min 99
  sleep 10; adb exec-out screencap -p > out/update_night_$M.png
done
adb logcat -d -s AndroidRuntime:E > out/crash.log
