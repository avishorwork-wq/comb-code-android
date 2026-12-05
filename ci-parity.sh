#!/usr/bin/env bash
set -euxo pipefail
if [ -f play.flag ]; then bash ci-play.sh; exit 0; fi
if [ -f widget.flag ]; then bash ci-widget.sh; exit 0; fi
if [ -f screens.flag ]; then bash ci-screens.sh; exit 0; fi
if [ -f trackonly.flag ]; then
  PKG=app.combcode.scanner
  export ANDROID_HOME="${ANDROID_HOME:-/usr/local/lib/android/sdk}"; echo "sdk.dir=$ANDROID_HOME" > local.properties
  gradle :app:installDebug --no-daemon; mkdir -p out; set +e
  for T in TuneTest TrackTest AnimTest; do gradle :app:connectedDebugAndroidTest --no-daemon --stacktrace -Pandroid.injected.androidTest.leaveApksInstalledAfterRun=true -Pandroid.testInstrumentationRunnerArguments.class=app.combcode.$T > out/${T}_gradle.log 2>&1; done
  adb logcat -d -s TRACK:I TUNE:I CAM:I ANIM:I AndroidRuntime:E > out/track.log
  for d in track anim light; do adb exec-out run-as $PKG tar c files/$d > out/$d.tar; done; exit 0
fi
if [ -f longread.flag ]; then
  export ANDROID_HOME="${ANDROID_HOME:-/usr/local/lib/android/sdk}"; echo "sdk.dir=$ANDROID_HOME" > local.properties
  gradle :app:installDebug --no-daemon; mkdir -p out; set +e
  gradle :app:connectedDebugAndroidTest --no-daemon --stacktrace -Pandroid.testInstrumentationRunnerArguments.class=app.combcode.LongRead > out/lr_gradle.log 2>&1
  adb logcat -d -s LREAD:I AndroidRuntime:E > out/lread.log; exit 0
fi
if [ -f longonly.flag ]; then
  export ANDROID_HOME="${ANDROID_HOME:-/usr/local/lib/android/sdk}"; echo "sdk.dir=$ANDROID_HOME" > local.properties
  gradle :app:installDebug --no-daemon; mkdir -p out; adb shell wm size 1080x2400; adb shell wm density 420; set +e
  gradle :app:connectedDebugAndroidTest --no-daemon --stacktrace -Pandroid.injected.androidTest.leaveApksInstalledAfterRun=true -Pandroid.testInstrumentationRunnerArguments.class=app.combcode.LongTest > out/long_gradle.log 2>&1
  adb logcat -d -s LONG:I AndroidRuntime:E > out/long.log; adb exec-out run-as app.combcode.scanner tar c files/long > out/long.tar; exit 0
fi
if [ -f shots.flag ]; then bash ci-shots.sh; exit 0; fi
export ANDROID_HOME="${ANDROID_HOME:-/usr/local/lib/android/sdk}"
PKG=app.combcode.scanner
echo "sdk.dir=$ANDROID_HOME" > local.properties
gradle :app:installDebug --no-daemon
adb shell mkdir -p /data/local/tmp/ts
adb push ts/scenes /data/local/tmp/ts/ >/dev/null
adb push ts/golden.json /data/local/tmp/ts/golden.json
echo "${PARITY_STEP:-1}" > step.txt; adb push step.txt /data/local/tmp/ts/step.txt
adb shell "run-as $PKG sh -c 'mkdir -p files/ts && cp -r /data/local/tmp/ts/. files/ts/'"
adb shell "run-as $PKG ls files/ts | head -5"
adb logcat -c
CLS=app.combcode.ParityTest,app.combcode.SmokeTest
[ -f bonly.flag ] && CLS=app.combcode.ParityTest#scenesProd
[ -f neg.flag ] && CLS=app.combcode.NegTest#negLatency,app.combcode.NegTest#policyBudgets
[ -f stream.flag ] && CLS=app.combcode.NegTest#streamReject
[ -f gate.flag ] && CLS=app.combcode.ParityTest#scenesNoGate,app.combcode.ParityTest#scenesProd,app.combcode.ParityTest#scenesNoGate2,app.combcode.ParityTest#scenesProd2
set +e
gradle :app:connectedDebugAndroidTest --no-daemon --stacktrace -Pandroid.testInstrumentationRunnerArguments.class="$CLS"
set -e
mkdir -p out
adb logcat -d -s PARITY:I PARITY_SUMMARY:I PARITYB:I PARITYB_SUMMARY:I PARITYN:I PARITYN_SUMMARY:I PARITYC:I PARITYC_SUMMARY:I PARITYX:I PARITYX_SUMMARY:I PARITYB2:I PARITYB2_SUMMARY:I PARITYN2:I PARITYN2_SUMMARY:I > out/parity.log || true
adb logcat -d -s chromium:E AndroidRuntime:E CameraX:W Camera2CameraImpl:W > out/chromium.log || true
tail -3 out/parity.log
exit 0
