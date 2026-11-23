"""Recover the LMS preview session code from a screenshot."""

from argparse import ArgumentParser
from pathlib import Path
import re

import cv2
import numpy as np


PAYLOAD = re.compile(r"LMS:([0-9A-F]{12})", re.IGNORECASE)


def recover_codes(image):
    blue, _, red = cv2.split(image.astype(np.int16))
    mask = np.where(blue - red > 0, 0, 255).astype(np.uint8)
    mask = cv2.copyMakeBorder(mask, 16, 16, 16, 16, cv2.BORDER_CONSTANT, value=255)
    detector = cv2.QRCodeDetector()

    for scale in (1, 2):
        candidate = mask if scale == 1 else cv2.resize(
            mask, None, fx=scale, fy=scale, interpolation=cv2.INTER_NEAREST
        )
        _, decoded, _, _ = detector.detectAndDecodeMulti(candidate)
        codes = {match[1].lower() for payload in decoded if (match := PAYLOAD.fullmatch(payload))}
        if codes:
            return codes
    return set()


def main():
    parser = ArgumentParser(description=__doc__)
    parser.add_argument("image", type=Path, help="Screenshot to inspect, preferably a color PNG")
    args = parser.parse_args()
    try:
        data = np.frombuffer(args.image.read_bytes(), dtype=np.uint8)
        image = cv2.imdecode(data, cv2.IMREAD_COLOR)
    except (OSError, cv2.error) as error:
        parser.exit(1, f"Cannot read the image: {error}\n")
    if image is None:
        parser.exit(1, "Cannot decode the image file.\n")

    codes = recover_codes(image)
    if not codes:
        parser.exit(1, "No readable LMS session code found.\n")
    if len(codes) > 1:
        parser.exit(2, "Image contains codes from multiple LMS preview sessions.\n")
    print(codes.pop())


if __name__ == "__main__":
    main()
