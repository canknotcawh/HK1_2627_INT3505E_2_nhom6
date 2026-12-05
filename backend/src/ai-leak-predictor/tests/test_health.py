from fastapi.testclient import TestClient

import pytest

from app.config import ACTION_GROUPS, DEFAULT_GROUP_CAPS, DEFAULT_GROUP_WEIGHTS, Settings
from app.main import create_app


def test_default_settings():
    settings = Settings(_env_file=None)
    assert settings.app_port == 6767
    assert settings.app_host == "127.0.0.1"
    assert settings.internal_api_key == ""
    assert settings.gemini_model == "gemini-3.1-flash-lite"
    assert settings.gemini_fallback_models == "gemini-3.8-flash,gemini-3.5-flash-lite"
    assert settings.default_lookback_days == 30
    assert settings.default_top_k == 10
    assert settings.dedup_seconds == 2
    assert settings.session_gap_minutes == 30
    assert set(DEFAULT_GROUP_WEIGHTS) == set(DEFAULT_GROUP_CAPS) == set(ACTION_GROUPS)
    assert settings.group_weights == DEFAULT_GROUP_WEIGHTS
    assert settings.context_multi_ip_min == 3
    assert settings.max_raw_score == 72.0  # actions 69 + multi-ip 3


def test_action_weights_and_caps_override_only_given_groups():
    settings = Settings(_env_file=None, action_weights={"screenshot": 6}, action_caps={"copy": 5})

    assert settings.group_weights["screenshot"] == 6.0
    assert settings.group_weights["watermark-tamper"] == 8.0
    assert settings.group_caps["copy"] == 5
    assert settings.max_raw_score == 72.0 + 3 + 4


def test_action_weights_from_env_json(monkeypatch: pytest.MonkeyPatch):
    monkeypatch.setenv("ACTION_WEIGHTS", '{"print": 4}')

    assert Settings(_env_file=None).group_weights["print"] == 4.0


@pytest.mark.parametrize(
    "overrides",
    [
        {"action_weights": {"no-such-group": 1}},
        {"action_caps": {"copy": 0}},
        {"action_weights": {"copy": -1}},
    ],
)
def test_invalid_action_overrides_are_rejected(overrides: dict):
    with pytest.raises(ValueError):
        Settings(_env_file=None, **overrides)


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
        "model": "gemini-3.1-flash-lite",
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
