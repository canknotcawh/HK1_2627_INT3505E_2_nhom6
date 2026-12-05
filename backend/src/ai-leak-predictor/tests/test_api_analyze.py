import json
from datetime import UTC, datetime, timedelta
from types import SimpleNamespace
from typing import Any
from uuid import UUID

import psycopg
from fastapi.testclient import TestClient

from app.ai import GeminiLeakAnalyzer
from app.config import Settings
from app.db import LeakEventRepository
from app.main import create_app

INTERNAL_KEY = "test-internal-key"
AUTH_HEADERS = {"X-Internal-Api-Key": INTERNAL_KEY}

T0 = datetime(2026, 11, 29, 10, 0, 0, tzinfo=UTC)


class _FakeCursor:
    def __init__(self, responses: list[list[tuple[Any, ...]]]) -> None:
        self._responses = list(responses)

    def execute(self, query: str, params: dict[str, Any]) -> None:
        return None

    def fetchall(self) -> list[tuple[Any, ...]]:
        return self._responses.pop(0)

    def __enter__(self) -> "_FakeCursor":
        return self

    def __exit__(self, exc_type: Any, exc: Any, tb: Any) -> None:
        return None


class _FakeConnection:
    def __init__(self, responses: list[list[tuple[Any, ...]]]) -> None:
        self._responses = responses

    def cursor(self) -> _FakeCursor:
        return _FakeCursor(self._responses)

    def __enter__(self) -> "_FakeConnection":
        return self

    def __exit__(self, exc_type: Any, exc: Any, tb: Any) -> None:
        return None


def test_analyze_endpoint_end_to_end_pipeline():
    u1 = UUID("11111111-1111-1111-1111-111111111111")
    u2 = UUID("22222222-2222-2222-2222-222222222222")
    tok1 = UUID("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa")
    tok2 = UUID("bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb")
    book_id = UUID("33333333-3333-3333-3333-333333333333")
    sec1 = UUID("44444444-4444-4444-4444-444444444444")

    db_rows = [
        # 1. tokens
        [
            (tok1, u1, book_id, "Clean Code", T0, T0 + timedelta(minutes=30), "a@lms.local", "Nguyen Van A", "USER", "ACTIVE"),
            (tok2, u2, book_id, "Clean Code", T0, T0 + timedelta(minutes=30), "b@lms.local", "Tran Thi B", "USER", "ACTIVE"),
        ],
        # 2. canary_reading_event (SUSPICIOUS)
        [
            (tok1, u1, book_id, "Clean Code", T0 + timedelta(minutes=1), "SUSPICIOUS", "copy-shortcut", "10.0.0.1", "a@lms.local", "Nguyen Van A", "USER", "ACTIVE"),
            (tok2, u2, book_id, "Clean Code", T0 + timedelta(minutes=2), "SUSPICIOUS", "print-shortcut", "10.0.0.2", "b@lms.local", "Tran Thi B", "USER", "ACTIVE"),
        ],
        # 3. security_event_log
        [
            (sec1, u2, T0 + timedelta(minutes=3), "DEVTOOLS_DETECTED", "Debugger", None, None, "10.0.0.2", "b@lms.local", "Tran Thi B", "USER", "ACTIVE"),
        ],
        # 4. book_preview_session without canary token, 5. book_preview_event, 6. book_preview_distribution
        [],
        [],
        [],
    ]

    ai_json = json.dumps(
        {
            "summary": "U1 có dấu hiệu rủi ro cao nhất.",
            "judgments": [
                {
                    # Candidates are aliased by deterministic order: u2 (score 2) -> U1, u1 -> U2
                    "user_alias": "U1",
                    "risk_level": "HIGH",
                    "confidence": 0.9,
                    "detected_combinations": ["Kết hợp mở DevTools và thử in PDF"],
                    "reasoning": "Có tổ hợp hành vi trích xuất rõ ràng trong cùng phiên.",
                },
                {
                    "user_alias": "U2",
                    "risk_level": "LOW",
                    "confidence": 0.4,
                    "detected_combinations": ["Thử copy nội dung"],
                    "reasoning": "Mới có một thao tác sao chép đơn lẻ.",
                },
            ],
        }
    )

    settings = Settings(_env_file=None, gemini_api_key="test-key", internal_api_key=INTERNAL_KEY)
    repo = LeakEventRepository(connection_factory=lambda: _FakeConnection(db_rows))
    prompts: list[str] = []

    def fake_caller(**kwargs: Any) -> Any:
        prompts.append(kwargs["input"])
        return SimpleNamespace(output_text=ai_json)

    analyzer = GeminiLeakAnalyzer(settings, interaction_caller=fake_caller)
    client = TestClient(create_app(settings=settings, repository=repo, analyzer=analyzer), headers=AUTH_HEADERS)

    response = client.post(
        "/api/v1/leak-predictions/analyze",
        json={
            "from": T0.isoformat(),
            "to": (T0 + timedelta(hours=1)).isoformat(),
            "book_id": str(book_id),
            "top_k": 10,
        },
    )

    assert response.status_code == 200
    body = response.json()
    assert body["window"]["book_id"] == str(book_id)
    assert "from" in body["window"]
    assert body["total_candidates_evaluated"] == 2
    assert body["model"] == "gemini-3.1-flash-lite"
    assert [item["user_id"] for item in body["ranked_suspects"]] == [str(u2), str(u1)]
    assert body["ranked_suspects"][0]["deterministic_score"] == 9.7
    assert body["ranked_suspects"][0]["raw_score"] == 7.0
    assert body["ranked_suspects"][0]["breakdown"] == {"devtools": 4.0, "print": 3.0}
    assert body["ranked_suspects"][0]["capped_counts"] == {"devtools": 1, "print": 1}
    assert [item["rank"] for item in body["ranked_suspects"]] == [1, 2]
    assert body["ranked_suspects"][0]["score_risk_level"] == "LOW"
    assert body["ranked_suspects"][0]["context_points"] == {}
    assert body["ranked_suspects"][0]["risk_level"] == "HIGH"
    assert body["ranked_suspects"][0]["ai_above_score"] is True
    assert body["ranked_suspects"][1]["score_risk_level"] == "LOW"
    assert body["ranked_suspects"][1]["ai_above_score"] is False
    assert "recommended_action" not in body["ranked_suspects"][0]
    assert body["summary"] == "b@lms.local có dấu hiệu rủi ro cao nhất."

    assert len(prompts) == 1
    for secret in ("b@lms.local", "Tran Thi B", str(u1), str(u2), str(tok1), "10.0.0.2"):
        assert secret not in prompts[0]


