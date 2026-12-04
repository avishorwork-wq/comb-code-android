#!/usr/bin/env bash
# Runs inside the emulator. Pushes the private scenes (cloned earlier into ./ts) and runs ParityTest.
set -euxo pipefail
export ANDROID_HOME="${ANDROID_HOME:-/usr/local/lib/android/sdk}"
PKG=app.combcode.scanner
DEST=/sdcard/Android/data/$PKG/files/ts
adb shell mkdir -p $DEST
adb push ts/scenes $DEST/ >/dev/null
adb push ts/golden.json $DEST/golden.json
echo "${PARITY_STEP:-8}" > step.txt; adb push step.txt $DEST/step.txt
echo "sdk.dir=$ANDROID_HOME" > local.properties
set +e
gradle :app:connectedDebugAndroidTest --no-daemon --stacktrace
rc=$?
set -e
mkdir -p out
adb pull /sdcard/Android/data/$PKG/files/parity.json out/parity.json || true
adb logcat -d -s chromium:E chromium:W > out/logcat-chromium.txt || true
exit 0
