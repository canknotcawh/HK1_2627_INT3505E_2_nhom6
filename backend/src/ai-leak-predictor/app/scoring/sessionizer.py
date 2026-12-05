from collections import Counter, defaultdict
from collections.abc import Mapping, Sequence
from dataclasses import dataclass, field, replace
from datetime import datetime, timedelta

from app.scoring.mapping import (
    is_auxiliary_focus_lost,
    map_canary_event,
    map_security_event,
)
from app.config import DEFAULT_GROUP_CAPS, DEFAULT_GROUP_WEIGHTS
from app.scoring.page_evidence import (
    PAGE_VIEW_EVENT,
    PageEvidenceConfig,
    RawPageView,
    has_activity_near_capture,
    has_dense_paging,
    has_viewed_page,
    parse_page_view_detail,
)
from app.scoring.risk import assess_risk, weigh_counts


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
    source_kind: str  # "canary_token" | "pdf_preview" | "security_gap"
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
    # Aggregated risk profile for one authenticated user.
    # raw_score is Re(w) with caps applied per user over the whole window plus context points;
    # total_score is it on 0-100.
    # breakdown / raw_counts / capped_counts are per user; each session keeps its own evidence.

    user: UserProfile
    total_score: float
    raw_score: float
    context_points: dict[str, float]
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
    # The code on the leaked image points at this reader (canary match): listed first, scored like the rest
    direct_match: bool = False
    # "outscored_by_others" on a canary match another reader outscores; "outscores_canary" on that other reader
    conflict_flag: str | None = None


@dataclass(frozen=True, slots=True)
class AggregationResult:
    # Canary matches first, then the top-K readers ranked by Re(w), plus how many readers were scored in total
    total_candidates_evaluated: int
    candidates: tuple[UserRiskCandidate, ...]
    # Highest reachable Re(w) of this analysis (the canary evidence counts only when the image carries a code)
    max_raw_score: float = 0.0
    # "none" no canary match | "consistent" the match also scores highest | "review" | "conflict"
    consistency: str = "none"
    # What the admin told us about the image (None = not given)
    image_page_number: int | None = None
    captured_at: datetime | None = None
    # (evidence kind, why it could not be scored) for evidence whose input is missing
    unavailable_evidence: tuple[tuple[str, str], ...] = ()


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
        if group is not None:
            self.events.append((timestamp.timestamp(), group))


