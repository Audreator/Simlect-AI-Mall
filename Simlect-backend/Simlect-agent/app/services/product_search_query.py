"""商品搜索查询模块：规范化口语化搜索词、扩展主题同义词、提取筛选条件并过滤无关商品。"""

from __future__ import annotations  # import statement — 延迟类型注解

import json  # import statement — 解析 LLM 返回的筛选 JSON
import re  # import statement — 正则表达式，类似 Java Pattern
from dataclasses import dataclass  # import statement — 轻量数据类

import structlog  # import statement — 结构化日志

logger = structlog.get_logger()  # 模块 logger

SEARCH_DICT_BRAND_KEY = "mall:agent:searchdict:brands"  # 品牌词典缓存
SEARCH_DICT_CATEGORY_KEY = "mall:agent:searchdict:categories"  # 分类词典缓存
SEARCH_DICT_TTL = 60 * 60  # 词典缓存 1 小时
VAGUE_PREFERENCE_MARKERS = ("便宜", "高端", "大牌", "实惠", "性价比", "预算", "平价", "高档", "轻奢")

# Longest-first topic hints extracted from user chatter.
_TOPIC_HINTS = (  # 主题提示词元组 — 按长度优先匹配
    "台式机",
    "笔记本",
    "尤克里里",
    "电子琴",
    "iphone",
    "零食",
    "小吃",
    "坚果",
    "糖果",
    "饼干",
    "手机",
    "苹果",
    "三星",
    "华为",
    "小米",
    "oppo",
    "vivo",
    "荣耀",
    "电脑",
    "台式",
    "平板",
    "主机",
    "显示器",
    "玩具",
    "玩偶",
    "模型",
    "积木",
    "乐高",
    "吉他",
    "乐器",
    "钢琴",
    "家电",
    "服饰",
    "衣服",
    "鞋子",
    "美妆",
    "护肤",
    "儿童",
)

# When user asks for a topic, accept related tokens in product titles.
_TOPIC_EXPAND: dict[str, tuple[str, ...]] = {  # dict 类似 Map<String, List<String>> — 主题扩展同义词
    "零食": (
        "零食",
        "小吃",
        "坚果",
        "糖果",
        "饼干",
        "薯片",
        "雪饼",
        "辣条",
        "巧克力",
        "膨化",
        "果干",
        "肉脯",
        "糕点",
        "锅巴",
        "虾条",
        "牛肉干",
        "瓜子",
        "旺旺",
        "奥利奥",
    ),
    "小吃": ("小吃", "零食", "糕点", "小吃货"),
    "手机": (
        "手机",
        "iphone",
        "苹果",
        "华为",
        "小米",
        "三星",
        "oppo",
        "vivo",
        "荣耀",
        "红米",
        "手机壳",
    ),
    "电脑": ("电脑", "台式", "笔记本", "主机", "显示器", "一体机"),
    "玩具": ("玩具", "玩偶", "公仔", "积木", "乐高", "模型", "毛绒"),
    "吉他": ("吉他", "尤克里里", "乐器", "民谣", "电吉他"),
}

_FILLERS = re.compile(  # 口语填充词正则 — 如「我要」「帮我」
    r"(我想要|我要|想要|想买|帮我|给我|麻烦|请你|请|"
    r"有没有|能不能|可以吗|可以|推荐一下|推荐|"
    r"看看|买点|来点|吃点|搜一下|搜索一下|搜索|"
    r"找找|找|买|要|吃)"
)
_PUNCT = re.compile(r"[的了吗呢啊哦呀呗嘛～~，。！？、；：''\s]+")  # 标点与语气词
_BUY_PHRASES = re.compile(  # 购买动作词 — 「下单一个薯片」→「薯片」
    r"(帮我下单|下单|拍下|拍一个|来一份|来一个|来一袋|来一盒|来点|"
    r"买一个|买一份|买一袋|买一盒|买点|整一个|整一份)"
)
_QUANTITY = re.compile(r"(一|1|两|2|三|3)(个|份|袋|盒|件|包|瓶|罐)")  # 数量词
_BUY_INTENT = re.compile(  # 购买/下单意图 — 用于判断是否需要生成下单提案
    r"(下单|拍下|帮我买|给我买|我要买|我想买|想买|要买|"
    r"买一个|买一份|买一袋|买一盒|买点|"
    r"来一份|来一个|来一袋|来一盒|来点|整一个|整一份)"
)