def test_analyze_empty_body_returns_empty_list_when_no_candidates():
    settings = Settings(_env_file=None, gemini_api_key="", internal_api_key=INTERNAL_KEY)
    repo = LeakEventRepository(connection_factory=lambda: _FakeConnection([[], [], [], [], [], []]))
    analyzer = GeminiLeakAnalyzer(settings)
    client = TestClient(create_app(settings=settings, repository=repo, analyzer=analyzer), headers=AUTH_HEADERS)

    response = client.post("/api/v1/leak-predictions/analyze")

    assert response.status_code == 200
    body = response.json()
    assert body["total_candidates_evaluated"] == 0
    assert body["ranked_suspects"] == []


def test_analyze_rejects_invalid_book_id_and_reversed_window():
    settings = Settings(_env_file=None, gemini_api_key="test-key", internal_api_key=INTERNAL_KEY)
    repo = LeakEventRepository(connection_factory=lambda: _FakeConnection([[], [], [], [], [], []]))
    analyzer = GeminiLeakAnalyzer(settings)
    client = TestClient(create_app(settings=settings, repository=repo, analyzer=analyzer), headers=AUTH_HEADERS)

    bad_book = client.post(
        "/api/v1/leak-predictions/analyze",
        json={"book_id": "invalid-uuid"},
    )
    assert bad_book.status_code == 422

    bad_window = client.post(
        "/api/v1/leak-predictions/analyze",
        json={
            "from": (T0 + timedelta(hours=2)).isoformat(),
            "to": T0.isoformat(),
        },
    )
    assert bad_window.status_code == 422


def test_analyze_returns_503_when_gemini_key_missing_with_candidates():
    u1 = UUID("11111111-1111-1111-1111-111111111111")
    tok1 = UUID("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa")
    book_id = UUID("33333333-3333-3333-3333-333333333333")
    db_rows = [
        [],
        [(tok1, u1, book_id, "Clean Code", T0, "SUSPICIOUS", "copy", None, "a@lms.local", "A", "USER", "ACTIVE")],
        [],
        [],
        [],
        [],
    ]

    settings = Settings(_env_file=None, gemini_api_key="", internal_api_key=INTERNAL_KEY)
    repo = LeakEventRepository(connection_factory=lambda: _FakeConnection(db_rows))
    analyzer = GeminiLeakAnalyzer(settings)
    client = TestClient(create_app(settings=settings, repository=repo, analyzer=analyzer), headers=AUTH_HEADERS)

    response = client.post("/api/v1/leak-predictions/analyze")

    assert response.status_code == 503


def test_analyze_returns_503_when_database_unavailable():
    def broken_conn():
        raise psycopg.OperationalError("connection refused")

    settings = Settings(_env_file=None, gemini_api_key="test-key", internal_api_key=INTERNAL_KEY)
    repo = LeakEventRepository(connection_factory=broken_conn)
    analyzer = GeminiLeakAnalyzer(settings)
    client = TestClient(create_app(settings=settings, repository=repo, analyzer=analyzer), headers=AUTH_HEADERS)

    response = client.post("/api/v1/leak-predictions/analyze")

    assert response.status_code == 503
    assert response.json()["detail"] == "Database unavailable."


