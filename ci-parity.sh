#!/usr/bin/env bash
set -euxo pipefail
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
set +e
gradle :app:connectedDebugAndroidTest --no-daemon --stacktrace -Pandroid.injected.androidTest.leaveApksInstalledAfterRun=true -Pandroid.testInstrumentationRunnerArguments.class=app.combcode.ProdPathTest,app.combcode.SynthReadTest > out_gradle.log 2>&1
set -e
mkdir -p out
mv out_gradle.log out/prod_gradle.log
adb logcat -d -s PROD:I PROD_SUMMARY:I SYNR:I SYNR_CTRL:I SYNR_SUMMARY:I > out/prod.log || true
adb logcat -d -s AndroidRuntime:E chromium:E > out/crash.log || true
tail -3 out/prod.log
exit 0
