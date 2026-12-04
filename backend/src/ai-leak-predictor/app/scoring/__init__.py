# Suspicious event mapping, session risk scoring, and dual sessionizer

from app.scoring.mapping import (
    CANARY_DETAIL_TO_GROUP,
    SECURITY_EVENT_TO_GROUP,
    is_auxiliary_focus_lost,
    map_canary_event,
    map_security_event,
    resolve_action_group,
)
from app.scoring.risk import RiskAssessment, assess_risk, risk_score
from app.scoring.sessionizer import (
    AggregationResult,
    RawCanaryEvent,
    RawSecurityEvent,
    ScoredSession,
    TokenWindow,
    UserProfile,
    UserRiskCandidate,
    aggregate_user_risks,
)

__all__ = [
    "AggregationResult",
    "CANARY_DETAIL_TO_GROUP",
    "RawCanaryEvent",
    "RawSecurityEvent",
    "RiskAssessment",
    "SECURITY_EVENT_TO_GROUP",
    "ScoredSession",
    "TokenWindow",
    "UserProfile",
    "UserRiskCandidate",
    "aggregate_user_risks",
    "assess_risk",
    "is_auxiliary_focus_lost",
    "map_canary_event",
    "map_security_event",
    "resolve_action_group",
    "risk_score",
]
