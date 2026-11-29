"""用户 AI 画像服务。

职责：
- Redis 缓存（mall:user:ai_profile:{userId}，TTL 7 天）
- 会话前读取缓存 / Java 画像，缺失或过期时后台懒刷新
- Redis NX 锁控制并发刷新
- 聚合 Java 源数据 -> DeepSeek Flash 抽取 -> 校验 JSON -> 保存 Java + Redis
- 对外只暴露 profile_text 供 P4 注入上下文

所有公开方法都做异常降级：失败只记日志，绝不阻塞聊天。
"""

from __future__ import annotations

import asyncio
import hashlib
import json
import re
import uuid
from datetime import datetime, timedelta
from pathlib import Path
from typing import Any

import structlog
from langchain_core.messages import HumanMessage, SystemMessage
from langchain_openai import ChatOpenAI

from app.config.settings import Settings, get_settings
from app.services.redis_service import redis_service
from app.services.user_profile_client import user_profile_client

logger = structlog.get_logger()

PROFILE_CACHE_PREFIX = "mall:user:ai_profile:"
PROFILE_LOCK_PREFIX = "mall:user:ai_profile:lock:"
PROFILE_CACHE_TTL = 7 * 24 * 60 * 60
PROFILE_LOCK_TTL = 120
PROFILE_STALE_SECONDS = 12 * 60 * 60
PROFILE_TEXT_MAX_LEN = 800
PROMPT_FILE = Path(__file__).resolve().parents[2] / "prompts" / "profile_extract.txt"

_PHONE_PATTERN = re.compile(r"(?<!\d)1[3-9]\d{9}(?!\d)")
_EMAIL_PATTERN = re.compile(r"[\w.+-]+@[\w-]+(?:\.[\w-]+)+")
_PII_KEYWORDS = (
    "phone",
    "mobile",
    "email",
    "address",
    "addressee",
    "receiver",
    "idcard",
    "identity",
)


def _resolve_profile_llm_config(settings: Settings) -> tuple[str, str, str, int]:
    """PROFILE_LLM_* 优先，其次 MEMORY_LLM_*，最后主 LLM_*。"""
    api_key = (settings.profile_llm_api_key or settings.memory_llm_api_key or settings.llm_api_key).strip()
    base_url = (settings.profile_llm_base_url or settings.memory_llm_base_url or settings.llm_base_url).strip()
    model = (settings.profile_llm_model or settings.memory_llm_model or settings.llm_model).strip()
    if settings.profile_llm_timeout is not None:
        timeout = settings.profile_llm_timeout
    elif settings.memory_llm_timeout is not None:
        timeout = settings.memory_llm_timeout
    else:
        timeout = settings.llm_timeout
    return api_key, base_url, model, timeout


def _create_profile_llm() -> ChatOpenAI:
    settings = get_settings()
    api_key, base_url, model, timeout = _resolve_profile_llm_config(settings)
    return ChatOpenAI(
        api_key=api_key,
        base_url=base_url,
        model=model,
        timeout=timeout,
        streaming=False,
        temperature=0.2,
    )


def _cache_key(user_id: str) -> str:
    return f"{PROFILE_CACHE_PREFIX}{user_id}"


def _lock_key(user_id: str) -> str:
    return f"{PROFILE_LOCK_PREFIX}{user_id}"


def _now_text() -> str:
    return datetime.now().strftime("%Y-%m-%d %H:%M:%S")


def _empty_profile() -> dict:
    return {
        "version": 1,
        "summary": "",
        "preferences": {
            "categories": [],
            "brands": [],
            "priceRange": {"min": None, "max": None},
            "keywords": [],
        },
        "dislikes": [],
        "behavior": {
            "orderCount": 0,
            "paidOrderCount": 0,
            "totalSpend": 0,
            "avgOrderAmount": 0,
            "lastOrderDaysAgo": None,
            "browseTop": [],
            "recentKeywords": [],
        },
        "member": {"levelCode": None, "levelName": None, "growthValue": None},
        "confidence": 0.0,
        "updatedAt": _now_text(),
    }


