from fastapi.testclient import TestClient

from app.config import DEFAULT_GROUP_WEIGHTS, Settings
from app.main import create_app


def test_default_settings():
    settings = Settings(_env_file=None)
    assert settings.app_port == 6767
    assert settings.gemini_model == "gemini-4-hydrogen"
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
        "gemini_configured": False,
    }
