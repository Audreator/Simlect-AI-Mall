"""电商内部/用户接口客户端。

职责：
- post_internal_json：通过 X-Internal-Token 调 /internal/**（品牌、分类、库存、签到状态）
- post_user_json / post_user_form：用用户登录 token 调 /api/**（确认后的写操作）

独立于 java_internal_client，避免 Agent 工具链改动互相覆盖。
"""

from __future__ import annotations

import httpx
import structlog

from app.config.settings import get_settings
from app.services.java_internal_client import normalize_keys

logger = structlog.get_logger()


class CommerceClient:
    def __init__(self, timeout: float = 30.0):
        self._timeout = timeout

    def _base(self) -> str:
        return get_settings().java_web_url.rstrip("/")

    @staticmethod
    def _unwrap(payload, url: str):
        if not isinstance(payload, dict):
            raise ValueError(f"invalid ResponseVO from {url}")
        status = payload.get("status")
        code = payload.get("code", 200)
        if status == "error" or (status is not None and status != "success"):
            raise ValueError(payload.get("info") or f"call failed: {url}")
        if status is None and code not in (200, "200", None):
            raise ValueError(payload.get("info") or f"call failed: {url}")
        return payload.get("data")

    async def post_internal_json(self, path: str, body: dict | None = None):
        """服务间只读/内部写接口：携带 X-Internal-Token。"""
        url = f"{self._base()}/{path.lstrip('/')}"
        headers = {
            "X-Internal-Token": get_settings().internal_token,
            "Content-Type": "application/json",
        }
        async with httpx.AsyncClient(timeout=self._timeout) as client:
            resp = await client.post(url, json=body or {}, headers=headers)
            resp.raise_for_status()
            payload = resp.json()
        return normalize_keys(self._unwrap(payload, url))

    async def post_user_json(self, path: str, token: str, body: dict | None = None):
        """用户登录态 JSON 写接口：Header + Cookie 双传 token。"""
        url = f"{self._base()}/{path.lstrip('/')}"
        async with httpx.AsyncClient(timeout=self._timeout) as client:
            resp = await client.post(
                url,
                json=body or {},
                headers={"token": token or ""},
                cookies={"token": token or ""},
            )
            resp.raise_for_status()
            payload = resp.json()
        return normalize_keys(self._unwrap(payload, url))

    async def post_user_form(self, path: str, token: str, data: dict | None = None):
        """用户登录态表单写接口（兼容 @RequestParam 老接口）。"""
        url = f"{self._base()}/{path.lstrip('/')}"
        async with httpx.AsyncClient(timeout=self._timeout) as client:
            resp = await client.post(
                url,
                data=data or {},
                headers={"token": token or ""},
                cookies={"token": token or ""},
            )
            resp.raise_for_status()
            payload = resp.json()
        return self._unwrap(payload, url)

    async def list_brands(self) -> list[str]:
        data = await self.post_internal_json("/internal/product/agent/brands", {})
        return [str(x) for x in (data or []) if x]

    async def list_categories(self) -> list[dict]:
        data = await self.post_internal_json("/internal/product/agent/categories", {})
        return data if isinstance(data, list) else []

    async def get_stock_totals(self, product_ids: list[str]) -> dict[str, int]:
        """批量查询商品总库存；返回 productId -> totalStock。"""
        if not product_ids:
            return {}
        data = await self.post_internal_json(
            "/internal/stock/batchGet", {"productIds": product_ids[:50]}
        )
        items = (data or {}).get("items") if isinstance(data, dict) else None
        totals: dict[str, int] = {}
        for item in items or []:
            if not isinstance(item, dict):
                continue
            pid = item.get("product_id") or item.get("productId")
            if pid is None:
                continue
            totals[str(pid)] = int(item.get("total_stock") or item.get("totalStock") or 0)
        return totals

    async def get_sign_status(self, user_id: str, year_month: str | None = None) -> dict | None:
        body = {"userId": user_id}
        if year_month:
            body["yearMonth"] = year_month
        data = await self.post_internal_json("/internal/user/agent/signStatus", body)
        return data if isinstance(data, dict) else None


commerce_client = CommerceClient()
