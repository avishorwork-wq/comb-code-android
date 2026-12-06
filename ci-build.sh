#!/usr/bin/env bash
# Build script kept in the repo so the workflow file never needs to change again.
set -euxo pipefail
export ANDROID_HOME="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-/usr/local/lib/android/sdk}}"
yes | "$ANDROID_HOME"/cmdline-tools/latest/bin/sdkmanager --licenses >/dev/null || true
"$ANDROID_HOME"/cmdline-tools/latest/bin/sdkmanager "platforms;android-34" "build-tools;34.0.0" "ndk;26.1.10909125" "cmake;3.22.1"
echo "sdk.dir=$ANDROID_HOME" > local.properties
mkdir -p ~/.android; [ -f ~/.android/debug.keystore ] || keytool -genkeypair -keystore ~/.android/debug.keystore -storepass android -keypass android -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Android Debug,O=Android,C=US"
gradle :app:testDebugUnitTest --no-daemon --stacktrace
gradle :app:assembleDebug :app:assembleRelease :app:bundleRelease --no-daemon --stacktrace
# the workflow uploads app/build/outputs/apk/debug/*.apk, so the release outputs are copied there under distinct names (the .aab is renamed only so the upload picks it up)
cp app/build/outputs/apk/release/*.apk app/build/outputs/apk/debug/comb-code-release-testsigned.apk
cp app/build/outputs/bundle/release/*.aab app/build/outputs/apk/debug/comb-code-release.aab.apk
