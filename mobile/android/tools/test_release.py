"""Offline regression checks for the Android release tooling."""
import contextlib
import io
import tempfile
import unittest
import zipfile
from pathlib import Path

import convert_xcstrings
import verify_release


class ReleaseTest(unittest.TestCase):
    def test_rebuilt_catalogs_match_all_android_resources(self):
        module = Path(__file__).resolve().parent.parent
        with tempfile.TemporaryDirectory() as tmp:
            for path in (module / "app/src/main/res").glob("values*/strings*.xml"):
                if path.name == "strings_catalog.xml":
                    continue
                out = Path(tmp) / path.parent.name / path.name
                out.parent.mkdir(exist_ok=True)
                out.write_bytes(path.read_bytes())
            with contextlib.redirect_stdout(io.StringIO()):
                convert_xcstrings.main(module.parent / "ios/Sources/Resources", tmp)
            catalogs = list(Path(tmp).glob("values*/strings_catalog.xml"))
            self.assertEqual(20, len(catalogs))
            for output in catalogs:
                current = module / "app/src/main/res" / output.parent.name / output.name
                self.assertEqual(current.read_bytes(), output.read_bytes(), current)
                self.assertIn('<string name="app_name">AGY</string>', output.read_text())

    def test_proot_and_companion_loaders_support_16k(self):
        import tarfile
        archive = Path(__file__).resolve().parent / "proot-arm64.tar.gz"
        with tarfile.open(archive) as files:
            for name in ("libproot.so", "libproot-loader.so", "libproot-loader32.so"):
                data = files.extractfile(name).read()
                verify_release.check_library(name, data)
                with self.assertRaises(ValueError):
                    verify_release.check_library(name, data[:64])
                with self.assertRaises(ValueError):
                    verify_release.check_library(name, data[:18] + b"\0\0" + data[20:])

    def test_compat_requires_arm32_p2p_and_rejects_arm64_masquerading_as_arm32(self):
        import tarfile
        archive = Path(__file__).resolve().parent / "proot-arm64.tar.gz"
        with tarfile.open(archive) as files:
            arm32 = files.extractfile("libproot-loader32.so").read()
            arm64 = files.extractfile("libproot.so").read()
        with zipfile.ZipFile(io.BytesIO(), mode="w") as apk:
            for name in verify_release.REQUIRED:
                apk.writestr("lib/arm64-v8a/" + name, arm32 if name == "libproot-loader32.so" else arm64)
            with self.assertRaisesRegex(ValueError, "Missing native libraries for lib/armeabi-v7a"):
                verify_release.check_libraries(apk, compat=True)
            for name in ("libagy_p2p_jni.so", "libzxingcpp_android.so", "libpty_jni.so", "libproot_bridge.so", "libtermux.so"):
                apk.writestr("lib/armeabi-v7a/" + name, arm32)
            self.assertEqual(len(verify_release.REQUIRED) + 5, verify_release.check_libraries(apk, compat=True))
            with self.assertRaisesRegex(ValueError, "Unexpected ABI"):
                verify_release.check_libraries(apk)
            apk.writestr("lib/armeabi-v7a/libbad.so", arm64)
            with self.assertRaisesRegex(ValueError, "invalid ELF"):
                verify_release.check_libraries(apk, compat=True)

    def test_missing_or_foreign_libraries_fail_validation(self):
        with zipfile.ZipFile(io.BytesIO(), mode="w") as apk:
            with self.assertRaisesRegex(ValueError, "Missing native"):
                verify_release.check_libraries(apk)
            apk.writestr("lib/x86_64/libproot.so", b"unknown")
            with self.assertRaisesRegex(ValueError, "Unexpected ABI"):
                verify_release.check_libraries(apk)


if __name__ == "__main__":
    unittest.main()
