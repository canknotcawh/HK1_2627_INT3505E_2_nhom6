"""Text-only assessment via Workers AI with model fallback."""
import logging

import httpx

from app.ai.schemas import AiLeakAssessmentOutput
from app.config import Settings

logger = logging.getLogger(__name__)


class AssessmentError(RuntimeError):
    pass


def _format() -> dict:
    schema = AiLeakAssessmentOutput.model_json_schema()
    for obj in [schema, *schema.get("$defs", {}).values()]:
        obj["additionalProperties"] = False
        obj["required"] = list(obj["properties"])
    return {"name": "assessment", "strict": True, "schema": schema}


def _cloudflare(settings: Settings, model: str, instructions: str, prompt: str) -> str:
    response = httpx.post(
        f"https://api.cloudflare.com/client/v4/accounts/{settings.cloudflare_account_id}/ai/v1/chat/completions",
        headers={"Authorization": f"Bearer {settings.cloudflare_api_token.strip()}"},
        json={
            "model": model,
            "messages": [{"role": "system", "content": instructions}, {"role": "user", "content": prompt}],
            "max_tokens": 8192,
            "reasoning_effort": "low",
            "response_format": {"type": "json_schema", "json_schema": _format()},
        },
        timeout=settings.assessment_timeout_seconds,
    )
    response.raise_for_status()
    return response.json()["choices"][0]["message"]["content"]


def assess(
    settings: Settings, instructions: str, prompt: str, aliases: set[str]
) -> tuple[AiLeakAssessmentOutput, str]:
    for model in settings.assessment_models:
        try:
            result = AiLeakAssessmentOutput.model_validate_json(_cloudflare(settings, model, instructions, prompt))
            if len(result.judgments) != len(aliases) or {j.user_alias for j in result.judgments} != aliases:
                raise ValueError("Missing judgments")
            return result, model
        except (httpx.HTTPError, KeyError, IndexError, ValueError, TypeError) as exc:
            # Provider bodies may contain evidence. Log only the failure type and status.
            status = exc.response.status_code if isinstance(exc, httpx.HTTPStatusError) else None
            logger.warning("Assessment failed for %s (%s, status=%s)", model, type(exc).__name__, status)
    raise AssessmentError("No configured Workers AI model returned a valid result.")