def _scrub_pii(value: Any) -> Any:
    """递归移除隐私字段与手机号/邮箱文本。"""
    if isinstance(value, dict):
        cleaned: dict[str, Any] = {}
        for key, item in value.items():
            lower = str(key).lower()
            if any(word in lower for word in _PII_KEYWORDS):
                continue
            cleaned[key] = _scrub_pii(item)
        return cleaned
    if isinstance(value, list):
        return [_scrub_pii(item) for item in value]
    if isinstance(value, str):
        text = _PHONE_PATTERN.sub("[已隐去]", value)
        return _EMAIL_PATTERN.sub("[已隐去]", text)
    return value


def _as_list(value: Any) -> list:
    return value if isinstance(value, list) else []


def _as_dict(value: Any) -> dict:
    return value if isinstance(value, dict) else {}


def _to_number(value: Any) -> float | int | None:
    if isinstance(value, bool):
        return None
    if isinstance(value, (int, float)):
        return value
    try:
        return float(value)
    except (TypeError, ValueError):
        return None


def _normalize_profile(data: Any) -> dict | None:
    """校验并补齐画像 JSON；非法结构返回 None。"""
    if not isinstance(data, dict):
        return None
    data = _scrub_pii(data)

    prefs = _as_dict(data.get("preferences"))
    price = _as_dict(prefs.get("priceRange"))
    behavior = _as_dict(data.get("behavior"))
    member = _as_dict(data.get("member"))

    browse_top: list[dict] = []
    for item in _as_list(behavior.get("browseTop")):
        if not isinstance(item, dict):
            continue
        browse_top.append(
            {
                "productId": item.get("productId"),
                "productName": item.get("productName"),
                "browseCount": _to_number(item.get("browseCount")) or 0,
            }
        )

    confidence = _to_number(data.get("confidence"))
    if confidence is None:
        confidence = 0.0
    confidence = max(0.0, min(1.0, float(confidence)))

    version = _to_number(data.get("version"))
    updated_at = data.get("updatedAt")
    if not isinstance(updated_at, str) or not updated_at.strip():
        updated_at = _now_text()

    profile = {
        "version": int(version) if version else 1,
        "summary": str(data.get("summary") or "").strip(),
        "preferences": {
            "categories": [str(x) for x in _as_list(prefs.get("categories")) if x],
            "brands": [str(x) for x in _as_list(prefs.get("brands")) if x],
            "priceRange": {
                "min": _to_number(price.get("min")),
                "max": _to_number(price.get("max")),
            },
            "keywords": [str(x) for x in _as_list(prefs.get("keywords")) if x],
        },
        "dislikes": [str(x) for x in _as_list(data.get("dislikes")) if x],
        "behavior": {
            "orderCount": int(_to_number(behavior.get("orderCount")) or 0),
            "paidOrderCount": int(_to_number(behavior.get("paidOrderCount")) or 0),
            "totalSpend": _to_number(behavior.get("totalSpend")) or 0,
            "avgOrderAmount": _to_number(behavior.get("avgOrderAmount")) or 0,
            "lastOrderDaysAgo": _to_number(behavior.get("lastOrderDaysAgo")),
            "browseTop": browse_top[:20],
            "recentKeywords": [str(x) for x in _as_list(behavior.get("recentKeywords")) if x][:10],
        },
        "member": {
            "levelCode": _to_number(member.get("levelCode")),
            "levelName": member.get("levelName"),
            "growthValue": _to_number(member.get("growthValue")),
        },
        "confidence": confidence,
        "updatedAt": updated_at,
    }
    return profile


def _parse_profile_json(raw: str) -> dict | None:
    """从模型输出中提取 JSON；兼容 ```json 包裹与前后解释文本。"""
    if not isinstance(raw, str):
        return None
    text = raw.strip()
    if not text:
        return None
    if text.startswith("```"):
        text = text.split("\n", 1)[-1].rsplit("```", 1)[0].strip()
    start = text.find("{")
    end = text.rfind("}")
    if start < 0 or end <= start:
        return None
    try:
        return json.loads(text[start : end + 1])
    except json.JSONDecodeError:
        return None


