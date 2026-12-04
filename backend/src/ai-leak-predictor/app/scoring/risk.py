from collections import Counter
from collections.abc import Iterable, Mapping
from dataclasses import dataclass

from app.config import DEFAULT_GROUP_CAPS, DEFAULT_GROUP_WEIGHTS
from app.scoring.mapping import resolve_action_group


@dataclass(frozen=True, slots=True)
class RiskAssessment:
    # Detailed output of Re(w) evaluation

    score: float
    breakdown: dict[str, float]
    raw_counts: dict[str, int]
    capped_counts: dict[str, int]


def weigh_counts(
    raw_counts: Mapping[str, int],
    weights: Mapping[str, float] | None = None,
    caps: Mapping[str, int] | None = None,
) -> RiskAssessment:
    # Re(w) = sum over groups of min(count, cap) * weight; groups without a weight are ignored
    resolved_weights = DEFAULT_GROUP_WEIGHTS if weights is None else weights
    resolved_caps = DEFAULT_GROUP_CAPS if caps is None else caps

    counted = {
        group: count
        for group, count in sorted(raw_counts.items())
        if count > 0 and group in resolved_weights
    }
    capped_counts = {
        group: min(count, resolved_caps.get(group, count)) for group, count in counted.items()
    }
    breakdown = {
        group: round(resolved_weights[group] * capped, 4) for group, capped in capped_counts.items()
    }
    return RiskAssessment(
        score=round(sum(breakdown.values()), 4),
        breakdown=breakdown,
        raw_counts=counted,
        capped_counts=capped_counts,
    )


# A snip or screenshot overlay steals focus: a blur this close to a screenshot is already explained
EXPLAINED_BLUR_SECONDS = 5.0


def count_events(
    events: Iterable[tuple[float, str]],
    dedup_seconds: float = 2.0,
) -> dict[str, int]:
    # Count events per action group, skipping repeats of the same group within dedup_seconds
    resolved = sorted(
        (ts, group)
        for ts, kind in events
        if (group := resolve_action_group(kind)) is not None
    )
    screenshot_times = [ts for ts, group in resolved if group == "screenshot"]
    last_seen: dict[str, float] = {}
    raw_counts: Counter[str] = Counter()

    for ts, group in resolved:
        if group == "blur" and any(
            abs(ts - shot) <= EXPLAINED_BLUR_SECONDS for shot in screenshot_times
        ):
            continue
        if group in last_seen and ts - last_seen[group] < dedup_seconds:
            continue
        last_seen[group] = ts
        raw_counts[group] += 1
    return dict(raw_counts)


def assess_risk(
    events: Iterable[tuple[float, str]],
    weights: Mapping[str, float] | None = None,
    dedup_seconds: float = 2.0,
    caps: Mapping[str, int] | None = None,
) -> RiskAssessment:
    # Deduplicate, cap and weigh one sequence of (timestamp_seconds, kind_or_group) events
    return weigh_counts(count_events(events, dedup_seconds), weights=weights, caps=caps)


def risk_score(
    events: Iterable[tuple[float, str]],
    weights: Mapping[str, float] | None = None,
    dedup_seconds: float = 2.0,
    caps: Mapping[str, int] | None = None,
) -> tuple[float, dict[str, float]]:
    # Return (score, breakdown) for one sequence of events
    assessment = assess_risk(events, weights=weights, dedup_seconds=dedup_seconds, caps=caps)
    return assessment.score, assessment.breakdown
