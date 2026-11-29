import base64
from math import atan2, degrees

import cv2
import numpy as np


def resize_transform(source_size, target_size):
    sx, sy = np.asarray(target_size) / np.asarray(source_size)
    return np.array([[sx, 0, (sx - 1) / 2], [0, sy, (sy - 1) / 2], [0, 0, 1]])


def warp_support(source_support, homography, size):
    support = cv2.warpPerspective(source_support, homography, size, flags=cv2.INTER_LINEAR)
    # A destination pixel is valid only when every contributing source pixel exists.
    return np.uint8(support >= 1 - 1e-6) * 255


def encode_png(image):
    ok, encoded = cv2.imencode(".png", image)
    if not ok:
        raise RuntimeError("Could not encode alignment PNG")
    return base64.b64encode(encoded).decode("ascii")


def correction_at_center(homography, source_size):
    x, y = (np.asarray(source_size) - 1) / 2
    a, b, c = homography @ [x, y, 1]
    jacobian = (homography[:2, :2] - np.outer([a / c, b / c], homography[2, :2])) / c
    return {
        "rotationDegrees": degrees(atan2(jacobian[1, 0], jacobian[0, 0])),
        "scaleX": float(np.linalg.norm(jacobian[:, 0])),
        "scaleY": float(np.linalg.norm(jacobian[:, 1])),
    }


def dwt_grid(db, row, source_support, homography, canonical_size, canonical_mask):
    # The PDFBox raster used for embedding can differ from the indexed PyMuPDF raster.
    sizes = db.execute("""
        SELECT DISTINCT width, height
        FROM book_preview_canonical
        WHERE version = %s AND page_number = %s
    """, ("pdfbox-rgb-1600-v1:" + row["document_id"], row["page_number"])).fetchall()
    if len(sizes) == 1:
        space = "preview"
        size = sizes[0]["width"], sizes[0]["height"]
        source_to_grid = resize_transform(canonical_size, size) @ homography
        valid = warp_support(source_support, source_to_grid, size)
    else:
        space = "canonical"
        size, source_to_grid, valid = canonical_size, homography, canonical_mask

    block = row["block_size"]
    width, height = size
    rows, cols = height // block, width // block
    blocks = valid[:rows * block, :cols * block].reshape(rows, block, cols, block)
    cells = np.argwhere(np.all(blocks == 255, axis=(1, 3)))
    return dict(space=space, width=width, height=height, blockSize=block,
                sourceToGrid=source_to_grid.tolist(),
                validCells=[dict(row=int(y) + 1, column=int(x) + 1,
                                 x=int(x) * block, y=int(y) * block) for y, x in cells])


def align(db, source, matching_size, row, matching_to_canonical, preview=False):
    canonical_size = row["canonical_w"], row["canonical_h"]
    homography = matching_to_canonical @ resize_transform(source.size, matching_size)
    homography /= np.linalg.norm(homography[2])
    rgba = np.asarray(source.convert("RGBA"))
    source_support = np.float32(rgba[:, :, 3] == 255)
    if preview:
        grid = dwt_grid(db, row, source_support, homography, canonical_size,
                        warp_support(source_support, homography, canonical_size))
        if grid["space"] != "preview":
            return None
        canonical_size = grid["width"], grid["height"]
        homography = np.array(grid["sourceToGrid"])
    valid = warp_support(source_support, homography, canonical_size)
    if not np.any(valid):
        return None

    bgr = cv2.cvtColor(rgba, cv2.COLOR_RGBA2BGR)
    aligned = cv2.warpPerspective(bgr, homography, canonical_size, flags=cv2.INTER_LINEAR)
    aligned[valid == 0] = 0
    x, y, width, height = cv2.boundingRect(valid)
    result = dict(
        alignedImagePng=encode_png(np.dstack((aligned, valid))),
        validMaskPng=encode_png(valid),
        sourceToCanonical=homography.tolist(),
        visibleBounds=dict(x=x, y=y, width=width, height=height),
        validFraction=cv2.countNonZero(valid) / valid.size,
        **correction_at_center(homography, source.size),
    )
    if not preview:
        result["dwtGrid"] = dwt_grid(db, row, source_support, homography, canonical_size, valid)
    return result
