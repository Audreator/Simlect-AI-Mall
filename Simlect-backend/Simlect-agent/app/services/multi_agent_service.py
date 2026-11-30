"""多子问题 Agent 服务：planner 拆解 + 只读子 Agent 并行/依赖执行 + 主 Agent 汇总。

对应需求 6：单问题走原 Agent 流程；多子问题最多拆 5 个只读子任务，
独立任务并行、依赖任务按波次串行，最后由主模型汇总为一条复合卡片（MULTI_RESULT）。
子 Agent 不推流、不执行写操作；写操作子问题降级为操作说明（policy），保证每个子问题都有回复。
"""

from __future__ import annotations

import asyncio  # 并发执行子任务 + 超时控制
import json  # planner / 子结果 / 复合卡片 JSON 序列化
import re  # 规则拆解与 JSON 提取
from dataclasses import dataclass, field  # 数据载体，避免裸 dict

import structlog  # 结构化日志
from langchain_core.messages import HumanMessage, SystemMessage, ToolMessage  # LLM 消息类型

from app.config.settings import get_settings  # 多子问题配置
from app.mcp.tools import build_mcp_tools  # 读取 MCP 工具 schema（只读子集）
from app.services import agent_runtime as rt  # 复用取消检测 / 流式汇总 / chunk_text
from app.services.llm_factory import create_chat_llm, create_memory_llm  # 主模型 + planner 轻量模型
from app.services.mcp_tool_router import mcp_tool_router  # 工具执行门面（白名单 + 越权校验）
from app.services.prompt_service import load_prompt  # 读取 prompts/*.txt

logger = structlog.get_logger()

# 取消哨兵：run_tasks 返回该 TaskResult 表示整轮被用户取消
CANCELLED_TASK_ID = "__cancelled__"
# 子任务超时/依赖失败等错误标记
ERR_CANCELLED = "cancelled"
ERR_TASK_TIMEOUT = "任务超时"
ERR_TOTAL_TIMEOUT = "总超时未完成"
ERR_DEPENDENCY_FAILED = "依赖任务失败，已跳过"

TASK_KINDS = frozenset({"product_search", "order", "logistics", "coupon", "policy", "other"})

# 各子问题类型允许的只读工具子集（写操作工具一律不下发）
_KIND_TOOL_SUBSET: dict[str, tuple[str, ...]] = {
    "product_search": ("SEARCH_PRODUCTS", "GET_PRODUCT_DETAIL"),
    "order": ("QUERY_ORDERS", "QUERY_LOGISTICS", "QUERY_COMMENT"),
    "logistics": ("QUERY_LOGISTICS", "QUERY_ORDERS"),
    "coupon": ("QUERY_USER_COUPONS",),
    "policy": (),
}
# other：只允许 READ 工具，最多 3 个
_READ_TOOL_PRIORITY = (
    "SEARCH_PRODUCTS",
    "QUERY_ORDERS",
    "GET_PRODUCT_DETAIL",
    "QUERY_LOGISTICS",
    "QUERY_COMMENT",
    "QUERY_USER_COUPONS",
)

_CONNECTORS = ("然后", "另外", "还有", "顺便", "同时", "并且", "以及", "接着")
_SPLIT_RE = re.compile(r"[，,。；;！!？?]|然后|另外|还有|顺便|同时|并且|以及|接着")
_INTENT_VERBS = (
    "查订单",
    "我的订单",
    "订单",
    "退款",
    "物流",
    "快递",
    "搜商品",
    "搜索商品",
    "买",
    "评价",
    "优惠券",
    "签到",
)
_WRITE_KEYWORDS = ("下单", "退款", "确认收货", "评价", "签到", "取消订单", "领券", "退货", "申请售后", "追评")
_DEPENDENCY_HINTS = ("它", "这个", "该订单", "该商品", "上面的", "前面的", "刚才", "上面的商品", "这款")
# 咨询/教程类措辞：问「怎么操作订单」「如何评价」不是写操作，而是政策问答
_HOWTO_RE = re.compile(r"(怎么|如何|怎样|咋样|咋|操作|流程|步骤|方法|能不能|可以吗|支持吗|是什么|有什么用)")

