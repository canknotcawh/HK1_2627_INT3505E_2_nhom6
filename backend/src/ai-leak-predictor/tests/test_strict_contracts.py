"""Stricter boundary and negative-path tests for the AI leak predictor."""
import json
from datetime import UTC, datetime, timedelta
from types import SimpleNamespace
from typing import Any
from uuid import UUID

import pytest
from fastapi.testclient import TestClient

from app.ai import GeminiLeakAnalyzer
from app.ai.gemini_client import _ip_label, restore_user_aliases
from app.ai.watermark_reader import parse_watermark_output
from app.config import ACTION_GROUPS, DEFAULT_GROUP_CAPS, DEFAULT_GROUP_WEIGHTS, Settings
from app.db import LeakEventRepository
from app.main import create_app
from app.scoring import (
    RawCanaryEvent,
    RawPageView,
    RawSecurityEvent,
    TokenWindow,
    UserProfile,
    aggregate_user_risks,
    build_evidence,
)
from app.scoring.page_evidence import has_activity_near_capture, has_dense_paging, parse_page_view_detail
from app.scoring.risk import count_events, weigh_counts

T0 = datetime(2026, 11, 29, 10, 0, 0, tzinfo=UTC)
INTERNAL_KEY = "strict-internal-key"


def _user(uid: str) -> UserProfile:
    return UserProfile(user_id=uid, email=f"{uid}@lms.local", full_name=f"User {uid}")


def _token(uid: str, token_id: str = "tok-1", book_id: str = "book-1",
           issued: datetime = T0, duration: timedelta = timedelta(minutes=30)) -> TokenWindow:
    return TokenWindow(token_id, uid, book_id, "Book", issued, issued + duration)


# ---------------------------------------------------------------- watermark parser

def test_parse_watermark_normalizes_before_dedup_and_caps_each_field():
    payload = {
        "emails": ["A@B.CO", "a@b.co", "x@y.org", "b@c.io", "c@d.io", "d@e.io", "e@f.io", "f@g.io"],
        "cnr_codes": ["CNR-AB", "ab", "cnr_ab", "A", "A" * 13, "ok_1"],
        "datetimes": ["  05/12/2026  ", "x" * 40, "y" * 41, 7, None, " "],
    }

    out = parse_watermark_output(json.dumps(payload))

    assert out["emails"] == [
        "a@b.co", "x@y.org", "b@c.io", "c@d.io", "d@e.io", "e@f.io",
    ]
    assert out["cnr_codes"] == ["AB", "ab", "ok_1"]
    assert out["datetimes"] == ["05/12/2026", "x" * 40]


def test_parse_watermark_email_and_code_length_boundaries():
    local_64 = "a" * 64 + "@lms.local"
    local_65 = "a" * 65 + "@lms.local"
    payload = {
        "emails": [local_64, local_65, "a@b.c", "a@b.co"],
        "cnr_codes": ["AB", "CD" * 6, "X", "Y" * 13],
        "datetimes": ["", "z"],
    }

    out = parse_watermark_output(json.dumps(payload))

    assert out["emails"] == [local_64, "a@b.co"]
    assert out["cnr_codes"] == ["AB", "CD" * 6]
    assert out["datetimes"] == ["z"]


@pytest.mark.parametrize(
    "payload",
    [
        {"emails": "a@b.co", "cnr_codes": {"code": "ab"}, "datetimes": None},
        {},
    ],
)
def test_parse_watermark_wrong_field_types_return_empty_lists(payload):
    out = parse_watermark_output(json.dumps(payload))
    assert out == {"emails": [], "cnr_codes": [], "datetimes": []}


# ---------------------------------------------------------------- settings

def test_settings_reject_band_unknown_negative_or_zero_cap_overrides():
    with pytest.raises(ValueError):
        Settings(_env_file=None, score_band_high=10.0)
    with pytest.raises(ValueError):
        Settings(_env_file=None, score_band_critical=25.0)
    with pytest.raises(ValueError):
        Settings(_env_file=None, action_weights={"typo": 1.0})
    with pytest.raises(ValueError):
        Settings(_env_file=None, action_caps={"typo": 1})
    with pytest.raises(ValueError):
        Settings(_env_file=None, action_weights={"copy": -0.01})
    with pytest.raises(ValueError):
        Settings(_env_file=None, action_caps={"copy": 0})