def has_buy_intent(text: str | None) -> bool:  # 是否明确表达购买/下单意图
    return bool(_BUY_INTENT.search((text or "").strip()))

def normalize_product_search_query(text: str | None) -> str:  # 规范化搜索词 — 「我要吃零食」→「零食」
    """Turn「我要吃零食」into「零食」; keep concrete keywords otherwise."""
    t = (text or "").strip()  # null 安全去空白
    if not t:
        return ""
    lower = t.lower()  # 转小写便于匹配
    for hint in sorted(_TOPIC_HINTS, key=len, reverse=True):  # 最长优先匹配主题
        if hint.lower() in lower:
            return hint  # 命中主题词直接返回
    cleaned = _FILLERS.sub("", t)  # 去除填充词
    cleaned = _BUY_PHRASES.sub("", cleaned)  # 去除「下单/来一份」等购买动作词
    cleaned = _QUANTITY.sub("", cleaned)  # 去除「一个/两份」等数量词
    cleaned = _PUNCT.sub("", cleaned).strip()  # 去除标点
    return cleaned or t  # 清洗后为空则保留原文

def match_terms_for_query(query: str | None) -> list[str]:  # 生成匹配词列表 — 含扩展同义词
    q = (query or "").strip()
    if not q:
        return []
    terms: list[str] = []  # List<String> 输出
    seen: set[str] = set()  # set 类似 HashSet — 去重

    def _add(term: str) -> None:  # 内部方法 — 添加不重复 term
        t = (term or "").strip().lower()
        if len(t) < 2 or t in seen:  # 过短或已存在则跳过
            return
        seen.add(t)
        terms.append(t)

    topic = normalize_product_search_query(q)  # 规范化主题
    _add(topic)
    _add(q)
    for key, expand in _TOPIC_EXPAND.items():  # 遍历主题扩展表
        if key in q or key in topic or key.lower() in q.lower():  # 命中主题
            for e in expand:
                _add(e)  # 添加同义词
    return terms

def product_matches_query_terms(product: dict, terms: list[str]) -> bool:  # 商品标题/描述是否含任一匹配词
    if not terms:
        return True  # 无 terms 则全部匹配
    name = str(product.get("product_name") or product.get("productName") or "").lower()
    desc = str(
        product.get("product_desc")
        or product.get("productDesc")
        or product.get("description")
        or ""
    ).lower()
    hay = f"{name} {desc}"  # 拼接检索 haystack
    return any(term in hay for term in terms)  # any 类似 Stream.anyMatch

def filter_products_by_query_relevance(products: list[dict], query: str | None) -> list[dict]:  # 过滤混合检索无关商品
    """Drop hybrid hits that share no topic tokens with the user query."""
    if not products:
        return []
    terms = match_terms_for_query(query)
    if not terms:
        return list(products)  # 无 terms 则原样返回
    return [p for p in products if product_matches_query_terms(p, terms)]  # list 推导 — 类似 Stream.filter


@dataclass
class SearchConstraints:
    """显式商品筛选条件；None 表示用户未表达该条件。"""

    min_price: float | None = None
    max_price: float | None = None
    brand: str | None = None
    category_id: str | None = None
    in_stock: bool = False
    sort: str | None = None
    explicit: bool = False

    def filters(self) -> dict:
        """转为检索层 filters 字典。"""
        return {
            "min_price": self.min_price,
            "max_price": self.max_price,
            "brand": self.brand,
            "category_id": self.category_id,
        }


_RANGE_PRICE_RE = re.compile(
    r"(\d+(?:\.\d+)?)\s*(?:元)?\s*(?:-|~|到|至|—|–)\s*(\d+(?:\.\d+)?)"
)
_MAX_PRICE_RE = re.compile(r"(?:不超过|不高于|不到|低于|最多|≤|<=)\s*(\d+(?:\.\d+)?)")
_MAX_BELOW_RE = re.compile(r"(\d+(?:\.\d+)?)\s*(?:元)?\s*(?:以下|以内|之内)")
_MIN_PRICE_RE = re.compile(r"(?:超过|高于|大于|至少|≥|>=)\s*(\d+(?:\.\d+)?)")
_MIN_ABOVE_RE = re.compile(r"(\d+(?:\.\d+)?)\s*(?:元)?\s*(?:以上)")