def aggregate_user_risks(
    users: Mapping[str, UserProfile],
    tokens: Sequence[TokenWindow],
    canary_events: Sequence[RawCanaryEvent],
    security_events: Sequence[RawSecurityEvent],
    *,
    book_id: str | None = None,
    weights: Mapping[str, float] | None = None,
    caps: Mapping[str, int] | None = None,
    dedup_seconds: float = 2.0,
    session_gap_minutes: int = 30,
    top_k: int = 10,
    multi_ip_min: int = 3,
    multi_ip_points: float = 3.0,
    pinned_user_ids: Sequence[str] = (),
    canary_match_points: float = 0.0,
    conflict_margin: float = 10.0,
    page_views: Sequence[RawPageView] = (),
    image_page_number: int | None = None,
    captured_at: datetime | None = None,
    page_config: PageEvidenceConfig | None = None,
) -> AggregationResult:
    # Score every reader in scope with Re(w) and rank top-K; readers without suspicious actions
    # stay in the list with score 0 so they rank last instead of disappearing.
    # pinned_user_ids are the canary matches: they get canary_match_points as evidence and are listed first,
    # but every reader keeps an honest score so a heavier reader shows up as a conflict, not as a hidden one
    resolved_weights = DEFAULT_GROUP_WEIGHTS if weights is None else weights
    resolved_caps = DEFAULT_GROUP_CAPS if caps is None else caps
    pinned = [uid for uid in dict.fromkeys(pinned_user_ids) if uid in users]
    page_cfg = page_config or PageEvidenceConfig()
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

    views_by_user = _page_views_by_user(page_views, canary_by_user, book_id)
    has_page_data = bool(views_by_user)
    viewed_page_available = image_page_number is not None and has_page_data
    near_capture_available = captured_at is not None
    dense_paging_available = has_page_data
    max_raw_score = (
        multi_ip_points
        + (canary_match_points if pinned else 0.0)
        + (page_cfg.viewed_page_points if viewed_page_available else 0.0)
        + (page_cfg.near_capture_points if near_capture_available else 0.0)
        + (page_cfg.dense_paging_points if dense_paging_available else 0.0)
        + sum(weight * resolved_caps.get(group, 1) for group, weight in resolved_weights.items())
    )
    unavailable: list[tuple[str, str]] = []
    if not viewed_page_available:
        unavailable.append(
            (
                "viewed-page",
                "chưa nhập trang xuất hiện trong ảnh" if image_page_number is None
                else "chưa có dữ liệu xem trang của bản đọc",
            )
        )
    if not near_capture_available:
        unavailable.append(("near-capture-time", "chưa nhập thời điểm ảnh"))
    if not dense_paging_available:
        unavailable.append(("dense-paging", "chưa có dữ liệu xem trang của bản đọc"))

    all_user_ids = set(tokens_by_user) | set(canary_by_user) | set(security_by_user) | set(pinned)
    scored_candidates: list[UserRiskCandidate] = []
    pinned_candidates: dict[str, UserRiskCandidate] = {}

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
            weights=resolved_weights,
            caps=resolved_caps,
            max_raw_score=max_raw_score,
            dedup_seconds=dedup_seconds,
            session_gap_minutes=session_gap_minutes,
            multi_ip_min=multi_ip_min,
            multi_ip_points=multi_ip_points,
            canary_points=canary_match_points if user_id in pinned else 0.0,
            extra_context=_image_evidence(
                views=views_by_user.get(user_id, ()),
                activity=_activity_times(
                    canary_by_user.get(user_id, ()), security_by_user.get(user_id, ()), views_by_user.get(user_id, ())
                ),
                image_page_number=image_page_number if viewed_page_available else None,
                captured_at=captured_at if near_capture_available else None,
                dense_paging_available=dense_paging_available,
                config=page_cfg,
            ),
        )
        if user_id in pinned:
            # Kept whatever their score; the behaviour profile is still shown
            pinned_candidates[user_id] = replace(candidate, direct_match=True)
            continue
        # A reader is in scope if they hold a token for it, read it, or left any event that survived the filters
        if (
            user_id in tokens_by_user
            or user_id in canary_by_user
            or candidate.sessions
            or candidate.focus_lost_count > 0
        ):
            scored_candidates.append(candidate)

    scored_candidates.sort(key=_rank_key)
    matched = sorted(pinned_candidates.values(), key=_rank_key)
    consistency, matched, scored_candidates = _flag_conflicts(
        matched, scored_candidates, conflict_margin
    )
    return AggregationResult(
        total_candidates_evaluated=len(scored_candidates) + len(matched),
        candidates=(*matched, *scored_candidates[:top_k]),
        max_raw_score=max_raw_score,
        consistency=consistency,
        image_page_number=image_page_number,
        captured_at=captured_at,
        unavailable_evidence=tuple(unavailable),
    )


def _page_views_by_user(
    page_views: Sequence[RawPageView],
    canary_by_user: Mapping[str, Sequence[RawCanaryEvent]],
    book_id: str | None,
) -> dict[str, list[tuple[datetime, int]]]:
    # Pages each reader viewed: preview distribution rows plus PAGE_VIEW events of the canary PDF reader
    views: dict[str, list[tuple[datetime, int]]] = defaultdict(list)
    for view in page_views:
        if book_id is None or view.book_id == book_id:
            views[view.user_id].append((view.viewed_at, view.page_number))
    for user_id, events in canary_by_user.items():
        for ev in events:
            if ev.event.strip().upper() == PAGE_VIEW_EVENT:
                views[user_id].extend((ev.occurred_at, page) for page in parse_page_view_detail(ev.detail))
    return {user_id: items for user_id, items in views.items() if items}


def _activity_times(
    canary_events: Sequence[RawCanaryEvent],
    security_events: Sequence[RawSecurityEvent],
    views: Sequence[tuple[datetime, int]],
) -> list[datetime]:
    return [
        *(ev.occurred_at for ev in canary_events),
        *(ev.created_at for ev in security_events),
        *(when for when, _ in views),
    ]


def _image_evidence(
    *,
    views: Sequence[tuple[datetime, int]],
    activity: Sequence[datetime],
    image_page_number: int | None,
    captured_at: datetime | None,
    dense_paging_available: bool,
    config: PageEvidenceConfig,
) -> dict[str, float]:
    # Points of the evidence that depends on the image; None inputs mean the evidence is not scored at all
    points: dict[str, float] = {}
    if image_page_number is not None and config.viewed_page_points > 0 and has_viewed_page(views, image_page_number):
        points["viewed-page"] = config.viewed_page_points
    if captured_at is not None and config.near_capture_points > 0 and has_activity_near_capture(
        activity, captured_at, config.near_capture_minutes
    ):
        points["near-capture-time"] = config.near_capture_points
    if (
        dense_paging_available
        and config.dense_paging_points > 0
        and has_dense_paging(views, config.dense_paging_pages, config.dense_paging_seconds)
    ):
        points["dense-paging"] = config.dense_paging_points
    return points


def _rank_key(item: UserRiskCandidate) -> tuple[float, float, int, str]:
    return (
        -item.raw_score,
        -item.max_session_score,
        -item.suspicious_session_count,
        item.user.user_id,
    )


