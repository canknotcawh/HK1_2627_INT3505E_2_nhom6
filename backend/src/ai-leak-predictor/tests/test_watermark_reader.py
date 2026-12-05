import pytest

from app.ai import GeminiConfigurationError, GeminiServiceError
from app.ai.watermark_reader import WatermarkReader, parse_watermark_output
from app.config import Settings


def test_parse_keeps_valid_values_and_strips_cnr_prefix() -> None:
    out = parse_watermark_output(
        '{"emails": ["User.Test@LMS.local", "not-an-email", "user.test@lms.local"],'
        ' "cnr_codes": ["CNR-Dkt", "cnr_Dkt", "bad code!"], "datetimes": ["05/12/2026", 7]}'
    )
    assert out["emails"] == ["user.test@lms.local"]
    assert out["cnr_codes"] == ["Dkt"]
    assert out["datetimes"] == ["05/12/2026"]


def test_parse_rejects_non_json_and_non_object() -> None:
    with pytest.raises(GeminiServiceError):
        parse_watermark_output("not json")
    with pytest.raises(GeminiServiceError):
        parse_watermark_output("[1, 2]")


def test_read_requires_api_key() -> None:
    with pytest.raises(GeminiConfigurationError):
        WatermarkReader(Settings(gemini_api_key="")).read(b"x", "image/png")


def test_read_uses_injected_caller() -> None:
    reader = WatermarkReader(
        Settings(gemini_api_key="k"),
        caller=lambda model, image, mime: '{"emails": ["a@b.co"], "cnr_codes": ["abc123"], "datetimes": []}',
    )
    assert reader.read(b"x", "image/png")["cnr_codes"] == ["abc123"]
