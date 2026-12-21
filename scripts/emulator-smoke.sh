#!/bin/sh
# Offline acceptance on a disposable ARM64 emulator. Installs debug, lab and the fixture.
set -eu
cd "$(dirname "$0")/.."
export ANDROID_SERIAL="${1:-}"
case "$ANDROID_SERIAL" in emulator-*) ;; *) echo "Usage: $0 emulator-PORT" >&2; exit 2 ;; esac
[ "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" = 1 ]
[ "$(adb shell getprop ro.product.cpu.abi | tr -d '\r')" = arm64-v8a ]
suite=${2:-mixed}
case "$suite" in
    zh) samples="lanzh playzh" ;;
    mixed) samples="localip mixed" ;;
    *) echo "Expected zh or mixed" >&2; exit 2 ;;
esac
for sample in settings navigation $samples; do
    [ -s ".local/test-audio/$sample.pcm" ] || { echo "Run ./scripts/prepare-test-audio.sh first" >&2; exit 1; }
done
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest :fixture:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -t -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb install -r fixture/build/outputs/apk/debug/fixture-debug.apk
instrument() {
    result=$(adb shell am instrument -w -e "$1" "$2" -e speechSuite "$suite" labs.satoru.tvagent.test/labs.satoru.tvagent.VoiceSmoke)
    printf '%s\n' "$result"
    printf '%s\n' "$result" | tr -d '\r' | grep -qx 'INSTRUMENTATION_RESULT: result=PASS'
}
instrument asrOnly true
instrument uiOnly true
adb shell am start -W -S -n test.atlas/.Atlas --ez playback true
instrument playbackFixture test.atlas
./scripts/lab.sh "$ANDROID_SERIAL"
adb shell pm grant labs.satoru.tvagent.lab android.permission.RECORD_AUDIO
./scripts/voice-key-smoke.sh "$ANDROID_SERIAL"
./scripts/interruption-smoke.sh "$ANDROID_SERIAL"
./scripts/dictation-smoke.sh "$ANDROID_SERIAL"
./scripts/smoke.sh "$ANDROID_SERIAL" offline
