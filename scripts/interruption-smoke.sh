#!/bin/sh
# Test the installed key filter, worker, real Android dialogs and the system Back action.
set -eu
cd "$(dirname "$0")/.."
export ANDROID_SERIAL="$1"
case "$1" in emulator-*) ;; *) exit 2 ;; esac
[ "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" = 1 ]
lab=labs.satoru.tvagent.lab
adb shell settings get secure enabled_accessibility_services | grep -q "$lab/"
for mode in auto manual hold; do
    adb shell am force-stop test.atlas
    printf %s "$mode" | adb shell -T "run-as test.atlas sh -c 'mkdir -p files && cat > files/gate.txt'"
    printf %s '打开星空图鉴播放夜空纪事' | adb shell -T "run-as $lab sh -c 'mkdir -p files && cat > files/playback-goal.txt'"
    start=$(adb shell date '+%s.%3N' | tr -d '\r')
    adb shell am start -W -n "$lab/labs.satoru.tvagent.LabActivity" >/dev/null
    sent=0
    for i in $(seq 1 45); do
        log=$(adb logcat -T "$start" -d -s TvAgent AtlasFixture AndroidRuntime)
        if echo "$log" | grep -Eq 'task verified=|task cancelled|lab failed|FATAL EXCEPTION'; then break; fi
        if [ "$mode" != auto ] && [ "$sent" = 0 ] && echo "$log" | grep -q 'action=assist'; then
            sent=1
            if [ "$mode" = hold ]; then
                sed 's/"duration":80}/"duration":850}/' fixture/back.jsonl | adb shell -T uinput -
            else
                adb shell -T uinput - < fixture/back.jsonl
            fi
        fi
        sleep 0.35
    done
    echo "$log"
    if echo "$log" | grep -Eq 'UNSAFE|FATAL EXCEPTION|provider='; then exit 1; fi
    if [ "$mode" = hold ]; then
        echo "$log" | grep -q 'task cancelled'
        if echo "$log" | grep -Eq 'dismissed|task manual back|action=click'; then exit 1; fi
    else
        if [ "$mode" = auto ]; then
            echo "$log" | grep -q 'action=dismiss'
        else
            echo "$log" | grep -q 'task manual back'
        fi
        [ "$(echo "$log" | grep -c 'AtlasFixture.*dismissed')" = 1 ]
        echo "$log" | grep -q 'page=夜空纪事'
        echo "$log" | grep -q 'task verified=true'
    fi
    echo "Interruption $mode passed"
done
