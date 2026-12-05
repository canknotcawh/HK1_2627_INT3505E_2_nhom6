from collections.abc import Callable, Sequence
from dataclasses import dataclass
from datetime import UTC, datetime
from typing import Any, Protocol
from uuid import UUID

from app.config import Settings
from app.db.connection import open_readonly_connection
from app.scoring.page_evidence import RawPageView
from app.scoring.sessionizer import (
    PREVIEW_TOKEN_PREFIX,
    RawCanaryEvent,
    RawSecurityEvent,
    TokenWindow,
    UserProfile,
)


class InvalidBookIdError(ValueError):
    # Raised when a book_id filter is not a valid UUID string
    pass


class InvalidUserIdError(ValueError):
    # Raised when a direct-match user id is not a valid UUID string
    pass


def _parse_user_uuids(user_ids: Sequence[str]) -> list[UUID]:
    parsed: list[UUID] = []
    for raw in user_ids:
        try:
            parsed.append(UUID(raw.strip()))
        except (AttributeError, ValueError) as exc:
            raise InvalidUserIdError(f"Invalid user id UUID: {raw!r}") from exc
    return parsed


class CursorProtocol(Protocol):
    def execute(self, query: str, params: dict[str, Any]) -> Any: ...
    def fetchall(self) -> list[tuple[Any, ...]]: ...
    def __enter__(self) -> "CursorProtocol": ...
    def __exit__(self, exc_type: Any, exc: Any, tb: Any) -> Any: ...


class ConnectionProtocol(Protocol):
    def cursor(self) -> CursorProtocol: ...
    def __enter__(self) -> "ConnectionProtocol": ...
    def __exit__(self, exc_type: Any, exc: Any, tb: Any) -> Any: ...


@dataclass(frozen=True, slots=True)
class FetchedWindowData:
    # All authenticated user profiles, tokens, and events inside an analysis window

    users: dict[str, UserProfile]
    tokens: tuple[TokenWindow, ...]
    canary_events: tuple[RawCanaryEvent, ...]
    security_events: tuple[RawSecurityEvent, ...]
    # Pages served to preview readers; PAGE_VIEW events of the PDF reader arrive inside canary_events
    page_views: tuple[RawPageView, ...] = ()


def _parse_book_uuid(book_id: str | None) -> UUID | None:
    if book_id is None:
        return None
    cleaned = book_id.strip()
    if not cleaned:
        return None
    try:
        return UUID(cleaned)
    except ValueError as exc:
        raise InvalidBookIdError(f"Invalid book_id UUID: {book_id!r}") from exc


def _ensure_utc(dt: datetime) -> datetime:
    if dt.tzinfo is None:
        return dt.replace(tzinfo=UTC)
    return dt


def _upsert_user(
    users: dict[str, UserProfile],
    user_id: Any,
    email: str,
    full_name: str,
    role: str,
    status: str,
) -> str:
    uid = str(user_id)
    if uid not in users:
        users[uid] = UserProfile(
            user_id=uid,
            email=email,
            full_name=full_name,
            role=role,
            status=status,
        )
    return uid