def test_settings_reject_zero_score_ceiling():
    with pytest.raises(ValueError):
        Settings(
            _env_file=None,
            action_weights={group: 0.0 for group in ACTION_GROUPS},
            context_multi_ip_points=0.0,
        )


def test_settings_database_url_escapes_credentials():
    settings = Settings(
        _env_file=None,
        db_user="u@x",
        db_password="p:a/s s",
        db_host="db",
        db_port=5433,
        db_name="lms",
    )
    assert settings.database_url == "postgresql://u%40x:p%3Aa%2Fs+s@db:5433/lms"


# ---------------------------------------------------------------- page evidence

def test_parse_page_view_detail_caps_200_and_ignores_bad_numbers():
    assert parse_page_view_detail("p:" + ",".join(str(i) for i in range(1, 251))) == list(range(1, 201))
    assert parse_page_view_detail("p:1.5,2e1,0x10,2") == [2]


def test_activity_near_capture_includes_exact_edges_and_excludes_just_outside():
    captured = T0 + timedelta(hours=1)
    assert has_activity_near_capture([captured - timedelta(minutes=60)], captured, 60)
    assert not has_activity_near_capture([captured - timedelta(minutes=60, microseconds=1)], captured, 60)
    assert has_activity_near_capture([captured + timedelta(minutes=5)], captured, 60)
    assert not has_activity_near_capture([captured + timedelta(minutes=5, microseconds=1)], captured, 60)
    assert not has_activity_near_capture([], captured, 60)


def test_dense_paging_window_edges_unsorted_input_and_min_pages():
    views = [(T0 + timedelta(seconds=i), i + 1) for i in range(9)] + [(T0 + timedelta(seconds=60), 10)]
    assert has_dense_paging(views, min_pages=10, window_seconds=60)
    assert has_dense_paging(list(reversed(views)), min_pages=10, window_seconds=60)
    assert not has_dense_paging(
        [(T0 + timedelta(seconds=i), i + 1) for i in range(9)] + [(T0 + timedelta(seconds=60, microseconds=1), 10)],
        min_pages=10,
        window_seconds=60,
    )
    assert has_dense_paging([(T0, 1), (T0, 2)], min_pages=2, window_seconds=0)


# ---------------------------------------------------------------- risk scoring

def test_count_events_with_zero_dedup_and_exact_blur_window():
    assert count_events([(0.0, "copy"), (0.0, "copy"), (0.0, "right-click")], dedup_seconds=0.0) == {
        "copy": 2, "right-click": 1,
    }
    assert count_events([(0.0, "screenshot"), (5.0, "blur"), (15.0, "blur")], dedup_seconds=0.0) == {
        "screenshot": 1, "blur": 1,
    }
    assert count_events([(0.0, "screenshot"), (5.000001, "blur")], dedup_seconds=0.0) == {
        "screenshot": 1, "blur": 1,
    }


def test_weigh_counts_ignores_non_positive_counts_and_uses_default_caps():
    empty = weigh_counts({"copy": 0, "print": -3, "unknown": 5})
    assert (empty.raw_counts, empty.capped_counts, empty.breakdown, empty.score) == ({}, {}, {}, 0.0)

    saturated = weigh_counts({group: 999 for group in DEFAULT_GROUP_WEIGHTS})
    assert saturated.capped_counts == DEFAULT_GROUP_CAPS
    assert saturated.score == pytest.approx(
        sum(DEFAULT_GROUP_WEIGHTS[group] * DEFAULT_GROUP_CAPS[group] for group in DEFAULT_GROUP_WEIGHTS)
    )

    zero_weight = weigh_counts({"copy": 2}, weights={"copy": 0.0})
    assert zero_weight.raw_counts == {"copy": 2}
    assert zero_weight.breakdown == {"copy": 0.0}
    assert zero_weight.score == 0.0


# ---------------------------------------------------------------- sessionizer boundaries