def _flag_conflicts(
    matched: list[UserRiskCandidate],
    others: list[UserRiskCandidate],
    margin: float,
) -> tuple[str, list[UserRiskCandidate], list[UserRiskCandidate]]:
    # Compare the best-scoring canary match with every other reader; flags inform the admin, ranking is unchanged
    if not matched:
        return "none", matched, others
    reference = max(item.total_score for item in matched)
    outscoring = [item for item in others if item.total_score > reference]
    if not outscoring:
        return "consistent", matched, others
    gap = max(item.total_score for item in outscoring) - reference
    flagged_matched = [
        replace(item, conflict_flag="outscored_by_others") if item.total_score < max(
            other.total_score for other in outscoring
        ) else item
        for item in matched
    ]
    flagged_others = [
        replace(item, conflict_flag="outscores_canary") if item.total_score > reference else item
        for item in others
    ]
    return ("conflict" if gap >= margin else "review"), flagged_matched, flagged_others


def _evaluate_user(
    profile: UserProfile,
    user_tokens: Sequence[TokenWindow],
    tokens_by_id: Mapping[str, TokenWindow],
    canary_events: Sequence[RawCanaryEvent],
    security_events: Sequence[RawSecurityEvent],
    *,
    book_filter: str | None,
    weights: Mapping[str, float],
    caps: Mapping[str, int],
    max_raw_score: float,
    dedup_seconds: float,
    session_gap_minutes: int,
    multi_ip_min: int,
    multi_ip_points: float,
    canary_points: float = 0.0,
    extra_context: Mapping[str, float] | None = None,
) -> UserRiskCandidate:
    token_buffers: dict[str, _SessionBuffer] = {}
    unattached_security: list[RawSecurityEvent] = []

    # Every reading event is kept (OPEN/CLOSE/RELOAD too) for its IP; only mapped ones are scored
    for ev in canary_events:
        group = map_canary_event(ev.event, ev.detail)
        buf = token_buffers.get(ev.token_id)
        if buf is None:
            token_meta = tokens_by_id.get(ev.token_id)
            buf = _SessionBuffer(
                session_id=f"token:{ev.token_id}",
                source_kind=_source_kind(ev.token_id),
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
                    source_kind=_source_kind(matched_token.token_id),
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
            caps=caps,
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

    suspicious_sessions.sort(key=lambda s: (-s.score, -s.started_at.timestamp()))

    merged_raw: Counter[str] = Counter()
    ips: set[str] = set()
    books_by_id: dict[str, str | None] = {}

    for token in user_tokens:
        books_by_id.setdefault(token.book_id, token.book_title)
    for buf in all_buffers:
        ips.update(buf.ips)
    for session in suspicious_sessions:
        merged_raw.update(session.raw_counts)
        if session.book_id is not None:
            books_by_id.setdefault(session.book_id, session.book_title)

    # Caps apply to the user's whole window, so many short sessions cannot inflate the score
    user_assessment = weigh_counts(merged_raw, weights=weights, caps=caps)
    context_points: dict[str, float] = {}
    if canary_points > 0:
        context_points["canary-match"] = float(canary_points)
    context_points.update({kind: float(points) for kind, points in (extra_context or {}).items()})
    if multi_ip_points > 0 and len(ips) >= multi_ip_min:
        context_points["multi-ip"] = float(multi_ip_points)
    raw_score = round(user_assessment.score + sum(context_points.values()), 4)
    total_score = 0.0
    if max_raw_score > 0:
        total_score = round(min(raw_score / max_raw_score * 100, 100.0), 1)

    return UserRiskCandidate(
        user=profile,
        total_score=total_score,
        raw_score=raw_score,
        context_points=context_points,
        max_session_score=max((session.score for session in suspicious_sessions), default=0.0),
        suspicious_session_count=len(suspicious_sessions),
        breakdown=user_assessment.breakdown,
        raw_counts=user_assessment.raw_counts,
        capped_counts=user_assessment.capped_counts,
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


PREVIEW_TOKEN_PREFIX = "preview:"


def _source_kind(token_id: str) -> str:
    # PDF preview sessions without a canary token stand in as tokens named "preview:<fingerprint>"
    return "pdf_preview" if token_id.startswith(PREVIEW_TOKEN_PREFIX) else "canary_token"


def _append_security_event(buf: _SessionBuffer, sec: RawSecurityEvent) -> None:
    focus_lost = is_auxiliary_focus_lost(sec.event_type)
    group = map_security_event(sec.event_type, sec.details)
    if focus_lost or group is not None:
        buf.add_event(sec.created_at, group, sec.ip_address, focus_lost=focus_lost)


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
        group = map_security_event(ev.event_type, ev.details)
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
