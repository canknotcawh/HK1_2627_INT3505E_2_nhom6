"""Content alignment fallback for V6 previews."""
import argparse
import json
from pathlib import Path

import cv2
import numpy as np
from PIL import Image, ImageOps


class PageCatalog:
    def __init__(self, paths, *, verify_crops=False):
        self.sift = cv2.SIFT_create(nfeatures=5000)
        self.verify_crops = verify_crops
        self.pages = {}
        for page, path in paths.items():
            image = cv2.imdecode(np.fromfile(Path(path), dtype=np.uint8), cv2.IMREAD_GRAYSCALE)
            if image is None:
                raise ValueError(f"Cannot load canonical page {page}")
            keypoints, descriptors = self.sift.detectAndCompute(image, None)
            self.pages[page] = (image, keypoints, descriptors)

    def align(self, path):
        with Image.open(path) as image:
            source = np.array(ImageOps.exif_transpose(image).convert("RGB"))[..., ::-1].copy()
        h, w = source.shape[:2]
        scale = min(1, 1600 / max(h, w))
        reduced = cv2.resize(source, (round(w * scale), round(h * scale)), interpolation=cv2.INTER_AREA)
        keypoints, descriptors = self.sift.detectAndCompute(reduced, None)
        if descriptors is None:
            return None
        matches = []
        for page, (reference, target, target_desc) in self.pages.items():
            shape = reference.shape
            if target_desc is None or len(target_desc) < 2:
                continue
            pairs = cv2.BFMatcher().knnMatch(descriptors, target_desc, k=2)
            good = [a for a, b in pairs if a.distance < .76 * b.distance]
            if len(good) < 35:
                continue
            a = np.float32([keypoints[m.queryIdx].pt for m in good])
            b = np.float32([target[m.trainIdx].pt for m in good])
            if self.verify_crops:
                crop = verify_crop(reduced, reference, a, b)
                if crop is not None:
                    count, matrix, error, ratio, coverage = crop
                    matches.append((count, page, shape, matrix, error, ratio, coverage))
                    continue
            homography, inliers = cv2.findHomography(a, b, cv2.USAC_MAGSAC, 3)
            if homography is None:
                continue
            keep = inliers.ravel().astype(bool)
            count = int(keep.sum())
            if count < 35 or keep.mean() < .17:
                continue
            errors = np.linalg.norm(cv2.perspectiveTransform(a[keep][None], homography)[0] - b[keep], axis=-1)
            error = float(np.median(errors))
            coverage = cv2.contourArea(cv2.convexHull(b[keep])) / np.prod(shape)
            if error <= 2.5 and coverage >= .045:
                matches.append((count, page, shape, homography, error, float(keep.mean()), float(coverage)))
        matches.sort(reverse=True, key=lambda item: item[0])
        if not matches or (len(matches) > 1 and matches[0][0] < 1.3 * matches[1][0]):
            return None
        count, page, shape, homography, error, ratio, coverage = matches[0]
        matrix = homography @ np.diag([reduced.shape[1] / w, reduced.shape[0] / h, 1])
        size = shape[::-1]
        image = cv2.warpPerspective(source, matrix, size)
        support = cv2.warpPerspective(np.full((h, w), 255, np.uint8), matrix, size)
        mask = cv2.erode(np.uint8(support == 255) * 255, np.ones((3, 3), np.uint8))
        return dict(page=page, inliers=count, medianError=error, inlierRatio=ratio, coverage=coverage,
                    runnerUpInliers=matches[1][0] if len(matches) > 1 else 0,
                    sourceToCanonical=matrix.tolist()), np.dstack((image, mask))


def verify_crop(source, reference, points, targets):
    affine, inliers = cv2.estimateAffinePartial2D(points, targets, ransacReprojThreshold=2)
    if affine is None:
        return None
    keep = inliers.ravel().astype(bool)
    count, ratio = int(keep.sum()), float(keep.mean())
    scale = float(np.linalg.norm(affine[0, :2]))
    if count < 35 or ratio < .45 or not .25 <= scale <= 4:
        return None
    error = float(np.median(np.linalg.norm(
        cv2.transform(points[keep][None], affine)[0] - targets[keep], axis=-1)))
    if error > 1:
        return None
    size = reference.shape[::-1]
    gray = cv2.cvtColor(source, cv2.COLOR_BGR2GRAY)
    warped = cv2.warpAffine(gray, affine, size)
    mask = cv2.warpAffine(np.full(gray.shape, 255, np.uint8), affine, size)
    visible = cv2.erode(np.uint8(mask == 255), np.ones((5, 5), np.uint8)).astype(bool)
    coverage = float(visible.mean())
    if coverage < .04:
        return None
    expected = cv2.Laplacian(reference, cv2.CV_32F)[visible]
    observed = cv2.Laplacian(warped, cv2.CV_32F)[visible]
    denominator = np.linalg.norm(expected) * np.linalg.norm(observed)
    if not denominator or np.dot(expected, observed) / denominator < .60:
        return None
    return count, np.vstack((affine, [0, 0, 1])), error, ratio, coverage


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("catalog", type=Path, help="JSON object mapping page IDs to canonical PNG paths")
    parser.add_argument("output", type=Path, help="New directory for RGBA rasters and alignment metadata")
    parser.add_argument("photos", type=Path, nargs="+")
    args = parser.parse_args()
    cv2.setNumThreads(1)
    catalog = PageCatalog(json.loads(args.catalog.read_text(encoding="utf-8-sig")))
    args.output.mkdir(parents=True, exist_ok=False)
    for index, photo in enumerate(args.photos, 1):
        outcome = catalog.align(photo)
        result = dict(file=str(photo), status="no_match")
        if outcome:
            quality, raster = outcome
            image = args.output / f"{index}-aligned.png"
            encoded, png = cv2.imencode(".png", raster)
            if not encoded:
                raise ValueError(f"Cannot write aligned photo {photo}")
            png.tofile(image)
            result.update(status="matched", alignedImage=str(image), **quality)
        (args.output / f"{index}.json").write_text(json.dumps(result), encoding="utf-8")


if __name__ == "__main__":
    main()
