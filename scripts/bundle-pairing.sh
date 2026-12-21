#!/bin/sh
# Rebuild the offline phone module, or compare the committed files without changing them.
set -eu
cd "$(dirname "$0")/.."
case "${1:-}" in ''|--check) ;; *) echo "Usage: $0 [--check]" >&2; exit 2;; esac
src=tools/pairing
out=app/src/main/assets/pair
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
cp "$src/package.json" "$src/package-lock.json" "$tmp/"
(
    cd "$tmp"
    npm ci --omit=dev --ignore-scripts --no-audit --no-fund
    echo "export { gcm } from '@noble/ciphers/aes';" > entry.js
    version=$(node -p "require('./package.json').dependencies['@noble/ciphers']")
    ./node_modules/.bin/esbuild entry.js --bundle --minify --format=esm --target=es2020 \
        --outfile=gcm.js --banner:js="/*! @noble/ciphers $version | MIT | see LICENSE-noble.txt */"
    cp node_modules/@noble/ciphers/LICENSE LICENSE-noble.txt
)
for file in gcm.js LICENSE-noble.txt; do
    if [ "${1:-}" = --check ]; then
        cmp "$tmp/$file" "$out/$file"
    else
        cp "$tmp/$file" "$out/$file"
    fi
done
