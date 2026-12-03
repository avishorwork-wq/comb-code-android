#!/usr/bin/env bash
# Build script kept in the repo so the workflow file never needs to change again.
set -euxo pipefail
export ANDROID_HOME="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-/usr/local/lib/android/sdk}}"
yes | "$ANDROID_HOME"/cmdline-tools/latest/bin/sdkmanager --licenses >/dev/null || true
"$ANDROID_HOME"/cmdline-tools/latest/bin/sdkmanager "platforms;android-34" "build-tools;34.0.0" "ndk;26.1.10909125" "cmake;3.22.1"
echo "sdk.dir=$ANDROID_HOME" > local.properties
gradle :app:assembleDebug --no-daemon --stacktrace
