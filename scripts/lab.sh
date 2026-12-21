#!/bin/sh
# Bootstrap a dedicated emulator. Leave any existing accessibility services alone.
set -eu
cd "$(dirname "$0")/.."
export ANDROID_SERIAL="$1"
case "$1" in emulator-*) ;; *) echo 'Use an isolated AVD' >&2; exit 2 ;; esac
[ "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" = 1 ]
pkg=labs.satoru.tvagent.lab
component="$pkg/labs.satoru.tvagent.VoiceKeyService"
old=$(adb shell settings get secure enabled_accessibility_services | tr -d '\r')
case "$old" in null|""|"$component") ;; *) echo 'Use a clean AVD' >&2; exit 2 ;; esac
./gradlew :app:assembleLab :fixture:assembleDebug
adb install -r app/build/outputs/apk/lab/app-lab.apk
adb install -r fixture/build/outputs/apk/debug/fixture-debug.apk
adb shell settings put secure enabled_accessibility_services "$component"
adb shell settings put secure accessibility_enabled 1
echo 'Lab ready. Use scripts/zhipu.py to configure cloud inference for end-to-end tests.'