def test_security_events_on_token_endpoints_attach_and_one_after_expiry_starts_gap_session():
    users = {"u1": _user("u1")}
    tokens = [_token("u1", issued=T0, duration=timedelta(minutes=10))]
    security = [
        RawSecurityEvent("s1", "u1", T0, "DEVTOOLS_DETECTED", "Debugger"),
        RawSecurityEvent("s2", "u1", T0 + timedelta(minutes=10), "SCREENSHOT_ATTEMPT", "PrintScreen"),
        RawSecurityEvent("s3", "u1", T0 + timedelta(minutes=10, seconds=1), "PRINT_ATTEMPT", "Browser print"),
    ]

    result = aggregate_user_risks(users, tokens, [], security)

    candidate = result.candidates[0]
    assert [session.session_id for session in candidate.sessions] == ["token:tok-1", "gap:u1:1"]
    assert candidate.sessions[0].raw_counts == {"devtools": 1, "screenshot": 1}
    assert candidate.sessions[1].raw_counts == {"print": 1}
    assert candidate.raw_score == 12.0


def test_overlapping_tokens_use_the_most_recently_issued_active_token():
    users = {"u1": _user("u1")}
    tokens = [
        _token("u1", "t1", issued=T0, duration=timedelta(minutes=60)),
        _token("u1", "t2", issued=T0 + timedelta(minutes=10), duration=timedelta(minutes=60)),
    ]
    security = [
        RawSecurityEvent("s1", "u1", T0 + timedelta(minutes=5), "DEVTOOLS_DETECTED", "Debugger"),
        RawSecurityEvent("s2", "u1", T0 + timedelta(minutes=15), "PRINT_ATTEMPT", "Print"),
        RawSecurityEvent("s3", "u1", T0 + timedelta(minutes=65), "SCREENSHOT_ATTEMPT", "PrintScreen"),
    ]

    result = aggregate_user_risks(users, tokens, [], security)

    sessions = {session.session_id: session.raw_counts for session in result.candidates[0].sessions}
    assert sessions == {
        "token:t1": {"devtools": 1},
        "token:t2": {"print": 1, "screenshot": 1},
    }


def test_gap_session_splits_only_when_gap_is_strictly_larger_than_limit():
    users = {"u1": _user("u1")}
    at_limit = [
        RawSecurityEvent("s1", "u1", T0, "DEVTOOLS_DETECTED", "Debugger"),
        RawSecurityEvent("s2", "u1", T0 + timedelta(minutes=30), "PRINT_ATTEMPT", "Print"),
    ]
    past_limit = [
        RawSecurityEvent("s1", "u1", T0, "DEVTOOLS_DETECTED", "Debugger"),
        RawSecurityEvent("s2", "u1", T0 + timedelta(minutes=30, seconds=1), "PRINT_ATTEMPT", "Print"),
    ]

    assert aggregate_user_risks(users, [], [], at_limit, session_gap_minutes=30).candidates[0].suspicious_session_count == 1
    assert aggregate_user_risks(users, [], [], past_limit, session_gap_minutes=30).candidates[0].suspicious_session_count == 2


def test_conflict_margin_boundary_decides_conflict_versus_review():
    users = {"u1": _user("u1"), "u2": _user("u2")}
    events = [
        RawCanaryEvent("t1", "u1", "b1", "B1", T0, "SUSPICIOUS", "copy"),
        RawCanaryEvent("t2", "u2", "b1", "B1", T0, "SUSPICIOUS", "copy"),
        RawCanaryEvent("t2", "u2", "b1", "B1", T0 + timedelta(seconds=10), "SUSPICIOUS", "print-shortcut"),
    ]
    common = dict(
        weights={"copy": 1.0, "print": 3.0},
        caps={"copy": 1, "print": 1},
        multi_ip_points=0.0,
        pinned_user_ids=["u1"],
    )

    at_margin = aggregate_user_risks(users, [], events, [], conflict_margin=75.0, **common)
    above_margin = aggregate_user_risks(users, [], events, [], conflict_margin=75.1, **common)

    assert at_margin.consistency == "conflict"
    assert above_margin.consistency == "review"
    assert at_margin.candidates[0].conflict_flag == "outscored_by_others"
    assert at_margin.candidates[1].conflict_flag == "outscores_canary"


