from fastapi.testclient import TestClient

from app.config import DEFAULT_GROUP_WEIGHTS, Settings
from app.main import create_app


def test_default_settings():
    settings = Settings(_env_file=None)
    assert settings.app_port == 6767
    assert settings.app_host == "127.0.0.1"
    assert settings.internal_api_key == ""
    assert settings.gemini_model == "gemini-4-hydrogen"
    assert settings.gemini_fallback_models == "gemini-3.8-flash,gemini-3.5-flash-lite"
    assert settings.dedup_seconds == 2
    assert settings.event_cap == 3
    assert settings.session_gap_minutes == 30
    assert all(weight == 1.0 for weight in DEFAULT_GROUP_WEIGHTS.values())


def test_health_endpoint():
    settings = Settings(_env_file=None, gemini_api_key="")
    client = TestClient(create_app(settings))

    response = client.get("/health")

    assert response.status_code == 200
    payload = response.json()
    assert payload == {
        "status": "ok",
        "service": "ai-leak-predictor",
        "port": 6767,
        "model": "gemini-4-hydrogen",
        "fallback_models": ["gemini-3.8-flash", "gemini-3.5-flash-lite"],
        "gemini_configured": False,
        "internal_api_key_configured": False,
    }


def test_cors_is_not_enabled_because_browsers_go_through_lms_proxy():
    settings = Settings(_env_file=None, gemini_api_key="")
    client = TestClient(create_app(settings))

    response = client.options(
        "/api/v1/leak-predictions/analyze",
        headers={
            "Origin": "http://localhost:5175",
            "Access-Control-Request-Method": "POST",
        },
    )

    assert "access-control-allow-origin" not in response.headers
