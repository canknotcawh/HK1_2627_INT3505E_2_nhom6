"""Validate a Git archive before extracting it as root on staging."""
import pathlib
import sys
import tarfile


def validate(archive):
    with tarfile.open(archive, "r:gz") as source:
        members = source.getmembers()
        if not members:
            raise ValueError("Empty release")
        for member in members:
            path = pathlib.PurePosixPath(member.name)
            allowed = any(
                path == root or root in path.parents
                for root in (pathlib.PurePosixPath("backend/src/lms"),
                             pathlib.PurePosixPath("backend/src/ai-leak-predictor"))
            )
            # Git includes parent directory entries in archives.
            parent = member.isdir() and path.as_posix() in ("backend", "backend/src")
            if (path.is_absolute() or ".." in path.parts or not (allowed or parent)
                    or not (member.isfile() or member.isdir())
                    or member.mode & 0o7000):
                raise ValueError(f"Unsafe release entry: {member.name}")
        names = {member.name for member in members if member.isfile()}
        for dockerfile in ("backend/src/lms/Dockerfile", "backend/src/ai-leak-predictor/Dockerfile",
                           "backend/src/lms/page-matching/Dockerfile"):
            if dockerfile not in names:
                raise ValueError(f"Missing {dockerfile}")


if __name__ == "__main__":
    validate(sys.argv[1])