def test_book_filter_drops_other_book_page_views_tokens_and_events():
    users = {"u1": _user("u1"), "u2": _user("u2")}
    tokens = [
        _token("u1", "t1", book_id="book-1"),
        _token("u2", "t2", book_id="book-2"),
    ]
    views = [
        RawPageView("u1", "book-1", 1, T0),
        RawPageView("u1", "book-2", 2, T0),
        RawPageView("u2", "book-2", 3, T0),
        RawPageView("u1", None, 4, T0),  # type: ignore[arg-type]
    ]
    events = [
        RawCanaryEvent("t1", "u1", "book-1", "B1", T0, "SUSPICIOUS", "copy"),
        RawCanaryEvent("t2", "u2", "book-2", "B2", T0, "SUSPICIOUS", "print-shortcut"),
    ]
    security = [
        RawSecurityEvent("s1", "u1", T0, "DEVTOOLS_DETECTED", "Debugger", book_id="book-1"),
        RawSecurityEvent("s2", "u1", T0, "SCREENSHOT_ATTEMPT", "PrintScreen", book_id="book-2"),
    ]

    result = aggregate_user_risks(
        users, tokens, events, security, book_id="book-1", image_page_number=2,
    )

    assert [c.user.user_id for c in result.candidates] == ["u1"]
    candidate = result.candidates[0]
    assert candidate.raw_score == 6.0  # copy 2 + devtools 4; global book-2 event dropped
    assert candidate.context_points == {}  # only page 2 belongs to book-1 and u1 did not view it there


def test_build_evidence_strength_threshold_and_sum_invariant():
    from app.scoring import UserRiskCandidate

    candidate = UserRiskCandidate(
        user=_user("u1"),
        total_score=10.0,
        raw_score=20.0,
        context_points={"canary-match": 0.0, "multi-ip": 3.0, "viewed-page": 10.0},
        max_session_score=4.0,
        suspicious_session_count=1,
        breakdown={"devtools": 4.0, "print": 3.0, "custom-group": 0.0},
        raw_counts={"devtools": 1, "print": 1, "custom-group": 2},
        capped_counts={"devtools": 1, "print": 1, "custom-group": 0},
        focus_lost_count=0,
        ip_addresses=("10.0.0.1", "10.0.0.2"),
        book_ids=("book-1",),
        book_titles=("Book",),
        sessions=(),
    )

    items = build_evidence(candidate)

    assert all(item["kind"] != "canary-match" for item in items)
    by_label = {item["label"]: item for item in items}
    assert by_label["Mở DevTools"]["strength"] == "medium"
    assert by_label["In / lưu PDF"]["strength"] == "weak"
    assert by_label["custom-group"]["group"] == "custom-group"
    assert by_label["Đã xem đúng trang xuất hiện trong ảnh"]["points"] == 10.0
    assert sum(item["points"] for item in items) == pytest.approx(candidate.raw_score)


# ---------------------------------------------------------------- gemini helper boundaries

@pytest.mark.parametrize(
    ("index", "expected"),
    [(0, "IP-A"), (25, "IP-Z"), (26, "IP-AA"), (702, "IP-AAA")],
)
def test_ip_label_rolls_over_base26(index, expected):
    assert _ip_label(index) == expected


def test_restore_user_aliases_respects_word_boundaries_and_unknown_aliases():
    by_alias = {
        "U1": SimpleNamespace(user=SimpleNamespace(email="one@lms.local")),
        "U2": SimpleNamespace(user=SimpleNamespace(email="two@lms.local")),
        "U10": SimpleNamespace(user=SimpleNamespace(email="ten@lms.local")),
    }
    text = "U1, U10, U2. U1x xU1 U-1 U01 u1"

    assert restore_user_aliases(text, by_alias) == (
        "one@lms.local, ten@lms.local, two@lms.local. U1x xU1 U-1 U01 u1"
    )


# ---------------------------------------------------------------- API strict contracts

class _FakeCursor:
    def __init__(self, responses: list[list[tuple[Any, ...]]]) -> None:
        self._responses = list(responses)

    def execute(self, query: str, params: dict[str, Any]) -> None:
        return None

    def fetchall(self) -> list[tuple[Any, ...]]:
        return self._responses.pop(0)

    def __enter__(self) -> "_FakeCursor":
        return self

    def __exit__(self, exc_type: Any, exc: Any, tb: Any) -> None:
        return None


class _FakeConnection:
    def __init__(self, responses: list[list[tuple[Any, ...]]]) -> None:
        self._responses = responses

    def cursor(self) -> _FakeCursor:
        return _FakeCursor(self._responses)

    def __enter__(self) -> "_FakeConnection":
        return self

    def __exit__(self, exc_type: Any, exc: Any, tb: Any) -> None:
        return None


def _api_client(settings: Settings, rows: list[list[tuple[Any, ...]]] | None = None,
                headers: dict[str, str] | None = None) -> TestClient:
    if rows is None:
        rows = [[] for _ in range(8)]
    repo = LeakEventRepository(connection_factory=lambda: _FakeConnection(rows))
    return TestClient(
        create_app(settings=settings, repository=repo, analyzer=GeminiLeakAnalyzer(settings)),
        headers=headers or {},
    )


