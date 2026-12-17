import json

import httpx
import pytest

from app.ai.workers_ai import AssessmentError, assess
from app.config import Settings


def settings(fallback="@cf/openai/gpt-oss-120b"):
    return Settings(_env_file=None, cloudflare_account_id="a" * 32, cloudflare_api_token="primary",
                    cloudflare_fallback_model=fallback)


def verdict(alias="U1"):
    return json.dumps({"summary": "test", "judgments": [
        {"user_alias": alias, "risk_level": "LOW", "confidence": 0.4, "reasoning": "test"}
    ]})


@pytest.mark.parametrize("failure", [None, 429, "invalid", "alias", "timeout"])
def test_model_selection(monkeypatch, failure):
    calls = []

    def post(url, headers, json, timeout):
        calls.append(json["model"])
        req = httpx.Request("POST", url)
        if len(calls) == 1:
            assert req.url.host == "api.cloudflare.com"
            assert headers["Authorization"] == "Bearer primary"
            assert json["response_format"]["json_schema"]["strict"]
            assert json["max_tokens"] > 256
            if failure == "timeout":
                raise httpx.ReadTimeout("timeout")
            content = {"alias": verdict("U2"), "invalid": None}.get(failure, verdict())
            return httpx.Response(429 if failure == 429 else 200, request=req,
                                  json={"choices": [{"message": {"content": content}}]})
        assert req.url.host == "api.cloudflare.com"
        assert headers["Authorization"] == "Bearer primary"
        return httpx.Response(200, request=req, json={"choices": [{"message": {"content": verdict()}}]})

    monkeypatch.setattr(httpx, "post", post)
    config = settings()
    result, model = assess(config, "test", "data", {"U1"})
    assert result.summary == "test"
    assert model == (config.cloudflare_fallback_model if failure else config.cloudflare_model)
    assert calls == list(config.assessment_models)[:2 if failure else 1]


def test_no_backup_masks_error(monkeypatch, caplog):
    def post(url, **kwargs):
        assert "cloudflare.com" in url
        raise httpx.ReadTimeout("private data")

    monkeypatch.setattr(httpx, "post", post)
    with pytest.raises(AssessmentError) as caught:
        assess(settings(""), "test", "data", {"U1"})
    assert "private data" not in str(caught.value) + caplog.text


def test_duplicate_fallback_is_not_retried():
    config = settings(" @cf/openai/gpt-oss-20b ")
    assert config.assessment_models == (config.cloudflare_model,)
