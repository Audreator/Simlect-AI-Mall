"""签到工具测试：状态格式化、已签到幂等与签到提案。"""

from types import SimpleNamespace

import pytest

from app.services import mcp_tools_service as tools


class FakePending:
    def __init__(self):
        self.calls = []

    async def create_pending(self, action_type, user_id, params, summary):
        self.calls.append((action_type, user_id, params, summary))
        return {"token": "act_" + "b" * 32, "actionType": action_type, "summary": summary}


@pytest.fixture
def fake_pending(monkeypatch):
    pending = FakePending()
    monkeypatch.setattr(tools, "pending_action_service", pending)
    return pending


def _client(today_signed):
    async def get_status(_user_id, year_month=None):
        return {
            "year_month": year_month or "202611",
            "sign_days": ["20261101", "20261102"],
            "continuous_days": 2,
            "total_sign_days": 8,
            "today_signed": today_signed,
        }

    return SimpleNamespace(get_sign_status=get_status)


@pytest.mark.asyncio
async def test_query_sign_status_formats(monkeypatch):
    monkeypatch.setattr(tools, "commerce_client", _client(False))
    text = await tools.query_sign_status("U1")
    assert "已签到 2 天" in text
    assert "连续 2 天" in text
    assert "今日未签到" in text


@pytest.mark.asyncio
async def test_propose_sign_in_already_signed(monkeypatch, fake_pending):
    monkeypatch.setattr(tools, "commerce_client", _client(True))
    text = await tools.propose_sign_in("U1")
    assert "今天已经签到过了" in text
    assert fake_pending.calls == []


@pytest.mark.asyncio
async def test_propose_sign_in_creates_pending(monkeypatch, fake_pending):
    monkeypatch.setattr(tools, "commerce_client", _client(False))
    text = await tools.propose_sign_in("U1")
    assert "已生成签到确认卡片" in text
    assert fake_pending.calls[0][0] == "SIGN_IN"