_SUBAGENT_SYSTEM = (
    "你是只读子 Agent。只回答分配给你的一个子问题，不要扩展到其他问题。\n"
    "规则：\n"
    "1. 只能使用只读工具查询真实数据；禁止执行下单、退款、确认收货、评价、签到等写操作。\n"
    "2. 不编造商品、订单、物流、优惠券信息；查不到就如实说未查到。\n"
    "3. 输出简洁事实，不要输出 JSON 数组/对象，卡片由系统渲染。\n"
    "4. 若依赖结果中已有可用信息，直接基于它回答，避免重复查询。\n"
    "5. 用户身份由系统自动注入，不要向用户索要用户 Id；需要数据时直接调用只读工具。\n"
    "6. 若子问题是写操作（下单/退款/评价/签到/确认收货等），不要执行也不要假装已执行；"
    "但必须如实说明系统能力：评价可在对话中生成「评价确认卡」，追评/退款/确认收货/下单同样支持生成对应确认卡；"
    "用户补充订单号、星级、评价内容等必要信息后即可生成，点击卡片确认后才真正提交。"
    "同时给出 App 内操作入口和需要准备的信息，禁止否认系统具备的能力。"
)

_DEFAULT_PLANNER_PROMPT = (
    "你是多子问题拆解器。判断用户输入是否需要拆成多个独立的只读子问题。\n"
    "只输出 JSON：{\"need_split\":true,\"reason\":\"\",\"tasks\":["
    "{\"id\":\"t1\",\"question\":\"\",\"kind\":\"product_search|order|logistics|coupon|policy|other\","
    "\"depends_on\":[]}]}。\n"
    "最多 5 个任务；depends_on 只能指向前面任务；写操作子问题（下单/退款/确认收货/评价/签到）也要拆出来，"
    "kind 固定为 policy，question 改写为操作说明请求，例如「如何评价订单」。"
)


@dataclass
class MultiTask:
    """planner 拆出的单个只读子任务。"""

    id: str
    question: str
    kind: str = "other"
    depends_on: list[str] = field(default_factory=list)

    def to_dict(self) -> dict:
        return {
            "id": self.id,
            "question": self.question,
            "kind": self.kind,
            "depends_on": list(self.depends_on),
        }


@dataclass
class MultiPlan:
    """planner 输出：是否拆分 + 子任务列表。"""

    need_split: bool
    tasks: list[MultiTask] = field(default_factory=list)
    note: str = ""


@dataclass
class TaskResult:
    """子 Agent 执行结果，序列化后写入 state.multi_results。"""

    task_id: str
    question: str
    content: str = ""
    tool_biz: dict | None = None
    assistant_cards: str | None = None
    biz_type: str | None = None
    error: str | None = None

    def to_dict(self) -> dict:
        return {
            "task_id": self.task_id,
            "question": self.question,
            "content": self.content,
            "tool_biz": self.tool_biz,
            "assistant_cards": self.assistant_cards,
            "biz_type": self.biz_type,
            "error": self.error,
        }


class _SettingsView:
    """从 Settings 中只取出本服务需要的字段，便于测试注入。"""

    def __init__(self, settings) -> None:
        self.max_tasks = max(1, int(getattr(settings, "multi_max_tasks", 5)))
        self.task_timeout = max(1, int(getattr(settings, "multi_task_timeout_seconds", 20)))
        self.total_timeout = max(1, int(getattr(settings, "multi_total_timeout_seconds", 60)))
        self.max_rounds = max(1, int(getattr(settings, "multi_subagent_max_react_rounds", 2)))


def _settings_view() -> _SettingsView:
    return _SettingsView(get_settings())


def looks_multi_question(user_text: str | None) -> bool:
    """启发式判断是否「像」多子问题：连接词 / 多个问号 / 多个意图动词 + 长度门槛。"""
    text = (user_text or "").strip()
    if len(text) < 8:
        return False
    if any(connector in text for connector in _CONNECTORS):
        return True
    if text.count("?") + text.count("？") >= 2:
        return True
    hits = {verb for verb in _INTENT_VERBS if verb in text}
    return len(hits) >= 2 and len(text) >= 12


