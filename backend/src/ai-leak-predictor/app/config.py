from functools import lru_cache
from typing import TYPE_CHECKING
from urllib.parse import quote_plus

from pydantic import Field, model_validator
from pydantic_settings import BaseSettings, SettingsConfigDict

if TYPE_CHECKING:
    from app.scoring.page_evidence import PageEvidenceConfig

ACTION_GROUPS: tuple[str, ...] = (
    "watermark-tamper",
    "screenshot",
    "devtools",
    "print",
    "copy",
    "select-all",
    "save",
    "devtools-shortcut",
    "right-click",
    "blur",
)

# Re(w) weight and per-user cap of each action group
# Override any subset with ACTION_WEIGHTS / ACTION_CAPS as JSON, e.g. ACTION_WEIGHTS='{"screenshot": 6}'
DEFAULT_GROUP_WEIGHTS: dict[str, float] = {
    "watermark-tamper": 8.0,
    "screenshot": 5.0,
    "devtools": 4.0,
    "print": 3.0,
    "copy": 2.0,
    "select-all": 2.0,
    "save": 2.0,
    "devtools-shortcut": 1.0,
    "right-click": 1.0,
    "blur": 0.5,
}
DEFAULT_GROUP_CAPS: dict[str, int] = {
    "watermark-tamper": 2,
    "screenshot": 3,
    "devtools": 2,
    "print": 2,
    "copy": 3,
    "select-all": 3,
    "save": 2,
    "devtools-shortcut": 3,
    "right-click": 3,
    "blur": 4,
}


