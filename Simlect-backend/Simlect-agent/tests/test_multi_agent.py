"""多子问题 Planner / 子 Agent / 复合卡片单元测试（P5）。"""

from __future__ import annotations

import asyncio
import json
from types import SimpleNamespace

import pytest

from app.config.settings import Settings
from app.services import multi_agent_service as mas


def _settings(**kwargs):
    base = dict(
        multi_max_tasks=5,
        multi_task_timeout_seconds=1,
        multi_total_timeout_seconds=2,
        multi_subagent_max_react_rounds=2,
    )
    base.update(kwargs)
    return Settings(**base)


def _plan(*tasks):
    return mas.MultiPlan(need_split=True, tasks=list(tasks))


def _task(task_id: str, question: str = "问题", depends_on=None) -> mas.MultiTask:
    return mas.MultiTask(id=task_id, question=question, depends_on=list(depends_on or []))


def test_looks_multi_question_rules():
    assert mas.looks_multi_question("我要买零食，然后查一下我的订单") is True
    assert mas.looks_multi_question("查一下我的订单") is False
    assert mas.looks_multi_question("你好") is False


@pytest.mark.asyncio
async def test_single_question_not_split(monkeypatch):
    monkeypatch.setattr(mas, "get_settings", lambda: _settings())
    plan = await mas.plan_tasks("u1", "查一下我的订单", [])
    assert plan.need_split is False
    assert plan.tasks == []


@pytest.mark.asyncio
async def test_write_intent_split_into_policy_guidance(monkeypatch):
    monkeypatch.setattr(mas, "get_settings", lambda: _settings())
    monkeypatch.setattr(mas, "_invoke_planner_llm", pytest.fail)
    plan = await mas.plan_tasks("u1", "查订单，然后退款", [])
    assert plan.need_split is True
    assert [task.kind for task in plan.tasks] == ["order", "policy"]


@pytest.mark.asyncio
async def test_rule_plan_splits_two_independent_tasks(monkeypatch):
    monkeypatch.setattr(mas, "get_settings", lambda: _settings())
    monkeypatch.setattr(mas, "_invoke_planner_llm", pytest.fail)
    plan = await mas.plan_tasks("u1", "我要买零食，然后查一下我的订单", [])
    assert plan.need_split is True
    assert [task.kind for task in plan.tasks] == ["product_search", "order"]
    assert all(task.depends_on == [] for task in plan.tasks)


@pytest.mark.asyncio
async def test_rule_plan_truncates_more_than_five(monkeypatch):
    monkeypatch.setattr(mas, "get_settings", lambda: _settings())
    text = "查订单，然后查物流，另外查优惠券，顺便搜商品，同时查品牌，并且查价格，以及查库存"
    plan = await mas.plan_tasks("u1", text, [])
    assert plan.need_split is True
    assert len(plan.tasks) == 5
    assert "已保留前 5 个" in plan.note


@pytest.mark.asyncio
async def test_llm_invalid_json_falls_back(monkeypatch):
    monkeypatch.setattr(mas, "get_settings", lambda: _settings())

    async def fake_llm(*_args, **_kwargs):
        return "抱歉，这不是 JSON"

    monkeypatch.setattr(mas, "_invoke_planner_llm", fake_llm)
    plan = await mas.plan_tasks("u1", "我的订单怎么查？优惠券在哪看？", [])
    assert plan.need_split is False


@pytest.mark.asyncio
async def test_llm_plan_normalizes_dependencies_and_depth(monkeypatch):
    monkeypatch.setattr(mas, "get_settings", lambda: _settings())
    payload = {
        "need_split": True,
        "tasks": [
            {"id": "t1", "question": "查我的订单", "kind": "order", "depends_on": []},
            {"id": "t2", "question": "查这个订单的物流", "kind": "logistics", "depends_on": ["t1"]},
            {"id": "t3", "question": "这个订单的售后政策", "kind": "policy", "depends_on": ["t2"]},
            {"id": "t4", "question": "优惠券", "kind": "coupon", "depends_on": ["t9"]},
        ],
    }

    async def fake_llm(*_args, **_kwargs):
        return json.dumps(payload, ensure_ascii=False)

    monkeypatch.setattr(mas, "_invoke_planner_llm", fake_llm)
    plan = await mas.plan_tasks("u1", "我的订单怎么查？物流到哪了？优惠券在哪？", [])
    assert plan.need_split is True
    by_id = {task.id: task for task in plan.tasks}
    assert by_id["t2"].depends_on == ["t1"]
    assert by_id["t3"].depends_on == []  # 深度超过 2 → 丢弃依赖
    assert by_id["t4"].depends_on == []  # 指向未知任务 → 丢弃