def _contains_write_intent(text: str) -> bool:
    return any(keyword in text for keyword in _WRITE_KEYWORDS)


def _is_howto_question(text: str) -> bool:
    """「怎么操作订单」「如何评价」属于咨询，不按写操作处理。"""
    return bool(_HOWTO_RE.search(text or ""))


def _has_write_action(text: str) -> bool:
    """真正的写操作意图：含写操作关键词且不是「怎么/如何」类咨询。"""
    return _contains_write_intent(text) and not _is_howto_question(text)


def _infer_kind(question: str) -> str:
    q = question or ""
    if _is_howto_question(q):  # 教程/政策类优先，避免「怎么评价订单」被当成订单查询
        return "policy"
    if any(k in q for k in ("物流", "快递", "发货", "到哪", "轨迹")):
        return "logistics"
    if any(k in q for k in ("订单", "买了什么", "购买记录", "单号")):
        return "order"
    if any(k in q for k in ("优惠券", "券", "红包")):
        return "coupon"
    if any(k in q for k in ("政策", "规则", "能不能", "支持")):
        return "policy"
    if any(k in q for k in ("商品", "买", "购", "搜", "推荐", "零食", "价格", "品牌", "库存", "吃", "喝", "食品", "生鲜")):
        return "product_search"
    return "other"


def _rule_plan(text: str, settings: _SettingsView) -> MultiPlan | None:
    """规则拆解：有连接词时按连接词/标点切分；不确定返回 None 交给 LLM。"""
    if not any(connector in text for connector in _CONNECTORS):
        return None
    parts = [part.strip(" ，,。；;：:") for part in _SPLIT_RE.split(text)]
    parts = [part for part in parts if len(part) >= 2]
    if len(parts) < 2:
        return None

    note = ""
    if len(parts) > settings.max_tasks:
        note = f"子问题较多，已保留前 {settings.max_tasks} 个"
        parts = parts[: settings.max_tasks]

    tasks: list[MultiTask] = []
    for index, part in enumerate(parts):
        depends_on: list[str] = []
        if index > 0 and any(hint in part for hint in _DEPENDENCY_HINTS):
            depends_on = [f"t{index}"]  # 指向紧邻的前一个任务，深度最大 2
        kind = "policy" if _has_write_action(part) else _infer_kind(part)  # 写操作子问题只做操作说明
        tasks.append(
            MultiTask(id=f"t{index + 1}", question=part, kind=kind, depends_on=depends_on)
        )
    return MultiPlan(need_split=True, tasks=tasks, note=note)


def _extract_json(raw: str | None) -> dict | None:
    """从 LLM 输出中提取第一个 JSON 对象（容忍 ```json 代码块与前后说明）。"""
    text = (raw or "").strip()
    if not text:
        return None
    text = re.sub(r"^```(?:json)?\s*", "", text)
    text = re.sub(r"\s*```$", "", text)
    start = text.find("{")
    end = text.rfind("}")
    if start < 0 or end <= start:
        return None
    try:
        obj = json.loads(text[start : end + 1])
    except json.JSONDecodeError:
        return None
    return obj if isinstance(obj, dict) else None


