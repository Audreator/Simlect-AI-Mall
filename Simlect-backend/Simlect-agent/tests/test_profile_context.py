"""画像上下文注入测试：正常注入、超长截断与失败降级。"""

import pytest

from app.memory import context_builder
from app.memory.models import SessionMemory


def _memory() -> SessionMemory:
    return SessionMemory(user_id="U1")


def test_build_context_block_injects_profile():
    text = context_builder.build_context_block(_memory(), profile_text="偏好坚果，价格敏感")
    assert "## 用户画像（仅供个性化，不泄露）" in text
    assert "偏好坚果" in text


def test_build_context_block_truncates_profile():
    text = context_builder.build_context_block(_memory(), profile_text="a" * 2000)
    assert "a" * 800 in text
    assert "a" * 801 not in text


def test_build_context_block_without_profile():
    text = context_builder.build_context_block(_memory())
    assert "用户画像" not in text


@pytest.mark.asyncio
async def test_safe_profile_text_degrades_on_error(monkeypatch):
    async def boom(_user_id):
        raise RuntimeError("java down")

    monkeypatch.setattr(context_builder.user_profile_service, "get_profile_text", boom)
    assert await context_builder._safe_profile_text("U1") == ""
