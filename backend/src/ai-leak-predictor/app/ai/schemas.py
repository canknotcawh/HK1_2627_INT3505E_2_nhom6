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


class AiLeakAssessmentOutput(BaseModel):
    # Structured JSON schema enforced on Gemini interactions.create

    summary: str = Field(description="Tóm tắt ngắn gọn tình hình nghi ngờ bằng tiếng Việt.")
    judgments: list[AiSuspectJudgment] = Field(
        default_factory=list,
        description="Đánh giá riêng cho từng ứng viên, mỗi alias đúng một lần; thứ tự không có ý nghĩa.",
    )


class WindowInfo(BaseModel):
    model_config = ConfigDict(populate_by_name=True)

    window_from: datetime = Field(alias="from")
    to: datetime
    book_id: str | None = None


class SuspectRankItem(BaseModel):
    # rank and score_risk_level come from code; risk_level, confidence and reasoning come from the AI
    # direct_match rows were identified from the leaked image and sit on top regardless of score
    rank: int = Field(ge=1)
    direct_match: bool = False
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


class LeakAnalysisResponse(BaseModel):
    window: WindowInfo
    total_candidates_evaluated: int
    model: str
    summary: str
    ranked_suspects: list[SuspectRankItem]