_SORT_RULES = (
    (("销量", "热销", "卖得好", "卖得多"), "sales"),
    (("价格从低到高", "低价优先", "从低到高", "最便宜"), "priceAsc"),
    (("价格从高到低", "高价优先", "从高到低", "最贵"), "priceDesc"),
)
_IN_STOCK_HINTS = ("有货", "现货", "有库存")


def _to_float(value: str) -> float | None:
    try:
        return float(value)
    except (TypeError, ValueError):
        return None


def build_brand_lookup(brands: list[str] | None) -> dict[str, str]:
    """品牌名小写 -> 规范品牌名；仅使用已复核品牌（调用方传入 P3 通过列表）。"""
    lookup: dict[str, str] = {}
    for brand in brands or []:
        name = str(brand or "").strip()
        if len(name) >= 2:
            lookup[name.lower()] = name
    return lookup


def build_category_lookup(categories: list[dict] | None) -> dict[str, str]:
    """分类名/别名小写 -> categoryId。"""
    lookup: dict[str, str] = {}
    for item in categories or []:
        if not isinstance(item, dict):
            continue
        name = str(item.get("categoryName") or item.get("category_name") or "").strip()
        cid = item.get("categoryId") or item.get("category_id")
        if not name or cid is None:
            continue
        lookup[name.lower()] = str(cid)
        alias = name[:-1] if name.endswith("类") and len(name) > 2 else ""
        if alias:
            lookup.setdefault(alias.lower(), str(cid))
    return lookup


def parse_search_constraints(
    text: str | None,
    brand_dict: dict[str, str] | None = None,
    category_dict: dict[str, str] | None = None,
) -> SearchConstraints:
    """从用户文本提取显式价格/品牌/分类/库存/排序条件（规则优先，不猜模糊偏好）。"""
    constraints = SearchConstraints()
    raw = (text or "").strip()
    if not raw:
        return constraints

    lower = raw.lower()
    match = _RANGE_PRICE_RE.search(raw)
    if match:
        low = _to_float(match.group(1))
        high = _to_float(match.group(2))
        if low is not None and high is not None:
            constraints.min_price = min(low, high)
            constraints.max_price = max(low, high)
    if constraints.min_price is None and constraints.max_price is None:
        match = _MAX_PRICE_RE.search(raw) or _MAX_BELOW_RE.search(raw)
        if match:
            constraints.max_price = _to_float(match.group(1))
        else:
            match = _MIN_PRICE_RE.search(raw) or _MIN_ABOVE_RE.search(raw)
            if match:
                constraints.min_price = _to_float(match.group(1))

    for key in sorted((brand_dict or {}), key=len, reverse=True):
        if key and key in lower:
            constraints.brand = (brand_dict or {})[key]
            break

    for key in sorted((category_dict or {}), key=len, reverse=True):
        if key and key in lower:
            constraints.category_id = (category_dict or {})[key]
            break

    if any(hint in raw for hint in _IN_STOCK_HINTS):
        constraints.in_stock = True

    for hints, sort in _SORT_RULES:
        if any(hint in raw for hint in hints):
            constraints.sort = sort
            break

    constraints.explicit = any(
        (
            constraints.min_price is not None,
            constraints.max_price is not None,
            bool(constraints.brand),
            bool(constraints.category_id),
            constraints.in_stock,
        )
    )
    return constraints


async def _cache_get_json(key: str):
    from app.services.redis_service import redis_service

    try:
        raw = await redis_service.client.get(key)
        return json.loads(raw) if raw else None
    except Exception:
        return None


async def _cache_set_json(key: str, value) -> None:
    from app.services.redis_service import redis_service

    try:
        await redis_service.client.setex(key, SEARCH_DICT_TTL, json.dumps(value, ensure_ascii=False))
    except Exception:
        logger.warning("search_dict_cache_write_failed", key=key)


