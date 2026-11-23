"""Capture the rendered PNGs at 1:1 pixels in Chromium using Playwright."""

import argparse
import os
from pathlib import Path

from playwright.sync_api import sync_playwright


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("directory", type=Path)
    directory = parser.parse_args().directory.resolve()
    channel = os.environ.get("PREVIEW_BENCH_BROWSER_CHANNEL")
    names = ("text", "illustrated", "scan")
    modes = ("QR_ONLY", "DWT_ONLY", "HYBRID")
    with sync_playwright() as playwright:
        browser = playwright.chromium.launch(channel=channel, headless=True)
        page = browser.new_page(viewport={"width": 1100, "height": 1300}, device_scale_factor=1)
        for name in names:
            for mode in modes:
                image = directory / f"{name}-{mode}.png"
                page.goto(image.as_uri(), wait_until="networkidle")
                locator = page.locator("img")
                width = locator.evaluate("image => [image.naturalWidth, image.getBoundingClientRect().width]")
                if width[0] != width[1]:
                    raise RuntimeError("The benchmark expects a 1:1 Chromium screenshot")
                locator.screenshot(path=directory / f"{name}-{mode}-screenshot.png")
        browser.close()


if __name__ == "__main__":
    main()
