#!/bin/sh
# Local and CI checks use no connected device, model API credentials or signing keys.
set -eu
cd "$(dirname "$0")/.."
shasum -a 256 -c gradle/wrapper/gradle-wrapper.jar.sha256
python3 -B scripts/test_speech.py
./scripts/bundle-pairing.sh --check
node --check tools/pairing/phone-smoke.cjs
for file in scripts/*.sh; do sh -n "$file"; done
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug \
    :app:assembleDebugAndroidTest :app:assembleLab :fixture:assembleDebug :app:assembleRelease
python3 scripts/release.py
