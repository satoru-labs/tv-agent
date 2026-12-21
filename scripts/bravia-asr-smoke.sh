#!/bin/sh
# Synthetic speech only. Never install over the active TV Agent or change system services.
set -eu
cd "$(dirname "$0")/.."
export ANDROID_SERIAL="${1:-}"
suite=${2:-mixed}
case "$suite" in
    zh) samples="lanzh playzh" ;;
    mixed) samples="localip mixed" ;;
    *) echo "Expected zh or mixed" >&2; exit 2 ;;
esac
[ -n "$ANDROID_SERIAL" ] || { echo "Usage: $0 tv-serial [zh|mixed]" >&2; exit 2; }
for sample in settings navigation $samples; do
    [ -s ".local/test-audio/$sample.pcm" ] || { echo "Run ./scripts/prepare-test-audio.sh first" >&2; exit 1; }
done
check_device() {
    [ "$(adb shell getprop ro.boot.product.hardware.sku | tr -d '\r')" = KD-55X80L ] ||
        { echo "Expected a connected KD-55X80L" >&2; exit 2; }
}
check_device
./gradlew -PisolatedAsrTest=true :app:assembleDebug :app:assembleDebugAndroidTest
app=app/build/outputs/apk/debug/app-debug.apk
tests=app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
pkg=labs.satoru.tvagent.asrtest
aapt="${ANDROID_HOME:?Set ANDROID_HOME}/build-tools/36.0.0/aapt"
"$aapt" dump badging "$app" | grep -F "package: name='$pkg'" >/dev/null
"$aapt" dump badging "$tests" | grep -F "package: name='$pkg.test'" >/dev/null
"$aapt" dump xmltree "$tests" AndroidManifest.xml | grep 'android:targetPackage' | grep -F "\"$pkg\"" >/dev/null
check_device
packages=$(adb shell pm list packages -u | tr -d '\r')
printf '%s\n' "$packages" | grep -q '^package:android$'
if printf '%s\n' "$packages" | grep -Fx -e "package:$pkg" -e "package:$pkg.test" >/dev/null; then
    echo "Refusing to replace existing test packages" >&2
    exit 1
fi
installed=""
cleanup() {
    failed=0
    for package in $installed; do
        adb uninstall "$package" || failed=1
    done
    [ "$failed" = 0 ] || { echo "Check test package removal on the TV" >&2; exit 1; }
}
trap cleanup EXIT
adb install "$app"
installed=$pkg
adb install -t "$tests"
installed="$pkg.test $pkg"
for run in 1 2 3; do
    echo "ASR run $run"
    result=$(adb shell am instrument -w -e asrOnly true -e speechSuite "$suite" \
        "$pkg.test/labs.satoru.tvagent.VoiceSmoke")
    printf '%s\n' "$result"
    for mark in "speechSuite=$suite" "offline=PASS" "result=PASS"; do
        printf '%s\n' "$result" | tr -d '\r' | grep -Fx "INSTRUMENTATION_RESULT: $mark" >/dev/null
    done
done
