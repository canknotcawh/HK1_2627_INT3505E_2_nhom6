from collections import Counter, defaultdict
from collections.abc import Mapping, Sequence
from dataclasses import dataclass, field
from datetime import datetime, timedelta

from app.scoring.mapping import (
    is_auxiliary_focus_lost,
    map_canary_event,
    map_security_event,
)
from app.scoring.risk import assess_risk


@dataclass(frozen=True, slots=True)
class UserProfile:
    user_id: str
    email: str
    full_name: str
    role: str = "USER"
    status: str = "ACTIVE"


@dataclass(frozen=True, slots=True)
class TokenWindow:
    token_id: str
    user_id: str
    book_id: str
    book_title: str | None
    issued_at: datetime
    expires_at: datetime


@dataclass(frozen=True, slots=True)
class RawCanaryEvent:
    token_id: str
    user_id: str
    book_id: str
    book_title: str | None
    occurred_at: datetime
    event: str
    detail: str | None
    ip_address: str | None = None


@dataclass(frozen=True, slots=True)
class RawSecurityEvent:
    event_id: str
    user_id: str
    created_at: datetime
    event_type: str
    details: str | None
    book_id: str | None = None
    book_title: str | None = None
    ip_address: str | None = None


@dataclass(frozen=True, slots=True)
class ScoredSession:
    # Risk evaluation for a single canary-token or time-gap session

    session_id: str
    source_kind: str  # "canary_token" | "security_gap"
    started_at: datetime
    ended_at: datetime
    score: float
    breakdown: dict[str, float]
    raw_counts: dict[str, int]
    capped_counts: dict[str, int]
    book_id: str | None = None
    book_title: str | None = None
    ip_addresses: tuple[str, ...] = ()
    focus_lost_count: int = 0


@dataclass(frozen=True, slots=True)
class UserRiskCandidate:
    # Aggregated risk profile for one authenticated user

    user: UserProfile
    total_score: float
    max_session_score: float
    suspicious_session_count: int
    breakdown: dict[str, float]
    raw_counts: dict[str, int]
    capped_counts: dict[str, int]
    focus_lost_count: int
    ip_addresses: tuple[str, ...]
    book_ids: tuple[str, ...]
    book_titles: tuple[str, ...]
    sessions: tuple[ScoredSession, ...]


@dataclass(frozen=True, slots=True)
class AggregationResult:
    # Top-K suspicious user candidates plus evaluation totals
    total_candidates_evaluated: int
    candidates: tuple[UserRiskCandidate, ...]


@dataclass(slots=True)
class _SessionBuffer:
    session_id: str
    source_kind: str
    book_id: str | None = None
    book_title: str | None = None
    events: list[tuple[float, str]] = field(default_factory=list)
    timestamps: list[datetime] = field(default_factory=list)
    ips: set[str] = field(default_factory=set)
    focus_lost_count: int = 0

    def add_event(
        self,
        timestamp: datetime,
        group: str | None,
        ip_address: str | None,
        *,
        focus_lost: bool = False,
    ) -> None:
        self.timestamps.append(timestamp)
        if ip_address and ip_address.strip():
            self.ips.add(ip_address.strip())
        if focus_lost:
            self.focus_lost_count += 1
        elif group is not None:
            self.events.append((timestamp.timestamp(), group))


