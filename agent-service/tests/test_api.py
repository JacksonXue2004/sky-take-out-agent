import dataclasses

import httpx
import httpx2
import openai
from fastapi.testclient import TestClient
from langchain_core.messages import AIMessage
from langchain_google_genai.chat_models import GoogleRateLimitError

from app.config import Settings
from app.main import TOO_MANY_STEPS, create_app
from tests.conftest import TOKEN, FakeBackend, ScriptedModel, calls

SETTINGS = Settings(backend_url="http://backend", internal_token="test-internal-token", llm_base_url="",
                    llm_api_key="", llm_model="", llm_timeout_seconds=30, max_steps=12, history_messages=20)
HEADERS = {"X-Internal-Token": "test-internal-token", "X-User-Token": TOKEN}
BODY = {"thread_id": "user-7:3f2b6c1e-9a4d", "message": "Two kung pao chicken, mild"}
KUNG_PAO_MILD_2 = {"item_type": "dish", "item_id": 101, "quantity": 2, "options": "Mild"}


def client(model, **settings) -> TestClient:
    app = create_app(dataclasses.replace(SETTINGS, **settings), model=model,
                     backend_transport=httpx.MockTransport(FakeBackend().handle))
    return TestClient(app)


def test_only_a_caller_with_the_internal_token_gets_in():
    with client(ScriptedModel()) as c:
        assert c.post("/chat", json=BODY, headers={**HEADERS, "X-Internal-Token": "wrong"}).status_code == 401
        assert c.post("/chat", json=BODY, headers={"X-User-Token": TOKEN}).status_code == 401


def test_an_empty_internal_token_setting_locks_everyone_out():
    with client(ScriptedModel(), internal_token="") as c:
        assert c.post("/chat", json=BODY, headers={**HEADERS, "X-Internal-Token": ""}).status_code == 401


def test_rejects_thread_ids_the_backend_would_not_build():
    with client(ScriptedModel()) as c:
        for thread_id in ["3f2b6c1e-9a4d", "user-7:x", "user-7:abc:user-8:def"]:
            assert c.post("/chat", json={**BODY, "thread_id": thread_id}, headers=HEADERS).status_code == 422


def test_answers_503_while_no_language_model_is_configured():
    with client(None) as c:
        assert c.post("/chat", json=BODY, headers=HEADERS).status_code == 503
        assert c.get("/healthz").json() == {"status": "ok", "llm_configured": False}


def test_replies_and_reports_that_the_cart_changed():
    model = ScriptedModel(calls(("set_cart_item", KUNG_PAO_MILD_2)), AIMessage("Added 2 Kung Pao Chicken (Mild)."))
    with client(model) as c:
        response = c.post("/chat", json=BODY, headers=HEADERS)

    assert response.status_code == 200
    assert response.json() == {"reply": "Added 2 Kung Pao Chicken (Mild).", "cart_changed": True}


def test_a_question_reports_an_unchanged_cart():
    model = ScriptedModel(calls(("view_cart", {})), AIMessage("Your cart is empty."))
    with client(model) as c:
        response = c.post("/chat", json={**BODY, "message": "What is in my cart?"}, headers=HEADERS)

    assert response.json() == {"reply": "Your cart is empty.", "cart_changed": False}


def test_stops_at_the_step_limit_with_a_polite_reply():
    model = ScriptedModel(*[calls(("get_shop_status", {})) for _ in range(10)])
    with client(model, max_steps=4) as c:
        response = c.post("/chat", json=BODY, headers=HEADERS)

    assert response.status_code == 200
    assert response.json() == {"reply": TOO_MANY_STEPS, "cart_changed": False}


def test_an_unreachable_language_model_answers_503():
    error = openai.APIConnectionError(request=httpx.Request("POST", "https://llm.example/v1/chat/completions"))
    with client(ScriptedModel(error)) as c:
        assert c.post("/chat", json=BODY, headers=HEADERS).status_code == 503


def test_a_used_up_free_tier_answers_503():
    used_up = GoogleRateLimitError("Error calling model 'gemini-3.5-flash-lite' (429 RESOURCE_EXHAUSTED)")
    with client(ScriptedModel(used_up)) as c:
        assert c.post("/chat", json=BODY, headers=HEADERS).status_code == 503


def test_a_gemini_call_that_times_out_answers_503():
    with client(ScriptedModel(httpx2.ConnectTimeout("timed out"))) as c:
        assert c.post("/chat", json=BODY, headers=HEADERS).status_code == 503
