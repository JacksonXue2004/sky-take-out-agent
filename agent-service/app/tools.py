"""The tools the model may call. Each one is a call to the Spring Boot backend as the customer.

The agent can read the menu, the shop status, the cart and the customer's orders, and set cart
quantities. Nothing here places, pays for or cancels an order: the customer does that on the
checkout page, through the backend's own checks.

Each tool gets the per-request Backend from config["configurable"]["backend"], so one compiled
graph serves every customer, and the customer's token never enters the saved conversation.
"""
import json
from decimal import Decimal
from typing import Literal

from langchain_core.runnables import RunnableConfig
from langchain_core.tools import tool
from pydantic import BaseModel, Field

from app.backend import Backend

# The backend's Orders.status values.
ORDER_STATUS = {
    1: "waiting for payment",
    2: "waiting for the restaurant to accept",
    3: "accepted, being prepared",
    4: "out for delivery",
    5: "completed",
    6: "cancelled",
}


def _backend(config: RunnableConfig) -> Backend:
    return config["configurable"]["backend"]


def _money(value) -> Decimal:
    return Decimal(str(value or 0))


def _options(flavor: dict) -> str:
    try:
        values = json.loads(flavor.get("value") or "[]")
    except ValueError:
        return str(flavor.get("value"))
    return " / ".join(str(v) for v in values)


def format_menu(categories, dishes, combos) -> str:
    names = {c["id"]: c["name"] for c in categories or []}
    lines = ["Dishes (id | name | price | category | option groups | description):"]
    for d in dishes or []:
        if d.get("status") != 1:
            continue
        groups = "; ".join(f"{f['name']}: {_options(f)}" for f in d.get("flavors") or []) or "none"
        category = names.get(d.get("categoryId")) or d.get("categoryName") or ""
        lines.append(f"{d['id']} | {d['name']} | ${_money(d.get('price')):.2f} | {category} | {groups} | {d.get('description') or ''}")
    lines.append("Combos (id | name | price | contents):")
    for c in combos or []:
        if c.get("status") != 1:
            continue
        lines.append(f"{c['id']} | {c['name']} | ${_money(c.get('price')):.2f} | {c.get('description') or ''}")
    return "\n".join(lines)


def format_cart(lines) -> str:
    if not lines:
        return "The cart is empty."
    out, total = [], Decimal("0")
    for line in lines:
        kind, item_id = ("dish", line.get("dishId")) if line.get("dishId") else ("combo", line.get("setmealId"))
        options = line.get("dishFlavor")
        price = _money(line.get("amount"))
        total += price * line["number"]
        label = f"{line['name']} ({options})" if options else line["name"]
        out.append(f"{kind} {item_id} | {label} | quantity {line['number']} | ${price:.2f} each"
                   + (f" | options: {options}" if options else ""))
    # Summed here, not by the model: language models are unreliable at arithmetic.
    out.append(f"Items total: ${total:.2f}. The checkout page shows the final amount.")
    return "\n".join(out)


@tool
async def get_menu(config: RunnableConfig) -> str:
    """List everything on the menu: each dish with its id, price, category, option groups (such as
    Spice Level) and description, and each combo with its id, price and contents. Call this before
    recommending or adding items, unless the menu is already in this conversation."""
    backend = _backend(config)
    categories = await backend.get("/user/category/list")
    dishes = await backend.get("/user/dish/list")
    combos = await backend.get("/user/setmeal/list")
    return format_menu(categories, dishes, combos)


@tool
async def get_shop_status(config: RunnableConfig) -> str:
    """Tell whether the shop is open. While it is closed, customers can fill the cart but cannot check out."""
    return "open" if await _backend(config).get("/user/shop/status") == 1 else "closed"


@tool
async def view_cart(config: RunnableConfig) -> str:
    """Show the customer's cart: each line with its item type, id, options, quantity and price, and the items total."""
    return format_cart(await _backend(config).get("/user/shoppingCart/list"))


class SetCartItemArgs(BaseModel):
    item_type: Literal["dish", "combo"] = Field(description="Whether item_id is a dish or a combo.")
    item_id: int = Field(description="The dish or combo id, from get_menu or view_cart.")
    quantity: int = Field(
        ge=0, le=20,
        description="How many this cart line should hold in total, not how many to add. 0 removes the line.")
    options: str = Field(
        default="",
        description="Dishes only: option values from get_menu, comma-separated, at most one per option group, "
                    "for example 'Mild,No Garlic'. Empty for no preference. To change or remove an existing line, "
                    "give exactly the options view_cart shows for it.")


@tool(args_schema=SetCartItemArgs)
async def set_cart_item(item_type: str, item_id: int, quantity: int, options: str = "",
                        config: RunnableConfig = None) -> str:
    """Set how many of one dish (with one choice of options) or combo the cart holds. Setting the
    same quantity twice changes nothing, so it is safe to repeat. Returns the whole cart afterwards."""
    body = {"number": quantity}
    if item_type == "dish":
        body["dishId"] = item_id
        body["dishFlavor"] = options or None
    else:
        body["setmealId"] = item_id
    cart = await _backend(config).put("/user/shoppingCart/item", body)
    return "Done. The cart now holds:\n" + format_cart(cart)


@tool
async def list_my_orders(config: RunnableConfig) -> str:
    """List the customer's five most recent orders with their id, status, time and amount."""
    page = await _backend(config).get("/user/order/historyOrders", page=1, pageSize=5)
    orders = (page or {}).get("records") or []
    if not orders:
        return "The customer has no orders yet."
    return "\n".join(
        f"order {o['id']} | {ORDER_STATUS.get(o.get('status'), 'unknown status')} | placed {o.get('orderTime')} "
        f"| ${_money(o.get('amount')):.2f}"
        for o in orders)


@tool
async def get_order_detail(order_id: int, config: RunnableConfig) -> str:
    """Show one of the customer's orders: status, items, amount and times. Use an id from list_my_orders."""
    o = await _backend(config).get(f"/user/order/orderDetail/{order_id}")
    # Phone number and address stay out on purpose: everything returned here is sent to the LLM provider.
    lines = [
        f"order {o['id']} | {ORDER_STATUS.get(o.get('status'), 'unknown status')} | amount ${_money(o.get('amount')):.2f}",
        f"placed {o.get('orderTime')}; estimated delivery {o.get('estimatedDeliveryTime') or 'not set'}; "
        f"delivered {o.get('deliveryTime') or 'not yet'}",
    ]
    if o.get("cancelReason") or o.get("rejectionReason"):
        lines.append(f"reason given: {o.get('cancelReason') or o.get('rejectionReason')}")
    for item in o.get("orderDetailList") or []:
        options = f" ({item['dishFlavor']})" if item.get("dishFlavor") else ""
        lines.append(f"- {item['name']}{options} x{item['number']} at ${_money(item.get('amount')):.2f}")
    return "\n".join(lines)


TOOLS = [get_menu, get_shop_status, view_cart, set_cart_item, list_my_orders, get_order_detail]

# Tools whose success means the cart changed, so the page should reload it.
CART_TOOLS = {"set_cart_item"}
