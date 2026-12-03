from functools import lru_cache
from urllib.parse import quote_plus

from pydantic import Field
from pydantic_settings import BaseSettings, SettingsConfigDict

ACTION_GROUPS: tuple[str, ...] = (
    "right-click",
    "save",
    "print",
    "screenshot",
    "select-all",
    "copy",
    "devtools",
    "watermark-tamper",
)

# v0: equal weights for all suspicious action groups; tune per group in future iterations
DEFAULT_GROUP_WEIGHTS: dict[str, float] = {group: 1.0 for group in ACTION_GROUPS}


class Settings(BaseSettings):
    # Runtime settings loaded from environment variables or .env

    model_config = SettingsConfigDict(
        env_file=".env",
        env_file_encoding="utf-8",
        extra="ignore",
    )

    app_host: str = Field(default="0.0.0.0")
    app_port: int = Field(default=6767, ge=1, le=65535)
    cors_allowed_origins: str = Field(
        default="http://localhost:5175,http://127.0.0.1:5175,http://localhost:5173,http://127.0.0.1:5173,http://localhost:3000"
    )

    # Shared secret with LMS (app.ai-leak.internal-api-key). Empty = analysis routes refuse all calls.
    internal_api_key: str = Field(default="")

    db_host: str = Field(default="localhost")
    db_port: int = Field(default=5433, ge=1, le=65535)
    db_name: str = Field(default="lms")
    db_user: str = Field(default="lms")
    db_password: str = Field(default="lms")

    gemini_api_key: str = Field(default="")
    gemini_model: str = Field(default="gemini-4-hydrogen")
    gemini_fallback_models: str = Field(default="gemini-3.8-flash,gemini-3.5-flash-lite")
    gemini_timeout_seconds: float = Field(default=20.0, gt=0)

    default_lookback_days: int = Field(default=7, ge=1, le=365)
    default_top_k: int = Field(default=15, ge=1, le=100)
    dedup_seconds: int = Field(default=2, ge=0)
    event_cap: int = Field(default=3, ge=1)
    session_gap_minutes: int = Field(default=30, ge=1)

    @property
    def gemini_model_candidates(self) -> tuple[str, ...]:
        seen: list[str] = []
        for raw in [self.gemini_model, *self.gemini_fallback_models.split(",")]:
            name = raw.strip()
            if name and name not in seen:
                seen.append(name)
        return tuple(seen)

    @property
    def cors_origins_list(self) -> list[str]:
        return [
            origin.strip()
            for origin in self.cors_allowed_origins.split(",")
            if origin.strip()
        ]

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
