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
        # Focus lost inside same session -> blur, weight 0.5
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
    assert candidate.raw_score == 7.5
    assert candidate.total_score == 10.4  # 7.5 / 72 * 100
    assert candidate.context_points == {}  # only 2 IPs
    assert candidate.max_session_score == 7.5
    assert candidate.suspicious_session_count == 1
    assert candidate.breakdown == {"blur": 0.5, "devtools": 4.0, "print": 3.0}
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
    assert candidate.raw_score == 17.0
    assert candidate.total_score == 23.6
    assert candidate.max_session_score == 9.0
    assert candidate.breakdown == {
        "devtools": 4.0,
        "screenshot": 5.0,
        "watermark-tamper": 8.0,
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

    # u2 only read book-2, so it is out of scope
    assert result.total_candidates_evaluated == 1
    assert result.candidates[0].user.user_id == "u1"
    assert result.candidates[0].raw_score == 6.0  # copy 2 + devtools 4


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
    # u2: copy 2 + print 3 + screenshot 5; u3: copy 2 + save 2; u1: copy 2
    assert [c.raw_score for c in result.candidates] == [10.0, 4.0]


def test_reader_without_suspicious_actions_stays_last_with_zero_score():
    users = {"u1": _user("u1"), "u2": _user("u2"), "u3": _user("u3")}
    tokens = [
        TokenWindow("t1", "u1", "b1", "B1", T0, T0 + timedelta(minutes=30)),
        TokenWindow("t2", "u2", "b1", "B1", T0, T0 + timedelta(minutes=30)),
    ]
    canary_events = [RawCanaryEvent("t2", "u2", "b1", "B1", T0, "SUSPICIOUS", "screenshot-key")]
    security_events = [
        RawSecurityEvent("s1", "u3", T0, "PREVIEW_FOCUS_LOST", "blur"),
        RawSecurityEvent("s2", "u3", T0 + timedelta(seconds=10), "PREVIEW_FOCUS_LOST", "blur"),
    ]

    result = aggregate_user_risks(users, tokens, canary_events, security_events)

    assert [c.user.user_id for c in result.candidates] == ["u2", "u3", "u1"]
    u2, u3, u1 = result.candidates
    assert u2.raw_score == 5.0
    # Leaving the window counts as blur (0.5 each)
    assert (u3.raw_score, u3.focus_lost_count) == (1.0, 2)
    assert (u1.raw_score, u1.total_score) == (0.0, 0.0)
    assert u1.book_ids == ("b1",)
    assert u1.sessions == ()


def test_pdf_preview_session_is_labelled_and_takes_security_events():
    users = {"u1": _user("u1")}
    tokens = [TokenWindow("preview:abc123def456", "u1", "b1", "B1", T0, T0 + timedelta(minutes=10))]
    canary_events = [RawCanaryEvent("preview:abc123def456", "u1", "b1", "B1", T0 + timedelta(minutes=1), "SUSPICIOUS", "copy")]
    security_events = [RawSecurityEvent("s1", "u1", T0 + timedelta(minutes=2), "WATERMARK_TAMPERED", "removed", book_id="b1")]

    result = aggregate_user_risks(users, tokens, canary_events, security_events, book_id="b1")

    session = result.candidates[0].sessions[0]
    assert session.source_kind == "pdf_preview"
    assert session.breakdown == {"copy": 2.0, "watermark-tamper": 8.0}


def test_caps_apply_per_user_across_sessions():
    users = {"u1": _user("u1")}
    tokens = [
        TokenWindow(f"t{i}", "u1", "b1", "B1", T0 + timedelta(hours=i), T0 + timedelta(hours=i, minutes=30))
        for i in range(3)
    ]
    canary_events = [
        RawCanaryEvent(f"t{i}", "u1", "b1", "B1", T0 + timedelta(hours=i, minutes=1), "SUSPICIOUS", "screenshot-key")
        for i in range(3)
    ] + [
        RawCanaryEvent("t3", "u1", "b1", "B1", T0 + timedelta(hours=3, minutes=1), "SUSPICIOUS", "screenshot-key"),
    ]

    result = aggregate_user_risks(users, tokens, canary_events, [])

    candidate = result.candidates[0]
    assert candidate.suspicious_session_count == 4
    assert candidate.raw_counts == {"screenshot": 4}
    assert candidate.capped_counts == {"screenshot": 3}
    assert candidate.raw_score == 15.0
    assert candidate.max_session_score == 5.0


def test_custom_weights_and_caps_change_scale():
    users = {"u1": _user("u1")}
    canary_events = [RawCanaryEvent("t1", "u1", "b1", "B1", T0, "SUSPICIOUS", "copy")]

    result = aggregate_user_risks(
        users, [], canary_events, [], weights={"copy": 1.0, "print": 3.0}, caps={"copy": 1, "print": 1}
    )

    assert result.candidates[0].raw_score == 1.0
    # max = copy 1x1 + print 3x1 + multi-ip 3
    assert result.candidates[0].total_score == 14.3


def test_reading_from_three_ips_adds_context_points():
    users = {"u1": _user("u1"), "u2": _user("u2")}
    tokens = [
        TokenWindow("t1", "u1", "b1", "B1", T0, T0 + timedelta(hours=3)),
        TokenWindow("t2", "u2", "b1", "B1", T0, T0 + timedelta(hours=3)),
    ]
    canary_events = [
        # Plain reads are not scored but their IPs count
        RawCanaryEvent("t1", "u1", "b1", "B1", T0, "OPEN", None, "10.0.0.1"),
        RawCanaryEvent("t1", "u1", "b1", "B1", T0 + timedelta(hours=1), "RELOAD", None, "10.0.0.2"),
        RawCanaryEvent("t1", "u1", "b1", "B1", T0 + timedelta(hours=2), "OPEN", None, " 10.0.0.3 "),
        RawCanaryEvent("t2", "u2", "b1", "B1", T0, "OPEN", None, "10.0.0.1"),
        RawCanaryEvent("t2", "u2", "b1", "B1", T0 + timedelta(hours=1), "OPEN", None, "10.0.0.2"),
    ]

    result = aggregate_user_risks(users, tokens, canary_events, [])

    u1, u2 = result.candidates
    assert u1.user.user_id == "u1"
    assert u1.breakdown == {}
    assert u1.context_points == {"multi-ip": 3.0}
    assert u1.raw_score == 3.0
    assert u1.total_score == 4.2  # 3 / 72 * 100
    assert u1.ip_addresses == ("10.0.0.1", "10.0.0.2", "10.0.0.3")
    assert (u2.context_points, u2.raw_score) == ({}, 0.0)


def test_multi_ip_threshold_and_points_are_configurable():
    users = {"u1": _user("u1")}
    canary_events = [
        RawCanaryEvent("t1", "u1", "b1", "B1", T0, "OPEN", None, "10.0.0.1"),
        RawCanaryEvent("t1", "u1", "b1", "B1", T0 + timedelta(minutes=1), "OPEN", None, "10.0.0.2"),
    ]

    on = aggregate_user_risks(users, [], canary_events, [], multi_ip_min=2, multi_ip_points=5.0)
    off = aggregate_user_risks(users, [], canary_events, [], multi_ip_min=2, multi_ip_points=0.0)

    assert on.candidates[0].context_points == {"multi-ip": 5.0}
    assert off.candidates[0].context_points == {}
    assert off.candidates[0].raw_score == 0.0


def test_direct_match_is_pinned_on_top_regardless_of_score_and_top_k():
    users = {uid: _user(uid) for uid in ("u1", "u2", "u3", "u4")}
    canary_events = [
        RawCanaryEvent("t1", "u1", "b1", "B1", T0, "SUSPICIOUS", "screenshot-key"),
        RawCanaryEvent("t2", "u2", "b1", "B1", T0, "SUSPICIOUS", "copy"),
        RawCanaryEvent("t3", "u3", "b1", "B1", T0, "SUSPICIOUS", "right-click"),
    ]

    # u4 has no activity in the window but was identified from the leaked image
    result = aggregate_user_risks(
        users, [], canary_events, [], top_k=2, pinned_user_ids=["u3", "u4", "u3", "missing"]
    )

    assert [(c.user.user_id, c.direct_match) for c in result.candidates] == [
        ("u3", True),
        ("u4", True),
        ("u1", False),
        ("u2", False),
    ]
    assert result.candidates[0].breakdown == {"right-click": 1.0}
    assert result.candidates[1].raw_score == 0.0
    assert result.total_candidates_evaluated == 4


def _heavy_events(uid: str) -> list[RawCanaryEvent]:
    # 3 screenshots + 2 prints + 3 copies, spaced past the dedup window: 15 + 6 + 6 = 27 raw points
    details = ["screenshot-key"] * 3 + ["print-shortcut"] * 2 + ["copy-shortcut"] * 3
    return [
        RawCanaryEvent("t-" + uid, uid, "b1", "B1", T0 + timedelta(seconds=10 * i), "SUSPICIOUS", detail)
        for i, detail in enumerate(details)
    ]


def test_canary_match_is_scored_as_evidence_and_listed_first():
    users = {uid: _user(uid) for uid in ("u1", "u2")}
    canary_events = [RawCanaryEvent("t2", "u2", "b1", "B1", T0, "SUSPICIOUS", "right-click")]

    result = aggregate_user_risks(
        users, [], canary_events, [], pinned_user_ids=["u1"], canary_match_points=40.0
    )

    matched, other = result.candidates
    assert (matched.user.user_id, matched.direct_match) == ("u1", True)
    assert matched.context_points == {"canary-match": 40.0}
    assert matched.raw_score == 40.0
    assert result.max_raw_score == 69 + 3 + 40
    assert matched.total_score == round(40 / 112 * 100, 1)
    assert other.total_score < matched.total_score
    assert result.consistency == "consistent"
    assert matched.conflict_flag is None and other.conflict_flag is None


def test_without_canary_match_scores_and_ceiling_stay_as_before():
    users = {"u1": _user("u1")}

    result = aggregate_user_risks(
        users, [], [RawCanaryEvent("t1", "u1", "b1", "B1", T0, "SUSPICIOUS", "copy")], [], canary_match_points=40.0
    )

    assert result.consistency == "none"
    assert result.max_raw_score == 72.0
    assert "canary-match" not in result.candidates[0].context_points


def test_heavier_reader_is_flagged_as_conflict_but_canary_match_stays_first():
    users = {uid: _user(uid) for uid in ("u1", "u2")}

    result = aggregate_user_risks(
        users, [], _heavy_events("u2"), [], pinned_user_ids=["u1"], canary_match_points=10.0, conflict_margin=10.0
    )

    matched, other = result.candidates
    assert (matched.user.user_id, other.user.user_id) == ("u1", "u2")
    assert other.total_score > matched.total_score
    assert result.consistency == "conflict"
    assert matched.conflict_flag == "outscored_by_others"
    assert other.conflict_flag == "outscores_canary"


def test_slightly_heavier_reader_is_only_a_review():
    users = {uid: _user(uid) for uid in ("u1", "u2")}

    result = aggregate_user_risks(
        users, [], _heavy_events("u2"), [], pinned_user_ids=["u1"], canary_match_points=25.0, conflict_margin=10.0
    )

    assert result.consistency == "review"
    assert [c.conflict_flag for c in result.candidates] == ["outscored_by_others", "outscores_canary"]


def test_canary_match_with_highest_score_is_consistent_even_when_others_have_evidence():
    users = {uid: _user(uid) for uid in ("u1", "u2")}

    result = aggregate_user_risks(
        users, [], _heavy_events("u2"), [], pinned_user_ids=["u1"], canary_match_points=40.0
    )

    assert result.consistency == "consistent"
    assert all(c.conflict_flag is None for c in result.candidates)
