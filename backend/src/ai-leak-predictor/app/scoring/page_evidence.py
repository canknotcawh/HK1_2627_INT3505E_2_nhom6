import re
from collections.abc import Iterable, Sequence
from dataclasses import dataclass
from datetime import datetime, timedelta

# Reader events that carry the pages a reader scrolled into view, e.g. detail "p:3,4,5"
PAGE_VIEW_EVENT = "PAGE_VIEW"
_PAGE_VIEW_PREFIX = "p:"
_MAX_PAGES_PER_EVENT = 200

# A photo is taken while or after reading, never before: reading shortly after the capture time is clock slack
NEAR_CAPTURE_AFTER_MINUTES = 5


@dataclass(frozen=True, slots=True)
class PageEvidenceConfig:
    # Points and thresholds of the evidence that depends on what the image shows (page, capture time)

    viewed_page_points: float = 10.0
    near_capture_points: float = 3.0
    near_capture_minutes: int = 60
    dense_paging_points: float = 3.0
    dense_paging_pages: int = 10
    dense_paging_seconds: int = 60


@dataclass(frozen=True, slots=True)
class RawPageView:
    # A reader was served or scrolled to one page of a book (preview distribution rows)

    user_id: str
    book_id: str
    page_number: int
    viewed_at: datetime


def parse_page_view_detail(detail: str | None) -> list[int]:
    # "p:1,2,5" -> [1, 2, 5]; anything else (OPEN details, free text) -> []
    if not detail:
        return []
    text = detail.strip().lower()
    if not text.startswith(_PAGE_VIEW_PREFIX):
        return []
    pages: list[int] = []
    for part in re.split(r"[,\s]+", text[len(_PAGE_VIEW_PREFIX):]):
        if part.isdigit() and int(part) > 0:
            pages.append(int(part))
        if len(pages) >= _MAX_PAGES_PER_EVENT:
            break
    return pages


def has_viewed_page(views: Iterable[tuple[datetime, int]], page_number: int) -> bool:
    return any(page == page_number for _, page in views)


def has_dense_paging(
    views: Sequence[tuple[datetime, int]],
    min_pages: int,
    window_seconds: int,
) -> bool:
    # True when at least min_pages distinct pages were viewed inside one window_seconds stretch
    if min_pages < 1 or not views:
        return False
    ordered = sorted(views, key=lambda item: item[0])
    window = timedelta(seconds=window_seconds)
    start = 0
    counts: dict[int, int] = {}
    for end, (when, page) in enumerate(ordered):
        counts[page] = counts.get(page, 0) + 1
        while when - ordered[start][0] > window:
            gone = ordered[start][1]
            counts[gone] -= 1
            if counts[gone] == 0:
                del counts[gone]
            start += 1
        if len(counts) >= min_pages:
            return True
    return False


def has_activity_near_capture(
    timestamps: Iterable[datetime],
    captured_at: datetime,
    minutes_before: int,
) -> bool:
    earliest = captured_at - timedelta(minutes=minutes_before)
    latest = captured_at + timedelta(minutes=NEAR_CAPTURE_AFTER_MINUTES)
    return any(earliest <= when <= latest for when in timestamps)