async def load_search_dicts(force: bool = False) -> tuple[dict[str, str], dict[str, str]]:
    """加载品牌/分类词典（Redis 1 小时缓存）；失败返回空词典，不阻塞搜索。"""
    from app.services.commerce_client import commerce_client

    brands = None if force else await _cache_get_json(SEARCH_DICT_BRAND_KEY)
    categories = None if force else await _cache_get_json(SEARCH_DICT_CATEGORY_KEY)
    if brands is None:
        try:
            brands = await commerce_client.list_brands()
            await _cache_set_json(SEARCH_DICT_BRAND_KEY, brands)
        except Exception as e:
            logger.warning("search_brand_dict_failed", error=str(e))
            brands = []
    if categories is None:
        try:
            categories = await commerce_client.list_categories()
            await _cache_set_json(SEARCH_DICT_CATEGORY_KEY, categories)
        except Exception as e:
            logger.warning("search_category_dict_failed", error=str(e))
            categories = []
    return build_brand_lookup(brands), build_category_lookup(categories)


async def load_category_names() -> dict[str, str]:
    """categoryId -> 分类名（用于画像软排序），失败返回空字典。"""
    categories = await _cache_get_json(SEARCH_DICT_CATEGORY_KEY)
    if categories is None:
        from app.services.commerce_client import commerce_client

        try:
            categories = await commerce_client.list_categories()
            await _cache_set_json(SEARCH_DICT_CATEGORY_KEY, categories)
        except Exception:
            return {}
    names: dict[str, str] = {}
    for item in categories or []:
        if not isinstance(item, dict):
            continue
        cid = item.get("categoryId") or item.get("category_id")
        name = item.get("categoryName") or item.get("category_name")
        if cid is not None and name:
            names[str(cid)] = str(name)
    return names


def _parse_llm_json(raw: str) -> dict | None:
    text = (raw or "").strip()
    if text.startswith("```"):
        text = text.split("\n", 1)[-1].rsplit("```", 1)[0].strip()
    start, end = text.find("{"), text.rfind("}")
    if start < 0 or end <= start:
        return None
    try:
        data = json.loads(text[start : end + 1])
    except json.JSONDecodeError:
        return None
    return data if isinstance(data, dict) else None


async def parse_search_constraints_with_llm(
    text: str | None,
    brand_dict: dict[str, str] | None = None,
    category_dict: dict[str, str] | None = None,
) -> SearchConstraints | None:
    """规则未命中且含模糊偏好时，用轻量模型兜底；confidence < 0.8 丢弃。"""
    raw = (text or "").strip()
    if not raw or not any(marker in raw for marker in VAGUE_PREFERENCE_MARKERS):
        return None
    try:
        from langchain_core.messages import HumanMessage, SystemMessage

        from app.services.llm_factory import create_chat_llm

        llm = create_chat_llm()
        response = await llm.ainvoke(
            [
                SystemMessage(
                    content=(
                        "你是电商搜索筛选解析器。只输出 JSON："
                        '{"minPrice":数字|null,"maxPrice":数字|null,'
                        '"brand":字符串|null,"categoryId":字符串|null,'
                        '"sort":"sales|priceAsc|priceDesc|null","inStock":布尔,"confidence":0到1}。'
                        "只提取用户明确表达的筛选条件，模糊偏好不要臆造。"
                    )
                ),
                HumanMessage(content=f"用户：{raw}"),
            ]
        )
        content = response.content if isinstance(response.content, str) else ""
        data = _parse_llm_json(content)
        if not data:
            return None
        confidence = float(data.get("confidence") or 0)
        if confidence < 0.8:
            return None
        brand_raw = data.get("brand")
        brand = (brand_dict or {}).get(str(brand_raw).lower()) if brand_raw else None
        category_raw = data.get("categoryId")
        category_id = str(category_raw) if category_raw else None
        if category_id and category_dict and category_id not in set(category_dict.values()):
            category_id = None
        constraints = SearchConstraints(
            min_price=_to_float(str(data["minPrice"])) if data.get("minPrice") is not None else None,
            max_price=_to_float(str(data["maxPrice"])) if data.get("maxPrice") is not None else None,
            brand=brand,
            category_id=category_id,
            in_stock=bool(data.get("inStock")),
            sort=data.get("sort") if data.get("sort") in ("sales", "priceAsc", "priceDesc") else None,
        )
        constraints.explicit = any(
            (
                constraints.min_price is not None,
                constraints.max_price is not None,
                bool(constraints.brand),
                bool(constraints.category_id),
                constraints.in_stock,
            )
        )
        return constraints
    except Exception as e:
        logger.warning("search_constraints_llm_failed", error=str(e))
        return None
