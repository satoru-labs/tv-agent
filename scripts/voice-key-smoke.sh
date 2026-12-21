#!/bin/sh
# Isolated AVD only. Assert both overlays from a different foreground app.
# A virtual keyboard cannot verify the Sony Bluetooth audio route.
set -eu
cd "$(dirname "$0")/.."
export ANDROID_SERIAL="${1:-}"
case "$ANDROID_SERIAL" in emulator-*) ;; *) echo "Use a disposable emulator" >&2; exit 2 ;; esac
[ "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" = 1 ]
pkg=labs.satoru.tvagent
case "${2:-lab}" in lab) pkg="$pkg.lab" ;; debug) ;; *) exit 2 ;; esac
adb shell dumpsys package "$pkg" | grep -q 'android.permission.RECORD_AUDIO: granted=true' ||
    { echo "Grant the microphone permission on the test AVD for $pkg" >&2; exit 2; }
pid=$(adb shell pidof "$pkg" | tr -d '\r')
[ -n "$pid" ] || { echo "Check the voice-key service for $pkg" >&2; exit 1; }
adb shell am start -W -n test.atlas/.Atlas >/dev/null
adb shell dumpsys activity activities | grep -E '(topResumedActivity|mResumedActivity).*test[.]atlas/' >/dev/null
start=$(adb shell date '+%s.%3N' | tr -d '\r')
adb shell -T uinput - < fixture/voice-key.jsonl
sleep 2
events=$(adb logcat -T "$start" -d --pid="$pid" -s TvAgent:I |
    sed -n -E 's/^.*(voice button=[A-Z]+|begin trigger=遥控器(长按|短按) overlay=true|end reason=松键停止).*$/\1/p')
printf '%s\n' "$events"
expected='voice button=HOLD
begin trigger=遥控器长按 overlay=true
voice button=RELEASE
end reason=松键停止
voice button=TAP
begin trigger=遥控器短按 overlay=true'
[ "$events" = "$expected" ] || { echo 'Cross-app voice-key test failed' >&2; exit 1; }
echo 'Cross-app voice-key test passed'
