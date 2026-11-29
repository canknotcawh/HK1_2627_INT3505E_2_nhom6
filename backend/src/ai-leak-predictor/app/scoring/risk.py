from collections import Counter
from collections.abc import Iterable, Mapping
from dataclasses import dataclass

from app.config import DEFAULT_GROUP_WEIGHTS
from app.scoring.mapping import resolve_action_group


@dataclass(frozen=True, slots=True)
class RiskAssessment:
    # Detailed output of session risk evaluation

    score: float
    breakdown: dict[str, float]
    raw_counts: dict[str, int]
    capped_counts: dict[str, int]


def assess_risk(
    events: Iterable[tuple[float, str]],
    weights: Mapping[str, float] | None = None,
    dedup_seconds: float = 2.0,
    cap: int = 3,
) -> RiskAssessment:
    # Compute deduplicated, capped risk score and counts for a single session

    # Args:
    #     events: Iterable of (timestamp_seconds, kind_or_group) tuples.
    #     weights: Per-group weight multipliers; defaults to equal v0 weights (1.0).
    #     dedup_seconds: Minimum gap in seconds before counting the same group again.
    #     cap: Maximum counted occurrences per group within one session.
    
    resolved_weights = DEFAULT_GROUP_WEIGHTS if weights is None else weights
    last_seen: dict[str, float] = {}
    raw_counts: Counter[str] = Counter()

    for ts, kind in sorted(events, key=lambda item: item[0]):
        group = resolve_action_group(kind)
        if group is None or group not in resolved_weights:
            continue
        if group in last_seen and ts - last_seen[group] < dedup_seconds:
            continue
        last_seen[group] = ts
        raw_counts[group] += 1

    capped_counts = {group: min(count, cap) for group, count in raw_counts.items()}
    breakdown = {
        group: round(resolved_weights[group] * capped_count, 4)
        for group, capped_count in capped_counts.items()
    }
    total_score = round(sum(breakdown.values()), 4)
    return RiskAssessment(
        score=total_score,
        breakdown=breakdown,
        raw_counts=dict(raw_counts),
        capped_counts=capped_counts,
    )


def risk_score(
    events: Iterable[tuple[float, str]],
    weights: Mapping[str, float] | None = None,
    dedup_seconds: float = 2.0,
    cap: int = 3,
) -> tuple[float, dict[str, float]]:
    # Return (total_score, breakdown) for a single session's suspicious events
    assessment = assess_risk(
        events=events,
        weights=weights,
        dedup_seconds=dedup_seconds,
        cap=cap,
    )
    return assessment.score, assessment.breakdown
