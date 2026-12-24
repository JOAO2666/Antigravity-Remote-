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

    def test_missing_or_foreign_libraries_fail_validation(self):
        with zipfile.ZipFile(io.BytesIO(), mode="w") as apk:
            with self.assertRaisesRegex(ValueError, "Missing native"):
                verify_release.check_libraries(apk)
            apk.writestr("lib/x86_64/libproot.so", b"unknown")
            with self.assertRaisesRegex(ValueError, "Unexpected ABI"):
                verify_release.check_libraries(apk)


if __name__ == "__main__":
    unittest.main()
