"""Prepare preview and matching indexes for one active book. Run from a management host."""
import argparse
import hashlib
import os
from pathlib import Path
import subprocess
from uuid import UUID


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("book_id", type=UUID)
    parser.add_argument("pdf", type=Path)
    parser.add_argument("--compose", type=Path, default=Path("backend/src/lms/docker-compose.yml"))
    parser.add_argument("--local-jar", type=Path, help="Run the API indexer locally instead of the lms-api container")
    parser.add_argument("--name", default="Giáo trình Kiểm thử Phần mềm")
    args = parser.parse_args()
    pdf = args.pdf.resolve(strict=True)
    with pdf.open("rb") as stream:
        version = hashlib.file_digest(stream, "sha256").hexdigest()
    compose = ["docker", "compose", "-f", str(args.compose.resolve()), "run", "--rm", "--no-deps", "-T"]
    mount = ["-v", f"{pdf}:/input/preview.pdf:ro"]
    if args.local_jar:
        jar = args.local_jar.resolve(strict=True)
        java = Path(os.environ["JAVA_HOME"]) / "bin" / "java" if "JAVA_HOME" in os.environ else "java"
        command = [str(java), "-Xmx400m", "-jar", str(jar)]
        working_dir, source = jar.parent.parent, str(pdf)
    else:
        command = compose + mount + ["--entrypoint", "java", "lms-api", "-Xmx400m", "-jar", "/app/app.jar"]
        working_dir, source = None, "/input/preview.pdf"
    subprocess.run(command + ["--server.port=0", "--server.address=127.0.0.1",
                   f"--preview.book-id={args.book_id}", f"--preview.index-pdf={source}"],
                   cwd=working_dir, check=True)
    subprocess.run(compose + mount + ["page-matching", "python", "index_pdf.py", "/input/preview.pdf",
                   "--expected-sha256", version, "--name", args.name], check=True)


if __name__ == "__main__":
    main()
