#!/usr/bin/env bash
set -euo pipefail

HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT="$(cd "$HERE/.." && pwd)"
DEST_DIR="$ROOT/app/src/main/jniLibs/arm64-v8a"
ASSETS_DIR="$ROOT/app/src/main/assets"

mkdir -p "$DEST_DIR" "$ASSETS_DIR"

if [ -f "$ROOT/tools/cacert.pem" ]; then
    cp -f "$ROOT/tools/cacert.pem" "$ASSETS_DIR/cacert.pem"
fi

if [ -f "$ROOT/tools/proot-arm64.tar.gz" ]; then
    tar -xzf "$ROOT/tools/proot-arm64.tar.gz" -C "$DEST_DIR"
    chmod 0755 "$DEST_DIR"/libproot*.so
fi

echo "Staged PRoot binaries in $DEST_DIR:"
ls -lh "$DEST_DIR"/libproot*.so
