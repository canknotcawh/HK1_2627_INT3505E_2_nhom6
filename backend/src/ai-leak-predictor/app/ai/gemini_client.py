import json
from collections.abc import Callable
from datetime import datetime
from typing import Any

from google import genai
from pydantic import ValidationError

from app.ai.schemas import (
    AiLeakRankingOutput,
    AiSuspectJudgment,
    LeakAnalysisResponse,
    RiskLevel,
    SuspectRankItem,
    WindowInfo,
)
from app.config import DEFAULT_GROUP_WEIGHTS, Settings
from app.scoring.sessionizer import AggregationResult, UserRiskCandidate

SYSTEM_INSTRUCTION = """Bạn là chuyên gia phân tích an toàn thông tin cho hệ thống thư viện số LMS.
Nhiệm vụ của bạn là đọc hồ sơ hành vi đã được chấm điểm sẵn cho từng tài khoản người dùng đã xác thực, sau đó xếp hạng ai có nguy cơ cao nhất đang tìm cách tải lậu hoặc rò rỉ tài liệu PDF.

Quy tắc bắt buộc:
1. Chỉ sử dụng các user_id có trong dữ liệu đầu vào; tuyệt đối không tự bịa thêm user_id hay sự kiện không có thật.
2. Đưa tất cả ứng viên vào ranked_suspects với rank tăng dần từ 1.
3. Khi đánh giá mức độ nghi ngờ, kết hợp:
   - Tổng điểm (total_score) và điểm phiên cao nhất (max_session_score).
   - Tổ hợp hành vi nguy hiểm trong cùng phiên (ví dụ: devtools + watermark-tamper, select-all + copy + print/save, screenshot + print).
   - Số phiên bất thường lặp lại và việc truy cập từ nhiều địa chỉ IP.
4. Viết summary, detected_combinations và reasoning hoàn toàn bằng tiếng Việt, ngắn gọn, súc tích, bám sát số liệu."""

_MAX_SESSIONS_PER_USER_IN_PROMPT = 5


class GeminiConfigurationError(RuntimeError):
    # Raised when GEMINI_API_KEY is missing or blank
    pass


class GeminiServiceError(RuntimeError):
    # Raised when the Gemini API call fails or returns invalid structured output
    pass


def build_analysis_prompt(
    window_from: datetime,
    window_to: datetime,
    book_id: str | None,
    aggregation: AggregationResult,
    settings: Settings,
) -> str:
    # Build compact JSON evidence payload for Gemini ranking and reasoning
    candidates_payload = []
    for candidate in aggregation.candidates:
        candidates_payload.append(
            {
                "user_id": candidate.user.user_id,
                "email": candidate.user.email,
                "full_name": candidate.user.full_name,
                "role": candidate.user.role,
                "status": candidate.user.status,
                "total_score": candidate.total_score,
                "max_session_score": candidate.max_session_score,
                "suspicious_session_count": candidate.suspicious_session_count,
                "breakdown": candidate.breakdown,
                "raw_counts_after_dedup": candidate.raw_counts,
                "focus_lost_count": candidate.focus_lost_count,
                "distinct_ip_count": len(candidate.ip_addresses),
                "ip_addresses": list(candidate.ip_addresses),
                "book_titles": list(candidate.book_titles),
                "top_sessions": [
                    {
                        "session_id": session.session_id,
                        "source_kind": session.source_kind,
                        "started_at": session.started_at.isoformat(),
                        "ended_at": session.ended_at.isoformat(),
                        "score": session.score,
                        "breakdown": session.breakdown,
                        "raw_counts": session.raw_counts,
                        "book_title": session.book_title,
                        "ip_addresses": list(session.ip_addresses),
                    }
                    for session in candidate.sessions[:_MAX_SESSIONS_PER_USER_IN_PROMPT]
                ],
            }
        )

    payload = {
        "window": {
            "from": window_from.isoformat(),
            "to": window_to.isoformat(),
            "book_id": book_id,
        },
        "scoring_rules": {
            "weights": DEFAULT_GROUP_WEIGHTS,
            "dedup_seconds": settings.dedup_seconds,
            "event_cap_per_group_per_session": settings.event_cap,
            "session_gap_minutes": settings.session_gap_minutes,
        },
        "total_candidates_evaluated": aggregation.total_candidates_evaluated,
        "candidates": candidates_payload,
    }
    return (
        "Hãy phân tích dữ liệu hành vi khả nghi dưới đây và trả về JSON theo đúng schema.\n\n"
        + json.dumps(payload, ensure_ascii=False)
    )


