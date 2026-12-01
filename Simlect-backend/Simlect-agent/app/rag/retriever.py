import json

import httpx
import structlog

from app.config.settings import get_settings
from app.rag.embedding import embed_text
from app.resilience.circuit_breaker import circuit_registry
from app.services.java_internal_client import java_internal_client

logger = structlog.get_logger()

PRODUCT_INDEX = "simlect-index"


def _escape_wildcard(text: str) -> str:
    """转义 ES wildcard 查询中的通配符（防用户输入 * ? 触发前导通配导致性能 DoS / 语义错乱）。"""
    if not text:
        return text
    return text.replace("\\", "\\\\").replace("*", "\\*").replace("?", "\\?")


def _product_filter_clauses(filters: dict | None) -> list[dict]:
    """构建商品关键词检索的 ES 过滤子句（价格区间/品牌/分类）。"""

    if not filters:
        return []
    clauses: list[dict] = []
    min_price = filters.get("min_price")
    max_price = filters.get("max_price")
    if min_price is not None:
        clauses.append({"range": {"maxPrice": {"gte": min_price}}})
    if max_price is not None:
        clauses.append({"range": {"minPrice": {"lte": max_price}}})
    brand = filters.get("brand")
    if brand:
        clauses.append({"term": {"brand": str(brand)}})
    category_id = filters.get("category_id")
    if category_id:
        clauses.append({"term": {"categoryId": str(category_id)}})
    return clauses


def _product_metadata_filter(filters: dict | None) -> dict | None:
    """构建向量检索的 metadata 过滤（P3 写入 brand/categoryId/minPrice/maxPrice）。"""

    if not filters:
        return None
    must: list[dict] = []
    min_price = filters.get("min_price")
    max_price = filters.get("max_price")
    if min_price is not None:
        must.append({"range": {"metadata.maxPrice": {"gte": min_price}}})
    if max_price is not None:
        must.append({"range": {"metadata.minPrice": {"lte": max_price}}})
    brand = filters.get("brand")
    if brand:
        # metadata.brand 映射为 text + keyword，term 必须走 keyword 子字段
        must.append({"term": {"metadata.brand.keyword": str(brand)}})
    category_id = filters.get("category_id")
    if category_id:
        must.append({"term": {"metadata.categoryId.keyword": str(category_id)}})
    return {"bool": {"must": must}} if must else None


