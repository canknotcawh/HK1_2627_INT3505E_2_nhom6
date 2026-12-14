"""Generate an inline Vercel deployment from a clean git archive."""
import base64
import json
import os
from pathlib import Path
import sys

files = []
for path in sorted(Path(".").rglob("*")):
    if path.is_symlink() or path.name.startswith(".env"):
        continue
    if path.is_file():
        files.append({"file": path.as_posix(), "encoding": "base64",
                      "data": base64.b64encode(path.read_bytes()).decode("ascii")})

json.dump({
    "name": "lms-staging-" + sys.argv[1],
    "project": os.environ["VERCEL_PROJECT_ID"],
    "target": "production",
    "meta": {"revision": os.environ["GITHUB_SHA"]},
    "files": files,
}, sys.stdout)
