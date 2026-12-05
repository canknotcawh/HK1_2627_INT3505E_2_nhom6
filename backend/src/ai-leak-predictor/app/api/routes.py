import logging
from datetime import UTC, datetime, timedelta
from uuid import UUID

import psycopg
from fastapi import APIRouter, Body, Depends, HTTPException, Request
from pydantic import BaseModel, ConfigDict, Field

from app.api.security import require_internal_api_key
from app.ai import (
    GeminiConfigurationError,
    GeminiLeakAnalyzer,
    GeminiServiceError,
    LeakAnalysisResponse,
)
from app.ai.watermark_reader import WatermarkReader
from app.config import Settings
from app.db import InvalidBookIdError, InvalidUserIdError, LeakEventRepository
from app.scoring import aggregate_user_risks

logger = logging.getLogger(__name__)

router = APIRouter(
    prefix="/api/v1/leak-predictions",
    tags=["leak-predictions"],
    dependencies=[Depends(require_internal_api_key)],
)


class AnalyzeLeakRequest(BaseModel):
    model_config = ConfigDict(populate_by_name=True)

    window_from: datetime | None = Field(default=None, alias="from")
    to: datetime | None = None
    book_id: str | None = None
    top_k: int | None = Field(default=None, ge=1, le=100)
    # Users the code on the leaked image points at (resolved by LMS): scored with the canary-match evidence
    # and listed first, flagged when another reader outscores them
    direct_match_user_ids: list[str] = Field(default_factory=list, max_length=10)
    # What the admin knows about the leaked image: which page it shows and when it was taken (both optional)
    page_number: int | None = Field(default=None, ge=1, le=100_000)
    captured_at: datetime | None = None


def _ensure_utc(dt: datetime) -> datetime:
    if dt.tzinfo is None:
        return dt.replace(tzinfo=UTC)
    return dt


@router.post(
    "/analyze",
    response_model=LeakAnalysisResponse,
    response_model_by_alias=True,
)
def analyze_leaks(
    request: Request,
    payload: AnalyzeLeakRequest | None = Body(default=None),
) -> LeakAnalysisResponse:
    settings: Settings = request.app.state.settings
    repository: LeakEventRepository = request.app.state.repository
    analyzer: GeminiLeakAnalyzer = request.app.state.analyzer

    body = payload or AnalyzeLeakRequest()
    window_to = _ensure_utc(body.to) if body.to is not None else datetime.now(UTC)
    window_from = (
        _ensure_utc(body.window_from)
        if body.window_from is not None
        else window_to - timedelta(days=settings.default_lookback_days)
    )
    if window_from > window_to:
        raise HTTPException(
            status_code=422,
            detail="Invalid time window: 'from' must be earlier than or equal to 'to'.",
        )

    cleaned_book_id = body.book_id.strip() if body.book_id and body.book_id.strip() else None
    top_k = body.top_k if body.top_k is not None else settings.default_top_k

    try:
        fetched = repository.fetch_window(
            window_from=window_from,
            window_to=window_to,
            book_id=cleaned_book_id,
            user_ids=body.direct_match_user_ids,
        )
    except (InvalidBookIdError, InvalidUserIdError) as exc:
        raise HTTPException(status_code=422, detail=str(exc)) from exc
    except (psycopg.Error, OSError) as exc:
        logger.warning("LMS database unavailable: %s", exc)
        raise HTTPException(status_code=503, detail="Database unavailable.") from exc

    aggregation = aggregate_user_risks(
        users=fetched.users,
        tokens=fetched.tokens,
        canary_events=fetched.canary_events,
        security_events=fetched.security_events,
        book_id=cleaned_book_id,
        weights=settings.group_weights,
        caps=settings.group_caps,
        dedup_seconds=settings.dedup_seconds,
        session_gap_minutes=settings.session_gap_minutes,
        top_k=top_k,
        multi_ip_min=settings.context_multi_ip_min,
        multi_ip_points=settings.context_multi_ip_points,
        pinned_user_ids=[str(UUID(uid.strip())) for uid in body.direct_match_user_ids],
        canary_match_points=settings.canary_match_points,
        conflict_margin=settings.conflict_score_margin,
        page_views=fetched.page_views,
        image_page_number=body.page_number,
        captured_at=_ensure_utc(body.captured_at) if body.captured_at is not None else None,
        page_config=settings.page_evidence,
    )

    try:
        return analyzer.analyze(
            window_from=window_from,
            window_to=window_to,
            book_id=cleaned_book_id,
            aggregation=aggregation,
        )
    except (GeminiConfigurationError, GeminiServiceError) as exc:
        raise HTTPException(status_code=503, detail=str(exc)) from exc


_MAX_WATERMARK_IMAGE_BYTES = 10 * 1024 * 1024
_WATERMARK_IMAGE_TYPES = {"image/png", "image/jpeg", "image/webp"}


@router.post("/read-watermark")
async def read_watermark(request: Request) -> dict[str, list[str]]:
    """Đọc chữ watermark (email, mã CNR, ngày giờ) trên ảnh rò; ảnh gửi nguyên bytes, Content-Type là ảnh."""
    settings: Settings = request.app.state.settings
    mime = request.headers.get("content-type", "").split(";")[0].strip().lower()
    if mime not in _WATERMARK_IMAGE_TYPES:
        raise HTTPException(status_code=415, detail="Only PNG, JPEG or WebP images are accepted.")
    image = await request.body()
    if not image or len(image) > _MAX_WATERMARK_IMAGE_BYTES:
        raise HTTPException(status_code=413, detail="Image is empty or larger than 10 MB.")
    try:
        return WatermarkReader(settings).read(image, mime)
    except (GeminiConfigurationError, GeminiServiceError) as exc:
        raise HTTPException(status_code=503, detail=str(exc)) from exc
