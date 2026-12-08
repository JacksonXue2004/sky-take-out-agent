"""The chat model the agent talks to, chosen by LLM_PROVIDER."""
import httpx2
import openai
from google.genai import errors as genai_errors
from langchain_core.exceptions import ModelError
from langchain_google_genai import ChatGoogleGenerativeAI
from langchain_google_genai.chat_models import ChatGoogleGenerativeAIError
from langchain_openai import ChatOpenAI

from app.config import Settings

PROVIDERS = ("google", "openai")

# What a failed model call raises: timeouts, rate limits (a used-up free tier answers 429), bad keys,
# provider outages. Both integrations turn most of them into LangChain's ModelError, and the SDKs' own base
# classes catch the rest. The Google SDK doesn't wrap network errors: a Gemini timeout arrives as an error
# from httpx2, the HTTP client under both SDKs (a different package from the httpx this service uses).
LLM_ERRORS = (ModelError, openai.APIError, ChatGoogleGenerativeAIError, genai_errors.APIError, httpx2.TransportError)


def build_model(settings: Settings):
    if settings.llm_provider == "google":
        # Gemini through its own API rather than its OpenAI-compatible endpoint. Gemini 3 models attach a
        # thought signature to each tool call and reject the next request with a 400 unless it comes back
        # unchanged. ChatOpenAI drops it, so that endpoint fails right after the first tool call.
        return ChatGoogleGenerativeAI(
            model=settings.llm_model, google_api_key=settings.llm_api_key, timeout=settings.llm_timeout_seconds,
            # Two attempts, so one retry as on the OpenAI side. In this SDK 1 means no retry, and 0 means its
            # default of 5.
            max_retries=2,
            # Google advises against lowering Gemini 3's default temperature of 1.0, which can make the model
            # loop or do worse. None leaves it to the model instead of this library's 0.7.
            temperature=None)
    if settings.llm_provider == "openai":
        # Any OpenAI-compatible API with tool calling, such as Groq, OpenRouter or DeepSeek.
        return ChatOpenAI(model=settings.llm_model, api_key=settings.llm_api_key,
                          base_url=settings.llm_base_url or None, timeout=settings.llm_timeout_seconds,
                          max_retries=1, temperature=0)
    raise ValueError(f"LLM_PROVIDER must be one of {', '.join(PROVIDERS)}, not {settings.llm_provider!r}")