def _empty_client(settings: Settings, headers: dict[str, str] | None = None) -> TestClient:
    repo = LeakEventRepository(connection_factory=lambda: _FakeConnection([[], [], [], [], [], []]))
    return TestClient(
        create_app(settings=settings, repository=repo, analyzer=GeminiLeakAnalyzer(settings)),
        headers=headers or {},
    )


def test_analyze_requires_internal_api_key():
    settings = Settings(_env_file=None, internal_api_key=INTERNAL_KEY)

    missing = _empty_client(settings).post("/api/v1/leak-predictions/analyze", json={})
    wrong = _empty_client(settings, {"X-Internal-Api-Key": "guess"}).post(
        "/api/v1/leak-predictions/analyze", json={}
    )
    ok = _empty_client(settings, AUTH_HEADERS).post("/api/v1/leak-predictions/analyze", json={})

    assert missing.status_code == 401
    assert wrong.status_code == 401
    assert ok.status_code == 200


def test_analyze_fails_closed_when_internal_api_key_not_configured():
    settings = Settings(_env_file=None, internal_api_key="")

    response = _empty_client(settings, {"X-Internal-Api-Key": ""}).post(
        "/api/v1/leak-predictions/analyze", json={}
    )

    assert response.status_code == 503
    assert "INTERNAL_API_KEY" in response.json()["detail"]


def test_health_stays_public_without_internal_api_key():
    settings = Settings(_env_file=None, internal_api_key=INTERNAL_KEY)

    response = _empty_client(settings).get("/health")

    assert response.status_code == 200
    assert response.json()["internal_api_key_configured"] is True


def test_analyze_lists_canary_match_first_without_calling_gemini_for_zero_scores():
    u1 = UUID("11111111-1111-1111-1111-111111111111")
    u9 = UUID("99999999-9999-9999-9999-999999999999")
    tok1 = UUID("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa")
    book_id = UUID("33333333-3333-3333-3333-333333333333")
    db_rows = [
        [(tok1, u1, book_id, "Clean Code", T0, T0 + timedelta(minutes=30), "a@lms.local", "A", "USER", "ACTIVE")],
        [],
        [],
        [],
        [],
        [],
        [(u9, "leaker@lms.local", "Le Van C", "USER", "ACTIVE")],
    ]
    # canary_match_points=0: no evidence scores, so there is nothing for Gemini to weigh
    settings = Settings(_env_file=None, gemini_api_key="", internal_api_key=INTERNAL_KEY, canary_match_points=0)
    repo = LeakEventRepository(connection_factory=lambda: _FakeConnection(db_rows))
    client = TestClient(
        create_app(settings=settings, repository=repo, analyzer=GeminiLeakAnalyzer(settings)), headers=AUTH_HEADERS
    )

    response = client.post(
        "/api/v1/leak-predictions/analyze",
        json={"book_id": str(book_id), "direct_match_user_ids": [str(u9)]},
    )

    assert response.status_code == 200
    suspects = response.json()["ranked_suspects"]
    assert [(item["rank"], item["email"], item["direct_match"]) for item in suspects] == [
        (1, "leaker@lms.local", True),
        (2, "a@lms.local", False),
    ]


def test_analyze_rejects_invalid_direct_match_user_id():
    settings = Settings(_env_file=None, gemini_api_key="", internal_api_key=INTERNAL_KEY)
    repo = LeakEventRepository(connection_factory=lambda: _FakeConnection([]))
    client = TestClient(
        create_app(settings=settings, repository=repo, analyzer=GeminiLeakAnalyzer(settings)), headers=AUTH_HEADERS
    )

    response = client.post("/api/v1/leak-predictions/analyze", json={"direct_match_user_ids": ["nope"]})

    assert response.status_code == 422


def test_analyze_accepts_page_number_and_capture_time_and_echoes_them():
    book_id = UUID("33333333-3333-3333-3333-333333333333")
    settings = Settings(_env_file=None, gemini_api_key="", internal_api_key=INTERNAL_KEY)
    repo = LeakEventRepository(connection_factory=lambda: _FakeConnection([[], [], [], [], [], []]))
    client = TestClient(
        create_app(settings=settings, repository=repo, analyzer=GeminiLeakAnalyzer(settings)), headers=AUTH_HEADERS
    )

    response = client.post(
        "/api/v1/leak-predictions/analyze",
        json={"book_id": str(book_id), "page_number": 12, "captured_at": "2026-11-29T10:30:00Z"},
    )

    assert response.status_code == 200
    body = response.json()
    assert body["image_signals"]["page_number"] == 12
    assert body["image_signals"]["captured_at"].startswith("2026-11-29T10:30:00")


def test_analyze_rejects_invalid_page_number():
    settings = Settings(_env_file=None, gemini_api_key="", internal_api_key=INTERNAL_KEY)
    repo = LeakEventRepository(connection_factory=lambda: _FakeConnection([]))
    client = TestClient(
        create_app(settings=settings, repository=repo, analyzer=GeminiLeakAnalyzer(settings)), headers=AUTH_HEADERS
    )

    assert client.post("/api/v1/leak-predictions/analyze", json={"page_number": 0}).status_code == 422
