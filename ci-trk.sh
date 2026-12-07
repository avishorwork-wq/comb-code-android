#!/usr/bin/env bash
set -euxo pipefail
export ANDROID_HOME="${ANDROID_HOME:-/usr/local/lib/android/sdk}"
echo "sdk.dir=$ANDROID_HOME" > local.properties
gradle :app:installDebug --no-daemon
adb logcat -c
set +e
gradle :app:connectedDebugAndroidTest --no-daemon --stacktrace -Pandroid.testInstrumentationRunnerArguments.class=app.combcode.TrackTest > out_gradle.log 2>&1
set -e
mkdir -p out
mv out_gradle.log out/trk_gradle.log
adb logcat -d -s TRACK:I > out/trk.log || true
adb logcat -d -b all *:F DEBUG:I AndroidRuntime:E ActivityManager:W > out/crash.log || true
cat out/trk.log
exit 0