def _normalize_plan(obj: dict | None, settings: _SettingsView) -> MultiPlan:
    """校验/裁剪 planner JSON；非法或不安全时回退单 Agent。"""
    if not obj or obj.get("need_split") is not True:
        return MultiPlan(need_split=False)

    raw_tasks = obj.get("tasks")
    if not isinstance(raw_tasks, list) or not raw_tasks:
        return MultiPlan(need_split=False)

    normalized: list[MultiTask] = []
    seen_ids: set[str] = set()
    for index, item in enumerate(raw_tasks):
        if not isinstance(item, dict):
            return MultiPlan(need_split=False)
        question = str(item.get("question") or "").strip()
        if not question:
            return MultiPlan(need_split=False)
        # 写操作子问题不下发任何工具，降级为操作说明（policy），避免并发写与确认卡冲突
        write_task = _has_write_action(question)
        if write_task:
            logger.info("multi_plan_write_guidance", question=question[:40])

        task_id = str(item.get("id") or f"t{index + 1}").strip() or f"t{index + 1}"
        if task_id in seen_ids:
            task_id = f"t{index + 1}"
        kind = str(item.get("kind") or "other").strip()
        if write_task or kind not in TASK_KINDS:
            kind = "policy"
        depends_raw = item.get("depends_on")
        depends = [str(dep) for dep in depends_raw] if isinstance(depends_raw, list) else []
        normalized.append(
            MultiTask(id=task_id, question=question, kind=kind, depends_on=depends)
        )
        seen_ids.add(task_id)

    if len(normalized) < 2:
        return MultiPlan(need_split=False)

    note = ""
    if len(normalized) > settings.max_tasks:
        note = f"子问题较多，已保留前 {settings.max_tasks} 个"
        normalized = normalized[: settings.max_tasks]

    # 依赖只能指向前面任务，最大深度 2，环不可能出现（仅允许向前引用）
    depth: dict[str, int] = {}
    for task in normalized:
        valid_deps: list[str] = []
        for dep in task.depends_on:
            if dep not in depth:
                continue  # 指向未知/后面的任务 → 丢弃
            if depth[dep] >= 2:
                continue  # 会导致深度超过 2 → 丢弃
            valid_deps.append(dep)
        task.depends_on = valid_deps
        depth[task.id] = 1 + max((depth[dep] for dep in valid_deps), default=0)

    return MultiPlan(need_split=True, tasks=normalized, note=note)


def _context_summary(llm_messages: list | None) -> str:
    """只摘取少量系统提示 + 最近用户文本，避免把完整历史塞进子 Agent。"""
    system_text = ""
    human_text = ""
    for message in llm_messages or []:
        if isinstance(message, SystemMessage):
            system_text = str(message.content or "")
        elif isinstance(message, HumanMessage):
            human_text = str(message.content or "")
    parts: list[str] = []
    if system_text:
        parts.append(system_text[:400])
    if human_text:
        parts.append(human_text[:300])
    return "\n".join(parts).strip()


async def _invoke_planner_llm(user_text: str, llm_messages: list | None) -> str | None:
    """调用轻量记忆模型做拆解（temperature=0 由模型默认行为 + 提示词约束）。"""
    prompt = (await load_prompt("multi_planner")).strip() or _DEFAULT_PLANNER_PROMPT
    context = _context_summary(llm_messages)
    human = f"用户问题：{user_text}"
    if context:
        human += f"\n\n当前上下文（仅供参考，不要扩大问题范围）：\n{context}"
    llm = create_memory_llm()
    response = await llm.ainvoke([SystemMessage(content=prompt), HumanMessage(content=human)])
    return rt.chunk_text(getattr(response, "content", "") or "")


async def plan_tasks(user_id: str, user_text: str, llm_messages: list | None = None) -> MultiPlan:
    """拆解多子问题：规则优先，不确定时调用轻量 LLM；写操作整体回退单 Agent。"""
    text = (user_text or "").strip()
    if not looks_multi_question(text):
        return MultiPlan(need_split=False)

    settings = _settings_view()
    rule = _rule_plan(text, settings)
    if rule is not None:
        logger.info("multi_plan_rule", user_id=user_id, task_count=len(rule.tasks))
        return rule

    try:
        raw = await _invoke_planner_llm(text, llm_messages)
    except Exception as exc:  # planner 失败不能阻断聊天，直接回退单 Agent
        logger.warning("multi_planner_llm_failed", user_id=user_id, error=str(exc))
        return MultiPlan(need_split=False)

    plan = _normalize_plan(_extract_json(raw), settings)
    logger.info(
        "multi_plan_llm",
        user_id=user_id,
        need_split=plan.need_split,
        task_count=len(plan.tasks),
    )
    return plan


