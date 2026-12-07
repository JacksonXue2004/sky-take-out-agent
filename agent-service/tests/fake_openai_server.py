"""A stand-in for an OpenAI-compatible chat API, for end-to-end runs without an API key.

POST /v1/chat/completions answers from a fixed script, chosen by the last message it is sent:
  a customer message        -> call get_menu
  the get_menu result       -> call set_cart_item: 2 x dish 101 (Kung Pao Chicken), options "mild"
  any other tool result     -> a final answer quoting the last line of that result
So every chat message puts 2 Kung Pao Chicken (Mild) in the cart, whatever it says. It proves the
plumbing (browser -> backend -> agent -> LLM API format -> tools -> backend -> MySQL), not the model.

Run: python fake_openai_server.py 9999, then LLM_BASE_URL=http://<host>:9999/v1 LLM_API_KEY=fake LLM_MODEL=fake
Uses only the standard library.
"""
import itertools
import json
import sys
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

_ids = itertools.count(1)


def _tool_call(name: str, args: dict) -> dict:
    return {"role": "assistant", "content": None, "tool_calls": [
        {"id": f"call_{next(_ids)}", "type": "function", "function": {"name": name, "arguments": json.dumps(args)}}]}


def answer(messages: list) -> dict:
    last = messages[-1]
    content = str(last.get("content") or "")
    if last["role"] == "user":
        return _tool_call("get_menu", {})
    if last["role"] == "tool" and content.startswith("Dishes (id"):
        return _tool_call("set_cart_item", {"item_type": "dish", "item_id": 101, "quantity": 2, "options": "mild"})
    if last["role"] == "tool":
        return {"role": "assistant", "content": "Done. " + content.strip().splitlines()[-1]}
    return {"role": "assistant", "content": "Hello!"}


class Handler(BaseHTTPRequestHandler):
    def do_POST(self):
        body = json.loads(self.rfile.read(int(self.headers["Content-Length"])))
        message = answer(body["messages"])
        reply = {
            "id": "chatcmpl-fake", "object": "chat.completion", "created": int(time.time()),
            "model": body.get("model", "fake"),
            "choices": [{"index": 0, "message": message,
                         "finish_reason": "tool_calls" if message.get("tool_calls") else "stop"}],
            "usage": {"prompt_tokens": 0, "completion_tokens": 0, "total_tokens": 0},
        }
        data = json.dumps(reply).encode()
        self.send_response(200)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)
        tools = [t["function"]["name"] for t in body.get("tools", [])]
        print(json.dumps({"last": body["messages"][-1]["role"], "tools": tools,
                          "answer": message.get("tool_calls", [{}])[0].get("function", {}).get("name", "text")}),
              flush=True)


if __name__ == "__main__":
    port = int(sys.argv[1]) if len(sys.argv) > 1 else 9999
    ThreadingHTTPServer(("0.0.0.0", port), Handler).serve_forever()
