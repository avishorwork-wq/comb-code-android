#!/usr/bin/env bash
set -euxo pipefail
export ANDROID_HOME="${ANDROID_HOME:-/usr/local/lib/android/sdk}"
echo "sdk.dir=$ANDROID_HOME" > local.properties
gradle :app:installDebug --no-daemon
adb logcat -c
set +e
gradle :app:connectedDebugAndroidTest --no-daemon --stacktrace -Pandroid.injected.androidTest.leaveApksInstalledAfterRun=true -Pandroid.testInstrumentationRunnerArguments.class=app.combcode.PwStaleTest > out_gradle.log 2>&1
set -e
mkdir -p out
mv out_gradle.log out/pw_gradle.log
adb logcat -d -s PWS:I > out/pw.log || true
adb exec-out run-as app.combcode.scanner cat files/none > out/none 2>&1 || true
cat out/pw.log
exit 0
