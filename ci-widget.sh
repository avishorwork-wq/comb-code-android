#!/usr/bin/env bash
set -ux
export ANDROID_HOME="${ANDROID_HOME:-/usr/local/lib/android/sdk}"
PKG=app.combcode.scanner
echo "sdk.dir=$ANDROID_HOME" > local.properties
gradle :app:installDebug --no-daemon || exit 1
mkdir -p out; set +e
adb shell wm size 1080x2400; adb shell wm density 420
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS; adb shell pm grant $PKG android.permission.CAMERA
# 1. the exact bitmaps pushed to the widget, with timings
gradle :app:connectedDebugAndroidTest --no-daemon --stacktrace -Pandroid.injected.androidTest.leaveApksInstalledAfterRun=true -Pandroid.testInstrumentationRunnerArguments.package=app.combcode.widget > out/gradle_morph.log 2>&1
adb logcat -d -s CELL:I SIZE:I AndroidRuntime:E > out/morph.log
adb exec-out run-as $PKG tar c files/frames files/sizes > out/frames.tar
# 2. the real thing on the launcher: pin widget, tap it, notification, type, send
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS; adb shell pm grant $PKG android.permission.CAMERA
adb shell input keyevent KEYCODE_HOME; sleep 2
adb logcat -c
adb shell screenrecord --size 540x1200 --bit-rate 8000000 --time-limit 60 /sdcard/e2e.mp4 &
sleep 2
adb shell am start -n $PKG/app.combcode.MainActivity --ez pin_widget true; sleep 4
adb exec-out screencap -p > out/pin_dialog.png
python3 ui.py text "add to home|add automatically|^add$"; sleep 3
adb shell input keyevent KEYCODE_HOME; sleep 2
adb exec-out screencap -p > out/home_with_widget.png
python3 ui.py class "AppWidgetHostView"; sleep 1.0
adb exec-out screencap -p > out/after_tap_headsup.png
sleep 4
adb shell cmd statusbar expand-notifications; sleep 2
adb exec-out screencap -p > out/shade.png
python3 ui.py text "^Type$"; sleep 1.5
adb exec-out screencap -p > out/reply_field.png
adb shell input text "Hello%sAvi%sthis%sis%snew"; sleep 1
adb exec-out screencap -p > out/typed.png
python3 ui.py content-desc "send|reply"; adb shell cmd statusbar collapse
for i in 1 2 3 4 5 6; do adb exec-out screencap -p > out/post_$i.png; done
sleep 3
adb exec-out screencap -p > out/final_home.png
adb shell cmd statusbar expand-notifications; sleep 2; adb exec-out screencap -p > out/shade_after.png; adb shell cmd statusbar collapse; adb shell dumpsys notification --noredact | grep -c "pkg=app.celldemo" > out/notif_count.txt
adb shell pkill -2 screenrecord; sleep 3; adb pull /sdcard/e2e.mp4 out/e2e.mp4
adb logcat -d -s CELL:I AndroidRuntime:E > out/e2e.log
exit 0
