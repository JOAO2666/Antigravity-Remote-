#!/usr/bin/env bash
# Install PRoot and rebuild Termux's original PTY JNI bridge for 16 KiB pages.
# Keep this revision in sync with the terminal-emulator Java ABI in app/build.gradle.kts.
set -euo pipefail
root="$(cd "$(dirname "$0")/.." && pwd)"
sdk="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/Library/Android/sdk}}"
ndk="${ANDROID_NDK_HOME:-$(ls -d "$sdk"/ndk/* 2>/dev/null | sort -V | tail -n 1)}"
if [[ "${AGY_ANDROID_81:-false}" == true ]]; then
    api=27
    output="$root/compat/src/main/jniLibs/arm64-v8a"
else
    api=31
    output="$root/app/src/main/jniLibs/arm64-v8a"
fi
for bin in "$ndk"/toolchains/llvm/prebuilt/*/bin; do
    [[ -x "$bin/aarch64-linux-android${api}-clang" ]] && break
done
[[ -x "$bin/aarch64-linux-android${api}-clang" ]] || { echo "Android NDK not found in $ndk" >&2; exit 1; }
tmp="$(mktemp -d)"
trap 'rm -f "$tmp/termux.c" "$tmp/libtermux.so"; rmdir "$tmp"' EXIT

verify_digest() {
    local digest
    if command -v sha256sum >/dev/null; then
        digest="$(sha256sum "$1")"
    else
        digest="$(shasum -a 256 "$1")"
    fi
    [[ "${digest%% *}" == "$2" ]] || { echo "SHA-256 mismatch: $1" >&2; exit 1; }
}

# termux/termux-app v0.118.0, terminal-emulator/src/main/jni/Android.mk builds this one file.
revision=6e2689f55295fa444be8ac8592c527c2c5ef3253
if [[ -n "${TERMUX_C_SOURCE:-}" ]]; then
    cp "$TERMUX_C_SOURCE" "$tmp/termux.c"
else
    curl -fsSL --retry 2 --connect-timeout 15 --max-time 90 \
        "https://raw.githubusercontent.com/termux/termux-app/$revision/terminal-emulator/src/main/jni/termux.c" \
        -o "$tmp/termux.c"
fi
verify_digest "$tmp/termux.c" 729112f2e66cdddb7e7311ddf8a89ad54037a54bddbf4d5291f2e1fff5b97373
verify_digest "$root/tools/proot-arm64.tar.gz" 3c57f7c044bea652d153a0f1503fd677e68088072eadb738c4743afd6a0bd7d6
"$bin/aarch64-linux-android${api}-clang" -shared -fPIC -O2 -fstack-protector-strong -D_FORTIFY_SOURCE=2 \
    -Wl,-soname,libtermux.so,-z,max-page-size=16384,-z,common-page-size=16384,--no-undefined \
    "$tmp/termux.c" -o "$tmp/libtermux.so"
mkdir -p "$output"
tar -xzf "$root/tools/proot-arm64.tar.gz" -C "$output" libproot.so libproot-loader.so libproot-loader32.so
mv "$tmp/libtermux.so" "$output/"
chmod u+rx "$output"/libproot*.so "$output/libtermux.so"
echo "Prepared ARM64 PRoot and Termux JNI in $output"
