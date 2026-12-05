from datetime import datetime
from typing import Literal

from pydantic import BaseModel, ConfigDict, Field

RiskLevel = Literal["LOW", "MEDIUM", "HIGH", "CRITICAL"]

# Ascending severity, used to compare the code's score band with the AI verdict
RISK_LEVEL_ORDER: dict[str, int] = {"LOW": 0, "MEDIUM": 1, "HIGH": 2, "CRITICAL": 3}


class AiSuspectJudgment(BaseModel):
    # Structured per-user verdict returned by Gemini; it never decides the ranking

    user_alias: str = Field(description="Alias người dùng (ví dụ U1) đúng như trong danh sách ứng viên đầu vào.")
    risk_level: RiskLevel = Field(description="Mức độ rủi ro do AI tự đánh giá cho riêng người này.")
    confidence: float = Field(ge=0.0, le=1.0, description="Độ tự tin của AI vào đánh giá này, từ 0.0 đến 1.0.")
    detected_combinations: list[str] = Field(
        default_factory=list,
        description="Các tổ hợp hoặc chuỗi hành vi bất thường phát hiện được bằng tiếng Việt.",
    )
    reasoning: str = Field(description="Giải thích ngắn gọn bằng tiếng Việt dựa trên bằng chứng.")
    supporting_evidence: list[str] = Field(
        default_factory=list,
        description="Bằng chứng trong hồ sơ ủng hộ nghi vấn với người này, bằng tiếng Việt, mỗi ý một dòng.",
    )
    missing_evidence: list[str] = Field(
        default_factory=list,
        description="Bằng chứng lẽ ra nên có nếu nghi vấn đúng nhưng chưa thấy, bằng tiếng Việt.",
    )
    conflicts: list[str] = Field(
        default_factory=list,
        description="Mâu thuẫn giữa các nguồn bằng chứng hoặc giữa người này với người khác, bằng tiếng Việt.",
    )
    suggested_checks: list[str] = Field(
        default_factory=list,
        description="Việc người điều tra nên kiểm tra tiếp để phân xử, bằng tiếng Việt.",
    )


class AiLeakAssessmentOutput(BaseModel):
    # Structured JSON schema enforced on Gemini interactions.create

    summary: str = Field(description="Tóm tắt ngắn gọn tình hình nghi ngờ bằng tiếng Việt.")
    judgments: list[AiSuspectJudgment] = Field(
        default_factory=list,
        description="Đánh giá riêng cho từng ứng viên, mỗi alias đúng một lần; thứ tự không có ý nghĩa.",
    )


ConflictFlag = Literal["outscored_by_others", "outscores_canary"]
Consistency = Literal["none", "consistent", "review", "conflict"]
EvidenceStrength = Literal["very_strong", "strong", "medium", "weak"]


class EvidenceItem(BaseModel):
    # One labelled piece of evidence behind a reader's score; the points of all items sum to raw_score

    kind: str
    group: str | None = None
    label: str
    points: float
    count: int = 0
    strength: EvidenceStrength


class UnavailableEvidence(BaseModel):
    # Evidence the ranking cannot see yet because the data is not collected
    kind: str
    label: str
    reason: str = ""


class ImageSignals(BaseModel):
    # What the admin told us about the leaked image; None = not given
    page_number: int | None = None
    captured_at: datetime | None = None


class WindowInfo(BaseModel):
    model_config = ConfigDict(populate_by_name=True)

    window_from: datetime = Field(alias="from")
    to: datetime
    book_id: str | None = None


class SuspectRankItem(BaseModel):
    # rank, score_risk_level, evidence and conflict_flag come from code; risk_level, confidence, reasoning and the
    # evidence notes come from the AI. direct_match rows are the canary matches: listed first, scored like the rest
    rank: int = Field(ge=1)
    direct_match: bool = False
    conflict_flag: ConflictFlag | None = None
    user_id: str
    email: str
    full_name: str
    user_status: str
    # Re(w) on 0-100; raw_score is the unscaled sum of breakdown (actions) and context_points
    deterministic_score: float
    raw_score: float
    max_session_score: float
    suspicious_session_count: int
    score_risk_level: RiskLevel
    risk_level: RiskLevel | None
    confidence: float | None = Field(default=None, ge=0.0, le=1.0)
    ai_above_score: bool
    breakdown: dict[str, float]
    context_points: dict[str, float]
    raw_counts: dict[str, int]
    capped_counts: dict[str, int]
    detected_combinations: list[str]
    reasoning: str
    evidence: list[EvidenceItem] = Field(default_factory=list)
    supporting_evidence: list[str] = Field(default_factory=list)
    missing_evidence: list[str] = Field(default_factory=list)
    conflicts: list[str] = Field(default_factory=list)
    suggested_checks: list[str] = Field(default_factory=list)


class LeakAnalysisResponse(BaseModel):
    window: WindowInfo
    total_candidates_evaluated: int
    model: str
    summary: str
    # Does the canary match agree with the highest score? none = the image carries no code
    consistency: Consistency = "none"
    image_signals: ImageSignals = Field(default_factory=ImageSignals)
    unavailable_evidence: list[UnavailableEvidence] = Field(default_factory=list)
    ranked_suspects: list[SuspectRankItem]