class GeminiLeakAnalyzer:
    # Calls Gemini Interactions API with JSON schema output and merges deterministic metrics

    def __init__(
        self,
        settings: Settings,
        interaction_caller: Callable[..., Any] | None = None,
    ) -> None:
        self._settings = settings
        self._interaction_caller = interaction_caller

    def analyze(
        self,
        window_from: datetime,
        window_to: datetime,
        book_id: str | None,
        aggregation: AggregationResult,
    ) -> LeakAnalysisResponse:
        window = WindowInfo(window_from=window_from, to=window_to, book_id=book_id)
        if not aggregation.candidates:
            return LeakAnalysisResponse(
                window=window,
                total_candidates_evaluated=aggregation.total_candidates_evaluated,
                model=self._settings.gemini_model,
                summary="Không phát hiện hành vi đáng ngờ nào của tài khoản đã xác thực trong khoảng thời gian đã chọn.",
                ranked_suspects=[],
            )

        if not self._settings.gemini_api_key.strip():
            raise GeminiConfigurationError("GEMINI_API_KEY is not configured.")

        prompt = build_analysis_prompt(
            window_from=window_from,
            window_to=window_to,
            book_id=book_id,
            aggregation=aggregation,
            settings=self._settings,
        )
        ai_output = self._invoke_gemini(prompt)
        ranked_suspects = _merge_judgments(aggregation.candidates, ai_output)
        return LeakAnalysisResponse(
            window=window,
            total_candidates_evaluated=aggregation.total_candidates_evaluated,
            model=self._settings.gemini_model,
            summary=ai_output.summary,
            ranked_suspects=ranked_suspects,
        )

    def _invoke_gemini(self, prompt: str) -> AiLeakRankingOutput:
        caller = self._interaction_caller or self._default_interaction_caller()
        try:
            interaction = caller(
                model=self._settings.gemini_model,
                input=prompt,
                system_instruction=SYSTEM_INSTRUCTION,
                response_format={
                    "type": "text",
                    "mime_type": "application/json",
                    "schema": AiLeakRankingOutput.model_json_schema(),
                },
                store=False,
            )
            output_text = getattr(interaction, "output_text", None)
            if not output_text:
                raise GeminiServiceError("Gemini returned an empty output_text.")
            return AiLeakRankingOutput.model_validate_json(output_text)
        except GeminiServiceError:
            raise
        except ValidationError as exc:
            raise GeminiServiceError(f"Gemini output did not match JSON schema: {exc}") from exc
        except Exception as exc:
            raise GeminiServiceError(f"Gemini API request failed: {exc}") from exc

    def _default_interaction_caller(self) -> Callable[..., Any]:
        client = genai.Client(api_key=self._settings.gemini_api_key.strip())
        return client.interactions.create


def _merge_judgments(
    candidates: tuple[UserRiskCandidate, ...],
    ai_output: AiLeakRankingOutput,
) -> list[SuspectRankItem]:
    by_user_id = {candidate.user.user_id: candidate for candidate in candidates}
    ordered_judgments = sorted(ai_output.ranked_suspects, key=lambda item: item.rank)

    merged: list[SuspectRankItem] = []
    seen_users: set[str] = set()

    for judgment in ordered_judgments:
        candidate = by_user_id.get(judgment.user_id)
        if candidate is None or judgment.user_id in seen_users:
            continue
        seen_users.add(judgment.user_id)
        merged.append(_to_rank_item(len(merged) + 1, candidate, judgment))

    # Append any deterministic candidate omitted by the model so no suspect is silently dropped.
    for candidate in candidates:
        if candidate.user.user_id in seen_users:
            continue
        fallback = _fallback_judgment(len(merged) + 1, candidate)
        merged.append(_to_rank_item(len(merged) + 1, candidate, fallback))

    return merged


def _to_rank_item(
    rank: int,
    candidate: UserRiskCandidate,
    judgment: AiSuspectJudgment,
) -> SuspectRankItem:
    return SuspectRankItem(
        rank=rank,
        user_id=candidate.user.user_id,
        email=candidate.user.email,
        full_name=candidate.user.full_name,
        user_status=candidate.user.status,
        deterministic_score=candidate.total_score,
        max_session_score=candidate.max_session_score,
        suspicious_session_count=candidate.suspicious_session_count,
        risk_level=judgment.risk_level,
        confidence=judgment.confidence,
        breakdown=candidate.breakdown,
        detected_combinations=judgment.detected_combinations,
        reasoning=judgment.reasoning,
        recommended_action=judgment.recommended_action,
    )


def _fallback_judgment(rank: int, candidate: UserRiskCandidate) -> AiSuspectJudgment:
    risk_level: RiskLevel = "HIGH" if candidate.max_session_score >= 4 else "MEDIUM"
    return AiSuspectJudgment(
        user_id=candidate.user.user_id,
        rank=rank,
        risk_level=risk_level,
        confidence=0.5,
        detected_combinations=list(candidate.breakdown.keys()),
        reasoning="Ứng viên được giữ lại theo điểm rủi ro định lượng do AI không trả đánh giá riêng.",
        recommended_action="MONITOR",
    )
