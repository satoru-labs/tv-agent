#!/bin/sh
# Build optional, local-only ASR and dictation fixtures. Never package them with the app.
set -eu
cd "$(dirname "$0")/.."
out=.local/test-audio
mkdir -p "$out"
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
sample() {
    if [ -n "${TEST_VOICE_DIR:-}" ]; then
        source_file="$TEST_VOICE_DIR/$1.wav"
    else
        source_file="$tmp/$1.aiff"
        say -v Tingting -o "$source_file" "$2"
    fi
    ffmpeg -nostdin -loglevel error -i "$source_file" -ar 16000 -ac 1 -f s16le "$tmp/$1.pcm"
    test -s "$tmp/$1.pcm"
}
sample settings '打开电视设置'
sample navigation '打开星空图鉴，进入天文馆，查看木星详情'
case "${1:-mixed}" in
    zh)
        sample lanzh '查询电视的局域网地址'
        sample playzh '打开银河影视播放武林外传'
        ;;
    mixed)
        sample localip '我要查看本机的 IP 地址'
        sample mixed '打开 OK 影视播放武林外传'
        ;;
    *) echo "Usage: $0 [zh|mixed]" >&2; exit 2 ;;
esac
mv "$tmp"/*.pcm "$out/"
