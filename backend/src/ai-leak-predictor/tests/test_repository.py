from datetime import UTC, datetime, timedelta
from typing import Any
from uuid import UUID

import pytest

from app.db import InvalidBookIdError, InvalidUserIdError, LeakEventRepository
from app.scoring import aggregate_user_risks

T0 = datetime(2026, 11, 29, 10, 0, 0, tzinfo=UTC)


class _FakeCursor:
    def __init__(self, responses: list[list[tuple[Any, ...]]]) -> None:
        self._responses = list(responses)
        self.executed: list[tuple[str, dict[str, Any]]] = []

    def execute(self, query: str, params: dict[str, Any]) -> None:
        self.executed.append((query, dict(params)))

    def fetchall(self) -> list[tuple[Any, ...]]:
        return self._responses.pop(0)

    def __enter__(self) -> "_FakeCursor":
        return self

    def __exit__(self, exc_type: Any, exc: Any, tb: Any) -> None:
        return None


class _FakeConnection:
    def __init__(self, cursor: _FakeCursor) -> None:
        self._cursor = cursor

    def cursor(self) -> _FakeCursor:
        return self._cursor

    def __enter__(self) -> "_FakeConnection":
        return self

    def __exit__(self, exc_type: Any, exc: Any, tb: Any) -> None:
        return None


def test_fetch_window_maps_uuids_and_feeds_sessionizer():
    user_uuid = UUID("11111111-1111-1111-1111-111111111111")
    token_uuid = UUID("22222222-2222-2222-2222-222222222222")
    book_uuid = UUID("33333333-3333-3333-3333-333333333333")
    sec_uuid = UUID("44444444-4444-4444-4444-444444444444")

    cursor = _FakeCursor(
        responses=[
            # 1. canary_token overlapping window
            [
                (
                    token_uuid,
                    user_uuid,
                    book_uuid,
                    "Designing Data-Intensive Applications",
                    T0 - timedelta(minutes=10),
                    T0 + timedelta(minutes=20),
                    "suspect@lms.local",
                    "Nguyen Van A",
                    "USER",
                    "ACTIVE",
                )
            ],
            # 2. canary_reading_event (SUSPICIOUS)
            [
                (
                    token_uuid,
                    user_uuid,
                    book_uuid,
                    "Designing Data-Intensive Applications",
                    T0 + timedelta(minutes=2),
                    "SUSPICIOUS",
                    "print-shortcut",
                    "192.168.1.10",
                    "suspect@lms.local",
                    "Nguyen Van A",
                    "USER",
                    "ACTIVE",
                )
            ],
            # 3. security_event_log (global DevTools event without book_id)
            [
                (
                    sec_uuid,
                    user_uuid,
                    T0 + timedelta(minutes=5),
                    "DEVTOOLS_DETECTED",
                    "Debugger timing check exceeded 100ms threshold",
                    None,
                    None,
                    "192.168.1.10",
                    "suspect@lms.local",
                    "Nguyen Van A",
                    "USER",
                    "ACTIVE",
                )
            ],
            # 4-6. no PDF preview sessions without a canary token, no page views
            [],
            [],
            [],
        ]
    )
    repo = LeakEventRepository(connection_factory=lambda: _FakeConnection(cursor))

    data = repo.fetch_window(T0, T0 + timedelta(hours=1), book_id=str(book_uuid))

    assert len(cursor.executed) == 6
    token_sql, token_params = cursor.executed[0]
    canary_sql, _ = cursor.executed[1]
    security_sql, _ = cursor.executed[2]

    assert "FROM canary_token t" in token_sql
    assert "t.expires_at >= %(window_from)s" in token_sql
    assert "t.book_id = %(book_id)s" in token_sql
    assert token_params["book_id"] == book_uuid
    # Every reading event is fetched (not only SUSPICIOUS) so their IPs count toward context points
    assert "FROM canary_reading_event e" in canary_sql
    assert "e.event = 'SUSPICIOUS'" not in canary_sql
    assert "JOIN app_user u" in security_sql
    assert "(s.book_id IS NULL OR s.book_id = %(book_id)s)" in security_sql

    assert str(user_uuid) in data.users
    assert data.users[str(user_uuid)].email == "suspect@lms.local"
    assert data.tokens[0].token_id == str(token_uuid)
    assert data.canary_events[0].book_id == str(book_uuid)
    assert data.security_events[0].book_id is None

    agg = aggregate_user_risks(
        data.users,
        data.tokens,
        data.canary_events,
        data.security_events,
        book_id=str(book_uuid),
    )
    assert agg.total_candidates_evaluated == 1
    assert agg.candidates[0].raw_score == 7.0
    assert agg.candidates[0].total_score == 9.7  # 7 / 72 * 100
    assert agg.candidates[0].breakdown == {"devtools": 4.0, "print": 3.0}


def test_fetch_window_without_book_id_omits_book_clauses():
    cursor = _FakeCursor(responses=[[], [], [], [], [], []])
    repo = LeakEventRepository(connection_factory=lambda: _FakeConnection(cursor))

    data = repo.fetch_window(T0, T0 + timedelta(days=7))

    assert data.users == {}
    assert data.tokens == ()
    for sql, params in cursor.executed:
        assert "book_id" not in params
        assert "%(book_id)s" not in sql