@pytest.mark.asyncio
async def test_llm_plan_write_task_degrades_to_policy(monkeypatch):
    monkeypatch.setattr(mas, "get_settings", lambda: _settings())
    payload = {
        "need_split": True,
        "tasks": [
            {"id": "t1", "question": "查商品", "kind": "product_search", "depends_on": []},
            {"id": "t2", "question": "帮我退款", "kind": "other", "depends_on": []},
        ],
    }

    async def fake_llm(*_args, **_kwargs):
        return json.dumps(payload, ensure_ascii=False)

    monkeypatch.setattr(mas, "_invoke_planner_llm", fake_llm)
    plan = await mas.plan_tasks("u1", "我的订单怎么查？优惠券在哪看？", [])
    assert plan.need_split is True
    assert [task.kind for task in plan.tasks] == ["product_search", "policy"]


def test_subagent_prompt_discloses_review_capability():
    prompt = mas._SUBAGENT_SYSTEM
    assert "评价确认卡" in prompt
    assert "禁止否认系统具备的能力" in prompt


def test_tools_subset_by_kind(monkeypatch):
    names = [
        "SEARCH_PRODUCTS",
        "GET_PRODUCT_DETAIL",
        "QUERY_ORDERS",
        "QUERY_LOGISTICS",
        "QUERY_COMMENT",
        "QUERY_USER_COUPONS",
        "PROPOSE_REFUND",
    ]
    monkeypatch.setattr(
        mas, "build_mcp_tools", lambda: [SimpleNamespace(name=name) for name in names]
    )
    assert [tool.name for tool in mas._tools_for_kind("policy")] == []
    assert [tool.name for tool in mas._tools_for_kind("coupon")] == ["QUERY_USER_COUPONS"]
    assert [tool.name for tool in mas._tools_for_kind("product_search")] == [
        "SEARCH_PRODUCTS",
        "GET_PRODUCT_DETAIL",
    ]
    assert [tool.name for tool in mas._tools_for_kind("other")] == [
        "SEARCH_PRODUCTS",
        "QUERY_ORDERS",
        "GET_PRODUCT_DETAIL",
    ]
    assert "PROPOSE_REFUND" not in [tool.name for tool in mas._tools_for_kind("order")]


@pytest.mark.asyncio
async def test_run_tasks_parallel_is_faster_than_serial(monkeypatch):
    monkeypatch.setattr(mas, "get_settings", lambda: _settings())
    monkeypatch.setattr(mas.rt, "is_cancelled", _async_false)

    async def slow_task(task, *_args, **_kwargs):
        await asyncio.sleep(0.2)
        return mas.TaskResult(task_id=task.id, question=task.question, content="ok")

    monkeypatch.setattr(mas, "_execute_task", slow_task)
    plan = _plan(_task("t1"), _task("t2"))
    started = asyncio.get_running_loop().time()
    results = await mas.run_tasks(plan, {"user_id": "u1", "message_id": 1})
    elapsed = asyncio.get_running_loop().time() - started
    assert [r.task_id for r in results] == ["t1", "t2"]
    assert elapsed < 0.35  # 并行明显快于串行 0.4s


@pytest.mark.asyncio
async def test_run_tasks_dependency_order_and_injection(monkeypatch):
    monkeypatch.setattr(mas, "get_settings", lambda: _settings())
    monkeypatch.setattr(mas.rt, "is_cancelled", _async_false)
    calls: list[tuple[str, dict]] = []

    async def fake_task(task, _state, dependency_results, _settings):
        calls.append((task.id, dict(dependency_results)))
        return mas.TaskResult(task_id=task.id, question=task.question, content=f"r-{task.id}")

    monkeypatch.setattr(mas, "_execute_task", fake_task)
    plan = _plan(_task("t1"), _task("t2", depends_on=["t1"]))
    results = await mas.run_tasks(plan, {"user_id": "u1", "message_id": 1})
    assert [task_id for task_id, _ in calls] == ["t1", "t2"]
    assert "t1" in calls[1][1]
    assert calls[1][1]["t1"].content == "r-t1"
    assert [r.content for r in results] == ["r-t1", "r-t2"]


@pytest.mark.asyncio
async def test_run_tasks_failure_isolated(monkeypatch):
    monkeypatch.setattr(mas, "get_settings", lambda: _settings())
    monkeypatch.setattr(mas.rt, "is_cancelled", _async_false)

    async def fake_task(task, *_args, **_kwargs):
        if task.id == "t1":
            raise RuntimeError("boom")
        return mas.TaskResult(task_id=task.id, question=task.question, content="ok")

    monkeypatch.setattr(mas, "_execute_task", fake_task)
    results = await mas.run_tasks(_plan(_task("t1"), _task("t2")), {"user_id": "u1", "message_id": 1})
    assert results[0].error == "boom"
    assert results[1].content == "ok"


@pytest.mark.asyncio
async def test_run_tasks_dependency_failure_skips_task(monkeypatch):
    monkeypatch.setattr(mas, "get_settings", lambda: _settings())
    monkeypatch.setattr(mas.rt, "is_cancelled", _async_false)
    executed: list[str] = []

    async def fake_task(task, *_args, **_kwargs):
        executed.append(task.id)
        raise RuntimeError("fail")

    monkeypatch.setattr(mas, "_execute_task", fake_task)
    results = await mas.run_tasks(
        _plan(_task("t1"), _task("t2", depends_on=["t1"])),
        {"user_id": "u1", "message_id": 1},
    )
    assert executed == ["t1"]
    assert results[1].error == mas.ERR_DEPENDENCY_FAILED


