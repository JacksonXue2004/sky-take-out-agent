"""Settings, read from environment variables. See .env.example for what each one means."""
import os
from dataclasses import dataclass


@dataclass(frozen=True)
class Settings:
    backend_url: str
    internal_token: str
    llm_base_url: str
    llm_api_key: str
    llm_model: str
    llm_timeout_seconds: float
    max_steps: int
    history_messages: int
    # "google" for Gemini through its own API, "openai" for any OpenAI-compatible API.
    llm_provider: str = "openai"

    @property
    def llm_configured(self) -> bool:
        return bool(self.llm_api_key and self.llm_model)


def load_settings() -> Settings:
    return Settings(
        backend_url=os.getenv("BACKEND_URL", "http://localhost:8080").rstrip("/"),
        internal_token=os.getenv("INTERNAL_TOKEN", ""),
        llm_base_url=os.getenv("LLM_BASE_URL", ""),
        llm_api_key=os.getenv("LLM_API_KEY", ""),
        llm_model=os.getenv("LLM_MODEL", ""),
        llm_timeout_seconds=float(os.getenv("LLM_TIMEOUT_SECONDS", "30")),
        max_steps=int(os.getenv("MAX_STEPS", "12")),
        history_messages=int(os.getenv("HISTORY_MESSAGES", "20")),
        llm_provider=os.getenv("LLM_PROVIDER", "openai").strip().lower(),
    )