def _tools_for_kind(kind: str) -> list:
    """按任务类型返回只读工具子集；policy 为空，other 最多 3 个 READ 工具。"""
    names = _KIND_TOOL_SUBSET.get(kind)
    if names is None:
        names = _READ_TOOL_PRIORITY[:3]
    available = {tool.name: tool for tool in build_mcp_tools()}
    return [available[name] for name in names if name in available]


def _dependency_payload(dependency_results: dict[str, TaskResult]) -> str:
    if not dependency_results:
        return ""
    payload = {
        task_id: {"question": result.question, "content": result.content or ""}
        for task_id, result in dependency_results.items()
    }
    return json.dumps(payload, ensure_ascii=False)[:1200]


def _build_task_prompt(task: MultiTask, dependency_results: dict[str, TaskResult], state: dict) -> str:
    parts = [f"子问题：{task.question}"]
    dependency_text = _dependency_payload(dependency_results)
    if dependency_text:
        parts.append(f"依赖任务结果（JSON）：{dependency_text}")
    # 不注入整段用户原文，避免其他子问题干扰本子任务的回答范围
    parts.append("请只回答该子问题，输出简洁事实。")
    return "\n\n".join(parts)


async def _execute_task(
    task: MultiTask,
    state: dict,
    dependency_results: dict[str, TaskResult],
    settings: _SettingsView,
) -> TaskResult:
    """执行单个只读子 Agent：最多 N 轮 ReAct，工具走 mcp_tool_router，不推流。"""
    user_id = str(state.get("user_id") or "")
    message_id = state.get("message_id")
    if message_id is not None and await rt.is_cancelled(user_id, message_id):
        return TaskResult(task_id=task.id, question=task.question, error=ERR_CANCELLED)

    tools = _tools_for_kind(task.kind)
    allowed = {tool.name for tool in tools}
    llm = create_chat_llm()
    if tools:
        llm = llm.bind_tools(tools)

    messages = [
        SystemMessage(content=_SUBAGENT_SYSTEM),
        HumanMessage(content=_build_task_prompt(task, dependency_results, state)),
    ]
    content = ""
    assistant_cards: str | None = None
    biz_type: str | None = None
    tool_biz: dict[str, list] = {}

    for _ in range(settings.max_rounds):
        response = await llm.ainvoke(messages)
        tool_calls = getattr(response, "tool_calls", None) or []
        if not tool_calls:
            content = rt.chunk_text(getattr(response, "content", "") or "").strip()
            break
        messages.append(response)
        for call in tool_calls:
            name = str(call.get("name") or "")
            call_id = str(call.get("id") or name)
            if name not in allowed:
                # 写工具/越界工具一律拒绝，交由主 Agent 串行处理
                messages.append(
                    ToolMessage(
                        content="【系统提示】子任务只允许只读工具，写操作需主 Agent 处理。",
                        tool_call_id=call_id,
                    )
                )
                continue
            result = await mcp_tool_router.invoke(name, call.get("args") or {}, user_id)
            messages.append(
                ToolMessage(
                    content=result.to_tool_message() or "未查询到相关记录。",
                    tool_call_id=call_id,
                )
            )
            if result.assistant_cards:
                assistant_cards = result.assistant_cards
            if result.biz_type:
                biz_type = result.biz_type
            biz = result.to_biz_dict() or {}
            for key in ("productIds", "productNames", "orderIds"):
                if biz.get(key):
                    tool_biz[key] = list(tool_biz.get(key) or []) + list(biz[key])

    return TaskResult(
        task_id=task.id,
        question=task.question,
        content=content,
        tool_biz=tool_biz or None,
        assistant_cards=assistant_cards,
        biz_type=biz_type,
    )


