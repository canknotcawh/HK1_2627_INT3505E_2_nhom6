import json
from datetime import UTC, datetime, timedelta
from types import SimpleNamespace
from typing import Any

import pytest

from app.ai import (
    AiLeakRankingOutput,
    GeminiConfigurationError,
    GeminiLeakAnalyzer,
    GeminiServiceError,
)
from app.config import Settings
from app.scoring import (
    AggregationResult,
    ScoredSession,
    UserProfile,
    UserRiskCandidate,
)

T0 = datetime(2026, 11, 29, 10, 0, 0, tzinfo=UTC)
T1 = T0 + timedelta(hours=1)


def _candidate(user_id: str, total_score: float, max_score: float) -> UserRiskCandidate:
    return UserRiskCandidate(
        user=UserProfile(
            user_id=user_id,
            email=f"{user_id}@lms.local",
            full_name=f"User {user_id}",
            role="USER",
            status="ACTIVE",
        ),
        total_score=total_score,
        max_session_score=max_score,
        suspicious_session_count=1,
        breakdown={"devtools": 1.0, "print": 1.0},
        raw_counts={"devtools": 1, "print": 1},
        capped_counts={"devtools": 1, "print": 1},
        focus_lost_count=0,
        ip_addresses=("10.0.0.1",),
        book_ids=("book-1",),
        book_titles=("Clean Architecture",),
        sessions=(
            ScoredSession(
                session_id="token:tok-1",
                source_kind="canary_token",
                started_at=T0,
                ended_at=T0 + timedelta(minutes=5),
                score=max_score,
                breakdown={"devtools": 1.0, "print": 1.0},
                raw_counts={"devtools": 1, "print": 1},
                capped_counts={"devtools": 1, "print": 1},
                book_id="book-1",
                book_title="Clean Architecture",
                ip_addresses=("10.0.0.1",),
            ),
        ),
    )


def test_zero_candidates_skips_gemini_even_without_api_key():
    called = False

    def fake_caller(**kwargs: Any) -> Any:
        nonlocal called
        called = True
        return SimpleNamespace(output_text="{}")

    settings = Settings(_env_file=None, gemini_api_key="")
    analyzer = GeminiLeakAnalyzer(settings, interaction_caller=fake_caller)

    response = analyzer.analyze(
        window_from=T0,
        window_to=T1,
        book_id=None,
        aggregation=AggregationResult(total_candidates_evaluated=0, candidates=()),
    )

    assert called is False
    assert response.total_candidates_evaluated == 0
    assert response.ranked_suspects == []
    dumped = response.model_dump(by_alias=True)
    assert "from" in dumped["window"]


def test_missing_api_key_raises_configuration_error_when_candidates_exist():
    settings = Settings(_env_file=None, gemini_api_key="")
    analyzer = GeminiLeakAnalyzer(settings)
    agg = AggregationResult(
        total_candidates_evaluated=1,
        candidates=(_candidate("u1", 2.0, 2.0),),
    )

    with pytest.raises(GeminiConfigurationError):
        analyzer.analyze(T0, T1, None, agg)


def test_analyze_calls_gemini_with_structured_schema_and_merges_metrics():
    captured_calls: list[dict[str, Any]] = []
    ai_json = json.dumps(
        {
            "summary": "Tài khoản u2 có mức độ nghi ngờ cao nhất.",
            "ranked_suspects": [
                {
                    "user_id": "u2",
                    "rank": 1,
                    "risk_level": "HIGH",
                    "confidence": 0.91,
                    "detected_combinations": ["Mở DevTools kèm thử in PDF"],
                    "reasoning": "Phát hiện tổ hợp hành vi trích xuất có chủ đích.",
                    "recommended_action": "REVOKE_TOKENS",
                },
                # Unknown ID should be filtered out; omitted u1 should get fallback entry
                {
                    "user_id": "hallucinated-user",
                    "rank": 2,
                    "risk_level": "LOW",
                    "confidence": 0.1,
                    "detected_combinations": [],
                    "reasoning": "Không tồn tại.",
                    "recommended_action": "MONITOR",
                },
            ],
        }
    )

    def fake_caller(**kwargs: Any) -> Any:
        captured_calls.append(kwargs)
        return SimpleNamespace(output_text=ai_json)

    settings = Settings(_env_file=None, gemini_api_key="test-key")
    analyzer = GeminiLeakAnalyzer(settings, interaction_caller=fake_caller)
    agg = AggregationResult(
        total_candidates_evaluated=2,
        candidates=(_candidate("u1", 3.0, 3.0), _candidate("u2", 2.0, 2.0)),
    )

    result = analyzer.analyze(T0, T1, "book-1", agg)

    assert len(captured_calls) == 1
    call = captured_calls[0]
    assert call["model"] == "gemini-4-hydrogen"
    assert call["store"] is False
    assert call["response_format"] == {
        "type": "text",
        "mime_type": "application/json",
        "schema": AiLeakRankingOutput.model_json_schema(),
    }

    assert result.model == "gemini-4-hydrogen"
    assert result.summary == "Tài khoản u2 có mức độ nghi ngờ cao nhất."
    assert len(result.ranked_suspects) == 2

    first, second = result.ranked_suspects
    assert first.rank == 1
    assert first.user_id == "u2"
    assert first.email == "u2@lms.local"
    assert first.deterministic_score == 2.0
    assert first.risk_level == "HIGH"
    assert first.recommended_action == "REVOKE_TOKENS"

    assert second.rank == 2
    assert second.user_id == "u1"
    assert second.deterministic_score == 3.0
    assert second.recommended_action == "MONITOR"


