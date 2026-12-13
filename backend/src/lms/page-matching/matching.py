from collections import Counter
from dataclasses import dataclass
from functools import lru_cache
from time import monotonic
import logging
import os

import cv2
import numpy as np
from PIL import Image

from index_pdf import ROOT, sift, tokens

RETRIEVAL_TOP_K = max(1, int(os.getenv("PAGE_MATCHING_RETRIEVAL_TOP_K", "20")))
SIFT_TOP_K = max(1, int(os.getenv("PAGE_MATCHING_SIFT_TOP_K", "5")))
LIGHTGLUE_TOP_K = max(1, int(os.getenv("PAGE_MATCHING_LIGHTGLUE_TOP_K", "3")))
OCR_SEARCH_SIZE = max(32, int(os.getenv("PAGE_MATCHING_OCR_SIZE", "1280")))
VISUAL_DESCRIPTOR_LIMIT = 196_608
LOG = logging.getLogger(__name__)


class MatchTimeout(TimeoutError):
    pass


@lru_cache(maxsize=32)
def canonical_features(path, stamp, dimensions, version):
    with np.load(path, allow_pickle=False) as features:
        return features["coordinates"], features["descriptors"]


@dataclass(frozen=True)
class Evidence:
    method: str
    inliers: int
    ratio: float
    error: float
    query_coverage: float
    page_coverage: float
    query_cells: int
    page_cells: int
    projection: tuple = ()
    homography: np.ndarray | None = None

    def passes(self, margin=1.0):
        minimum = 24 if self.method == "sift" else 32
        return (
            self.inliers >= minimum * margin
            and self.ratio >= 0.45 * margin
            and self.error <= 2.5 / margin
            and self.query_coverage >= 0.035 * margin
            and self.page_coverage >= 0.015 * margin
            and min(self.query_cells, self.page_cells) >= 4
        )


def distribution(points, size):
    width, height = size
    coverage = cv2.contourArea(cv2.convexHull(points)) / (width * height)
    grid = np.floor(points / np.array(size) * 4).clip(0, 3)
    return coverage, len(np.unique(grid, axis=0))


def verify(source, target, query_size, page_size, method):
    if len(source) < 4:
        return None
    matrix, mask = cv2.findHomography(source, target, cv2.RANSAC, 4.0)
    if matrix is None or mask is None or not np.isfinite(matrix).all():
        return None
    keep = mask.ravel().astype(bool)
    if keep.sum() < 4:
        return None

    w, h = query_size
    corners = np.float32([[0, 0], [w, 0], [w, h], [0, h]])
    denominators = corners @ matrix[2, :2] + matrix[2, 2]
    if not (np.all(denominators > 1e-6) or np.all(denominators < -1e-6)):
        return None
    projected = cv2.perspectiveTransform(corners[None], matrix)[0]
    if not np.isfinite(projected).all() or not cv2.isContourConvex(projected):
        return None
    area_ratio = cv2.contourArea(projected, oriented=True) / (page_size[0] * page_size[1])
    if not 0.02 <= area_ratio <= 25:
        return None

    source_inliers = source[keep]
    target_inliers = target[keep]
    reprojection = cv2.perspectiveTransform(source_inliers[None], matrix)[0]
    error = np.median(np.linalg.norm(reprojection - target_inliers, axis=1))
    query_coverage, query_cells = distribution(source_inliers, query_size)
    page_coverage, page_cells = distribution(target_inliers, page_size)
    return Evidence(method, int(keep.sum()), float(keep.mean()), float(error),
                    query_coverage, page_coverage, query_cells, page_cells,
                    tuple(map(tuple, projected / np.asarray(page_size))), matrix)


def corroborates_sparse_page(sift_result, deep_result):
    if sift_result is None or deep_result is None:
        return False
    for result, minimum, ratio, error in (
        (sift_result, 90, 0.8, 1.25),
        (deep_result, 55, 0.6, 2.0),
    ):
        if not (result.inliers >= minimum and result.ratio >= ratio and result.error <= error
                and min(result.query_coverage, result.page_coverage) >= 0.045
                and min(result.query_cells, result.page_cells) >= 2 and result.projection):
            return False
    offsets = np.asarray(sift_result.projection) - np.asarray(deep_result.projection)
    return np.linalg.norm(offsets, axis=1).max() <= 0.08


