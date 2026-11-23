"""Run the Java preview-watermark benchmark and print the report location."""

import argparse
import os
from pathlib import Path
import subprocess
import sys


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--browser", action="store_true", help="capture real Chromium screenshots via Playwright")
    parser.add_argument("--channel", help="installed Playwright browser channel, e.g. msedge")
    parser.add_argument("--phone-directory", type=Path, help="optional directory of real phone JPEGs")
    args = parser.parse_args()
    module = Path(__file__).resolve().parents[2] / "backend" / "src" / "lms"
    wrapper = module / ("mvnw.cmd" if os.name == "nt" else "mvnw")
    environment = os.environ.copy()
    if args.channel:
        environment["PREVIEW_BENCH_BROWSER_CHANNEL"] = args.channel
    if args.phone_directory:
        environment["PREVIEW_BENCH_PHONE_DIRECTORY"] = str(args.phone_directory.resolve())
    subprocess.run([
        str(wrapper), "-q", "-Dtest=BookPreviewBenchmarkTest", "-Dpreview.benchmark=true",
        f"-Dpreview.benchmark.browser={str(args.browser).lower()}",
        f"-Dpreview.benchmark.python={sys.executable}", "test",
    ], cwd=module, env=environment, check=True)
    print(module / "target" / "preview-benchmark" / "report.md")


if __name__ == "__main__":
    main()