async def _run_guarded(
    task: MultiTask,
    state: dict,
    dependency_results: dict[str, TaskResult],
    settings: _SettingsView,
) -> TaskResult:
    """单任务超时 + 异常隔离：一个子任务失败不影响其他结果。"""
    try:
        return await asyncio.wait_for(
            _execute_task(task, state, dependency_results, settings),
            timeout=settings.task_timeout,
        )
    except asyncio.TimeoutError:
        logger.warning("multi_task_timeout", task_id=task.id)
        return TaskResult(task_id=task.id, question=task.question, error=ERR_TASK_TIMEOUT)
    except Exception as exc:  # 子 Agent 失败隔离
        logger.warning("multi_task_failed", task_id=task.id, error=str(exc))
        return TaskResult(task_id=task.id, question=task.question, error=str(exc) or "执行失败")


def _topological_waves(tasks: list[MultiTask]) -> list[list[MultiTask]]:
    """按依赖拓扑分波；依赖只允许向前引用，因此必然可完成。"""
    waves: list[list[MultiTask]] = []
    done: set[str] = set()
    remaining = list(tasks)
    while remaining:
        ready = [task for task in remaining if all(dep in done for dep in task.depends_on)]
        if not ready:  # 兜底：理论上不会发生
            waves.append(remaining)
            break
        waves.append(ready)
        ready_ids = {task.id for task in ready}
        done |= ready_ids
        remaining = [task for task in remaining if task.id not in ready_ids]
    return waves


def _cancelled_result() -> list[TaskResult]:
    return [TaskResult(task_id=CANCELLED_TASK_ID, question="", error=ERR_CANCELLED)]


async def run_tasks(plan: MultiPlan, state: dict) -> list[TaskResult]:
    """执行子任务：同波并行、依赖按序；单任务/总超时；取消返回哨兵结果。"""
    settings = _settings_view()
    user_id = str(state.get("user_id") or "")
    message_id = state.get("message_id")
    tasks = list(plan.tasks[: settings.max_tasks])
    if not tasks:
        return []

    if message_id is not None and await rt.is_cancelled(user_id, message_id):
        return _cancelled_result()

    loop = asyncio.get_running_loop()
    deadline = loop.time() + settings.total_timeout
    results: dict[str, TaskResult] = {}

    for wave in _topological_waves(tasks):
        if message_id is not None and await rt.is_cancelled(user_id, message_id):
            return _cancelled_result()

        runnable: list[MultiTask] = []
        for task in wave:
            failed_deps = [
                dep for dep in task.depends_on
                if dep not in results or results[dep].error is not None
            ]
            if failed_deps:
                results[task.id] = TaskResult(
                    task_id=task.id, question=task.question, error=ERR_DEPENDENCY_FAILED
                )
            else:
                runnable.append(task)

        if not runnable:
            continue

        remaining = deadline - loop.time()
        if remaining <= 0:
            for task in runnable:
                results[task.id] = TaskResult(
                    task_id=task.id, question=task.question, error=ERR_TOTAL_TIMEOUT
                )
            continue

        future_map = {
            asyncio.create_task(
                _run_guarded(
                    task,
                    state,
                    {dep: results[dep] for dep in task.depends_on},
                    settings,
                )
            ): task
            for task in runnable
        }
        done, pending = await asyncio.wait(future_map.keys(), timeout=remaining)
        for future in done:
            result = future.result()
            results[result.task_id] = result
        for future in pending:
            task = future_map[future]
            future.cancel()
            results[task.id] = TaskResult(
                task_id=task.id, question=task.question, error=ERR_TOTAL_TIMEOUT
            )
        if pending:
            await asyncio.gather(*pending, return_exceptions=True)  # 回收已取消任务，避免悬挂警告
            logger.warning("multi_total_timeout", user_id=user_id, pending=len(pending))
            break

    ordered = [results[task.id] for task in tasks if task.id in results]
    if message_id is not None and await rt.is_cancelled(user_id, message_id):
        return _cancelled_result()
    if any(result.error == ERR_CANCELLED for result in ordered):
        return _cancelled_result()
    return ordered


