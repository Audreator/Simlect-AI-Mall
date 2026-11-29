"""用户画像 Java 内部接口客户端。

独立于 java_internal_client，避免与 Agent 工具链的改动互相覆盖。
所有调用均走 Gateway 的 /internal/**，并携带 X-Internal-Token。
"""

from typing import Any

import httpx
import structlog

from app.config.settings import get_settings

logger = structlog.get_logger()


def _camel_to_snake(name: str) -> str:
    """单个 camelCase 标识符 -> snake_case（与 java_internal_client 保持一致）。"""
    out: list[str] = []
    for i, ch in enumerate(name):
        if ch.isupper() and i > 0 and (not name[i - 1].isupper() or (i + 1 < len(name) and name[i + 1].islower())):
            out.append("_")
        out.append(ch.lower())
    return "".join(out)


def normalize_keys(obj: Any) -> Any:
    """递归规范化 JSON 键名为 snake_case。"""
    if isinstance(obj, list):
        return [normalize_keys(item) for item in obj]
    if isinstance(obj, dict):
        return {_camel_to_snake(str(key)): normalize_keys(value) for key, value in obj.items()}
    return obj


class UserProfileClient:
    """封装画像源数据、画像读写、订单统计、搜索词与地址查询。"""

    def __init__(self, timeout: float = 10.0):
        self._timeout = timeout

    def _headers(self) -> dict[str, str]:
        settings = get_settings()
        return {
            "X-Internal-Token": settings.internal_token,
            "Content-Type": "application/json",
        }

    def _base(self) -> str:
        return get_settings().java_web_url.rstrip("/")

    async def _post(self, path: str, body: dict | None = None) -> Any:
        url = f"{self._base()}/{path.lstrip('/')}"
        async with httpx.AsyncClient(timeout=self._timeout) as client:
            resp = await client.post(url, json=body or {}, headers=self._headers())
            resp.raise_for_status()
            payload = resp.json()
        if not isinstance(payload, dict):
            raise ValueError(f"invalid ResponseVO from {url}")
        status = payload.get("status")
        code = payload.get("code", 200)
        if status == "error" or (status is not None and status != "success"):
            raise ValueError(payload.get("info") or f"internal call failed: {url}")
        if status is None and code not in (200, "200", None):
            raise ValueError(payload.get("info") or f"internal call failed: {url}")
        return payload.get("data")

    async def profile_source(self, user_id: str) -> dict | None:
        data = await self._post("/internal/user/agent/profileSource", {"userId": user_id})
        return normalize_keys(data) if data else None

    async def get_profile(self, user_id: str) -> dict | None:
        data = await self._post("/internal/user/agent/profile/get", {"userId": user_id})
        return normalize_keys(data) if data else None

    async def save_profile(
        self,
        user_id: str,
        profile_json: str,
        profile_text: str | None,
        source_hash: str | None = None,
        model: str | None = None,
    ) -> dict | None:
        body: dict[str, Any] = {
            "userId": user_id,
            "profileJson": profile_json,
            "profileText": profile_text or "",
        }
        if source_hash:
            body["sourceHash"] = source_hash
        if model:
            body["model"] = model
        data = await self._post("/internal/user/agent/profile/save", body)
        return normalize_keys(data) if data else None

    async def clear_profile(self, user_id: str) -> None:
        await self._post("/internal/user/agent/profile/clear", {"userId": user_id})

    async def order_stats(self, user_id: str, days: int = 180) -> dict | None:
        data = await self._post(
            "/internal/order/agent/profileStats",
            {"userId": user_id, "days": days},
        )
        return normalize_keys(data) if data else None

    async def recent_keywords(self, user_id: str, limit: int = 10) -> list[dict]:
        data = await self._post(
            "/internal/search/agent/recentKeywords",
            {"userId": user_id, "limit": limit},
        )
        return normalize_keys(data or [])

    async def list_addresses(self, user_id: str) -> list[dict]:
        data = await self._post("/internal/user/agent/address/list", {"userId": user_id})
        return normalize_keys(data or [])


user_profile_client = UserProfileClient()
