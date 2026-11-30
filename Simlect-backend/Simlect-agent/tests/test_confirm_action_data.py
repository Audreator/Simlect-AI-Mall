"""确认执行契约测试：confirmAction 返回 data、下单支付渠道与结算/签到分支。"""

import json

import pytest
from fastapi.testclient import TestClient

from app.api.routes import agent as agent_routes
from app.auth.token_service import TokenUserInfo
from app.main import app
from app.services import action_execute_service as svc


class FakeBridge:
    def __init__(self):
        self.body = None
        self.sign_error = None

    async def place_order(self, _token, body):
        self.body = body
        return {"orderId": "o1", "payOrderId": "pay-1", "amount": 198.0}

    async def sign_in(self, _token):
        if self.sign_error:
            raise ValueError(self.sign_error)


@pytest.fixture
def bridge(monkeypatch):
    fake = FakeBridge()
    monkeypatch.setattr(svc.action_execute_service, "_bridge", fake)

    async def client_type(_user_id):
        return "pc"

    monkeypatch.setattr(svc, "redis_service", type("R", (), {"get_client_type": staticmethod(client_type)}))
    return fake


def _pending(action_type, params):
    return {"token": "act_x", "userId": "U1", "actionType": action_type, "paramsJson": json.dumps(params)}


@pytest.mark.asyncio
async def test_place_order_returns_redirect_data(bridge):
    params = {
        "addressId": "A1",
        "orderItems": [
            {"productId": "P1", "propertyValueIds": "v1,v2", "buyCount": 2, "price": 99}
        ],
    }
    message, data = await svc.action_execute_service.execute(_pending("PLACE_ORDER", params), "tk")
    assert "下单成功" in message
    assert data["payOrderId"] == "pay-1"
    assert data["redirectUrl"] == "/payment/pay-1"
    assert bridge.body["payMethod"] == "alipay_pc"
    assert bridge.body["orderFrom"] == 0
    assert bridge.body["orderList"][0]["buyCount"] == 2


@pytest.mark.asyncio
async def test_checkout_handoff_returns_session_data(bridge):
    params = {
        "addressId": "A1",
        "orderItems": [
            {
                "productId": "P1",
                "propertyValueIds": "v1,v2",
                "buyCount": 1,
                "productName": "测试手机",
                "price": 99,
            }
        ],
    }
    message, data = await svc.action_execute_service.execute(
        _pending("CHECKOUT_HANDOFF", params), "tk"
    )
    assert "确认商品" in message
    assert data["handoff"] == "checkout"
    assert data["items"][0]["productId"] == "P1"
    assert bridge.body is None


@pytest.mark.asyncio
async def test_sign_in_already_signed_is_success(bridge):
    bridge.sign_error = "今天已经签到过了哦~"
    message, data = await svc.action_execute_service.execute(_pending("SIGN_IN", {}), "tk")
    assert "已经签到" in message
    assert data == {"signed": True}


@pytest.mark.asyncio
async def test_existing_action_returns_none_data(bridge, monkeypatch):
    async def refund_order(_token, _item_id):
        return "退款已处理"

    bridge.refund_order = refund_order
    message, data = await svc.action_execute_service.execute(
        _pending("REFUND", {"orderItemId": "o1_1"}), "tk"
    )
    assert message == "退款已处理"
    assert data is None


def test_confirm_route_returns_data(monkeypatch):
    async def allow(*_args, **_kwargs):
        return True

    async def fake_confirm(_user_id, _token, _executor):
        return "PLACE_ORDER", True, "下单成功", {"payOrderId": "pay-1", "redirectUrl": "/payment/pay-1"}

    monkeypatch.setattr(agent_routes.rate_limit_service, "allow", allow)
    monkeypatch.setattr(agent_routes.pending_action_service, "confirm", fake_confirm)
    app.dependency_overrides[agent_routes.require_login] = lambda: TokenUserInfo(user_id="U1", token="tk")
    try:
        client = TestClient(app)
        resp = client.post("/api/agent/confirmAction", data={"actionToken": "act_x"})
    finally:
        app.dependency_overrides.clear()

    body = resp.json()
    assert body["code"] == 200
    assert body["data"]["actionType"] == "PLACE_ORDER"
    assert body["data"]["success"] is True
    assert body["data"]["data"]["payOrderId"] == "pay-1"
