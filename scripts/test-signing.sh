#!/bin/sh
# Exercise the signing path without a release identity or any persistent signing output.
set -eu
cd "$(dirname "$0")/.."
umask 077
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
unset TV_AGENT_KEY_PASSWORD
TV_AGENT_STORE_PASSWORD=$(python3 -c 'import secrets; print(secrets.token_urlsafe(30))')
export TV_AGENT_STORE_PASSWORD
keytool -genkeypair -keystore "$tmp/test.p12" -storepass:env TV_AGENT_STORE_PASSWORD \
    -alias qa -storetype PKCS12 -keyalg RSA -keysize 3072 -validity 2 -dname 'CN=Local QA,OU=Temporary'

sign_test_package() {
    python3 scripts/release.py --keystore "$tmp/test.p12" --alias "$1" --out "$tmp/$2"
}
sign_test_package qa ok
if sign_test_package qa ok > "$tmp/repeat.log" 2>&1; then
    echo 'Unexpected overwrite' >&2
    exit 1
fi
grep -qF 'Refusing to overwrite' "$tmp/repeat.log"
if sign_test_package missing wrong > "$tmp/incorrect.log" 2>&1; then
    echo 'Unexpected signing success with an unknown alias' >&2
    exit 1
fi
[ -z "$(find "$tmp/wrong" -name '*.apk' -print)" ]
(
    cd "$tmp"/ok/tv-agent-*
    shasum -a 256 -c SHA256SUMS
    "${ANDROID_HOME:-$HOME/Library/Android/sdk}/build-tools/36.0.0/apksigner" verify ./*.apk
)
echo 'Temporary signature, checksum, overwrite and unknown-alias checks passed'
