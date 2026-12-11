#!/usr/bin/env bash
set -euxo pipefail
export ANDROID_HOME="${ANDROID_HOME:-/usr/local/lib/android/sdk}"
echo "sdk.dir=$ANDROID_HOME" > local.properties
gradle :app:installDebug --no-daemon
adb logcat -c
set +e
gradle :app:connectedDebugAndroidTest --no-daemon --stacktrace -Pandroid.testInstrumentationRunnerArguments.class=app.combcode.PwLiveTest > out_gradle.log 2>&1
set -e
mkdir -p out
mv out_gradle.log out/pwlive_gradle.log
adb logcat -d -s PWL:I > out/pwlive.log || true
adb logcat -d > out/full.log || true
adb exec-out screencap -p > out/screen.png || true
cat out/pwlive.log
exit 0
