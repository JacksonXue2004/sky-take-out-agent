# Sky Take-Out with an AI ordering assistant

A food-ordering platform with a customer app and a merchant portal, plus an AI assistant that customers can ask in plain language to find dishes and fill their cart.

## Architecture

```mermaid
flowchart LR
    customer["Customer app<br/>React :3000"] -->|"/user/*"| backend
    merchant["Merchant portal<br/>React :8081"] -->|"/api/* → /admin/*"| backend
    backend["Spring Boot backend"] --> mysql[("MySQL 8")]
    backend --> redis[("Redis 7")]
    backend -->|"POST /chat"| agent["agent-service<br/>FastAPI + LangGraph"]
    agent -->|"customer APIs as tools"| backend
    agent --> llm["LLM API<br/>Gemini or OpenAI-compatible"]
```

| Part | Directory | Role |
| --- | --- | --- |
| Customer app | `sky-frontend-user/` | React 19, Vite. Menu, cart, checkout, orders and the assistant chat panel |
| Merchant portal | `sky-frontend-admin/` | React 18, Ant Design. Menu management, orders with WebSocket alerts, reports |
| Backend | `sky-server/`, `sky-common/`, `sky-pojo/` | Java 8, Spring Boot 2.7, MyBatis. REST APIs, JWT, MySQL and a Redis cache. Forwards chat messages to the agent with a timeout, a circuit breaker and daily limits |
| Agent | `agent-service/` | Python, FastAPI, LangGraph. Reads the menu, the cart and the customer's orders, and sets cart quantities, by calling the backend's customer APIs |
| Database scripts | `docker/mysql/init/` | Schema and demo menu, loaded when the database is first created |

Each React app is served by Nginx, which proxies API calls to the backend. The backend and the agent are not published outside Docker.

## Getting started

Requirements: Git, and Docker with Compose.

1. Clone the repository and create the environment file:

   ```bash
   git clone https://github.com/JacksonXue2004/sky-take-out-agent.git
   cd sky-take-out-agent
   cp .env.docker.example .env
   ```

   Replace every `replace-with-...` value in `.env`.

2. To turn on the assistant, also set these values in `.env`. A free Gemini API key from Google AI Studio is enough.

   ```dotenv
   ASSISTANT_ENABLED=true
   ASSISTANT_LLM_PROVIDER=google
   ASSISTANT_LLM_API_KEY=...
   ASSISTANT_LLM_MODEL=gemini-3.5-flash-lite
   ```

   For any OpenAI-compatible chat API that supports tool calling, set `ASSISTANT_LLM_PROVIDER=openai` and `ASSISTANT_LLM_BASE_URL` instead. `.env.docker.example` shows Groq.

   Without them the app still works, and the chat panel replies that the assistant is unavailable.

3. Start the stack:

   ```bash
   docker compose up -d --build
   ```

   To try the assistant without an API key, start it with a scripted fake LLM instead. Every message then adds 2 Kung Pao Chicken (Mild) to the cart.

   ```bash
   docker compose -f compose.yml -f agent-service/tests/compose.fake-llm.yml up -d --build
   ```

4. Open the apps once the backend is healthy (`docker compose ps`):

   | App | URL | Sign in |
   | --- | --- | --- |
   | Customer app | http://localhost:3000 | Register in the app |
   | Merchant portal | http://localhost:8081 | `admin` / `123456` |
