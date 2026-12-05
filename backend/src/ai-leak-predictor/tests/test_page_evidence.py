from datetime import UTC, datetime, timedelta

import pytest

from app.scoring import RawCanaryEvent, RawPageView, UserProfile, aggregate_user_risks, parse_page_view_detail
from app.scoring.page_evidence import has_activity_near_capture, has_dense_paging

T0 = datetime(2026, 11, 29, 10, 0, 0, tzinfo=UTC)


def _user(uid: str) -> UserProfile:
    return UserProfile(user_id=uid, email=f"{uid}@lms.local", full_name=f"User {uid}")


def _page_event(uid: str, pages: str, minutes: float = 0) -> RawCanaryEvent:
    return RawCanaryEvent(f"t-{uid}", uid, "b1", "B1", T0 + timedelta(minutes=minutes), "PAGE_VIEW", pages)


@pytest.mark.parametrize(
    ("detail", "expected"),
    [
        ("p:1,2,5", [1, 2, 5]),
        ("P:3, 4", [3, 4]),
        ("p:0,-2,x,7", [7]),
        ("12 trang", []),
        ("", []),
        (None, []),
    ],
)
def test_parse_page_view_detail(detail, expected):
    assert parse_page_view_detail(detail) == expected


def test_dense_paging_needs_enough_distinct_pages_inside_the_window():
    views = [(T0 + timedelta(seconds=2 * i), i + 1) for i in range(10)]
    assert has_dense_paging(views, min_pages=10, window_seconds=60)
    assert not has_dense_paging(views, min_pages=11, window_seconds=60)
    # Same pages spread over minutes, or the same page again and again, is ordinary reading
    slow = [(T0 + timedelta(minutes=i), i + 1) for i in range(10)]
    assert not has_dense_paging(slow, min_pages=10, window_seconds=60)
    repeated = [(T0 + timedelta(seconds=i), 1) for i in range(30)]
    assert not has_dense_paging(repeated, min_pages=10, window_seconds=60)


def test_activity_near_capture_looks_back_and_tolerates_a_little_clock_slack():
    captured = T0 + timedelta(hours=1)
    assert has_activity_near_capture([T0 + timedelta(minutes=30)], captured, 60)
    assert has_activity_near_capture([captured + timedelta(minutes=4)], captured, 60)
    assert not has_activity_near_capture([captured + timedelta(minutes=10)], captured, 60)
    assert not has_activity_near_capture([T0 - timedelta(hours=3)], captured, 60)


def test_viewed_page_scores_only_the_reader_who_saw_that_page_and_counts_in_the_ceiling():
    users = {uid: _user(uid) for uid in ("u1", "u2")}
    events = [_page_event("u1", "p:3,4", 1), _page_event("u2", "p:9", 1)]

    result = aggregate_user_risks(users, [], events, [], image_page_number=4)

    by_user = {c.user.user_id: c for c in result.candidates}
    assert by_user["u1"].context_points == {"viewed-page": 10.0}
    assert by_user["u2"].context_points == {}
    assert result.max_raw_score == 69 + 3 + 10 + 3  # dense paging is available too: page-view data exists
    assert ("viewed-page", "chưa nhập trang xuất hiện trong ảnh") not in result.unavailable_evidence
    assert result.image_page_number == 4


def test_page_evidence_stays_off_and_is_reported_when_its_input_is_missing():
    users = {"u1": _user("u1")}

    # No page-view data at all, no page, no capture time
    result = aggregate_user_risks(
        users, [], [RawCanaryEvent("t1", "u1", "b1", "B1", T0, "SUSPICIOUS", "copy")], []
    )
    assert result.max_raw_score == 72.0
    assert dict(result.unavailable_evidence) == {
        "viewed-page": "chưa nhập trang xuất hiện trong ảnh",
        "near-capture-time": "chưa nhập thời điểm ảnh",
        "dense-paging": "chưa có dữ liệu xem trang của bản đọc",
    }

    # A page was given but nothing recorded which pages anyone viewed
    with_page = aggregate_user_risks(
        users, [], [RawCanaryEvent("t1", "u1", "b1", "B1", T0, "SUSPICIOUS", "copy")], [], image_page_number=5
    )
    assert dict(with_page.unavailable_evidence)["viewed-page"] == "chưa có dữ liệu xem trang của bản đọc"
    assert with_page.max_raw_score == 72.0


def test_near_capture_time_scores_recent_readers_and_adds_to_the_ceiling():
    users = {uid: _user(uid) for uid in ("u1", "u2")}
    captured = T0 + timedelta(hours=2)
    events = [
        RawCanaryEvent("t1", "u1", "b1", "B1", captured - timedelta(minutes=20), "OPEN", "10 trang"),
        RawCanaryEvent("t2", "u2", "b1", "B1", T0, "OPEN", "10 trang"),
    ]

    result = aggregate_user_risks(users, [], events, [], captured_at=captured)

    by_user = {c.user.user_id: c for c in result.candidates}
    assert by_user["u1"].context_points == {"near-capture-time": 3.0}
    assert by_user["u2"].context_points == {}
    assert result.max_raw_score == 72.0 + 3.0
    assert "near-capture-time" not in dict(result.unavailable_evidence)


def test_dense_paging_from_preview_distribution_rows():
    users = {"u1": _user("u1")}
    views = [RawPageView("u1", "b1", page, T0 + timedelta(seconds=page)) for page in range(1, 13)]
    events = [RawCanaryEvent("t1", "u1", "b1", "B1", T0, "OPEN", "12 trang")]

    result = aggregate_user_risks(users, [], events, [], page_views=views)

    assert result.candidates[0].context_points == {"dense-paging": 3.0}


def test_canary_match_viewed_page_and_near_capture_stack_into_one_honest_score():
    users = {"u1": _user("u1")}
    captured = T0 + timedelta(minutes=10)

    result = aggregate_user_risks(
        users,
        [],
        [_page_event("u1", "p:7", 1)],
        [],
        pinned_user_ids=["u1"],
        canary_match_points=40.0,
        image_page_number=7,
        captured_at=captured,
    )

    candidate = result.candidates[0]
    assert candidate.context_points == {"canary-match": 40.0, "viewed-page": 10.0, "near-capture-time": 3.0}
    assert candidate.raw_score == 53.0
    assert result.max_raw_score == 69 + 3 + 40 + 10 + 3 + 3