def sift_pairs(query, reverse_matcher, row):
    query_xy, query_descriptors = query
    path = ROOT / row["sift_feature_path"]
    page_xy, page_descriptors = canonical_features(
        path, path.stat().st_mtime_ns, (row["canonical_w"], row["canonical_h"]), "sift-3000-v1")
    if len(query_descriptors) < 2 or len(page_descriptors) < 2:
        return query_xy[:0], page_xy[:0]

    matcher = cv2.FlannBasedMatcher(dict(algorithm=1, trees=4), dict(checks=48))
    reverse = {pair[0].queryIdx: pair[0].trainIdx
               for pair in reverse_matcher.knnMatch(page_descriptors, k=1) if pair}
    good = [first for first, second in matcher.knnMatch(query_descriptors, page_descriptors, k=2)
            if first.distance < 0.75 * second.distance and reverse.get(first.trainIdx) == first.queryIdx]
    return query_xy[[m.queryIdx for m in good]], page_xy[[m.trainIdx for m in good]]


@lru_cache(maxsize=1)
def visual_index(page_features):
    matcher = cv2.FlannBasedMatcher(dict(algorithm=1, trees=4), dict(checks=64))
    pages = []
    descriptor_count = 0
    samples_per_page = min(384, VISUAL_DESCRIPTOR_LIMIT // max(1, len(page_features)))
    if samples_per_page == 0:
        return matcher, pages, descriptor_count
    for page, path, _stamp in page_features:
        with np.load(ROOT / path, allow_pickle=False) as features:
            descriptors = features["descriptors"]
        if not len(descriptors):
            continue
        sample = np.linspace(0, len(descriptors) - 1, min(samples_per_page, len(descriptors)), dtype=int)
        matcher.add([descriptors[sample]])
        descriptor_count += len(sample)
        pages.append(page)
    if pages:
        matcher.train()
    return matcher, pages, descriptor_count


def visual_candidates(pages, descriptors):
    if not len(descriptors):
        return []
    matcher, indexed_pages, count = visual_index(tuple(
        (page, row["sift_feature_path"], (ROOT / row["sift_feature_path"]).stat().st_mtime_ns)
        for page, row in pages.items()
    ))
    if count == 0:
        return []
    votes = Counter()
    for neighbors in matcher.knnMatch(descriptors, k=min(count, 4)):
        for page in {indexed_pages[match.imgIdx] for match in neighbors if match.distance <= 300}:
            votes[page] += 1
    return [page for page, votes in votes.most_common(RETRIEVAL_TOP_K) if votes >= 4]


def text_candidates(db, lines, document=None):
    terms = Counter(token for line in lines for token in tokens(line) if 2 <= len(token) <= 50)
    if len(terms) < 4:
        return []
    query = " | ".join(term for term, _ in terms.most_common(48))
    return [key(row) for row in db.execute("""
        SELECT document_id, page_number
        FROM page_matching_page CROSS JOIN to_tsquery('simple', %s) AS search(query)
        WHERE search_vector @@ query AND (%s::text IS NULL OR document_id=%s)
        ORDER BY ts_rank_cd(search_vector, query, 32) DESC, document_id, page_number
        LIMIT %s
    """, (query, document, document, RETRIEVAL_TOP_K))]


def key(row):
    return row["document_id"], row["page_number"]


def select(evidence):
    winners = [page for page, item in evidence.items() if item.passes()]
    if not winners:
        return "no_match", None
    if len(winners) > 1:
        return "ambiguous", None
    winner = winners[0]
    best = evidence[winner]
    for page, item in evidence.items():
        if page == winner or not item.passes(0.8):
            continue
        if item.method != best.method or item.inliers >= best.inliers * 0.75:
            return "ambiguous", None
    return "matched", winner


class Models:
    def __init__(self):
        self.ocr = self.matcher = None

    def load_ocr(self):
        if self.ocr is not None:
            return False
        from paddleocr import PaddleOCR
        self.ocr = PaddleOCR(device="cpu",
                             text_detection_model_name="PP-OCRv5_mobile_det",
                             text_recognition_model_name="latin_PP-OCRv5_mobile_rec",
                             use_doc_orientation_classify=False, use_doc_unwarping=False,
                             use_textline_orientation=True, enable_mkldnn=False, cpu_threads=2)
        return True

    def load_lightglue(self):
        if self.matcher is not None:
            return False
        import torch
        from transformers import AutoImageProcessor, AutoModelForKeypointMatching
        torch.set_num_threads(2)
        self.torch = torch
        model_id = "ETH-CVG/lightglue_superpoint"
        try:
            self.processor = AutoImageProcessor.from_pretrained(model_id, local_files_only=True)
            self.matcher = AutoModelForKeypointMatching.from_pretrained(model_id, local_files_only=True).eval()
        except OSError:
            self.processor = AutoImageProcessor.from_pretrained(model_id)
            self.matcher = AutoModelForKeypointMatching.from_pretrained(model_id).eval()
        return True

    def read_text(self, image):
        results = self.ocr.predict(cv2.cvtColor(np.asarray(image), cv2.COLOR_RGB2BGR))
        return [line for result in results
                for line, score in zip(result["rec_texts"], result["rec_scores"])
                if score >= 0.65]

    def deep_pairs(self, image, row):
        with Image.open(ROOT / row["canonical_image_path"]) as page:
            rgb = page.convert("RGB")
        inputs = self.processor([image, rgb], return_tensors="pt")
        with self.torch.inference_mode():
            output = self.matcher(**inputs)
        sizes = [[(image.height, image.width), (rgb.height, rgb.width)]]
        matches = self.processor.post_process_keypoint_matching(output, sizes, threshold=0.2)[0]
        return matches["keypoints0"].numpy().astype(np.float32), matches["keypoints1"].numpy().astype(np.float32)


def identify(db, image, models, *, alignment_source=None, preview=False, selection=None,
             report=lambda *_args, **_metrics: None, deadline=None):
    deadline = deadline if deadline is not None else monotonic() + 100

    def begin(stage):
        report(stage)
        if monotonic() >= deadline:
            raise MatchTimeout(stage)
        return monotonic()

    started = begin("INDEX_METADATA")
    document = selection[0] if selection else None
    selection = selection if selection and selection[1] is not None else None
    where = "WHERE document_id = %s" if document else ""
    if selection:
        where += " AND page_number = %s"
    pages = {key(row): row for row in db.execute("""
        SELECT document_id, page_number, canonical_w, canonical_h, block_size, canonical_image_path,
               sift_feature_path, doc.display_name FROM page_matching_page page
        JOIN page_matching_document doc USING (document_id)
    """ + where + " ORDER BY document_id, page_number", selection or ((document,) if document else ()))}
    report("INDEX_METADATA", started, indexed=len(pages), manual=selection is not None)
    if not pages:
        return {"status": "invalid_selection" if selection else "empty_index"}

    candidates = []
    if not selection:
        ocr_image = image
        if max(image.size) > OCR_SEARCH_SIZE:
            ocr_image = image.copy()
            ocr_image.thumbnail((OCR_SEARCH_SIZE, OCR_SEARCH_SIZE), Image.Resampling.LANCZOS)
        try:
            started = begin("OCR_INIT")
            cold = models.load_ocr()
            report("OCR_INIT", started, cold=bool(cold))
            started = begin("OCR")
            lines = models.read_text(ocr_image)
        except MatchTimeout:
            raise
        except Exception as error:
            LOG.warning("OCR failed (%s)", type(error).__name__)
            lines, cold = [], None
        report("OCR", started, cold=cold, size=ocr_image.size, tokens=sum(len(tokens(line)) for line in lines),
               characters=sum(map(len, lines)))
        started = begin("TEXT_RETRIEVAL")
        candidates = text_candidates(db, lines, document)
        report("TEXT_RETRIEVAL", started, candidates=len(candidates))
    started = begin("SIFT_EXTRACTION")
    query = sift(cv2.cvtColor(np.asarray(image), cv2.COLOR_RGB2GRAY))
    reverse_matcher = cv2.FlannBasedMatcher(dict(algorithm=1, trees=4), dict(checks=48))
    if len(query[1]) >= 2:
        reverse_matcher.add([query[1]])
        reverse_matcher.train()
    report("SIFT_EXTRACTION", started, keypoints=len(query[0]))
    started = begin("CANDIDATE_RETRIEVAL")
    visual_hits = visual_index.cache_info().hits
    visual = [] if selection else visual_candidates(pages, query[1])
    fusion = Counter()
    for retrieved in (candidates, visual):
        for rank, page in enumerate(retrieved):
            if page in pages:
                fusion[page] += 1 / (60 + rank)
    shortlist = list(pages) if selection else [page for page, _ in fusion.most_common(RETRIEVAL_TOP_K)]
    report("CANDIDATE_RETRIEVAL", started, indexed=len(pages), candidates=len(shortlist),
           shortlist=shortlist, cacheHit=visual_index.cache_info().hits > visual_hits)
    started = begin("SIFT_MATCHING")
    feature_hits = canonical_features.cache_info().hits
    pairs = {}
    for page in shortlist:
        if monotonic() >= deadline:
            raise MatchTimeout("SIFT_MATCHING")
        pairs[page] = sift_pairs(query, reverse_matcher, pages[page])
    report("SIFT_MATCHING", started, checked=len(pairs), cacheHits=canonical_features.cache_info().hits - feature_hits)
    sift_evidence = {}
    ranked = sorted(shortlist, key=lambda page: len(pairs[page][0]), reverse=True)
    started = begin("SIFT_GEOMETRY")
    for page in ranked[:SIFT_TOP_K]:
        row = pages[page]
        if monotonic() >= deadline:
            raise MatchTimeout("SIFT_GEOMETRY")
        source, target = pairs[page]
        result = verify(source, target, image.size, (row["canonical_w"], row["canonical_h"]), "sift")
        if result is not None:
            sift_evidence[page] = result
    report("SIFT_GEOMETRY", started, checked=min(SIFT_TOP_K, len(ranked)),
           inliers=max((item.inliers for item in sift_evidence.values()), default=0))

    evidence = sift_evidence.copy()
    initial_status, _ = select(evidence)
    corroborated = set()
    if initial_status == "no_match" and ranked:
        started = begin("LIGHTGLUE_INIT")
        cold = models.load_lightglue()
        report("LIGHTGLUE_INIT", started, cold=bool(cold))
        started = begin("LIGHTGLUE")
        deep_pages = sorted(ranked[:SIFT_TOP_K], key=lambda page: (
            sift_evidence[page].inliers if page in sift_evidence else 0), reverse=True)[:LIGHTGLUE_TOP_K]
        checked = 0
        for page in deep_pages:
            current = evidence.get(page)
            if monotonic() >= deadline:
                raise MatchTimeout("LIGHTGLUE")
            row = pages[page]
            source, target = models.deep_pairs(image, row)
            result = verify(source, target, image.size, (row["canonical_w"], row["canonical_h"]), "lightglue")
            checked += 1
            if corroborates_sparse_page(current, result):
                corroborated.add(page)
            if result is not None and (result.passes(0.8) or current is None):
                evidence[page] = result
            if select(evidence)[0] == "ambiguous":
                break
        report("LIGHTGLUE", started, checked=checked)

    status, page = select(evidence)
    if len(corroborated) > 1 or status == "matched" and corroborated - {page}:
        return {"status": "ambiguous"}
    if status == "no_match" and corroborated:
        page = next(iter(corroborated))
        if any(other != page and item.passes(0.8) for other, item in evidence.items()):
            return {"status": "ambiguous"}
        status = "matched"
    if page is None:
        return {"status": "alignment_failed" if selection else status}
    result = dict(status=status, documentId=page[0], pageNumber=page[1],
                  documentName=pages[page]["display_name"],
                  method="sift+lightglue" if page in corroborated else evidence[page].method)
    if alignment_source is not None:
        started = begin("ALIGNMENT")
        verified = sift_evidence.get(page)
        result["alignment"] = None
        if preview and page not in corroborated and (verified is None or not verified.passes()):
            verified = evidence[page]
        if verified is not None and (verified.passes() or page in corroborated):
            from alignment import align
            if preview:
                result["alignment"] = align(db, alignment_source, image.size, pages[page],
                                            verified.homography, preview=True)
                if result["alignment"] is not None:
                    result["alignment"]["medianError"] = verified.error
                    result["alignment"]["inlierRatio"] = verified.ratio
            else:
                result["alignment"] = align(db, alignment_source, image.size, pages[page], verified.homography)
        report("ALIGNMENT", started, inliers=verified.inliers if verified else None,
               inlierRatio=verified.ratio if verified else None, reprojectionError=verified.error if verified else None,
               coverage=result["alignment"]["validFraction"] if result["alignment"] else None)
    return result