class RagRetriever:

    def __init__(self):

        self._es_hosts = get_settings().es_hosts

    def _es_url(self, path: str) -> str:

        base = self._es_hosts.split(",")[0].rstrip("/")
        return f"{base}{path}"

    async def search_faq(self, query: str, top_k: int | None = None) -> str:

        # FAQ 与文档知识分片一起检索；知识分片带来源信息
        docs = await self._vector_search(query, ["faq", "knowledge_chunk"], top_k)
        if not docs:
            return ""

        seen: set[str] = set()
        parts = []
        for d in docs:
            text = d.get("content") or d.get("text") or ""
            if not text or text in seen:
                continue
            seen.add(text)
            meta = d.get("metadata") or {}
            source_name = meta.get("sourceName") or meta.get("docId")
            heading = meta.get("headingPath")
            source = " / ".join(str(x) for x in (source_name, heading) if x)
            parts.append(f"[来源: {source}] {text}" if source else text)
        return "\n".join(parts)

    async def search_product_vector_ids(
        self, query: str, limit: int, filters: dict | None = None
    ) -> list[str]:

        docs = await self._vector_search(query, "product", limit, threshold=0.4, filters=filters)
        if filters and not docs:
            # metadata 字段缺失或历史数据未回填时退化为召回后过滤
            docs = await self._vector_search(query, "product", limit, threshold=0.4)
        ids = []
        for d in docs:
            meta = d.get("metadata") or {}

            pid = meta.get("productId") or meta.get("product_id")
            if pid and str(pid) not in ids:
                ids.append(str(pid))
        return ids

    async def search_product_keyword_ids(
        self, query: str, limit: int, filters: dict | None = None
    ) -> list[str]:

        breaker = circuit_registry.get_or_create("es", failure_threshold=3, recovery_timeout=30)
        if not breaker.allow_request() or not query.strip():
            return []
        try:
            bool_query: dict = {
                "should": [
                    {"match": {"productName": {"query": query, "boost": 2}}},
                    # wildcard 特殊字符转义：防用户输入 * ? 触发前导通配导致性能 DoS/语义错乱
                    {"wildcard": {"productName.keyword": f"*{_escape_wildcard(query)}*"}},
                ],
                "minimum_should_match": 1,
            }
            filter_clauses = _product_filter_clauses(filters)
            if filter_clauses:
                bool_query["filter"] = filter_clauses
            body = {
                "size": min(max(limit, 1), 50),
                "query": {"bool": bool_query},
                "_source": ["productId"],
            }

            async with httpx.AsyncClient(timeout=15) as client:
                resp = await client.post(self._es_url(f"/{PRODUCT_INDEX}/_search"), json=body)
                resp.raise_for_status()
                hits = resp.json().get("hits", {}).get("hits", [])
            breaker.record_success()
            return [h["_source"]["productId"] for h in hits if h.get("_source", {}).get("productId")]
        except Exception as e:
            breaker.record_failure()
            logger.error("es_keyword_search_failed", error=str(e))

            return await self._product_search_fallback(query, limit)

    async def _vector_search(
        self,
        query: str,
        data_type: str | list[str],
        top_k: int | None = None,
        threshold: float | None = None,
        filters: dict | None = None,
    ) -> list[dict]:

        settings = get_settings()
        k = top_k or settings.rag_top_k

        th = threshold if threshold is not None else settings.rag_score_threshold
        breaker = circuit_registry.get_or_create("es")
        if not breaker.allow_request():
            return []
        vector = await embed_text(query)
        if not vector:
            return []
        data_types = [data_type] if isinstance(data_type, str) else list(data_type)
        must: list[dict] = [{"terms": {"metadata.dataType": data_types}}]
        metadata_filter = _product_metadata_filter(filters)
        if metadata_filter:
            must.append(metadata_filter)
        try:
            body = {
                "size": k,
                "knn": {
                    "field": "embedding",
                    "query_vector": vector,
                    "k": k,
                    "num_candidates": k * 2,
                    "filter": {"bool": {"must": must}},
                },
                "_source": ["content", "metadata", "text"],
            }
            async with httpx.AsyncClient(timeout=20) as client:
                resp = await client.post(
                    self._es_url(f"/{settings.es_index}/_search"),
                    json=body,
                )
                if resp.status_code == 404:

                    body["knn"]["field"] = "content_vector"
                    resp = await client.post(
                        self._es_url(f"/{settings.es_index}/_search"),
                        json=body,
                    )
                resp.raise_for_status()
                hits = resp.json().get("hits", {}).get("hits", [])
            breaker.record_success()
            results = []
            for h in hits:
                score = h.get("_score", 0)
                if score < th:
                    continue
                src = h.get("_source", {})
                results.append({
                    "content": src.get("content") or src.get("text", ""),
                    "metadata": src.get("metadata", {}),
                    "score": score,
                })
            return results
        except Exception as e:
            breaker.record_failure()
            logger.error("vector_search_failed", data_type=data_type, error=str(e))
            return []

    async def _product_search_fallback(self, query: str, limit: int) -> list[str]:

        try:
            rows = await java_internal_client.search_on_sale(keyword=query, limit=limit)
            ids = []
            for r in rows:
                pid = r.get("product_id") or r.get("productId")
                if pid and str(pid) not in ids:
                    ids.append(str(pid))
            return ids
        except Exception as e:
            logger.error("product_search_fallback_failed", error=str(e))
            return []

rag_retriever = RagRetriever()