def test_fetch_window_rejects_invalid_book_id():
    cursor = _FakeCursor(responses=[])
    repo = LeakEventRepository(connection_factory=lambda: _FakeConnection(cursor))

    with pytest.raises(InvalidBookIdError):
        repo.fetch_window(T0, T0 + timedelta(days=1), book_id="not-a-uuid")


def test_fetch_window_rejects_reversed_time_range():
    cursor = _FakeCursor(responses=[])
    repo = LeakEventRepository(connection_factory=lambda: _FakeConnection(cursor))

    with pytest.raises(ValueError):
        repo.fetch_window(T0 + timedelta(hours=1), T0)


def test_pdf_preview_without_canary_is_read_as_its_own_session():
    user_uuid = UUID("11111111-1111-1111-1111-111111111111")
    book_uuid = UUID("33333333-3333-3333-3333-333333333333")
    profile = ("reader@lms.local", "Tran Thi B", "USER", "ACTIVE")
    cursor = _FakeCursor(
        responses=[
            [],
            [],
            [],
            # 4. book_preview_session without canary token
            [("a1b2c3d4e5f6", user_uuid, book_uuid, "Clean Code", T0, T0 + timedelta(minutes=10), *profile)],
            # 5. book_preview_event (SUSPICIOUS)
            [
                ("a1b2c3d4e5f6", user_uuid, book_uuid, "Clean Code", T0 + timedelta(minutes=1), "SUSPICIOUS", "screenshot-key", *profile),
                ("a1b2c3d4e5f6", user_uuid, book_uuid, "Clean Code", T0 + timedelta(minutes=2), "SUSPICIOUS", "copy", *profile),
            ],
            # 6. book_preview_distribution
            [],
        ]
    )
    repo = LeakEventRepository(connection_factory=lambda: _FakeConnection(cursor))

    data = repo.fetch_window(T0, T0 + timedelta(hours=1), book_id=str(book_uuid))

    session_sql, _ = cursor.executed[3]
    event_sql, _ = cursor.executed[4]
    for sql in (session_sql, event_sql):
        # Sessions with a canary token are already mirrored into canary_reading_event
        assert "p.canary_token_id IS NULL" in sql
        assert "p.book_id = %(book_id)s" in sql
    assert "e.event_type = 'SUSPICIOUS'" in event_sql
    assert data.tokens[0].token_id == "preview:a1b2c3d4e5f6"
    assert data.canary_events[0].detail == "screenshot-key"

    agg = aggregate_user_risks(
        data.users, data.tokens, data.canary_events, data.security_events, book_id=str(book_uuid)
    )
    candidate = agg.candidates[0]
    assert candidate.breakdown == {"copy": 2.0, "screenshot": 5.0}
    assert candidate.sessions[0].source_kind == "pdf_preview"


def test_direct_match_user_profiles_are_loaded_even_without_activity():
    user_uuid = UUID("55555555-5555-5555-5555-555555555555")
    cursor = _FakeCursor(
        responses=[[], [], [], [], [], [], [(user_uuid, "leaker@lms.local", "Le Van C", "USER", "ACTIVE")]]
    )
    repo = LeakEventRepository(connection_factory=lambda: _FakeConnection(cursor))

    data = repo.fetch_window(T0, T0 + timedelta(days=1), user_ids=[str(user_uuid).upper()])

    user_sql, user_params = cursor.executed[6]
    assert "FROM app_user u" in user_sql
    assert user_params == {"user_ids": [user_uuid]}
    assert data.users[str(user_uuid)].email == "leaker@lms.local"


def test_fetch_window_skips_user_query_without_direct_matches():
    cursor = _FakeCursor(responses=[[], [], [], [], [], []])
    repo = LeakEventRepository(connection_factory=lambda: _FakeConnection(cursor))

    repo.fetch_window(T0, T0 + timedelta(days=1))

    assert len(cursor.executed) == 6


def test_fetch_window_rejects_invalid_direct_match_user_id():
    repo = LeakEventRepository(connection_factory=lambda: _FakeConnection(_FakeCursor(responses=[])))

    with pytest.raises(InvalidUserIdError):
        repo.fetch_window(T0, T0 + timedelta(days=1), user_ids=["not-a-uuid"])


def test_page_views_of_preview_readers_are_fetched_with_their_profile():
    user_uuid = UUID("55555555-5555-5555-5555-555555555555")
    book_uuid = UUID("33333333-3333-3333-3333-333333333333")
    cursor = _FakeCursor(
        responses=[
            [],
            [],
            [],
            [],
            [],
            [(user_uuid, book_uuid, 6, T0 + timedelta(minutes=1), "reader@lms.local", "Tran Thi B", "USER", "ACTIVE")],
        ]
    )
    repo = LeakEventRepository(connection_factory=lambda: _FakeConnection(cursor))

    data = repo.fetch_window(T0, T0 + timedelta(hours=1), book_id=str(book_uuid))

    assert [(v.user_id, v.book_id, v.page_number) for v in data.page_views] == [
        (str(user_uuid), str(book_uuid), 6)
    ]
    assert data.users[str(user_uuid)].email == "reader@lms.local"
    assert "book_preview_distribution" in cursor.executed[5][0]
    assert "p.book_id = %(book_id)s" in cursor.executed[5][0]
