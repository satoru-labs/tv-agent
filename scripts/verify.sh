#!/bin/sh
# Local build and optional installation on the explicitly selected BRAVIA.
set -eu
cd "$(dirname "$0")/.."
if [ -z "${ANDROID_HOME:-}" ] && [ -d "$HOME/Library/Android/sdk" ]; then
    export ANDROID_HOME="$HOME/Library/Android/sdk"
fi
if [ -z "${JAVA_HOME:-}" ]; then
    for jdk in "$HOME"/.gradle/jdks/*-17-*/jdk-17*/Contents/Home; do
        if [ -x "$jdk/bin/javac" ]; then export JAVA_HOME="$jdk"; break; fi
    done
fi
shasum -a 256 -c gradle/wrapper/gradle-wrapper.jar.sha256
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
apk=app/build/outputs/apk/debug/app-debug.apk
echo "$apk"
if [ "$#" -eq 0 ]; then exit 0; fi
if [ "$#" -ne 1 ]; then echo "Usage: $0 [connected-adb-serial]" >&2; exit 2; fi
[ -n "$1" ] || { echo "Specify the connected TV serial" >&2; exit 2; }
export ANDROID_SERIAL="$1"
if [ -n "${ANDROID_HOME:-}" ]; then export PATH="$ANDROID_HOME/platform-tools:$PATH"; fi
sku=$(adb shell getprop ro.boot.product.hardware.sku | tr -d '\r')
if [ "$sku" != 'KD-55X80L' ]; then echo "Unexpected TV model $sku" >&2; exit 2; fi
adb install -r "$apk"
adb shell pm grant labs.satoru.tvagent android.permission.RECORD_AUDIO
adb shell cmd package query-activities --brief -a android.intent.action.SEARCH_LONG_PRESS
adb shell am start -W -n labs.satoru.tvagent/.MainActivity