class Settings(BaseSettings):
    # Runtime settings loaded from environment variables or .env

    model_config = SettingsConfigDict(
        env_file=".env",
        env_file_encoding="utf-8",
        extra="ignore",
    )

    # Loopback only: browsers reach this service through the LMS Spring proxy, never directly
    app_host: str = Field(default="127.0.0.1")
    app_port: int = Field(default=6767, ge=1, le=65535)
    # Shared secret with LMS (app.ai-leak.internal-api-key). Empty = analysis routes refuse all calls.
    internal_api_key: str = Field(default="")

    db_host: str = Field(default="localhost")
    db_port: int = Field(default=5433, ge=1, le=65535)
    db_name: str = Field(default="lms")
    db_user: str = Field(default="lms")
    db_password: str = Field(default="lms")

    cloudflare_account_id: str = Field(default="", pattern=r"^(?:[a-fA-F0-9]{32})?$")
    cloudflare_api_token: str = Field(default="", repr=False)
    cloudflare_model: str = "@cf/openai/gpt-oss-20b"
    cloudflare_fallback_model: str = "@cf/openai/gpt-oss-120b"
    assessment_timeout_seconds: float = Field(default=35, gt=0)

    @property
    def assessment_models(self) -> tuple[str, ...]:
        if not self.cloudflare_api_token.strip():
            return self.gemini_model_candidates
        primary = self.cloudflare_model.strip()
        fallback = self.cloudflare_fallback_model.strip()
        return (primary, fallback) if fallback and fallback != primary else (primary,)

    gemini_api_key: str = Field(default="")
    gemini_model: str = Field(default="gemini-3.1-flash-lite")
    gemini_fallback_models: str = Field(default="gemini-3.8-flash,gemini-3.5-flash-lite")
    gemini_timeout_seconds: float = Field(default=20.0, gt=0)

    default_lookback_days: int = Field(default=30, ge=1, le=365)
    default_top_k: int = Field(default=10, ge=1, le=100)
    dedup_seconds: int = Field(default=2, ge=0)
    session_gap_minutes: int = Field(default=30, ge=1)

    # Context points: reading from at least N distinct IPs adds points to Re(w)
    context_multi_ip_min: int = Field(default=3, ge=2)
    context_multi_ip_points: float = Field(default=3.0, ge=0)

    # Evidence: the code on the leaked image points at this reader. Strong but one evidence among others,
    # so a reader with very heavy behaviour can still outscore it (it never pins the ranking by itself)
    canary_match_points: float = Field(default=40.0, ge=0)
    # Gap (on the 0-100 score) at which another reader outscoring the canary match counts as a conflict
    # instead of just "review"
    conflict_score_margin: float = Field(default=10.0, gt=0, le=100)

    # Evidence that depends on what the image shows. Each only counts when its input exists (page number or
    # capture time given by the admin, page-view data recorded), and is left out of the score ceiling otherwise
    viewed_page_points: float = Field(default=10.0, ge=0)
    near_capture_points: float = Field(default=3.0, ge=0)
    near_capture_minutes: int = Field(default=60, ge=1, le=1440)
    dense_paging_points: float = Field(default=3.0, ge=0)
    dense_paging_pages: int = Field(default=10, ge=2)
    dense_paging_seconds: int = Field(default=60, ge=1)

    # Partial overrides of DEFAULT_GROUP_WEIGHTS / DEFAULT_GROUP_CAPS
    action_weights: dict[str, float] = Field(default_factory=dict)
    action_caps: dict[str, int] = Field(default_factory=dict)

    # Lower bounds of the MEDIUM / HIGH / CRITICAL bands on the 0-100 Re(w) score; below MEDIUM is LOW
    score_band_medium: float = Field(default=10.0, gt=0, le=100)
    score_band_high: float = Field(default=25.0, gt=0, le=100)
    score_band_critical: float = Field(default=50.0, gt=0, le=100)

    @model_validator(mode="after")
    def _check_scoring(self) -> "Settings":
        if not self.score_band_medium < self.score_band_high < self.score_band_critical:
            raise ValueError(
                "Score bands must increase: SCORE_BAND_MEDIUM < SCORE_BAND_HIGH < SCORE_BAND_CRITICAL."
            )
        unknown = (set(self.action_weights) | set(self.action_caps)) - set(ACTION_GROUPS)
        if unknown:
            raise ValueError(f"Unknown action groups in ACTION_WEIGHTS/ACTION_CAPS: {sorted(unknown)}.")
        if any(weight < 0 for weight in self.action_weights.values()):
            raise ValueError("ACTION_WEIGHTS values must be >= 0.")
        if any(cap < 1 for cap in self.action_caps.values()):
            raise ValueError("ACTION_CAPS values must be >= 1.")
        if self.max_raw_score <= 0:
            raise ValueError("At least one action group must have a positive weight.")
        return self

    @property
    def group_weights(self) -> dict[str, float]:
        return {**DEFAULT_GROUP_WEIGHTS, **self.action_weights}

    @property
    def group_caps(self) -> dict[str, int]:
        return {**DEFAULT_GROUP_CAPS, **self.action_caps}

    @property
    def max_raw_score(self) -> float:
        # Highest reachable Re(w): every group at its cap plus every context point; 0-100 divides by this
        weights = self.group_weights
        caps = self.group_caps
        actions = sum(weights[group] * caps[group] for group in ACTION_GROUPS)
        return actions + self.context_multi_ip_points

    def score_risk_level(self, score: float) -> str:
        # Code-side risk band of a total score, compared against the AI verdict
        if score >= self.score_band_critical:
            return "CRITICAL"
        if score >= self.score_band_high:
            return "HIGH"
        if score >= self.score_band_medium:
            return "MEDIUM"
        return "LOW"

    @property
    def page_evidence(self) -> "PageEvidenceConfig":
        from app.scoring.page_evidence import PageEvidenceConfig

        return PageEvidenceConfig(
            viewed_page_points=self.viewed_page_points,
            near_capture_points=self.near_capture_points,
            near_capture_minutes=self.near_capture_minutes,
            dense_paging_points=self.dense_paging_points,
            dense_paging_seconds=self.dense_paging_seconds,
            dense_paging_pages=self.dense_paging_pages,
        )

    @property
    def gemini_model_candidates(self) -> tuple[str, ...]:
        seen: list[str] = []
        for raw in [self.gemini_model, *self.gemini_fallback_models.split(",")]:
            name = raw.strip()
            if name and name not in seen:
                seen.append(name)
        return tuple(seen)

    @property
    def database_url(self) -> str:
        user = quote_plus(self.db_user)
        password = quote_plus(self.db_password)
        return (
            f"postgresql://{user}:{password}@"
            f"{self.db_host}:{self.db_port}/{self.db_name}"
        )


@lru_cache
def get_settings() -> Settings:
    return Settings()
