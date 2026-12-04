import hmac

from fastapi import Header, HTTPException, Request

from app.config import Settings

INTERNAL_API_KEY_HEADER = "X-Internal-Api-Key"


def require_internal_api_key(
    request: Request,
    x_internal_api_key: str | None = Header(default=None, alias=INTERNAL_API_KEY_HEADER),
) -> None:
    # Only the LMS Spring backend (which already enforces admin JWT + ROLE_ADMIN) may call
    # analysis routes. Fail closed when no key is configured so a forgotten .env never
    # exposes user data.
    settings: Settings = request.app.state.settings
    expected = settings.internal_api_key.strip()
    if not expected:
        raise HTTPException(
            status_code=503,
            detail="INTERNAL_API_KEY is not configured on the AI service.",
        )
    provided = (x_internal_api_key or "").strip()
    if not provided or not hmac.compare_digest(provided.encode(), expected.encode()):
        raise HTTPException(status_code=401, detail="Invalid or missing internal API key.")