def aggregate_user_risks(
    users: Mapping[str, UserProfile],
    tokens: Sequence[TokenWindow],
    canary_events: Sequence[RawCanaryEvent],
    security_events: Sequence[RawSecurityEvent],
    *,
    book_id: str | None = None,
    weights: Mapping[str, float] | None = None,
    dedup_seconds: float = 2.0,
    cap: int = 3,
    session_gap_minutes: int = 30,
    top_k: int = 15,
) -> AggregationResult:
    # Group events into dual sessions, score each session, and rank top-K users
    tokens_by_user: dict[str, list[TokenWindow]] = defaultdict(list)
    tokens_by_id: dict[str, TokenWindow] = {}
    for token in tokens:
        if book_id is not None and token.book_id != book_id:
            continue
        tokens_by_user[token.user_id].append(token)
        tokens_by_id[token.token_id] = token

    canary_by_user: dict[str, list[RawCanaryEvent]] = defaultdict(list)
    for ev in canary_events:
        if book_id is not None and ev.book_id != book_id:
            continue
        canary_by_user[ev.user_id].append(ev)

    security_by_user: dict[str, list[RawSecurityEvent]] = defaultdict(list)
    for ev in security_events:
        if book_id is not None and ev.book_id is not None and ev.book_id != book_id:
            continue
        security_by_user[ev.user_id].append(ev)

    all_user_ids = set(canary_by_user) | set(security_by_user)
    scored_candidates: list[UserRiskCandidate] = []

    for user_id in all_user_ids:
        profile = users.get(user_id)
        if profile is None:
            continue
        candidate = _evaluate_user(
            profile=profile,
            user_tokens=tokens_by_user.get(user_id, ()),
            tokens_by_id=tokens_by_id,
            canary_events=canary_by_user.get(user_id, ()),
            security_events=security_by_user.get(user_id, ()),
            book_filter=book_id,
            weights=weights,
            dedup_seconds=dedup_seconds,
            cap=cap,
            session_gap_minutes=session_gap_minutes,
        )
        if candidate is not None:
            scored_candidates.append(candidate)

    scored_candidates.sort(
        key=lambda item: (
            -item.total_score,
            -item.max_session_score,
            -item.suspicious_session_count,
            item.user.user_id,
        )
    )
    return AggregationResult(
        total_candidates_evaluated=len(scored_candidates),
        candidates=tuple(scored_candidates[:top_k]),
    )


def _evaluate_user(
    profile: UserProfile,
    user_tokens: Sequence[TokenWindow],
    tokens_by_id: Mapping[str, TokenWindow],
    canary_events: Sequence[RawCanaryEvent],
    security_events: Sequence[RawSecurityEvent],
    *,
    book_filter: str | None,
    weights: Mapping[str, float] | None,
    dedup_seconds: float,
    cap: int,
    session_gap_minutes: int,
) -> UserRiskCandidate | None:
    token_buffers: dict[str, _SessionBuffer] = {}
    unattached_security: list[RawSecurityEvent] = []

    for ev in canary_events:
        group = map_canary_event(ev.event, ev.detail)
        if group is None:
            continue
        buf = token_buffers.get(ev.token_id)
        if buf is None:
            token_meta = tokens_by_id.get(ev.token_id)
            buf = _SessionBuffer(
                session_id=f"token:{ev.token_id}",
                source_kind="canary_token",
                book_id=token_meta.book_id if token_meta else ev.book_id,
                book_title=token_meta.book_title if token_meta else ev.book_title,
            )
            token_buffers[ev.token_id] = buf
        buf.add_event(ev.occurred_at, group, ev.ip_address)

    for sec in security_events:
        matched_token = _find_matching_token(sec, user_tokens)
        if matched_token is not None:
            buf = token_buffers.get(matched_token.token_id)
            if buf is None:
                buf = _SessionBuffer(
                    session_id=f"token:{matched_token.token_id}",
                    source_kind="canary_token",
                    book_id=matched_token.book_id,
                    book_title=matched_token.book_title,
                )
                token_buffers[matched_token.token_id] = buf
            _append_security_event(buf, sec)
        elif book_filter is None or sec.book_id == book_filter:
            # When filtering by bookId, drop unattached global security logs lacking bookId
            unattached_security.append(sec)

    gap_buffers = _build_gap_buffers(profile.user_id, unattached_security, session_gap_minutes)
    all_buffers = [*token_buffers.values(), *gap_buffers]

    suspicious_sessions: list[ScoredSession] = []
    total_focus_lost = 0
    for buf in all_buffers:
        total_focus_lost += buf.focus_lost_count
        if not buf.events:
            continue
        assessment = assess_risk(
            buf.events,
            weights=weights,
            dedup_seconds=dedup_seconds,
            cap=cap,
        )
        if assessment.score <= 0:
            continue
        suspicious_sessions.append(
            ScoredSession(
                session_id=buf.session_id,
                source_kind=buf.source_kind,
                started_at=min(buf.timestamps),
                ended_at=max(buf.timestamps),
                score=assessment.score,
                breakdown=assessment.breakdown,
                raw_counts=assessment.raw_counts,
                capped_counts=assessment.capped_counts,
                book_id=buf.book_id,
                book_title=buf.book_title,
                ip_addresses=tuple(sorted(buf.ips)),
                focus_lost_count=buf.focus_lost_count,
            )
        )

    if not suspicious_sessions:
        return None

    suspicious_sessions.sort(key=lambda s: (-s.score, -s.started_at.timestamp()))

    merged_breakdown: Counter[str] = Counter()
    merged_raw: Counter[str] = Counter()
    merged_capped: Counter[str] = Counter()
    ips: set[str] = set()
    books_by_id: dict[str, str | None] = {}

    for session in suspicious_sessions:
        for group, value in session.breakdown.items():
            merged_breakdown[group] += value
        merged_raw.update(session.raw_counts)
        merged_capped.update(session.capped_counts)
        ips.update(session.ip_addresses)
        if session.book_id is not None:
            books_by_id.setdefault(session.book_id, session.book_title)

    rounded_breakdown = {k: round(v, 4) for k, v in sorted(merged_breakdown.items())}
    total_score = round(sum(session.score for session in suspicious_sessions), 4)
    max_session_score = max(session.score for session in suspicious_sessions)

    return UserRiskCandidate(
        user=profile,
        total_score=total_score,
        max_session_score=max_session_score,
        suspicious_session_count=len(suspicious_sessions),
        breakdown=rounded_breakdown,
        raw_counts=dict(sorted(merged_raw.items())),
        capped_counts=dict(sorted(merged_capped.items())),
        focus_lost_count=total_focus_lost,
        ip_addresses=tuple(sorted(ips)),
        book_ids=tuple(books_by_id.keys()),
        book_titles=tuple(
            title for title in books_by_id.values() if title is not None
        ),
        sessions=tuple(suspicious_sessions),
    )