def test_watermark_endpoint_requires_trimmed_internal_key():
    settings = Settings(_env_file=None, internal_api_key=f"  {INTERNAL_KEY}  ", gemini_api_key="")
    client = _api_client(settings)

    assert client.post("/api/v1/watermark-readings", content=b"x", headers={"Content-Type": "image/png"}).status_code == 401
    assert client.post(
        "/api/v1/watermark-readings", content=b"x",
        headers={"Content-Type": "image/png", "X-Internal-Api-Key": "wrong"},
    ).status_code == 401
    # Correct key with surrounding spaces passes auth and then fails closed on missing Gemini key.
    assert client.post(
        "/api/v1/watermark-readings", content=b"x",
        headers={"Content-Type": "image/png", "X-Internal-Api-Key": f" {INTERNAL_KEY} "},
    ).status_code == 503


def test_watermark_endpoint_validates_mime_and_body_size_before_calling_model():
    settings = Settings(_env_file=None, internal_api_key=INTERNAL_KEY, gemini_api_key="")
    auth = {"X-Internal-Api-Key": INTERNAL_KEY}
    client = _api_client(settings)

    assert client.post("/api/v1/watermark-readings", content=b"x", headers={**auth, "Content-Type": "image/gif"}).status_code == 415
    assert client.post("/api/v1/watermark-readings", content=b"x", headers={**auth, "Content-Type": "application/json"}).status_code == 415
    assert client.post("/api/v1/watermark-readings", content=b"", headers={**auth, "Content-Type": "image/png"}).status_code == 413
    oversized = b"x" * (10 * 1024 * 1024 + 1)
    assert client.post("/api/v1/watermark-readings", content=oversized, headers={**auth, "Content-Type": "image/jpeg"}).status_code == 413
    # Uppercase MIME and parameters are accepted by the parser, then fail closed without a Gemini key.
    assert client.post(
        "/api/v1/watermark-readings", content=b"x",
        headers={**auth, "Content-Type": "IMAGE/PNG; charset=binary"},
    ).status_code == 503


@pytest.mark.parametrize(
    "body",
    [
        {"top_k": 0},
        {"top_k": 101},
        {"page_number": 0},
        {"page_number": 100_001},
        {"direct_match_user_ids": [str(UUID(int=i + 1)) for i in range(11)]},
    ],
)
def test_analyze_endpoint_rejects_out_of_range_parameters(body):
    settings = Settings(_env_file=None, internal_api_key=INTERNAL_KEY, gemini_api_key="")
    client = _api_client(settings, headers={"X-Internal-Api-Key": INTERNAL_KEY})

    assert client.post("/api/v1/leak-analyses", json=body).status_code == 422


def test_analyze_endpoint_accepts_equal_window_and_max_page_number():
    settings = Settings(_env_file=None, internal_api_key=INTERNAL_KEY, gemini_api_key="")
    client = _api_client(settings, headers={"X-Internal-Api-Key": INTERNAL_KEY})

    response = client.post(
        "/api/v1/leak-analyses",
        json={
            "from": T0.isoformat(),
            "to": T0.isoformat(),
            "page_number": 100_000,
            "top_k": 100,
        },
    )

    assert response.status_code == 200
    assert response.json()["image_signals"]["page_number"] == 100_000


def test_analyze_endpoint_accepts_spaced_duplicate_direct_match_ids_once():
    u9 = UUID("99999999-9999-9999-9999-999999999999")
    rows = [
        [], [], [], [], [], [],
        [(u9, "leaker@lms.local", "Le Van C", "USER", "ACTIVE")],
    ]
    settings = Settings(_env_file=None, internal_api_key=INTERNAL_KEY, gemini_api_key="", canary_match_points=0)
    client = _api_client(settings, rows=rows, headers={"X-Internal-Api-Key": INTERNAL_KEY})

    response = client.post(
        "/api/v1/leak-analyses",
        json={"direct_match_user_ids": [f" {u9} ", str(u9)]},
    )

    assert response.status_code == 200
    suspects = response.json()["ranked_suspects"]
    assert [(item["email"], item["direct_match"]) for item in suspects] == [("leaker@lms.local", True)]
