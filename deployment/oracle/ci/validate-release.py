"""Validate a Git archive before extracting it as an unprivileged user."""
import pathlib
import shutil
import sys
import tarfile


def validate(archive, destination=None):
    names = set()
    total = 0
    params = {"fileobj": archive} if hasattr(archive, "read") else {"name": archive}
    with tarfile.open(mode="r|gz", **params) as source:
        for index, member in enumerate(source):
            total += member.size
            if index >= 5000 or total > 256 * 1024 * 1024 or member.size < 0:
                raise ValueError("Oversized release")
            path = pathlib.PurePosixPath(member.name)
            allowed = any(
                path == root or root in path.parents
                for root in (pathlib.PurePosixPath("backend/src/lms"),
                             pathlib.PurePosixPath("backend/src/ai-leak-predictor"))
            )
            # Git includes parent directory entries in archives.
            parent = member.isdir() and path.as_posix() in ("backend", "backend/src")
            if (path.is_absolute() or ".." in path.parts or not (allowed or parent)
                    or member.type not in (tarfile.REGTYPE, tarfile.AREGTYPE, tarfile.DIRTYPE)
                    or member.mode & 0o7000):
                raise ValueError(f"Unsafe release entry: {member.name}")
            if member.isfile():
                names.add(member.name)
                if destination:
                    target = destination / path
                    target.parent.mkdir(parents=True, exist_ok=True)
                    with source.extractfile(member) as data, target.open("xb") as output:
                        shutil.copyfileobj(data, output)
        for dockerfile in ("backend/src/lms/Dockerfile", "backend/src/ai-leak-predictor/Dockerfile",
                           "backend/src/lms/page-matching/Dockerfile"):
            if dockerfile not in names:
                raise ValueError(f"Missing {dockerfile}")


if __name__ == "__main__":
    validate(sys.stdin.buffer, pathlib.Path(".")) if sys.argv[1] == "-" else validate(sys.argv[1])
