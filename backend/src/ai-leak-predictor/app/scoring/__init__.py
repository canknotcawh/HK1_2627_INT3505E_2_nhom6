# Suspicious event mapping, session risk scoring, and dual sessionizer

from app.scoring.mapping import (
    CANARY_DETAIL_TO_GROUP,
    SECURITY_EVENT_TO_GROUP,
    is_auxiliary_focus_lost,
    map_canary_event,
    map_security_event,
    resolve_action_group,
)
from app.scoring.evidence import EVIDENCE_LABELS, build_evidence
from app.scoring.page_evidence import PageEvidenceConfig, RawPageView, parse_page_view_detail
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
    "PageEvidenceConfig",
    "RawCanaryEvent",
    "RawPageView",
    "RawSecurityEvent",
    "RiskAssessment",
    "SECURITY_EVENT_TO_GROUP",
    "EVIDENCE_LABELS",
    "ScoredSession",
    "TokenWindow",
    "UserProfile",
    "UserRiskCandidate",
    "aggregate_user_risks",
    "assess_risk",
    "build_evidence",
    "is_auxiliary_focus_lost",
    "map_canary_event",
    "map_security_event",
    "parse_page_view_detail",
    "resolve_action_group",
    "risk_score",
]