@pytest.mark.asyncio
async def test_run_tasks_task_timeout(monkeypatch):
    monkeypatch.setattr(
        mas, "get_settings", lambda: _settings(multi_task_timeout_seconds=1, multi_total_timeout_seconds=5)
    )
    monkeypatch.setattr(mas.rt, "is_cancelled", _async_false)

    async def slow_task(task, *_args, **_kwargs):
        await asyncio.sleep(2)
        return mas.TaskResult(task_id=task.id, question=task.question, content="late")

    monkeypatch.setattr(mas, "_execute_task", slow_task)
    results = await mas.run_tasks(_plan(_task("t1")), {"user_id": "u1", "message_id": 1})
    assert results[0].error == mas.ERR_TASK_TIMEOUT


@pytest.mark.asyncio
async def test_run_tasks_total_timeout_returns_partial(monkeypatch):
    monkeypatch.setattr(
        mas, "get_settings", lambda: _settings(multi_task_timeout_seconds=5, multi_total_timeout_seconds=1)
    )
    monkeypatch.setattr(mas.rt, "is_cancelled", _async_false)

    async def slow_task(task, *_args, **_kwargs):
        await asyncio.sleep(2)
        return mas.TaskResult(task_id=task.id, question=task.question, content="late")

    monkeypatch.setattr(mas, "_execute_task", slow_task)
    started = asyncio.get_running_loop().time()
    results = await mas.run_tasks(_plan(_task("t1")), {"user_id": "u1", "message_id": 1})
    elapsed = asyncio.get_running_loop().time() - started
    assert results[0].error == mas.ERR_TOTAL_TIMEOUT
    assert elapsed < 1.6


@pytest.mark.asyncio
async def test_run_tasks_cancelled_returns_sentinel(monkeypatch):
    monkeypatch.setattr(mas, "get_settings", lambda: _settings())
    monkeypatch.setattr(mas.rt, "is_cancelled", _async_true)
    results = await mas.run_tasks(_plan(_task("t1")), {"user_id": "u1", "message_id": 1})
    assert results[0].task_id == mas.CANCELLED_TASK_ID
    assert results[0].error == mas.ERR_CANCELLED


def test_build_multi_result_payload_order_and_dedupe():
    products_a = json.dumps(
        [
            {"productId": "p1", "productName": "薯片", "minPrice": 6.5},
            {"productId": "p2", "productName": "可乐", "minPrice": 3},
        ],
        ensure_ascii=False,
    )
    products_b = json.dumps(
        [
            {"productId": "p1", "productName": "薯片重复"},
            {"productId": "p3", "productName": "坚果"},
        ],
        ensure_ascii=False,
    )
    orders = json.dumps(
        [{"orderId": "o1", "orderStatus": 2, "orderItemList": []}], ensure_ascii=False
    )
    results = [
        mas.TaskResult(task_id="t1", question="买零食", assistant_cards=products_a, biz_type="product_search"),
        mas.TaskResult(task_id="t2", question="查订单", assistant_cards=orders, biz_type="query_order"),
        mas.TaskResult(task_id="t3", question="查优惠券", content="暂无可用优惠券"),
        mas.TaskResult(task_id="t4", question="再买点", assistant_cards=products_b, biz_type="product_search"),
    ]
    payload = mas.build_multi_result_payload("汇总文本", results)
    assert payload["type"] == "MULTI_RESULT"
    kinds = [block["kind"] for block in payload["blocks"]]
    assert kinds == ["text", "product_list", "order_list", "text", "product_list"]
    assert [p["productId"] for p in payload["blocks"][1]["products"]] == ["p1", "p2"]
    assert [p["productId"] for p in payload["blocks"][4]["products"]] == ["p3"]
    assert payload["blocks"][3]["text"] == "暂无可用优惠券"


def test_build_multi_result_payload_caps_products_at_20():
    cards = json.dumps(
        [{"productId": f"p{i}", "productName": f"商品{i}"} for i in range(25)],
        ensure_ascii=False,
    )
    payload = mas.build_multi_result_payload(
        "汇总", [mas.TaskResult(task_id="t1", question="买", assistant_cards=cards, biz_type="product_search")]
    )
    products = payload["blocks"][1]["products"]
    assert len(products) == 20
    assert products[0]["productId"] == "p0"


def test_build_multi_result_payload_marks_failed_task():
    payload = mas.build_multi_result_payload(
        "汇总",
        [mas.TaskResult(task_id="t1", question="查物流", error=mas.ERR_TASK_TIMEOUT)],
    )
    assert payload["blocks"][1]["kind"] == "text"
    assert mas.ERR_TASK_TIMEOUT in payload["blocks"][1]["text"]


async def _async_false(*_args, **_kwargs):
    return False


async def _async_true(*_args, **_kwargs):
    return True
