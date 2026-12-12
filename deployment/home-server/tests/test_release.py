import importlib.util
import io
import pathlib
import tarfile
import tempfile
import unittest

spec = importlib.util.spec_from_file_location(
    "release", pathlib.Path(__file__).resolve().parents[1] / "validate-release.py")
release = importlib.util.module_from_spec(spec)
spec.loader.exec_module(release)


class ReleaseTest(unittest.TestCase):
    def archive(self, extra=None):
        stream = io.BytesIO()
        with tarfile.open(fileobj=stream, mode="w:gz") as archive:
            for name in ("backend/src/lms/Dockerfile", "backend/src/lms/page-matching/Dockerfile",
                         "backend/src/ai-leak-predictor/Dockerfile"):
                archive.addfile(tarfile.TarInfo(name), io.BytesIO())
            if extra:
                archive.addfile(extra)
        stream.seek(0)
        return stream

    def check(self, stream):
        with tempfile.TemporaryDirectory() as directory:
            archive = pathlib.Path(directory) / "source.tar.gz"
            archive.write_bytes(stream.read())
            release.validate(archive)

    def test_accepts_source_release(self):
        self.check(self.archive())

    def test_rejects_traversal_absolute_path_and_unexpected_files(self):
        for name in ("backend/src/lms/../../../etc/passwd", "/etc/passwd", "deployment/helper.sh"):
            with self.subTest(name=name), self.assertRaises(ValueError):
                self.check(self.archive(tarfile.TarInfo(name)))

    def test_rejects_symlinks_hardlinks_devices_and_setuid(self):
        for kind in (tarfile.SYMTYPE, tarfile.LNKTYPE, tarfile.CHRTYPE):
            entry = tarfile.TarInfo("backend/src/lms/link")
            entry.type = kind
            entry.linkname = "/etc/passwd"
            with self.subTest(kind=kind), self.assertRaises(ValueError):
                self.check(self.archive(entry))
        entry = tarfile.TarInfo("backend/src/lms/program")
        entry.mode = 0o4755
        with self.assertRaises(ValueError):
            self.check(self.archive(entry))

    def test_rejects_incomplete_release(self):
        stream = io.BytesIO()
        with tarfile.open(fileobj=stream, mode="w:gz") as archive:
            archive.addfile(tarfile.TarInfo("backend/src/lms/file"))
        stream.seek(0)
        with self.assertRaises(ValueError):
            self.check(stream)
