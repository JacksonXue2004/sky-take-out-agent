"""Which chat model LLM_PROVIDER builds, and what it sends."""
import dataclasses

import pytest
from langchain_core.messages import HumanMessage
from langchain_google_genai import ChatGoogleGenerativeAI
from langchain_openai import ChatOpenAI

from app.config import Settings, load_settings
from app.llm import build_model

SETTINGS = Settings(backend_url="http://backend", internal_token="test-internal-token", llm_base_url="",
                    llm_api_key="test-key", llm_model="test-model", llm_timeout_seconds=30, max_steps=12,
                    history_messages=20)


def test_google_builds_gemini_on_its_own_api_with_one_retry_a_timeout_and_the_models_temperature():
    model = build_model(dataclasses.replace(SETTINGS, llm_provider="google", llm_model="gemini-3.5-flash-lite"))

    assert isinstance(model, ChatGoogleGenerativeAI)
    config = model._prepare_request([HumanMessage("hi")])["config"]
    assert config.temperature is None  # left out of the request, so the model's default applies
    assert config.http_options.timeout == 30_000  # milliseconds
    assert config.http_options.retry_options.attempts == 2


def test_openai_builds_a_client_for_any_openai_compatible_api():
    model = build_model(dataclasses.replace(SETTINGS, llm_provider="openai",
                                            llm_base_url="https://api.groq.com/openai/v1"))

    assert isinstance(model, ChatOpenAI)
    assert model.openai_api_base == "https://api.groq.com/openai/v1"
    assert (model.temperature, model.max_retries, model.request_timeout) == (0, 1, 30)


def test_an_unknown_provider_stops_the_service_at_startup():
    with pytest.raises(ValueError, match="LLM_PROVIDER must be one of google, openai, not 'gemini'"):
        build_model(dataclasses.replace(SETTINGS, llm_provider="gemini"))


def test_the_provider_defaults_to_openai_and_ignores_case_and_spaces(monkeypatch):
    monkeypatch.delenv("LLM_PROVIDER", raising=False)
    assert load_settings().llm_provider == "openai"

    monkeypatch.setenv("LLM_PROVIDER", " Google ")
    assert load_settings().llm_provider == "google"
