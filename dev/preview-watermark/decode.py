"""Recover the LMS preview session code from a screenshot."""

from argparse import ArgumentParser
from pathlib import Path
import re

import cv2
import numpy as np


PAYLOAD = re.compile(r"LMS:([0-9A-F]{12})(?::([1-9][0-9]{0,9})(?::[1-9][0-9]{0,2}:[1-9][0-9]{0,2})?)?", re.IGNORECASE)


def recover_marks(image):
    blue, _, red = cv2.split(image.astype(np.int16))
    mask = np.where(blue - red > 0, 0, 255).astype(np.uint8)
    mask = cv2.copyMakeBorder(mask, 16, 16, 16, 16, cv2.BORDER_CONSTANT, value=255)
    detector = cv2.QRCodeDetector()

    for scale in (1, 2):
        candidate = mask if scale == 1 else cv2.resize(
            mask, None, fx=scale, fy=scale, interpolation=cv2.INTER_NEAREST
        )
        _, decoded, _, _ = detector.detectAndDecodeMulti(candidate)
        matches = [match for payload in decoded if (match := PAYLOAD.fullmatch(payload))]
        if not matches:
            payload, _, _ = detector.detectAndDecode(candidate)
            if match := PAYLOAD.fullmatch(payload):
                matches.append(match)
        marks = {(match[1].lower(), int(match[2] or 0)) for match in matches}
        if marks:
            return marks
    return set()


def main():
    parser = ArgumentParser(description=__doc__)
    parser.add_argument("image", type=Path, help="Screenshot to inspect, preferably a color PNG")
    parser.add_argument("--show-page", action="store_true", help="Print detected preview page numbers on a second line")
    args = parser.parse_args()
    try:
        data = np.frombuffer(args.image.read_bytes(), dtype=np.uint8)
        image = cv2.imdecode(data, cv2.IMREAD_COLOR)
    except (OSError, cv2.error) as error:
        parser.exit(1, f"Cannot read the image: {error}\n")
    if image is None:
        parser.exit(1, "Cannot decode the image file.\n")

    marks = recover_marks(image)
    codes = {code for code, _ in marks}
    if not codes:
        parser.exit(1, "No readable LMS session code found.\n")
    if len(codes) > 1:
        parser.exit(2, "Image contains codes from multiple LMS preview sessions.\n")
    print(codes.pop())
    if args.show_page:
        pages = sorted({page for _, page in marks if page})
        if pages:
            print("Pages:", ", ".join(map(str, pages)))


if __name__ == "__main__":
    main()
