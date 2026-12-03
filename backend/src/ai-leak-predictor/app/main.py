from fastapi import FastAPI
from fastapi.middleware.cors import CORSMiddleware
import uvicorn

from app.ai import GeminiLeakAnalyzer
from app.api import router as leak_prediction_router
from app.config import Settings, get_settings
from app.db import LeakEventRepository


def create_app(
    settings: Settings | None = None,
    repository: LeakEventRepository | None = None,
    analyzer: GeminiLeakAnalyzer | None = None,
) -> FastAPI:
    resolved = settings or get_settings()
    application = FastAPI(
        title="LMS AI Leak Predictor",
        version="0.1.0",
        description="Predicts potential content leakers from canary and security events.",
    )
    if resolved.cors_origins_list:
        application.add_middleware(
            CORSMiddleware,
            allow_origins=resolved.cors_origins_list,
            allow_methods=["GET", "POST", "OPTIONS"],
            allow_headers=["*"],
        )
    application.state.settings = resolved
    application.state.repository = repository or LeakEventRepository(resolved)
    application.state.analyzer = analyzer or GeminiLeakAnalyzer(resolved)
    application.include_router(leak_prediction_router)

    @application.get("/health", tags=["health"])
    def health() -> dict[str, object]:
        return {
            "status": "ok",
            "service": "ai-leak-predictor",
            "port": resolved.app_port,
            "model": resolved.gemini_model,
            "fallback_models": list(resolved.gemini_model_candidates[1:]),
            "gemini_configured": bool(resolved.gemini_api_key.strip()),
            "internal_api_key_configured": bool(resolved.internal_api_key.strip()),
        }

    return application


app = create_app()


if __name__ == "__main__":
    cfg = get_settings()
    uvicorn.run("app.main:app", host=cfg.app_host, port=cfg.app_port, reload=True)