def test_invalid_gemini_json_raises_service_error():
    def fake_caller(**kwargs: Any) -> Any:
        return SimpleNamespace(output_text="not-json")

    settings = Settings(_env_file=None, gemini_api_key="test-key")
    analyzer = GeminiLeakAnalyzer(settings, interaction_caller=fake_caller)
    agg = AggregationResult(
        total_candidates_evaluated=1,
        candidates=(_candidate("u1", 2.0, 2.0),),
    )

    with pytest.raises(GeminiServiceError):
        analyzer.analyze(T0, T1, None, agg)


def test_default_client_stays_open_during_interactions_create(monkeypatch: pytest.MonkeyPatch):
    events: list[str] = []

    class _FakeClient:
        def __init__(self, api_key: str, **kwargs: Any) -> None:
            events.append(f"init:{api_key}")
            self.closed = False
            self.interactions = SimpleNamespace(create=self._create)

        def _create(self, **kwargs: Any) -> Any:
            assert self.closed is False
            events.append("create")
            return SimpleNamespace(
                output_text=json.dumps(
                    {
                        "summary": "OK",
                        "ranked_suspects": [],
                    }
                )
            )

        def __enter__(self) -> "_FakeClient":
            events.append("enter")
            return self

        def __exit__(self, exc_type: Any, exc: Any, tb: Any) -> None:
            self.closed = True
            events.append("exit")

    monkeypatch.setattr("app.ai.gemini_client.genai.Client", _FakeClient)

    settings = Settings(_env_file=None, gemini_api_key="real-key")
    analyzer = GeminiLeakAnalyzer(settings)
    agg = AggregationResult(
        total_candidates_evaluated=1,
        candidates=(_candidate("u1", 2.0, 2.0),),
    )

    result = analyzer.analyze(T0, T1, None, agg)

    assert events == ["init:real-key", "enter", "create", "exit"]
    assert result.summary == "OK"


def test_falls_back_to_secondary_model_on_503():
    tried_models: list[str] = []

    def flaky_caller(**kwargs: Any) -> Any:
        tried_models.append(kwargs["model"])
        if kwargs["model"] in ("gemini-4-hydrogen", "gemini-3.8-flash"):
            raise RuntimeError("Error code: 503 - service_unavailable high demand")
        return SimpleNamespace(
            output_text=json.dumps({"summary": "Fallback OK", "ranked_suspects": []})
        )

    settings = Settings(
        _env_file=None,
        gemini_api_key="real-key",
        gemini_model="gemini-4-hydrogen",
        gemini_fallback_models="gemini-3.8-flash,gemini-3.5-flash-lite",
    )
    analyzer = GeminiLeakAnalyzer(settings, interaction_caller=flaky_caller)
    agg = AggregationResult(
        total_candidates_evaluated=1,
        candidates=(_candidate("u1", 2.0, 2.0),),
    )

    result = analyzer.analyze(T0, T1, None, agg)

    assert tried_models == ["gemini-4-hydrogen", "gemini-3.8-flash", "gemini-3.5-flash-lite"]
    assert result.model == "gemini-3.5-flash-lite"
    assert result.summary == "Fallback OK"