def _parse_cards(raw: str | None) -> list[dict]:
    if not raw:
        return []
    text = raw.strip()
    if not text:
        return []
    try:
        obj = json.loads(text)
    except json.JSONDecodeError:
        return []
    if isinstance(obj, list):
        return [item for item in obj if isinstance(item, dict)]
    if isinstance(obj, dict):
        for key in ("products", "cards", "list", "orders"):
            value = obj.get(key)
            if isinstance(value, list):
                return [item for item in value if isinstance(item, dict)]
    return []


def _is_order_cards(cards: list[dict], biz_type: str | None) -> bool:
    if biz_type == "query_order":
        return True
    first = cards[0]
    return bool((first.get("orderId") or first.get("order_id")) and not (first.get("productId") or first.get("product_id")))


def _fallback_summary(results: list[TaskResult]) -> str:
    lines: list[str] = []
    for result in results:
        if result.error:
            lines.append(f"- {result.question}：暂时未能完成（{result.error}）")
        elif result.content:
            lines.append(f"- {result.question}：{result.content}")
    return "\n".join(lines) or "已分别处理你的问题，详见下方结果。"


def build_multi_result_payload(summary: str, results: list[TaskResult]) -> dict:
    """组装 MULTI_RESULT 复合卡片：文本汇总 + 按任务顺序的商品/订单/文本块。"""
    blocks: list[dict] = []
    if summary:
        blocks.append({"kind": "text", "text": summary})

    seen_products: set[str] = set()
    product_count = 0
    max_products = 20

    for result in results:
        if result.error:
            blocks.append(
                {"kind": "text", "text": f"{result.question}：暂时未能完成（{result.error}）。"}
            )
            continue

        cards = _parse_cards(result.assistant_cards)
        if cards and _is_order_cards(cards, result.biz_type):
            blocks.append({"kind": "order_list", "orders": cards})
            continue

        if cards:
            unique: list[dict] = []
            for card in cards:
                product_id = str(card.get("productId") or card.get("product_id") or "")
                if not product_id or product_id in seen_products:
                    continue
                if product_count >= max_products:
                    break
                seen_products.add(product_id)
                unique.append(card)
                product_count += 1
            if unique:
                blocks.append(
                    {
                        "kind": "product_list",
                        "intro": result.question or "相关商品",
                        "products": unique,
                    }
                )
                continue

        if result.content:
            blocks.append({"kind": "text", "text": result.content})

    return {
        "type": "MULTI_RESULT",
        "intro": "已分别处理你的问题",
        "blocks": blocks,
    }


def _safe_format(template: str, *args: str) -> str:
    try:
        return template % args
    except (TypeError, ValueError):
        return template


async def synthesize(
    user_text: str,
    results: list[TaskResult],
    state: dict,
) -> tuple[dict | None, list[str]]:
    """主 Agent 流式汇总子结果，返回 (MULTI_RESULT payload, 已推流片段)。"""
    if any(result.error == ERR_CANCELLED for result in results):
        return None, []

    user_id = str(state.get("user_id") or "")
    message_id = state.get("message_id")
    result_json = json.dumps(
        [
            {
                "question": result.question,
                "content": result.content,
                "error": result.error,
            }
            for result in results
        ],
        ensure_ascii=False,
    )
    template = (await load_prompt("multi_synthesis")).strip()
    system_prompt = _safe_format(template, user_text, result_json) if template else (
        f"请基于以下子任务结果分别回答用户的问题，不要编造，最后给一句综合建议。\n"
        f"用户问题：{user_text}\n子任务结果：{result_json}"
    )

    chunks: list[str] = []
    summary = ""
    try:
        llm = create_chat_llm()
        response = await rt.stream_llm_turn(
            llm,
            [SystemMessage(content=system_prompt), HumanMessage(content=user_text)],
            user_id,
            message_id,
            state.get("user_message"),
            chunks,
        )
        if response is None:  # 流式过程中被取消
            return None, chunks
        summary = "".join(chunks).strip()
    except Exception as exc:  # 汇总失败降级为子结果拼接
        logger.warning("multi_synthesis_failed", user_id=user_id, error=str(exc))

    if not summary:
        summary = _fallback_summary(results)
    return build_multi_result_payload(summary, results), chunks
