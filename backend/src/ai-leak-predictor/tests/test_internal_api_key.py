from types import SimpleNamespace

import pytest
from fastapi import HTTPException

from app.api.security import require_internal_api_key


def _request(internal_api_key: str):
    return SimpleNamespace(app=SimpleNamespace(state=SimpleNamespace(
        settings=SimpleNamespace(internal_api_key=internal_api_key)
    )))


def _call(internal_api_key: str, header: str | None) -> None:
    require_internal_api_key(_request(internal_api_key), header)


def test_matching_key_is_accepted_and_whitespace_is_ignored():
    _call("secret-key", "secret-key")
    _call(" secret-key ", "  secret-key  ")


def test_missing_or_wrong_key_is_rejected_with_401():
    for provided in (None, "", "wrong-key", "SECRET-KEY"):
        with pytest.raises(HTTPException) as error:
            _call("secret-key", provided)
        assert error.value.status_code == 401


def test_unconfigured_key_fails_closed_with_503():
    for configured in ("", "   "):
        with pytest.raises(HTTPException) as error:
            _call(configured, "anything")
        assert error.value.status_code == 503