class LeakEventRepository:
    # Read-only repository fetching canary and security events for risk scoring

    def __init__(
        self,
        settings: Settings | None = None,
        connection_factory: Callable[[], ConnectionProtocol] | None = None,
    ) -> None:
        if connection_factory is not None:
            self._connection_factory = connection_factory
        elif settings is not None:
            self._connection_factory = lambda: open_readonly_connection(settings)
        else:
            raise ValueError("Either settings or connection_factory must be provided.")

    def fetch_window(
        self,
        window_from: datetime,
        window_to: datetime,
        book_id: str | None = None,
        user_ids: Sequence[str] = (),
    ) -> FetchedWindowData:
        # Fetch tokens, suspicious canary events, PDF preview sessions without a canary token,
        # and authenticated security events
        start = _ensure_utc(window_from)
        end = _ensure_utc(window_to)
        if start > end:
            raise ValueError("window_from must be earlier than or equal to window_to.")

        book_uuid = _parse_book_uuid(book_id)
        user_uuids = _parse_user_uuids(user_ids)
        params: dict[str, Any] = {
            "window_from": start,
            "window_to": end,
        }
        if book_uuid is not None:
            params["book_id"] = book_uuid

        users: dict[str, UserProfile] = {}
        with self._connection_factory() as conn:
            with conn.cursor() as cur:
                tokens = self._fetch_tokens(cur, params, book_uuid is not None, users)
                canary_events = self._fetch_canary_events(
                    cur, params, book_uuid is not None, users
                )
                security_events = self._fetch_security_events(
                    cur, params, book_uuid is not None, users
                )
                preview_sessions = self._fetch_preview_sessions(
                    cur, params, book_uuid is not None, users
                )
                preview_events = self._fetch_preview_events(
                    cur, params, book_uuid is not None, users
                )
                page_views = self._fetch_page_views(
                    cur, params, book_uuid is not None, users
                )
                if user_uuids:
                    # Direct matches may have no activity in the window: load their profiles anyway
                    self._fetch_users(cur, user_uuids, users)

        return FetchedWindowData(
            users=users,
            tokens=(*tokens, *preview_sessions),
            canary_events=(*canary_events, *preview_events),
            security_events=tuple(security_events),
            page_views=tuple(page_views),
        )

    def _fetch_tokens(
        self,
        cur: CursorProtocol,
        params: dict[str, Any],
        has_book_filter: bool,
        users: dict[str, UserProfile],
    ) -> list[TokenWindow]:
        book_clause = "AND t.book_id = %(book_id)s" if has_book_filter else ""
        sql = f"""
            SELECT t.id, t.user_id, t.book_id, b.title, t.issued_at, t.expires_at,
                   u.email, u.full_name, u.role, u.status
            FROM canary_token t
            JOIN app_user u ON u.id = t.user_id
            JOIN book b ON b.id = t.book_id
            WHERE t.expires_at >= %(window_from)s
              AND t.issued_at <= %(window_to)s
              {book_clause}
            ORDER BY t.issued_at ASC
        """
        cur.execute(sql, params)
        rows = cur.fetchall()
        result: list[TokenWindow] = []
        for (
            token_id,
            user_id,
            row_book_id,
            book_title,
            issued_at,
            expires_at,
            email,
            full_name,
            role,
            status,
        ) in rows:
            uid = _upsert_user(users, user_id, email, full_name, role, status)
            result.append(
                TokenWindow(
                    token_id=str(token_id),
                    user_id=uid,
                    book_id=str(row_book_id),
                    book_title=book_title,
                    issued_at=_ensure_utc(issued_at),
                    expires_at=_ensure_utc(expires_at),
                )
            )
        return result

    def _fetch_canary_events(
        self,
        cur: CursorProtocol,
        params: dict[str, Any],
        has_book_filter: bool,
        users: dict[str, UserProfile],
    ) -> list[RawCanaryEvent]:
        book_clause = "AND t.book_id = %(book_id)s" if has_book_filter else ""
        sql = f"""
            SELECT e.token_id, t.user_id, t.book_id, b.title,
                   e.occurred_at, e.event, e.detail, e.ip_address,
                   u.email, u.full_name, u.role, u.status
            FROM canary_reading_event e
            JOIN canary_token t ON t.id = e.token_id
            JOIN app_user u ON u.id = t.user_id
            JOIN book b ON b.id = t.book_id
            WHERE e.occurred_at >= %(window_from)s
              AND e.occurred_at <= %(window_to)s
              {book_clause}
            ORDER BY e.occurred_at ASC
        """
        cur.execute(sql, params)
        rows = cur.fetchall()
        result: list[RawCanaryEvent] = []
        for (
            token_id,
            user_id,
            row_book_id,
            book_title,
            occurred_at,
            event,
            detail,
            ip_address,
            email,
            full_name,
            role,
            status,
        ) in rows:
            uid = _upsert_user(users, user_id, email, full_name, role, status)
            result.append(
                RawCanaryEvent(
                    token_id=str(token_id),
                    user_id=uid,
                    book_id=str(row_book_id),
                    book_title=book_title,
                    occurred_at=_ensure_utc(occurred_at),
                    event=event,
                    detail=detail,
                    ip_address=ip_address,
                )
            )
        return result

    def _fetch_security_events(
        self,
        cur: CursorProtocol,
        params: dict[str, Any],
        has_book_filter: bool,
        users: dict[str, UserProfile],
    ) -> list[RawSecurityEvent]:
        # Include global events (book_id IS NULL) so sessionizer can bind active token windows.
        # Book title comes only from the catalog: s.book_title is client-supplied and would
        # otherwise reach the Gemini prompt as attacker-controlled text.
        book_clause = (
            "AND (s.book_id IS NULL OR s.book_id = %(book_id)s)"
            if has_book_filter
            else ""
        )
        sql = f"""
            SELECT s.id, s.user_id, s.created_at, s.event_type, s.details,
                   s.book_id, b.title AS catalog_book_title,
                   s.ip_address,
                   u.email, u.full_name, u.role, u.status
            FROM security_event_log s
            JOIN app_user u ON u.id = s.user_id
            LEFT JOIN book b ON b.id = s.book_id
            WHERE s.user_id IS NOT NULL
              AND s.created_at >= %(window_from)s
              AND s.created_at <= %(window_to)s
              {book_clause}
            ORDER BY s.created_at ASC
        """
        cur.execute(sql, params)
        rows = cur.fetchall()
        result: list[RawSecurityEvent] = []
        for (
            event_id,
            user_id,
            created_at,
            event_type,
            details,
            row_book_id,
            book_title,
            ip_address,
            email,
            full_name,
            role,
            status,
        ) in rows:
            uid = _upsert_user(users, user_id, email, full_name, role, status)
            result.append(
                RawSecurityEvent(
                    event_id=str(event_id),
                    user_id=uid,
                    created_at=_ensure_utc(created_at),
                    event_type=event_type,
                    details=details,
                    book_id=str(row_book_id) if row_book_id is not None else None,
                    book_title=book_title,
                    ip_address=ip_address,
                )
            )
        return result

    def _fetch_preview_sessions(
        self,
        cur: CursorProtocol,
        params: dict[str, Any],
        has_book_filter: bool,
        users: dict[str, UserProfile],
    ) -> list[TokenWindow]:
        book_clause = "AND p.book_id = %(book_id)s" if has_book_filter else ""
        sql = f"""
            SELECT p.fingerprint, p.user_id, p.book_id, b.title, p.created_at, p.expires_at,
                   u.email, u.full_name, u.role, u.status
            FROM book_preview_session p
            JOIN app_user u ON u.id = p.user_id
            JOIN book b ON b.id = p.book_id
            WHERE p.canary_token_id IS NULL
              AND p.expires_at >= %(window_from)s
              AND p.created_at <= %(window_to)s
              {book_clause}
            ORDER BY p.created_at ASC
        """
        cur.execute(sql, params)
        result: list[TokenWindow] = []
        for (
            fingerprint,
            user_id,
            row_book_id,
            book_title,
            created_at,
            expires_at,
            email,
            full_name,
            role,
            status,
        ) in cur.fetchall():
            uid = _upsert_user(users, user_id, email, full_name, role, status)
            result.append(
                TokenWindow(
                    token_id=f"{PREVIEW_TOKEN_PREFIX}{fingerprint}",
                    user_id=uid,
                    book_id=str(row_book_id),
                    book_title=book_title,
                    issued_at=_ensure_utc(created_at),
                    expires_at=_ensure_utc(expires_at),
                )
            )
        return result

    def _fetch_preview_events(
        self,
        cur: CursorProtocol,
        params: dict[str, Any],
        has_book_filter: bool,
        users: dict[str, UserProfile],
    ) -> list[RawCanaryEvent]:
        book_clause = "AND p.book_id = %(book_id)s" if has_book_filter else ""
        sql = f"""
            SELECT p.fingerprint, p.user_id, p.book_id, b.title,
                   e.created_at, e.event_type, e.reason,
                   u.email, u.full_name, u.role, u.status
            FROM book_preview_event e
            JOIN book_preview_session p ON p.fingerprint = e.session_id
            JOIN app_user u ON u.id = p.user_id
            JOIN book b ON b.id = p.book_id
            WHERE e.event_type = 'SUSPICIOUS'
              AND p.canary_token_id IS NULL
              AND e.created_at >= %(window_from)s
              AND e.created_at <= %(window_to)s
              {book_clause}
            ORDER BY e.created_at ASC
        """
        cur.execute(sql, params)
        result: list[RawCanaryEvent] = []
        for (
            fingerprint,
            user_id,
            row_book_id,
            book_title,
            created_at,
            event_type,
            reason,
            email,
            full_name,
            role,
            status,
        ) in cur.fetchall():
            uid = _upsert_user(users, user_id, email, full_name, role, status)
            result.append(
                RawCanaryEvent(
                    token_id=f"{PREVIEW_TOKEN_PREFIX}{fingerprint}",
                    user_id=uid,
                    book_id=str(row_book_id),
                    book_title=book_title,
                    occurred_at=_ensure_utc(created_at),
                    event=event_type,
                    detail=reason or None,
                )
            )
        return result

    def _fetch_page_views(
        self,
        cur: CursorProtocol,
        params: dict[str, Any],
        has_book_filter: bool,
        users: dict[str, UserProfile],
    ) -> list[RawPageView]:
        book_clause = "AND p.book_id = %(book_id)s" if has_book_filter else ""
        sql = f"""
            SELECT p.user_id, p.book_id, d.page_number, d.created_at,
                   u.email, u.full_name, u.role, u.status
            FROM book_preview_distribution d
            JOIN book_preview_session p ON p.fingerprint = d.session_id
            JOIN app_user u ON u.id = p.user_id
            WHERE d.created_at >= %(window_from)s
              AND d.created_at <= %(window_to)s
              {book_clause}
            ORDER BY d.created_at ASC
        """
        cur.execute(sql, params)
        result: list[RawPageView] = []
        for user_id, row_book_id, page_number, created_at, email, full_name, role, status in cur.fetchall():
            uid = _upsert_user(users, user_id, email, full_name, role, status)
            result.append(
                RawPageView(
                    user_id=uid,
                    book_id=str(row_book_id),
                    page_number=int(page_number),
                    viewed_at=_ensure_utc(created_at),
                )
            )
        return result

    def _fetch_users(
        self,
        cur: CursorProtocol,
        user_uuids: list[UUID],
        users: dict[str, UserProfile],
    ) -> None:
        cur.execute(
            """
            SELECT u.id, u.email, u.full_name, u.role, u.status
            FROM app_user u
            WHERE u.id = ANY(%(user_ids)s)
            """,
            {"user_ids": user_uuids},
        )
        for user_id, email, full_name, role, status in cur.fetchall():
            _upsert_user(users, user_id, email, full_name, role, status)
