#!/usr/bin/env bash
set -ux
export ANDROID_HOME="${ANDROID_HOME:-/usr/local/lib/android/sdk}"
PKG=app.combcode.scanner
echo "sdk.dir=$ANDROID_HOME" > local.properties
gradle :app:installDebug --no-daemon || exit 1
mkdir -p out
adb shell wm size 1080x2400; adb shell wm density 420; sleep 3; adb shell input keyevent KEYCODE_HOME; adb shell settings put global window_animation_scale 1; adb shell settings put global animator_duration_scale 1
adb shell pm grant $PKG android.permission.CAMERA
adb shell am start -n $PKG/app.combcode.MainActivity
adb exec-out screencap -p > out/splash_a.png; sleep 0.4; adb exec-out screencap -p > out/splash_b.png
sleep 15; adb exec-out screencap -p > out/scan0.png; sleep 5; adb exec-out screencap -p > out/scan.png
adb shell am force-stop $PKG
adb shell am start -n $PKG/app.combcode.MainActivity --es demo_result "https://getcombcode.github.io/"
sleep 8; adb exec-out screencap -p > out/result.png
W=$(adb shell wm size | grep -o '[0-9]*x[0-9]*' | tail -1); X=$(( ${W%x*} * 62 / 100 )); Y=$(( ${W#*x} * 93 / 100 ))
adb shell input tap $X $Y; sleep 3; adb exec-out screencap -p > out/create_1.png
adb shell am force-stop $PKG
adb shell am start -n $PKG/app.combcode.MainActivity; sleep 6
adb shell dumpsys activity activities | grep -m1 topResumedActivity > out/top.txt; adb shell screenrecord --size 540x1200 --bit-rate 8000000 --time-limit 40 /sdcard/ui.mp4 &
RP=$!; sleep 2
XS=$(( ${W%x*} * 38 / 100 ))
adb shell input tap $X $Y; sleep 2; adb shell input tap $XS $Y; sleep 2; adb shell input tap $X $Y; sleep 2; adb shell input tap $XS $Y; sleep 2
adb shell am force-stop $PKG; adb shell am start -n $PKG/app.combcode.MainActivity --es demo_result "https://getcombcode.github.io/"; sleep 7
adb shell input tap $(( ${W%x*} * 80 / 100 )) $(( ${W#*x} * 76 / 100 )); sleep 2
adb shell pkill -2 screenrecord; sleep 3; adb pull /sdcard/ui.mp4 out/ui.mp4
adb shell am force-stop $PKG; adb shell am start -n $PKG/app.combcode.MainActivity --es demo_result "https://getcombcode.github.io/"; sleep 8; adb exec-out screencap -p > out/result2.png
adb shell input tap $X $Y; sleep 3; adb exec-out screencap -p > out/create2.png
adb exec-out screencap -p > /dev/null
adb shell input keyevent KEYCODE_HOME; sleep 1; adb shell input swipe 540 1700 540 400 300; sleep 2; adb exec-out screencap -p > out/drawer.png
adb shell uiautomator dump /sdcard/u.xml; adb pull /sdcard/u.xml out/create.xml
adb logcat -d -s AndroidRuntime:E > out/crash.log

set +e
gradle :app:connectedDebugAndroidTest --no-daemon --stacktrace -Pandroid.injected.androidTest.leaveApksInstalledAfterRun=true -Pandroid.testInstrumentationRunnerArguments.class=app.combcode.MotionTest > out/motion_gradle.log 2>&1
adb logcat -d -s MOTION:I DEMO:I CAM:I AndroidRuntime:E > out/motion.log
adb exec-out run-as $PKG tar c files/motion > out/motion.tar
gradle :app:connectedDebugAndroidTest --no-daemon --stacktrace -Pandroid.injected.androidTest.leaveApksInstalledAfterRun=true -Pandroid.testInstrumentationRunnerArguments.class=app.combcode.SecureTest > out/secure_gradle.log 2>&1
adb logcat -d -s SECURE:I DEMO:I AndroidRuntime:E > out/secure.log
adb exec-out run-as $PKG tar c files/secure files/secure.log > out/secure.tar
tail -8 out/secure_gradle.log
gradle :app:connectedDebugAndroidTest --no-daemon --stacktrace -Pandroid.injected.androidTest.leaveApksInstalledAfterRun=true -Pandroid.testInstrumentationRunnerArguments.class=app.combcode.AnimTest > out/anim_gradle.log 2>&1
adb logcat -d -s ANIM:I AndroidRuntime:E > out/anim.log
adb exec-out run-as $PKG tar c files/anim files/light > out/anim.tar
gradle :app:connectedDebugAndroidTest --no-daemon --stacktrace -Pandroid.injected.androidTest.leaveApksInstalledAfterRun=true -Pandroid.testInstrumentationRunnerArguments.class=app.combcode.TrackTest > out/track_gradle.log 2>&1
adb logcat -d -s TRACK:I AndroidRuntime:E > out/track.log
adb exec-out run-as $PKG tar c files/track > out/track.tar
gradle :app:connectedDebugAndroidTest --no-daemon --stacktrace -Pandroid.injected.androidTest.leaveApksInstalledAfterRun=true -Pandroid.testInstrumentationRunnerArguments.class=app.combcode.LongTest > out/long_gradle.log 2>&1
adb exec-out run-as $PKG tar c files/long > out/long.tar
gradle :app:connectedDebugAndroidTest --no-daemon --stacktrace -Pandroid.testInstrumentationRunnerArguments.class=app.combcode.PayloadTest > out/payload_gradle.log 2>&1
adb logcat -d -s PAYLOAD:I AndroidRuntime:E > out/payload.log
gradle :app:connectedDebugAndroidTest --no-daemon --stacktrace -Pandroid.testInstrumentationRunnerArguments.class=app.combcode.ReaderProbe > out/probe_gradle.log 2>&1
adb logcat -d -s PROBE:I AndroidRuntime:E > out/probe.log
tail -5 out/motion_gradle.log
exit 0