def _find_matching_token(
    sec: RawSecurityEvent,
    user_tokens: Sequence[TokenWindow],
) -> TokenWindow | None:
    # Attach security event to the most recently issued token covering its timestamp
    candidates = [
        token
        for token in user_tokens
        if token.issued_at <= sec.created_at <= token.expires_at
        and (sec.book_id is None or token.book_id == sec.book_id)
    ]
    if not candidates:
        return None
    return max(candidates, key=lambda token: token.issued_at)


def _append_security_event(buf: _SessionBuffer, sec: RawSecurityEvent) -> None:
    if is_auxiliary_focus_lost(sec.event_type):
        buf.add_event(sec.created_at, None, sec.ip_address, focus_lost=True)
        return
    group = map_security_event(sec.event_type, sec.details)
    if group is not None:
        buf.add_event(sec.created_at, group, sec.ip_address)


def _build_gap_buffers(
    user_id: str,
    events: Sequence[RawSecurityEvent],
    gap_minutes: int,
) -> list[_SessionBuffer]:
    if not events:
        return []

    gap = timedelta(minutes=gap_minutes)
    sorted_events = sorted(events, key=lambda ev: ev.created_at)
    buffers: list[_SessionBuffer] = []
    current: _SessionBuffer | None = None
    prev_ts: datetime | None = None
    session_idx = 0

    for ev in sorted_events:
        is_focus_lost = is_auxiliary_focus_lost(ev.event_type)
        group = None if is_focus_lost else map_security_event(ev.event_type, ev.details)
        if not is_focus_lost and group is None:
            continue

        if current is None or (prev_ts is not None and ev.created_at - prev_ts > gap):
            session_idx += 1
            current = _SessionBuffer(
                session_id=f"gap:{user_id}:{session_idx}",
                source_kind="security_gap",
                book_id=ev.book_id,
                book_title=ev.book_title,
            )
            buffers.append(current)
        elif current.book_id is None and ev.book_id is not None:
            current.book_id = ev.book_id
            current.book_title = ev.book_title

        current.add_event(ev.created_at, group, ev.ip_address, focus_lost=is_focus_lost)
        prev_ts = ev.created_at

    return buffers
