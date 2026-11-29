"""下单工具测试：SKU 解析、默认地址、直接下单/结算跳转、鉴权与库存校验。"""

from types import SimpleNamespace

import pytest

from app.services import mcp_tools_service as tools

DETAIL = {
    "product_id": "P1",
    "product_name": "测试手机",
    "cover": "c.jpg",
    "status": 1,
    "skus": [
        {
            "product_id": "P1",
            "property_value_ids": "v1,v2",
            "property_value_id_hash": "h1",
            "price": 99.0,
            "stock": 10,
        },
        {
            "product_id": "P1",
            "property_value_ids": "v1,v3",
            "property_value_id_hash": "h2",
            "price": 109.0,
            "stock": 0,
        },
    ],
    "property_values": [
        {"property_value_id": "v1", "property_name": "颜色", "property_value": "红色"},
        {"property_value_id": "v2", "property_name": "尺码", "property_value": "XL"},
        {"property_value_id": "v3", "property_name": "尺码", "property_value": "XXL"},
    ],
}

ADDRESSES = [
    {"address_id": "A1", "addressee": "张三", "phone": "13800138000", "address": "杭州市西湖区", "default_type": 1},
    {"address_id": "A2", "addressee": "李四", "phone": "13900139000", "address": "上海市浦东新区", "default_type": 0},
]


class FakePending:
    def __init__(self):
        self.calls = []

    async def create_pending(self, action_type, user_id, params, summary):
        self.calls.append((action_type, user_id, params, summary))
        return {"token": "act_" + "a" * 32, "actionType": action_type, "summary": summary}


@pytest.fixture
def fake_pending(monkeypatch):
    pending = FakePending()
    monkeypatch.setattr(tools, "pending_action_service", pending)
    return pending


@pytest.fixture
def fake_detail(monkeypatch):
    async def get_detail(_product_id):
        return DETAIL

    monkeypatch.setattr(tools, "java_internal_client", SimpleNamespace(get_product_detail=get_detail))


@pytest.fixture
def fake_addresses(monkeypatch):
    async def list_addresses(_user_id):
        return ADDRESSES

    monkeypatch.setattr(tools, "user_profile_client", SimpleNamespace(list_addresses=list_addresses))


@pytest.mark.asyncio
async def test_resolve_sku_by_selections(fake_detail):
    text = await tools.resolve_sku(
        "U1", "P1", {"颜色": "红色", "尺码": "XL"}, None
    )
    assert "【SKU解析成功】" in text
    assert "propertyValueIds=v1,v2" in text
    assert "价格=99.0" in text


@pytest.mark.asyncio
async def test_resolve_sku_unknown_value(fake_detail):
    text = await tools.resolve_sku("U1", "P1", {"颜色": "蓝色"}, None)
    assert "无法识别规格" in text
    assert "颜色:红色" in text


@pytest.mark.asyncio
async def test_list_addresses_marks_default_and_masks_phone(fake_addresses):
    text = await tools.list_addresses("U1")
    assert "[默认]" in text
    assert "A1" in text
    assert "13800138000" not in text
    assert "138****8000" in text


@pytest.mark.asyncio
async def test_place_order_with_default_address(fake_detail, fake_addresses, fake_pending):
    text = await tools.propose_place_order("U1", "P1", "v1,v2", 2)
    assert "已生成下单确认卡片" in text
    action_type, user_id, params, summary = fake_pending.calls[0]
    assert action_type == "PLACE_ORDER"
    assert user_id == "U1"
    assert params["addressId"] == "A1"
    assert params["orderAmount"] == 198.0
    assert "测试手机" in summary


@pytest.mark.asyncio
async def test_place_order_without_default_address_hands_off(fake_detail, fake_pending, monkeypatch):
    async def only_other(_user_id):
        return [{"address_id": "A2", "addressee": "李四", "phone": "13900139000", "address": "上海", "default_type": 0}]

    monkeypatch.setattr(tools, "user_profile_client", SimpleNamespace(list_addresses=only_other))
    text = await tools.propose_place_order("U1", "P1", "v1,v2", 1)
    assert "已生成去结算确认卡片" in text
    assert fake_pending.calls[0][0] == "CHECKOUT_HANDOFF"


@pytest.mark.asyncio
async def test_place_order_prefer_checkout(fake_detail, fake_addresses, fake_pending):
    await tools.propose_place_order("U1", "P1", "v1,v2", 1, prefer_checkout=True)
    assert fake_pending.calls[0][0] == "CHECKOUT_HANDOFF"


@pytest.mark.asyncio
async def test_place_order_rejects_other_users_address(fake_detail, fake_addresses, fake_pending):
    text = await tools.propose_place_order("U1", "P1", "v1,v2", 1, address_id="A9")
    assert "不属于当前用户" in text
    assert fake_pending.calls == []


@pytest.mark.asyncio
async def test_place_order_rejects_stock_shortage(fake_detail, fake_addresses, fake_pending):
    text = await tools.propose_place_order("U1", "P1", "v1,v3", 1)
    assert "库存不足" in text
    assert fake_pending.calls == []


@pytest.mark.asyncio
async def test_place_order_rejects_off_sale(monkeypatch, fake_pending):
    async def off_sale(_product_id):
        return {**DETAIL, "status": 0}

    monkeypatch.setattr(
        tools, "java_internal_client", SimpleNamespace(get_product_detail=off_sale)
    )
    text = await tools.propose_place_order("U1", "P1", "v1,v2", 1)
    assert "已下架" in text
    assert fake_pending.calls == []
