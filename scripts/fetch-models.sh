#!/bin/sh
# Optional prefetch for the same profile Gradle uses. No implicit model.
set -eu
cd "$(dirname "$0")/.."
exec python3 -B scripts/speech.py "$@"
