from datetime import datetime
from typing import Literal

from pydantic import BaseModel, ConfigDict, Field

RiskLevel = Literal["LOW", "MEDIUM", "HIGH", "CRITICAL"]
RecommendedAction = Literal["MONITOR", "WARN", "REVOKE_TOKENS", "SUSPEND_USER"]


class AiSuspectJudgment(BaseModel):
    # Structured per-user verdict returned by Gemini

    user_alias: str = Field(description="Alias người dùng (ví dụ U1) đúng như trong danh sách ứng viên đầu vào.")
    rank: int = Field(ge=1, description="Thứ hạng nghi ngờ (1 là nghi ngờ cao nhất).")
    risk_level: RiskLevel = Field(description="Mức độ rủi ro tổng hợp.")
    confidence: float = Field(ge=0.0, le=1.0, description="Độ tự tin từ 0.0 đến 1.0.")
    detected_combinations: list[str] = Field(
        default_factory=list,
        description="Các tổ hợp hoặc chuỗi hành vi bất thường phát hiện được bằng tiếng Việt.",
    )
    reasoning: str = Field(description="Giải thích ngắn gọn bằng tiếng Việt dựa trên bằng chứng.")
    recommended_action: RecommendedAction = Field(description="Hành động khuyến nghị cho admin.")


class AiLeakRankingOutput(BaseModel):
    # Structured JSON schema enforced on Gemini interactions.create

    summary: str = Field(description="Tóm tắt ngắn gọn tình hình nghi ngờ bằng tiếng Việt.")
    ranked_suspects: list[AiSuspectJudgment] = Field(
        default_factory=list,
        description="Danh sách toàn bộ ứng viên đã được sắp xếp theo mức độ nghi ngờ giảm dần.",
    )


class WindowInfo(BaseModel):
    model_config = ConfigDict(populate_by_name=True)

    window_from: datetime = Field(alias="from")
    to: datetime
    book_id: str | None = None


class SuspectRankItem(BaseModel):
    rank: int = Field(ge=1)
    user_id: str
    email: str
    full_name: str
    user_status: str
    deterministic_score: float
    max_session_score: float
    suspicious_session_count: int
    risk_level: RiskLevel
    confidence: float = Field(ge=0.0, le=1.0)
    breakdown: dict[str, float]
    detected_combinations: list[str]
    reasoning: str
    recommended_action: RecommendedAction


class LeakAnalysisResponse(BaseModel):
    window: WindowInfo
    total_candidates_evaluated: int
    model: str
    summary: str
    ranked_suspects: list[SuspectRankItem]