def _build_profile_text(profile: dict) -> str:
    prefs = _as_dict(profile.get("preferences"))
    behavior = _as_dict(profile.get("behavior"))
    member = _as_dict(profile.get("member"))
    parts: list[str] = []
    summary = profile.get("summary")
    if summary:
        parts.append(str(summary))
    categories = prefs.get("categories") or []
    brands = prefs.get("brands") or []
    keywords = prefs.get("keywords") or []
    if categories:
        parts.append("偏好品类：" + "、".join(map(str, categories[:6])))
    if brands:
        parts.append("偏好品牌：" + "、".join(map(str, brands[:6])))
    if keywords:
        parts.append("关键词：" + "、".join(map(str, keywords[:8])))
    if behavior.get("paidOrderCount"):
        parts.append(
            f"已支付 {behavior.get('paidOrderCount')} 单，累计消费 {behavior.get('totalSpend')} 元"
        )
    if behavior.get("lastOrderDaysAgo") is not None:
        parts.append(f"最近下单 {behavior.get('lastOrderDaysAgo')} 天前")
    if member.get("levelName"):
        parts.append(f"会员等级：{member.get('levelName')}")
    dislikes = profile.get("dislikes") or []
    if dislikes:
        parts.append("需规避：" + "、".join(map(str, dislikes[:5])))
    text = "；".join(parts)
    return text[:PROFILE_TEXT_MAX_LEN]


def _is_stale(last_refresh_time: Any) -> bool:
    if last_refresh_time is None or last_refresh_time == "":
        return True
    if isinstance(last_refresh_time, (int, float)):
        refreshed = datetime.fromtimestamp(last_refresh_time / 1000 if last_refresh_time > 1e11 else last_refresh_time)
    else:
        text = str(last_refresh_time).strip().replace("T", " ")
        try:
            refreshed = datetime.strptime(text[:19], "%Y-%m-%d %H:%M:%S")
        except ValueError:
            return True
    return datetime.now() - refreshed > timedelta(seconds=PROFILE_STALE_SECONDS)


def _profile_from_record(record: dict | None) -> dict | None:
    if not record:
        return None
    raw = record.get("profile_json")
    if not isinstance(raw, str) or not raw.strip():
        return None
    parsed = _parse_profile_json(raw)
    return _normalize_profile(parsed)


def _record_text(record: dict | None) -> str:
    if not record:
        return ""
    text = record.get("profile_text")
    return str(text).strip() if text else ""


async def _read_cache(user_id: str) -> dict | None:
    raw = await redis_service.client.get(_cache_key(user_id))
    if not raw:
        return None
    try:
        data = json.loads(raw)
    except json.JSONDecodeError:
        return None
    return data if isinstance(data, dict) else None


async def _write_cache(user_id: str, profile: dict, profile_text: str, record: dict | None) -> None:
    wrapper = {
        "profile": profile,
        "profile_text": profile_text,
        "model": record.get("model") if record else None,
        "version": record.get("version") if record else None,
        "last_refresh_time": record.get("last_refresh_time") if record else None,
    }
    await redis_service.client.setex(
        _cache_key(user_id),
        PROFILE_CACHE_TTL,
        json.dumps(wrapper, ensure_ascii=False),
    )


async def _acquire_lock(user_id: str) -> str | None:
    owner = uuid.uuid4().hex
    ok = await redis_service.client.set(_lock_key(user_id), owner, nx=True, ex=PROFILE_LOCK_TTL)
    return owner if ok else None


async def _release_lock(user_id: str, owner: str | None) -> None:
    if not owner:
        return
    script = (
        "if redis.call('get', KEYS[1]) == ARGV[1] then "
        "return redis.call('del', KEYS[1]) end return 0"
    )
    try:
        await redis_service.client.eval(script, 1, _lock_key(user_id), owner)
    except Exception:
        logger.warning("user_profile_unlock_failed", user_id=user_id)


def _build_extract_input(source: dict, stats: dict) -> dict:
    browse_top = _as_list(source.get("browse_top"))[:20]
    favorites_top = _as_list(source.get("favorites_top"))[:20]
    recent_keywords = _as_list(source.get("recent_keywords"))[:10]
    return {
        "user": source.get("user") or {},
        "browseTop": browse_top,
        "favoritesTop": favorites_top,
        "recentKeywords": recent_keywords,
        "coupons": source.get("coupons") or {},
        "orderStats": stats or {},
    }


