"""HTTP entry point. Only the Spring Boot backend calls it, proven by the shared INTERNAL_TOKEN.

POST /chat   {"thread_id": "user-7:<uuid>", "message": "..."}
             headers X-Internal-Token (shared secret) and X-User-Token (short-lived customer token)
          -> {"reply": "...", "cart_changed": true}
GET /healthz
"""
import hmac
import logging
from contextlib import asynccontextmanager

import httpx
import openai
from dotenv import load_dotenv
from fastapi import FastAPI, Header, HTTPException
from langchain_core.messages import AIMessage, HumanMessage, ToolMessage
from langchain_openai import ChatOpenAI
from langgraph.checkpoint.memory import InMemorySaver
from langgraph.errors import GraphRecursionError
from pydantic import BaseModel, Field

from app.agent import build_graph
from app.backend import Backend
from app.config import Settings, load_settings
from app.tools import CART_TOOLS, TOOLS

log = logging.getLogger(__name__)

TOO_MANY_STEPS = "Sorry, that took me too many steps. Could you ask again in a simpler way?"


class ChatRequest(BaseModel):
    # Built by the backend from the verified user id, so one customer cannot reach another's conversation.
    thread_id: str = Field(pattern=r"^user-\d+:[A-Za-z0-9-]{8,64}$")
    message: str = Field(min_length=1, max_length=1000)


class ChatReply(BaseModel):
    reply: str
    cart_changed: bool


def final_text(messages: list) -> str:
    last = messages[-1] if messages else None
    if not isinstance(last, AIMessage):
        return TOO_MANY_STEPS
    if isinstance(last.content, str):
        return last.content.strip() or TOO_MANY_STEPS
    # Some providers return a list of content blocks instead of one string.
    text = "".join(b.get("text", "") for b in last.content if isinstance(b, dict))
    return text.strip() or TOO_MANY_STEPS


def changed_cart(messages: list) -> bool:
    """Did a cart tool succeed since the customer's latest message?"""
    starts = [i for i, m in enumerate(messages) if isinstance(m, HumanMessage)]
    since = messages[starts[-1]:] if starts else messages
    return any(isinstance(m, ToolMessage) and m.name in CART_TOOLS and m.status == "success" for m in since)


def create_app(settings: Settings | None = None, model=None, backend_transport=None) -> FastAPI:
    """Tests pass a scripted model and a fake backend transport; production builds them from settings."""
    settings = settings or load_settings()
    if model is None and settings.llm_configured:
        # Any OpenAI-compatible API works: DeepSeek, Gemini's OpenAI endpoint, OpenRouter, Groq, ...
        model = ChatOpenAI(model=settings.llm_model, api_key=settings.llm_api_key,
                           base_url=settings.llm_base_url or None, timeout=settings.llm_timeout_seconds,
                           max_retries=1, temperature=0)
    # Conversations live in memory: a restart forgets them, which is acceptable for a demo.
    graph = build_graph(model, TOOLS, InMemorySaver(), settings.history_messages) if model else None

    @asynccontextmanager
    async def lifespan(app: FastAPI):
        async with httpx.AsyncClient(base_url=settings.backend_url, timeout=10, transport=backend_transport) as http:
            app.state.http = http
            yield

    app = FastAPI(title="Sky Take-Out ordering assistant", lifespan=lifespan)

    @app.get("/healthz")
    async def healthz():
        return {"status": "ok", "llm_configured": graph is not None}

    @app.post("/chat", response_model=ChatReply)
    async def chat(body: ChatRequest, x_internal_token: str = Header(default=""), x_user_token: str = Header(default="")):
        expected = settings.internal_token.encode()
        if not expected or not hmac.compare_digest(x_internal_token.encode(), expected):
            raise HTTPException(status_code=401, detail="invalid internal token")
        if not x_user_token:
            raise HTTPException(status_code=400, detail="missing X-User-Token")
        if graph is None:
            raise HTTPException(status_code=503, detail="no language model is configured")

        config = {
            "configurable": {"thread_id": body.thread_id, "backend": Backend(app.state.http, x_user_token)},
            # Each model call and each tool round is one step; this caps the LLM calls per message.
            "recursion_limit": settings.max_steps,
        }
        try:
            state = await graph.ainvoke({"messages": [HumanMessage(body.message)]}, config)
        except GraphRecursionError:
            messages = (await graph.aget_state(config)).values.get("messages", [])
            return ChatReply(reply=TOO_MANY_STEPS, cart_changed=changed_cart(messages))
        except openai.APIError as e:
            # Timeouts, rate limits (a used-up free tier answers 429), bad keys, provider outages.
            log.warning("LLM call failed: %s", type(e).__name__)
            raise HTTPException(status_code=503, detail="the language model is unavailable") from e
        return ChatReply(reply=final_text(state["messages"]), cart_changed=changed_cart(state["messages"]))

    return app


load_dotenv()
logging.basicConfig(level=logging.INFO)
app = create_app()
