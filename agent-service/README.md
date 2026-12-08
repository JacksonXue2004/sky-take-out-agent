# Ordering assistant (agent-service)

A Python service that lets a signed-in customer order in plain language, for example "something spicy for two, under $40". It reads the menu, recommends dishes and fills the cart by calling the Spring Boot backend's own customer APIs. It never places, pays for or cancels an order: the customer does that on the checkout page.

## How it fits together

```text
Browser ──POST /user/assistant/chat──▶ Spring Boot (AssistantServiceImpl)
                                         verifies the customer's JWT, counts daily limits in Redis,
                                         timeout + circuit breaker, fallback reply when the agent fails
                                         │  POST /chat with X-Internal-Token and a 5-minute customer token
                                         ▼
                                       agent-service (FastAPI + LangGraph)
                                         model ⇄ tools loop, conversation memory per thread
                                         │  tools = the customer's own REST calls
                                         ▼
                                       Spring Boot /user/** ──▶ MySQL, Redis
```

The graph in [app/agent.py](app/agent.py) is a loop: the model either answers or asks for tools; the tools node runs them and hands the results back to the model, until the model answers or the step limit stops it.

## Tools

| Tool | Backend call |
|---|---|
| `get_menu` | `GET /user/category/list`, `/user/dish/list`, `/user/setmeal/list` |
| `get_shop_status` | `GET /user/shop/status` |
| `view_cart` | `GET /user/shoppingCart/list` |
| `set_cart_item` | `PUT /user/shoppingCart/item` |
| `list_my_orders` | `GET /user/order/historyOrders` |
| `get_order_detail` | `GET /user/order/orderDetail/{id}` |

## Design decisions

- **Retry-safe cart changes.** `POST /user/shoppingCart/add` adds one more on every call, so a tool call repeated after a timeout would add a second dish. The assistant uses the new `PUT /user/shoppingCart/item`, which sets the quantity, so repeating it leaves the same cart. Options are checked against the menu and written one way only, so "no garlic, MILD" and "Mild,No Garlic" name the same cart line.
- **The model never checks out.** Placing, paying for and cancelling orders stay with the customer, behind the checkout page and the backend's existing checks: idempotent submit, shop status and server-side totals.
- **Least privilege.** The agent never sees the customer's login token. For each message, the backend signs a token for the same customer that expires in 5 minutes. The agent has no database access and no merchant rights, and the backend's ownership checks apply to every call it makes.
- **Only the backend can call the agent.** `/chat` requires the shared `INTERNAL_TOKEN`. The backend builds the thread id from the verified user id, so one customer cannot reach another's conversation.
- **Model output is untrusted input.** Pydantic checks tool arguments, such as a quantity from 0 to 20, before any request is sent, and the backend checks them again. Tool calls run one at a time, so two cart changes never race. A failing tool returns an error message that the model can react to.
- **Bounded cost.** Limits apply per customer and for everyone each day, counted in Redis. `MAX_STEPS` caps the model calls per message, and only the last `HISTORY_MESSAGES` messages go with each request. Totals are computed in code, not by the model.
- **Degrades instead of failing.** When the agent or the LLM is down, slow or out of quota, the backend's circuit breaker opens and the chat answers with a fallback. The menu, cart and checkout keep working.
- **Less personal data to the LLM provider.** Order details sent to the model leave out phone numbers and addresses.

## Run it

### The whole stack with Docker

In the repository's `.env`, set `ASSISTANT_ENABLED=true`, `ASSISTANT_INTERNAL_TOKEN` and the `ASSISTANT_LLM_*` values, then run `docker compose up -d --build`. Gemini works through its own API (`ASSISTANT_LLM_PROVIDER=google`), and any OpenAI-compatible chat API with tool calling through `ASSISTANT_LLM_PROVIDER=openai`; `.env.docker.example` shows Gemini and Groq.

To try it without an API key, run this from the repository root. It swaps in a scripted fake LLM that puts 2 Kung Pao Chicken (Mild) in the cart for every message, which checks the whole chain from the browser to MySQL:

```bash
docker compose -f compose.yml -f agent-service/tests/compose.fake-llm.yml up -d --build
```

### The agent alone

```bash
cd agent-service
python -m venv .venv
.venv/Scripts/activate        # Windows; on macOS or Linux: source .venv/bin/activate
pip install -r requirements-dev.txt
cp .env.example .env          # then fill it in
uvicorn app.main:app --port 8000
```

Then set `sky.assistant.enabled`, `url` and `internal-token` in the backend's `application.yml`.

## Tests

```bash
pytest
```

The tests use a scripted model and a fake backend, so they need no network and no API key. They cover the tools' requests, argument validation, sequential tool calls, error results, conversation memory, the step limit and the internal-token check. CI runs them on every push.

To check the answers of a real model, start the whole stack with an LLM key, then run this from the repository root. It sends 22 scripted conversations through the customer site, each as a new customer, and checks the cart, the orders and the last reply:

```bash
python agent-service/eval/assistant_eval.py http://localhost:3000
```

## Limits

- Conversations are kept in memory (`InMemorySaver`). A restart forgets them, and the service runs as a single instance.
- Two browser tabs changing the same cart line at the same moment can still race. The backend folds the duplicate rows together on the next change.
- Replies are not streamed. The reply appears once the whole answer is ready.
- The evaluation's 22 cases use the demo menu, and they check carts, orders and key words in the replies, not the full wording.
