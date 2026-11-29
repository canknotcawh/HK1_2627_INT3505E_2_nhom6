from fastapi import FastAPI
import uvicorn

from app.config import Settings, get_settings


def create_app(settings: Settings | None = None) -> FastAPI:
    resolved = settings or get_settings()
    application = FastAPI(
        title="LMS AI Leak Predictor",
        version="0.1.0",
        description="Predicts potential content leakers from canary and security events.",
    )
    application.state.settings = resolved

    @application.get("/health", tags=["health"])
    def health() -> dict[str, object]:
        return {
            "status": "ok",
            "service": "ai-leak-predictor",
            "port": resolved.app_port,
            "model": resolved.gemini_model,
            "gemini_configured": bool(resolved.gemini_api_key.strip()),
        }

    return application


app = create_app()


if __name__ == "__main__":
    cfg = get_settings()
    uvicorn.run("app.main:app", host=cfg.app_host, port=cfg.app_port, reload=True)
