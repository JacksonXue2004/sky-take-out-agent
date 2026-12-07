import asyncio
import json

import httpx
import pytest
from pydantic import ValidationError

from app.backend import Backend, BackendError
from app.tools import get_menu, get_order_detail, list_my_orders, set_cart_item, view_cart
from tests.conftest import TOKEN, FakeBackend


def invoke(tool, args: dict, fake: FakeBackend, token: str = TOKEN):
    async def go():
        async with httpx.AsyncClient(transport=httpx.MockTransport(fake.handle), base_url="http://backend") as http:
            return await tool.ainvoke(args, config={"configurable": {"backend": Backend(http, token)}})
    return asyncio.run(go())


def test_the_menu_lists_dishes_with_their_option_groups_and_combos_and_skips_items_off_sale():
    text = invoke(get_menu, {}, FakeBackend())

    assert ("101 | Kung Pao Chicken | $14.99 | Sichuan Classics | Spice Level: Not Spicy / Mild / Medium / Extra Spicy"
            " | Diced chicken") in text
    assert "102 | Mapo Tofu | $12.99 | Sichuan Classics | none |" in text
    assert "103 | Kung Pao Lunch Set | $19.99 | Kung Pao Chicken with steamed rice" in text
    assert "Hidden Dish" not in text


def test_setting_a_dish_sends_the_total_quantity_with_the_customers_token():
    fake = FakeBackend()

    text = invoke(set_cart_item, {"item_type": "dish", "item_id": 101, "quantity": 2, "options": "Mild"}, fake)

    put = fake.requests[-1]
    assert (put.method, put.url.path) == ("PUT", "/user/shoppingCart/item")
    assert put.headers["authentication"] == TOKEN
    assert json.loads(put.content) == {"number": 2, "dishId": 101, "dishFlavor": "Mild"}
    assert "dish 101 | Kung Pao Chicken (Mild) | quantity 2 | $14.99 each | options: Mild" in text
    assert "Items total: $29.98." in text


def test_setting_a_combo_sends_its_setmeal_id_and_no_options():
    fake = FakeBackend()

    invoke(set_cart_item, {"item_type": "combo", "item_id": 103, "quantity": 1}, fake)

    assert json.loads(fake.requests[-1].content) == {"number": 1, "setmealId": 103}


def test_a_quantity_outside_0_to_20_never_reaches_the_backend():
    fake = FakeBackend()

    with pytest.raises(ValidationError):
        invoke(set_cart_item, {"item_type": "dish", "item_id": 101, "quantity": 25}, fake)

    assert fake.requests == []


def test_a_refusal_from_the_backend_comes_back_with_its_reason():
    with pytest.raises(BackendError, match="not available right now"):
        invoke(set_cart_item, {"item_type": "dish", "item_id": 999, "quantity": 1}, FakeBackend())


def test_an_expired_token_asks_the_customer_to_sign_in_again():
    with pytest.raises(BackendError, match="sign in again"):
        invoke(view_cart, {}, FakeBackend(), token="expired-token")


def test_recent_orders_show_their_status_in_words():
    text = invoke(list_my_orders, {}, FakeBackend())

    assert text == "order 7 | out for delivery | placed 2026-12-06 18:30 | $29.98"


def test_order_details_leave_out_the_phone_number_and_address():
    text = invoke(get_order_detail, {"order_id": 7}, FakeBackend())

    assert "order 7 | out for delivery | amount $29.98" in text
    assert "- Kung Pao Chicken (Mild) x2 at $14.99" in text
    assert "555-0100" not in text and "Main St" not in text and "Sam" not in text
