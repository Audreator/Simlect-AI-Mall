"""商品混检索重排：RRF 合并后用轻量模型按查询相关度排序，替代直接丢弃候选。"""

import json
import re
import time

import structlog
from langchain_core.messages import HumanMessage, SystemMessage
from langchain_openai import ChatOpenAI

from app.config.settings import get_settings

logger = structlog.get_logger()

# 单次重排最多送入的候选数，控制提示词长度与响应耗时
_MAX_CANDIDATES = 30
# 商品名截断长度，避免长标题挤占上下文
_MAX_NAME_LEN = 60
# 重排超时（秒）：超时直接保持 RRF 原顺序，不阻塞搜索主流程
_TIMEOUT_SECONDS = 10

_SYSTEM_PROMPT = (
    "你是电商商品搜索排序器。给定用户查询和候选商品，按商品与查询的相关度从高到低排序。"
    "只输出 JSON：{\"order\":[序号,...]}，必须包含全部候选序号且不重复，不要输出任何解释。"
)


def _create_rerank_llm() -> ChatOpenAI | None:
    """重排专用非流式模型；未配置主 LLM 时跳过重排。"""

    s = get_settings()
    if not s.llm_api_key:
        return None
    return ChatOpenAI(
        api_key=s.llm_api_key,
        base_url=s.llm_base_url,
        model=s.llm_model,
        timeout=_TIMEOUT_SECONDS,
        streaming=False,
        temperature=0,
        max_tokens=256,
        max_retries=1,
        # deepseek-flash 默认思考模式，重排无需推理链，关闭后延迟从秒级降到亚秒级
        extra_body={"thinking": {"type": "disabled"}},
    )


def _price_text(product: dict) -> str:
    """商品价格区间文本，缺失时返回空串。"""

    raw_min = product.get("min_price") if product.get("min_price") is not None else product.get("minPrice")
    raw_max = product.get("max_price") if product.get("max_price") is not None else product.get("maxPrice")

    def _fmt(value) -> str:
        try:
            return f"{float(value):g}"
        except (TypeError, ValueError):
            return ""

    low, high = _fmt(raw_min), _fmt(raw_max)
    if low and high and low != high:
        return f"{low}-{high}元"
    if low or high:
        return f"{low or high}元"
    return ""


def _candidate_line(index: int, product: dict) -> str:
    """单个候选商品的提示词行：序号、名称、品牌、价格。"""

    name = str(product.get("product_name") or product.get("productName") or "").strip()[:_MAX_NAME_LEN]
    line = f"{index}. {name}"
    brand = str(product.get("brand") or "").strip()
    if brand:
        line += f" | 品牌: {brand}"
    price = _price_text(product)
    if price:
        line += f" | 价格: {price}"
    return line


def _parse_order(content: str) -> list[int]:
    """解析模型返回的排序序号，兼容代码块包裹与额外说明文本。"""

    text = (content or "").strip()
    if not text:
        return []
    text = re.sub(r"^```[a-zA-Z]*\s*", "", text)
    text = re.sub(r"\s*```$", "", text).strip()

    data = None
    try:
        data = json.loads(text)
    except json.JSONDecodeError:
        for opener, closer in (("{", "}"), ("[", "]")):
            start, end = text.find(opener), text.rfind(closer)
            if start >= 0 and end > start:
                try:
                    data = json.loads(text[start:end + 1])
                    break
                except json.JSONDecodeError:
                    continue
    if isinstance(data, dict):
        data = data.get("order")
    if not isinstance(data, list):
        return []

    order: list[int] = []
    for item in data:
        if isinstance(item, bool):
            continue
        try:
            order.append(int(item))
        except (TypeError, ValueError):
            continue
    return order


async def rerank_products(query: str, products: list[dict]) -> list[dict]:
    """按与 query 的相关度重排商品；失败或超时时保持原顺序，绝不丢弃候选。"""

    if len(products) < 2 or not (query or "").strip():
        return products
    llm = _create_rerank_llm()
    if llm is None:
        return products

    candidates = products[:_MAX_CANDIDATES]
    tail = products[_MAX_CANDIDATES:]
    prompt = "查询：" + query.strip() + "\n候选商品：\n" + "\n".join(
        _candidate_line(i, p) for i, p in enumerate(candidates)
    )
    started = time.monotonic()
    try:
        response = await llm.ainvoke(
            [SystemMessage(content=_SYSTEM_PROMPT), HumanMessage(content=prompt)]
        )
        content = response.content if isinstance(response.content, str) else ""
        order = _parse_order(content)
    except Exception as e:
        logger.warning("rerank_failed_keep_order", query=query, error=str(e))
        return products
    if not order:
        logger.warning("rerank_empty_keep_order", query=query)
        return products

    seen: set[int] = set()
    ranked: list[dict] = []
    for idx in order:
        if 0 <= idx < len(candidates) and idx not in seen:
            seen.add(idx)
            ranked.append(candidates[idx])
    # 模型漏掉的候选按 RRF 原顺序补在末尾，保证不丢数据
    ranked.extend(p for i, p in enumerate(candidates) if i not in seen)
    ranked.extend(tail)

    logger.info(
        "rerank_applied",
        query=query,
        candidates=len(candidates),
        latency_ms=int((time.monotonic() - started) * 1000),
        top_changed=products[0] is not ranked[0],
    )
    return ranked
