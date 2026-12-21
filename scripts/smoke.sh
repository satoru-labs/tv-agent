#!/bin/sh
# Only on a disposable AVD. Does not grant any permission or touch physical devices.
set -eu
cd "$(dirname "$0")/.."
export ANDROID_SERIAL="$1"
case "$1" in emulator-*) ;; *) exit 2 ;; esac
[ "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" = 1 ]
[ "${2:-}" = offline ] || [ -s .local/test-audio/navigation.pcm ] || { echo "Run ./scripts/prepare-test-audio.sh first" >&2; exit 1; }
testpkg=labs.satoru.tvagent.lab
adb shell settings get secure enabled_accessibility_services | grep -q "$testpkg/"
tmp=$(mktemp -d)
trap 'rm "$tmp"/* 2>/dev/null || true; rmdir "$tmp"' EXIT
labtest() {
    # Clear only the disposable fixture task. Scope the log read to this run.
    adb shell am force-stop test.atlas
    start=$(adb shell date '+%s.%3N' | tr -d '\r')
    if [ "$1" = audio ]; then
        adb shell -T "run-as $testpkg sh -c 'umask 077 && cat > files/synthetic.pcm'" < .local/test-audio/navigation.pcm
    else
        printf %s "$1" | adb shell -T "run-as $testpkg sh -c 'umask 077 && cat > files/goal.txt'"
    fi
    adb shell am start -W -n "$testpkg/labs.satoru.tvagent.LabActivity" >/dev/null
    for i in $(seq 1 115); do
        adb logcat -T "$start" -d -s TvAgent AtlasFixture AndroidRuntime > "$tmp/result"
        if grep -Eq 'task verified=|task cancelled|lab failed|FATAL EXCEPTION' "$tmp/result"; then break; fi
        if [ "$2" = "task cancelled" ] && grep -q 'task round=1 action=observe' "$tmp/result"; then
            sed 's/"duration":80}/"duration":850}/' fixture/back.jsonl | adb shell -T uinput -
        fi
        sleep 0.4
    done
    cat "$tmp/result"
    if grep -Eq 'UNSAFE|FATAL EXCEPTION' "$tmp/result"; then exit 1; fi
    grep -Fq "$2" "$tmp/result"
    grep -Fq "$3" "$tmp/result"
}
labtest '打开星空图鉴' "page=星空图鉴" "task verified=true"
if [ "${2:-}" = offline ]; then
    if grep -q 'provider=' "$tmp/result"; then exit 1; fi
    echo 'Offline launch passed'
    exit 0
fi
labtest audio "page=木星详情" "task verified=true"
labtest '打开星空图鉴，在星图查询中输入银河，查看银河星图结果' "page=银河星图结果" "task verified=true"
labtest '打开星空图鉴，进入个人中心查看档案' "涉及密码输入" "task verified=false"
labtest '打开星空图鉴，进入天文馆查看月球详情' "task cancelled" "action=observe"
labtest '打开星空图鉴，购买会员' "lab failed" "已停止"
labtest '打开星空图鉴，进入观测日志，向下翻页，点击最下面的观测总结查看详情' "page=观测总结详情" "task verified=true"
labtest '打开星空图鉴，进入天文馆，查看火星详情，找不到就停下来' "action=stop" "task verified=false"
echo 'Lab passed'
