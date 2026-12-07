import asyncio

import httpx
from langchain_core.messages import AIMessage, HumanMessage, SystemMessage, ToolMessage
from langgraph.checkpoint.memory import InMemorySaver

from app.agent import build_graph, recent_history
from app.backend import Backend
from app.tools import TOOLS
from tests.conftest import TOKEN, FakeBackend, ScriptedModel, calls

KUNG_PAO_MILD_2 = {"item_type": "dish", "item_id": 101, "quantity": 2, "options": "Mild"}


def run(graph, fake: FakeBackend, message: str, thread: str = "user-7:conversation-1", max_steps: int = 12):
    async def go():
        async with httpx.AsyncClient(transport=httpx.MockTransport(fake.handle), base_url="http://backend") as http:
            config = {"configurable": {"thread_id": thread, "backend": Backend(http, TOKEN)},
                      "recursion_limit": max_steps}
            return await graph.ainvoke({"messages": [HumanMessage(message)]}, config)
    return asyncio.run(go())


def test_reads_the_menu_fills_the_cart_and_answers():
    model = ScriptedModel(calls(("get_menu", {})), calls(("set_cart_item", KUNG_PAO_MILD_2)),
                          AIMessage("Added 2 Kung Pao Chicken (Mild). Items total: $29.98."))
    fake = FakeBackend()

    state = run(build_graph(model, TOOLS, InMemorySaver()), fake, "Two kung pao chicken, mild please")

    assert [r.url.path for r in fake.requests] == [
        "/user/category/list", "/user/dish/list", "/user/setmeal/list", "/user/shoppingCart/item"]
    assert fake.cart[0]["number"] == 2
    assert state["messages"][-1].content == "Added 2 Kung Pao Chicken (Mild). Items total: $29.98."
    assert model.bound_tools == [t.name for t in TOOLS]
    first = model.received[0]
    assert isinstance(first[0], SystemMessage) and first[1].content == "Two kung pao chicken, mild please"
    cart_result = [m for m in model.received[2] if isinstance(m, ToolMessage)][-1]
    assert cart_result.status == "success" and "Items total: $29.98." in cart_result.content


def test_tool_calls_from_one_answer_run_one_at_a_time():
    model = ScriptedModel(calls(("set_cart_item", KUNG_PAO_MILD_2),
                                ("set_cart_item", {"item_type": "dish", "item_id": 102, "quantity": 1})),
                          AIMessage("Done."))
    fake = FakeBackend()

    run(build_graph(model, TOOLS, InMemorySaver()), fake, "Kung pao and mapo tofu")

    assert fake.max_active == 1
    assert len(fake.cart) == 2


def test_a_failing_tool_becomes_an_error_the_model_can_react_to():
    model = ScriptedModel(calls(("set_cart_item", {"item_type": "dish", "item_id": 999, "quantity": 1}),
                                ("order_pizza", {})),
                          AIMessage("Sorry, that dish is not available."))

    state = run(build_graph(model, TOOLS, InMemorySaver()), FakeBackend(), "Add dish 999")

    results = [m for m in model.received[1] if isinstance(m, ToolMessage)]
    assert results[0].status == "error" and "not available right now" in results[0].content
    assert results[1].status == "error" and "no tool named order_pizza" in results[1].content
    assert state["messages"][-1].content == "Sorry, that dish is not available."


def test_remembers_each_conversation_and_keeps_conversations_apart():
    model = ScriptedModel(AIMessage("Hi! What would you like?"), AIMessage("Sure."), AIMessage("Hello again."))
    graph = build_graph(model, TOOLS, InMemorySaver())
    fake = FakeBackend()

    run(graph, fake, "hello")
    run(graph, fake, "something spicy")
    run(graph, fake, "hi", thread="user-8:conversation-2")

    assert [m.content for m in model.received[1][1:]] == ["hello", "Hi! What would you like?", "something spicy"]
    assert [m.content for m in model.received[2][1:]] == ["hi"]


def test_history_drops_unanswered_tool_calls_and_starts_at_a_customer_message():
    messages = [
        HumanMessage("a"),
        AIMessage("", tool_calls=[{"name": "get_menu", "args": {}, "id": "1"}]),
        ToolMessage("menu", tool_call_id="1"),
        AIMessage("b"),
        HumanMessage("c"),
        # Left by a run that stopped before its tool ran:
        AIMessage("", tool_calls=[{"name": "view_cart", "args": {}, "id": "2"}]),
    ]

    assert [m.content for m in recent_history(messages, limit=20)] == ["a", "", "menu", "b", "c"]
    # A window of 3 would start at a tool result; it moves forward to the next customer message.
    assert [m.content for m in recent_history(messages, limit=3)] == ["c"]
