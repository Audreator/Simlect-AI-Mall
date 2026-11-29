"""多子问题回合后记忆：MULTI_RESULT 商品 block → lastSearchResults（P5）。"""

from __future__ import annotations

import json
from unittest.mock import AsyncMock, MagicMock, patch

import pytest

from app.memory.models import SessionMemory
from app.memory.post_turn import (
    _extract_multi_result_cards,
    post_turn_service,
)


def _multi_json(blocks: list[dict]) -> str:
    return json.dumps(
        {"type": "MULTI_RESULT", "intro": "已分别处理你的问题", "blocks": blocks},
        ensure_ascii=False,
    )


def test_extract_multi_result_cards_collects_product_blocks_in_order():
    text = _multi_json(
        [
            {"kind": "text", "text": "汇总"},
            {
                "kind": "product_list",
                "intro": "零食",
                "products": [
                    {"productId": "p1", "productName": "薯片", "minPrice": 6.5},
                    {"productId": "p2", "productName": "可乐"},
                ],
            },
            {"kind": "order_list", "orders": [{"orderId": "o1"}]},
            {
                "kind": "product_list",
                "intro": "坚果",
                "products": [
                    {"productId": "p1", "productName": "薯片重复"},
                    {"productId": "p3", "productName": "坚果"},
                ],
            },
        ]
    )
    cards = _extract_multi_result_cards(text)
    assert [card["productId"] for card in cards] == ["p1", "p2", "p3"]
    assert cards[0]["productName"] == "薯片"
    assert cards[2]["productName"] == "坚果"


def test_extract_multi_result_cards_ignores_plain_text_and_bad_json():
    assert _extract_multi_result_cards("普通文本") == []
    assert _extract_multi_result_cards("{}") == []
    assert _extract_multi_result_cards('{"type":"MULTI_RESULT","blocks":"bad"}') == []


def _run_mocks(memory: SessionMemory):
    sms = MagicMock()
    sms.load = AsyncMock(return_value=memory)
    sms.save = AsyncMock()
    redis = MagicMock()
    redis.client = object()
    redis.get_consult_product = AsyncMock(return_value=None)
    redis.save_history_condensed = AsyncMock()
    compress = MagicMock()
    compress.maybe_schedule_compress = AsyncMock()
    return sms, redis, compress


async def _run(memory: SessionMemory, assistant_text: str):
    sms, redis, compress = _run_mocks(memory)
    with patch("app.memory.post_turn.session_memory_service", sms), \
         patch("app.memory.post_turn.redis_service", redis), \
         patch("app.memory.post_turn.compress_service", compress), \
         patch("app.memory.post_turn.load_agent_prompt", AsyncMock(return_value="")), \
         patch("app.memory.post_turn.schedule_assistant_condense") as condense:
        await post_turn_service.run(
            user_id="u1",
            message_id=1,
            user_text="我要买零食，然后查订单",
            assistant_text=assistant_text,
            tools_called=[],
            tool_biz=None,
            card=None,
            working_turns=[],
            working_oldest_id=None,
            assistant_cards=None,
        )
    return redis, condense


@pytest.mark.asyncio
async def test_multi_result_blocks_update_last_search_results():
    memory = SessionMemory(user_id="u1")
    assistant_text = _multi_json(
        [
            {"kind": "text", "text": "汇总"},
            {
                "kind": "product_list",
                "intro": "零食",
                "products": [{"productId": "p1", "productName": "薯片", "minPrice": 6.5}],
            },
            {
                "kind": "product_list",
                "intro": "坚果",
                "products": [{"productId": "p2", "productName": "坚果"}],
            },
        ]
    )
    redis, condense = await _run(memory, assistant_text)

    assert [card["productId"] for card in memory.state["lastSearchResults"]] == ["p1", "p2"]
    redis.save_history_condensed.assert_awaited_once()
    summary = redis.save_history_condensed.await_args.args[2]
    assert "1. 薯片（¥6.5）" in summary
    assert "2. 坚果" in summary
    condense.assert_not_called()


@pytest.mark.asyncio
async def test_normal_assistant_text_does_not_regress():
    memory = SessionMemory(user_id="u1")
    redis, condense = await _run(memory, "您好，我是简选智能客服。")

    assert memory.state["lastSearchResults"] == []
    condense.assert_called_once()
