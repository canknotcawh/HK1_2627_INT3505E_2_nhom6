from datetime import UTC, datetime, timedelta

from app.scoring import (
    RawCanaryEvent,
    RawSecurityEvent,
    TokenWindow,
    UserProfile,
    aggregate_user_risks,
)

T0 = datetime(2026, 11, 29, 10, 0, 0, tzinfo=UTC)


def _user(uid: str, email: str | None = None) -> UserProfile:
    return UserProfile(
        user_id=uid,
        email=email or f"{uid}@lms.local",
        full_name=f"User {uid}",
    )


def test_security_event_within_active_token_joins_canary_session():
    users = {"u1": _user("u1")}
    tokens = [
        TokenWindow(
            token_id="tok-1",
            user_id="u1",
            book_id="book-1",
            book_title="Clean Architecture",
            issued_at=T0,
            expires_at=T0 + timedelta(minutes=30),
        )
    ]
    canary_events = [
        RawCanaryEvent(
            token_id="tok-1",
            user_id="u1",
            book_id="book-1",
            book_title="Clean Architecture",
            occurred_at=T0 + timedelta(minutes=2),
            event="SUSPICIOUS",
            detail="print-shortcut",
            ip_address="10.0.0.1",
        )
    ]
    security_events = [
        # Happens inside tok-1 window with no book_id (from DevToolsGuard) -> attaches to tok-1
        RawSecurityEvent(
            event_id="sec-1",
            user_id="u1",
            created_at=T0 + timedelta(minutes=3),
            event_type="DEVTOOLS_DETECTED",
            details="Debugger timing check exceeded 100ms threshold",
            book_id=None,
            ip_address="10.0.0.2",
        ),
        # Focus lost inside same session -> auxiliary count only, not in risk score
        RawSecurityEvent(
            event_id="sec-2",
            user_id="u1",
            created_at=T0 + timedelta(minutes=4),
            event_type="PREVIEW_FOCUS_LOST",
            details="Window blur",
            book_id=None,
        ),
    ]

    result = aggregate_user_risks(users, tokens, canary_events, security_events)

    assert result.total_candidates_evaluated == 1
    candidate = result.candidates[0]
    assert candidate.total_score == 2.0
    assert candidate.max_session_score == 2.0
    assert candidate.suspicious_session_count == 1
    assert candidate.breakdown == {"devtools": 1.0, "print": 1.0}
    assert candidate.focus_lost_count == 1
    assert candidate.ip_addresses == ("10.0.0.1", "10.0.0.2")
    assert candidate.book_ids == ("book-1",)
    assert candidate.sessions[0].session_id == "token:tok-1"


def test_unattached_security_events_split_by_30_minute_gap():
    users = {"u1": _user("u1")}
    security_events = [
        RawSecurityEvent(
            event_id="sec-1",
            user_id="u1",
            created_at=T0,
            event_type="DEVTOOLS_DETECTED",
            details="Debugger",
        ),
        RawSecurityEvent(
            event_id="sec-2",
            user_id="u1",
            created_at=T0 + timedelta(minutes=10),
            event_type="SCREENSHOT_ATTEMPT",
            details="PrintScreen",
        ),
        # 31 minutes after sec-2 -> starts a new gap session
        RawSecurityEvent(
            event_id="sec-3",
            user_id="u1",
            created_at=T0 + timedelta(minutes=41),
            event_type="WATERMARK_TAMPERED",
            details="Overlay removed",
            book_id="book-2",
            book_title="Domain-Driven Design",
        ),
    ]

    result = aggregate_user_risks(
        users, [], [], security_events, session_gap_minutes=30
    )

    candidate = result.candidates[0]
    assert candidate.suspicious_session_count == 2
    assert candidate.total_score == 3.0
    assert candidate.max_session_score == 2.0
    assert candidate.breakdown == {
        "devtools": 1.0,
        "screenshot": 1.0,
        "watermark-tamper": 1.0,
    }
    assert candidate.sessions[0].source_kind == "security_gap"


def test_book_filter_keeps_matching_token_and_drops_unrelated_events():
    users = {"u1": _user("u1"), "u2": _user("u2")}
    tokens = [
        TokenWindow(
            token_id="tok-b1",
            user_id="u1",
            book_id="book-1",
            book_title="Book One",
            issued_at=T0,
            expires_at=T0 + timedelta(minutes=30),
        ),
        TokenWindow(
            token_id="tok-b2",
            user_id="u2",
            book_id="book-2",
            book_title="Book Two",
            issued_at=T0,
            expires_at=T0 + timedelta(minutes=30),
        ),
    ]
    canary_events = [
        RawCanaryEvent("tok-b1", "u1", "book-1", "Book One", T0 + timedelta(minutes=1), "SUSPICIOUS", "copy"),
        RawCanaryEvent("tok-b2", "u2", "book-2", "Book Two", T0 + timedelta(minutes=1), "SUSPICIOUS", "print-shortcut"),
    ]
    security_events = [
        # Attaches to tok-b1 (book-1) because within [issued_at, expires_at] and book_id is None
        RawSecurityEvent("s1", "u1", T0 + timedelta(minutes=5), "DEVTOOLS_DETECTED", "Debugger", book_id=None),
        # Unattached global event for u2 with book_id=None -> dropped when filtering for book-1
        RawSecurityEvent("s2", "u2", T0 + timedelta(minutes=50), "SCREENSHOT_ATTEMPT", "PrintScreen", book_id=None),
    ]

    result = aggregate_user_risks(
        users, tokens, canary_events, security_events, book_id="book-1"
    )

    assert result.total_candidates_evaluated == 1
    assert result.candidates[0].user.user_id == "u1"
    assert result.candidates[0].total_score == 2.0


def test_ranks_candidates_descending_and_respects_top_k():
    users = {
        "u1": _user("u1"),
        "u2": _user("u2"),
        "u3": _user("u3"),
    }
    canary_events = [
        RawCanaryEvent("t1", "u1", "b1", "B1", T0, "SUSPICIOUS", "copy"),
        RawCanaryEvent("t2", "u2", "b1", "B1", T0, "SUSPICIOUS", "copy"),
        RawCanaryEvent("t2", "u2", "b1", "B1", T0 + timedelta(seconds=10), "SUSPICIOUS", "print-shortcut"),
        RawCanaryEvent("t2", "u2", "b1", "B1", T0 + timedelta(seconds=20), "SUSPICIOUS", "screenshot-key"),
        RawCanaryEvent("t3", "u3", "b1", "B1", T0, "SUSPICIOUS", "copy"),
        RawCanaryEvent("t3", "u3", "b1", "B1", T0 + timedelta(seconds=10), "SUSPICIOUS", "save-shortcut"),
    ]

    result = aggregate_user_risks(users, [], canary_events, [], top_k=2)

    assert result.total_candidates_evaluated == 3
    assert [c.user.user_id for c in result.candidates] == ["u2", "u3"]
    assert [c.total_score for c in result.candidates] == [3.0, 2.0]


def test_only_focus_lost_user_is_not_flagged_as_candidate():
    users = {"u1": _user("u1")}
    security_events = [
        RawSecurityEvent("s1", "u1", T0, "PREVIEW_FOCUS_LOST", "blur"),
        RawSecurityEvent("s2", "u1", T0 + timedelta(seconds=10), "PREVIEW_FOCUS_LOST", "blur"),
    ]

    result = aggregate_user_risks(users, [], [], security_events)

    assert result.total_candidates_evaluated == 0
    assert result.candidates == ()
