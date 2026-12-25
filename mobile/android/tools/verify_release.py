#!/usr/bin/env python3
"""Inspect the assembled AGY APK, including the ELF segments of compressed JNI libraries."""
import argparse
import os
import re
import struct
import subprocess
import sys
import zipfile
from pathlib import Path

REQUIRED = {
    "libagy_p2p_jni.so", "libproot.so", "libproot-loader.so", "libproot-loader32.so",
    "libproot_bridge.so", "libpty_jni.so", "libtermux.so",
}


def check(ok, message):
    if not ok:
        raise ValueError(message)


def check_library(name, data, arm32=False):
    # PRoot includes a companion ARM32 loader for 32-bit guests, not a second APK ABI.
    is32 = arm32 or name == "libproot-loader32.so"
    check(data[:6] == b"\x7fELF" + bytes((1 if is32 else 2, 1)), f"{name}: invalid ELF")
    check(struct.unpack_from("<H", data, 18)[0] == (40 if is32 else 183), f"{name}: incorrect CPU")
    phoff = struct.unpack_from("<I" if is32 else "<Q", data, 28 if is32 else 32)[0]
    size, count = struct.unpack_from("<HH", data, 42 if is32 else 54)
    check(size == (32 if is32 else 56) and phoff + count * size <= len(data), f"{name}: truncated headers")
    loads = 0
    for index in range(count):
        at = phoff + index * size
        if struct.unpack_from("<I", data, at)[0] != 1:  # PT_LOAD
            continue
        loads += 1
        if is32:
            offset, address, _, length, _, _, alignment = struct.unpack_from("<7I", data, at + 4)
        else:
            offset, address, _, length, _, alignment = struct.unpack_from("<6Q", data, at + 8)
        check(offset + length <= len(data), f"{name}: truncated segment")
        page = 4096 if arm32 else 16384
        check(alignment >= page and (address - offset) % page == 0, f"{name}: incompatible with {page} byte pages")
    check(loads, f"{name}: no loadable segment")


def check_libraries(apk, watch=False):
    names = apk.namelist()
    check(len(names) == len(set(names)), "Duplicate APK entries")
    expected = {"lib/arm64-v8a": REQUIRED}
    if watch:
        expected["lib/armeabi-v7a"] = {"libagy_p2p_jni.so", "libzxingcpp_android.so"}
    native = {abi: set() for abi in expected}
    for path in names:
        if path.startswith("lib/") and path.endswith(".so"):
            directory, name = path.rsplit("/", 1)
            check(directory in expected, f"Unexpected ABI: {path}")
            check_library(name, apk.read(path), arm32=directory == "lib/armeabi-v7a")
            native[directory].add(name)
    for abi, required in expected.items():
        check(required <= native[abi], f"Missing native libraries for {abi}: {sorted(required - native[abi])}")
    return sum(map(len, native.values()))


def verify(path, tools, unsigned, watch=False):
    def run(*args):
        return subprocess.check_output([str(tools / args[0]), *args[1:], str(path)], text=True)

    build = (Path(__file__).resolve().parent.parent / "app/build.gradle.kts").read_text()
    info = run("aapt", "dump", "badging")
    package = info.splitlines()[0]
    check("name='moe.n4tsu.agyremote'" in package, "Wrong Android application ID")
    for name in ("versionCode", "versionName"):
        declared = re.search(rf'\b{name}\s*=\s*"?([\d.]+)', build).group(1)
        if watch and name == "versionName":
            declared += "-watch"
        check(f"{name}='{declared}'" in package, f"Wrong {name}, expected {declared}")
    labels = re.findall(r"^application-label[^:]*:'([^']*)'", info, re.M)
    check(set(labels) == {"AGY"} and "application-label-pt-BR:'AGY'" in info, "Incorrect launcher name")
    check("application-debuggable" not in info, "Unexpected debuggable APK")
    if watch:
        check("sdkVersion:'27'" in info, "Expected Android 8.1")
        check("'armeabi-v7a'" in info, "Expected ARM32")
    check("'arm64-v8a'" in info, "Expected ARM64")
    run("zipalign", "-c", "-P", "16", "4")
    with zipfile.ZipFile(path) as apk:
        check(apk.testzip() is None, "Invalid APK checksum")
        total = check_libraries(apk, watch)
        if unsigned:
            check(not any(p.startswith("META-INF/") and p.endswith((".RSA", ".EC", ".DSA", ".SF"))
                          for p in apk.namelist()), "Unexpected JAR signature")
            with path.open("rb") as stream:
                stream.seek(apk.start_dir - 16)
                check(stream.read(16) != b"APK Sig Block 42", "Unexpected APK signature block")
    print(package)
    print(f"{len(labels)} labels checked / {total} native libraries / ELF alignment OK")
    if unsigned:
        print("Unsigned APK for external signing")
    else:
        print(run("apksigner", "verify", "--verbose", "--print-certs").strip())


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk", type=Path)
    parser.add_argument("--watch", action="store_true", help="Require Android 8.1 and both ARM ABIs")
    parser.add_argument("--unsigned", action="store_true", help="Require a release prepared for external signing")
    parser.add_argument("--build-tools", type=Path, help="Directory containing aapt, apksigner and zipalign")
    args = parser.parse_args()
    try:
        tools_dir = args.build_tools
        if tools_dir is None:
            sdk = os.getenv("ANDROID_HOME") or os.getenv("ANDROID_SDK_ROOT")
            check(sdk, "Set ANDROID_HOME or pass --build-tools")
            versions = [d for d in (Path(sdk) / "build-tools").iterdir() if re.fullmatch(r"\d+\.\d+\.\d+", d.name)]
            check(versions, "Install Android SDK Build Tools")
            tools_dir = max(versions, key=lambda d: tuple(map(int, d.name.split("."))))
        verify(args.apk, tools_dir, args.unsigned, args.watch)
    except (ValueError, OSError, struct.error, zipfile.BadZipFile, subprocess.CalledProcessError) as error:
        sys.exit(f"APK verification failed: {error}")
