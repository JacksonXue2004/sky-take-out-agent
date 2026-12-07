"""Test doubles: a scripted model instead of a real LLM, and a fake Spring Boot backend."""
import asyncio
import itertools
import json

import httpx
from langchain_core.messages import AIMessage

TOKEN = "short-lived-token"  # Test-only value.
_call_ids = itertools.count(1)


def calls(*requested) -> AIMessage:
    """A model answer that asks for tools: calls(("get_menu", {}), ("view_cart", {}))."""
    return AIMessage(content="", tool_calls=[
        {"name": name, "args": args, "id": f"call_{next(_call_ids)}", "type": "tool_call"} for name, args in requested])


class ScriptedModel:
    """Plays the LLM: returns prepared answers in order (or raises prepared errors) and records what it was sent."""

    def __init__(self, *answers):
        self.answers = list(answers)
        self.received = []
        self.bound_tools = []

    def bind_tools(self, tools):
        self.bound_tools = [t.name for t in tools]
        return self

    async def ainvoke(self, messages, config=None, **kwargs):
        self.received.append(list(messages))
        answer = self.answers.pop(0)
        if isinstance(answer, Exception):
            raise answer
        return answer


def ok(data=None) -> httpx.Response:
    return httpx.Response(200, json={"code": 1, "msg": None, "data": data})


def refused(msg: str) -> httpx.Response:
    return httpx.Response(200, json={"code": 0, "msg": msg, "data": None})


class FakeBackend:
    """Plays the Spring Boot API: a small menu, an in-memory cart and one order. Records every request
    and the most requests that were in progress at once."""

    def __init__(self):
        self.requests = []
        self.cart = []
        self.active = 0
        self.max_active = 0
        self.categories = [{"id": 101, "name": "Sichuan Classics", "type": 1},
                           {"id": 110, "name": "Business Combos", "type": 2}]
        spice = {"id": 101, "dishId": 101, "name": "Spice Level",
                 "value": json.dumps(["Not Spicy", "Mild", "Medium", "Extra Spicy"])}
        self.dishes = [
            {"id": 101, "name": "Kung Pao Chicken", "categoryId": 101, "price": 14.99, "status": 1, "flavors": [spice],
             "description": "Diced chicken wok-fried with peanuts, dried chilies and Sichuan peppercorns."},
            {"id": 102, "name": "Mapo Tofu", "categoryId": 101, "price": 12.99, "status": 1, "flavors": [],
             "description": "Soft tofu and minced beef in a numbing, spicy chili bean sauce."},
            {"id": 150, "name": "Hidden Dish", "categoryId": 101, "price": 9.99, "status": 0, "flavors": [],
             "description": "Not on sale."},
        ]
        self.combos = [{"id": 103, "name": "Kung Pao Lunch Set", "categoryId": 110, "price": 19.99, "status": 1,
                        "description": "Kung Pao Chicken with steamed rice and a hot and sour soup."}]
        self.order = {"id": 7, "number": "c1d2", "status": 4, "amount": 29.98, "orderTime": "2026-12-06 18:30",
                      "estimatedDeliveryTime": "2026-12-06 19:10", "deliveryTime": None,
                      "phone": "555-0100", "address": "1 Main St", "consignee": "Sam",
                      "orderDetailList": [{"name": "Kung Pao Chicken", "dishFlavor": "Mild", "number": 2, "amount": 14.99}]}

    async def handle(self, request: httpx.Request) -> httpx.Response:
        self.active += 1
        self.max_active = max(self.max_active, self.active)
        try:
            await asyncio.sleep(0.01)  # Gives overlapping requests a chance to overlap.
            self.requests.append(request)
            if request.headers.get("authentication") != TOKEN:
                return httpx.Response(401)
            return self._route(request)
        finally:
            self.active -= 1

    def _route(self, request: httpx.Request) -> httpx.Response:
        method, path = request.method, request.url.path
        if (method, path) == ("GET", "/user/category/list"):
            return ok(self.categories)
        if (method, path) == ("GET", "/user/dish/list"):
            return ok(self.dishes)
        if (method, path) == ("GET", "/user/setmeal/list"):
            return ok(self.combos)
        if (method, path) == ("GET", "/user/shop/status"):
            return ok(1)
        if (method, path) == ("GET", "/user/shoppingCart/list"):
            return ok(self.cart)
        if (method, path) == ("PUT", "/user/shoppingCart/item"):
            return self._set_item(json.loads(request.content))
        if (method, path) == ("GET", "/user/order/historyOrders"):
            return ok({"total": 1, "records": [self.order]})
        if (method, path) == ("GET", "/user/order/orderDetail/7"):
            return ok(self.order)
        return httpx.Response(404)

    def _set_item(self, body: dict) -> httpx.Response:
        dish_id, combo_id, options = body.get("dishId"), body.get("setmealId"), body.get("dishFlavor")
        items = {d["id"]: d for d in self.dishes if d["status"] == 1} if dish_id else {c["id"]: c for c in self.combos}
        item = items.get(dish_id or combo_id)
        if item is None:
            return refused("This item is not available right now")
        self.cart = [line for line in self.cart
                     if (line.get("dishId"), line.get("setmealId"), line.get("dishFlavor")) != (dish_id, combo_id, options)]
        if body["number"] > 0:
            self.cart.append({"name": item["name"], "dishId": dish_id, "setmealId": combo_id, "dishFlavor": options,
                              "number": body["number"], "amount": item["price"]})
        return ok(self.cart)
