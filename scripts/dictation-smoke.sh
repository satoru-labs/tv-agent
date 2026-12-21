#!/bin/sh
# Default SpeechRecognizer -> lab engine -> separate caller. Never target physical devices.
set -eu
cd "$(dirname "$0")/.."
export ANDROID_SERIAL="${1:-}"
case "$ANDROID_SERIAL" in emulator-*) ;; *) echo "Use a disposable emulator" >&2; exit 2 ;; esac
[ "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" = 1 ]
[ -s .local/test-audio/settings.pcm ] || { echo "Run ./scripts/prepare-test-audio.sh first" >&2; exit 1; }
lab=labs.satoru.tvagent.lab
caller=test.atlas
permission=android.permission.RECORD_AUDIO
adb shell cmd package query-services --components -a android.speech.RecognitionService |
    grep -F "$lab/labs.satoru.tvagent.LabDictationService" >/dev/null
adb shell pm path "$caller" | grep -q '^package:'
previous=$(adb shell settings get secure voice_recognition_service | tr -d '\r')
had_mic=$(adb shell dumpsys package "$caller" | grep -c 'android.permission.RECORD_AUDIO: granted=true' || true)
cleanup() {
    adb shell am force-stop "$caller"
    if [ "$previous" = null ]; then
        adb shell settings delete secure voice_recognition_service >/dev/null
    else
        adb shell settings put secure voice_recognition_service "$previous"
    fi
    if [ "$had_mic" -eq 0 ]; then
        adb shell pm revoke "$caller" "$permission"
    else
        adb shell pm grant "$caller" "$permission"
    fi
    adb shell run-as "$lab" rm -f files/dictation.pcm
}
trap cleanup EXIT
adb shell pm grant "$caller" "$permission"
adb shell settings put secure voice_recognition_service "$lab/labs.satoru.tvagent.LabDictationService"
test_request() {
    adb shell am force-stop "$caller"
    adb shell -T "run-as $lab sh -c 'umask 077 && mkdir -p files && cat > files/dictation.pcm'" \
        < .local/test-audio/settings.pcm
    start=$(adb shell date '+%s.%3N' | tr -d '\r')
    adb shell am start -W -n "$caller/.DictationCheck" --es mode "$1" >/dev/null
    for i in $(seq 1 35); do
        marks=$(adb logcat -T "$start" -d -s TestDictation:I)
        if echo "$marks" | grep -qF "$2"; then
            echo "$1 passed"
            return
        fi
        sleep 0.35
    done
    echo "$1 failed" >&2
    exit 1
}
test_request normal 'fieldMatch=true'
test_request cancel 'cancelled empty=true'
test_request stop 'fieldMatch=true'
adb shell pm revoke "$caller" "$permission"
test_request denied 'error=9'