def _load_prompt() -> str:
    try:
        return PROMPT_FILE.read_text(encoding="utf-8")
    except OSError:
        logger.warning("user_profile_prompt_missing", path=str(PROMPT_FILE))
        return ""


async def _invoke_llm(payload: dict) -> str:
    template = _load_prompt()
    if not template.strip():
        return ""
    llm = _create_profile_llm()
    response = await llm.ainvoke(
        [
            SystemMessage(content=template),
            HumanMessage(
                content=(
                    "画像源数据（JSON）：\n"
                    f"{json.dumps(payload, ensure_ascii=False)}\n"
                    "请输出画像 JSON（仅 JSON，无 markdown）。"
                )
            ),
        ]
    )
    return response.content if isinstance(response.content, str) else str(response.content or "")


def _spawn(coro) -> None:
    try:
        asyncio.create_task(coro)
    except Exception:
        coro.close()


async def prepare_session(user_id: str) -> dict | None:
    """会话前快速取画像：Redis -> Java -> 空画像并后台刷新。"""
    if not user_id:
        return None
    try:
        cached = await _read_cache(user_id)
        if cached and isinstance(cached.get("profile"), dict):
            return cached["profile"]

        record = await user_profile_client.get_profile(user_id)
        profile = _profile_from_record(record)
        if profile:
            await _write_cache(user_id, profile, _record_text(record), record)
            if _is_stale(record.get("last_refresh_time") if record else None):
                _spawn(refresh_if_stale(user_id))
            return profile

        _spawn(refresh_if_stale(user_id))
        return _empty_profile()
    except Exception as e:
        logger.exception("user_profile_prepare_failed", user_id=user_id, error=str(e))
        return None


async def refresh_if_stale(user_id: str, force: bool = False) -> dict | None:
    """过期或强制刷新画像；NX 锁保证同一用户同时只有一个刷新任务。"""
    if not user_id:
        return None
    try:
        record = await user_profile_client.get_profile(user_id)
        old_profile = _profile_from_record(record)
        if not force and record and not _is_stale(record.get("last_refresh_time")):
            if old_profile:
                await _write_cache(user_id, old_profile, _record_text(record), record)
            return old_profile

        owner = await _acquire_lock(user_id)
        if not owner:
            return old_profile
        try:
            # 拿到锁后二次检查，避免等待期间其他任务已完成刷新
            record = await user_profile_client.get_profile(user_id)
            old_profile = _profile_from_record(record)
            if not force and record and not _is_stale(record.get("last_refresh_time")):
                return old_profile

            source = await user_profile_client.profile_source(user_id) or {}
            stats = await user_profile_client.order_stats(user_id, days=180) or {}
            payload = _build_extract_input(source, stats)
            raw = await _invoke_llm(payload)
            parsed = _parse_profile_json(raw)
            profile = _normalize_profile(parsed)
            if profile is None:
                logger.warning("user_profile_invalid_json_keep_old", user_id=user_id, raw=raw[:200])
                return old_profile

            profile_text = _build_profile_text(profile)
            _, _, model, _ = _resolve_profile_llm_config(get_settings())
            source_hash = hashlib.sha256(
                json.dumps(payload, ensure_ascii=False, sort_keys=True).encode("utf-8")
            ).hexdigest()
            saved = await user_profile_client.save_profile(
                user_id,
                json.dumps(profile, ensure_ascii=False),
                profile_text,
                source_hash=source_hash,
                model=model,
            )
            await _write_cache(user_id, profile, profile_text, saved or record)
            return profile
        finally:
            await _release_lock(user_id, owner)
    except Exception as e:
        logger.exception("user_profile_refresh_failed", user_id=user_id, error=str(e))
        return None


async def get_profile_text(user_id: str) -> str:
    """只返回注入上下文用的画像摘要文本；失败返回空串。"""
    if not user_id:
        return ""
    try:
        cached = await _read_cache(user_id)
        if cached:
            text = cached.get("profile_text")
            return str(text).strip() if text else ""
        record = await user_profile_client.get_profile(user_id)
        profile = _profile_from_record(record)
        if profile:
            await _write_cache(user_id, profile, _record_text(record), record)
        return _record_text(record)
    except Exception as e:
        logger.exception("user_profile_text_failed", user_id=user_id, error=str(e))
        return ""
