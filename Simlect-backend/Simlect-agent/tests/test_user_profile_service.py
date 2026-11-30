"""user_profile_service 单元测试：缓存、懒刷新锁、JSON 校验、PII 清洗与失败降级。"""

import json
from datetime import datetime, timedelta
from types import SimpleNamespace

import pytest

from app.config.settings import Settings
from app.services import user_profile_service as svc


class FakeRedis:
    def __init__(self):
        self.data: dict[str, str] = {}

    async def get(self, key):
        return self.data.get(key)

    async def setex(self, key, ttl, value):
        self.data[key] = value
        return True

    async def set(self, key, value, nx=False, ex=None):
        if nx and key in self.data:
            return None
        self.data[key] = value
        return True

    async def delete(self, key):
        return 1 if self.data.pop(key, None) is not None else 0

    async def eval(self, script, numkeys, key, owner):
        if self.data.get(key) == owner:
            del self.data[key]
            return 1
        return 0


class FakeClient:
    def __init__(self):
        self.profile = None
        self.source = {}
        self.stats = {}
        self.saved = []
        self.raise_on_profile = False

    async def get_profile(self, user_id):
        if self.raise_on_profile:
            raise RuntimeError("java down")
        return self.profile

    async def profile_source(self, user_id):
        return self.source

    async def order_stats(self, user_id, days=180):
        return self.stats

    async def save_profile(self, user_id, profile_json, profile_text, source_hash=None, model=None):
        self.saved.append(
            {
                "user_id": user_id,
                "profile_json": profile_json,
                "profile_text": profile_text,
                "source_hash": source_hash,
                "model": model,
            }
        )
        return {
            "user_id": user_id,
            "profile_json": profile_json,
            "profile_text": profile_text,
            "last_refresh_time": "2026-11-29 10:00:00",
            "model": model,
            "version": 2,
        }


@pytest.fixture
def fake_redis(monkeypatch):
    redis = FakeRedis()
    monkeypatch.setattr(svc, "redis_service", SimpleNamespace(client=redis))
    return redis


@pytest.fixture
def fake_client(monkeypatch):
    client = FakeClient()
    monkeypatch.setattr(svc, "user_profile_client", client)
    return client


@pytest.fixture
def no_bg(monkeypatch):
    calls = []
    monkeypatch.setattr(svc, "_spawn", lambda coro: calls.append(coro) or coro.close())
    return calls


@pytest.fixture
def settings(monkeypatch):
    s = Settings(internal_token="test-token", llm_api_key="k", llm_model="deepseek-flash")
    monkeypatch.setattr(svc, "get_settings", lambda: s)
    return s


def test_profile_llm_config_falls_back_to_main():
    s = Settings(llm_api_key="main-key", llm_base_url="https://main", llm_model="main-model", llm_timeout=30)
    assert svc._resolve_profile_llm_config(s) == ("main-key", "https://main", "main-model", 30)


def test_profile_llm_config_prefers_profile():
    s = Settings(
        llm_api_key="main-key",
        memory_llm_api_key="mem-key",
        profile_llm_api_key="profile-key",
        profile_llm_base_url="https://profile",
        profile_llm_model="profile-model",
        profile_llm_timeout=15,
    )
    assert svc._resolve_profile_llm_config(s) == ("profile-key", "https://profile", "profile-model", 15)


def test_normalize_profile_fills_defaults():
    profile = svc._normalize_profile({"summary": "价格敏感"})

    assert profile["version"] == 1
    assert profile["summary"] == "价格敏感"
    assert profile["preferences"]["categories"] == []
    assert profile["behavior"]["orderCount"] == 0
    assert profile["member"]["levelCode"] is None
    assert profile["confidence"] == 0.0
    assert profile["updatedAt"]


def test_normalize_profile_scrubs_pii():
    profile = svc._normalize_profile(
        {
            "summary": "联系 13800138000 或 a@b.com",
            "preferences": {"phone": "13800138000", "keywords": ["坚果"]},
            "behavior": {"recentKeywords": ["坚果"], "browseTop": [{"productId": "P1", "productName": "每日坚果"}]},
        }
    )

    assert "13800138000" not in profile["summary"]
    assert "a@b.com" not in profile["summary"]
    assert "phone" not in profile["preferences"]
    assert profile["preferences"]["keywords"] == ["坚果"]


def test_parse_profile_json_accepts_code_fence_and_rejects_invalid():
    assert svc._parse_profile_json('```json\n{"summary":"x"}\n```') == {"summary": "x"}
    assert svc._parse_profile_json("not json") is None
    assert svc._parse_profile_json("") is None


def test_is_stale_by_last_refresh_time():
    assert svc._is_stale(None) is True
    assert svc._is_stale((datetime.now() - timedelta(hours=1)).strftime("%Y-%m-%d %H:%M:%S")) is False
    assert svc._is_stale((datetime.now() - timedelta(hours=13)).strftime("%Y-%m-%d %H:%M:%S")) is True
    assert svc._is_stale("bad-format") is True


def test_build_profile_text_truncates():
    profile = svc._normalize_profile({"summary": "很" * 2000})
    text = svc._build_profile_text(profile)
    assert len(text) <= svc.PROFILE_TEXT_MAX_LEN


@pytest.mark.asyncio
async def test_prepare_session_cache_hit(fake_redis, fake_client):
    await fake_redis.setex(
        svc.PROFILE_CACHE_PREFIX + "U1",
        svc.PROFILE_CACHE_TTL,
        json.dumps({"profile": {"summary": "cached"}, "profile_text": "cached"}),
    )

    result = await svc.prepare_session("U1")

    assert result == {"summary": "cached"}
    assert fake_client.profile is None


@pytest.mark.asyncio
async def test_prepare_session_missing_returns_empty_and_schedules_refresh(fake_redis, fake_client, no_bg):
    fake_client.profile = None

    result = await svc.prepare_session("U1")

    assert result["summary"] == ""
    assert len(no_bg) == 1


@pytest.mark.asyncio
async def test_prepare_session_java_failure_degrades_to_none(fake_redis, fake_client):
    fake_client.raise_on_profile = True

    assert await svc.prepare_session("U1") is None


@pytest.mark.asyncio
async def test_refresh_lock_contention_keeps_old_profile(fake_redis, fake_client, monkeypatch, settings):
    fake_client.profile = {
        "profile_json": json.dumps({"summary": "old"}),
        "profile_text": "old",
        "last_refresh_time": (datetime.now() - timedelta(hours=13)).strftime("%Y-%m-%d %H:%M:%S"),
    }

    async def no_lock(user_id):
        return None

    monkeypatch.setattr(svc, "_acquire_lock", no_lock)

    result = await svc.refresh_if_stale("U1")

    assert result["summary"] == "old"
    assert fake_client.saved == []


@pytest.mark.asyncio
async def test_refresh_success_saves_and_caches(fake_redis, fake_client, monkeypatch, settings):
    fake_client.profile = {
        "profile_json": json.dumps({"summary": "old"}),
        "profile_text": "old",
        "last_refresh_time": (datetime.now() - timedelta(hours=13)).strftime("%Y-%m-%d %H:%M:%S"),
    }
    fake_client.source = {"user": {"nick_name": "A"}, "browse_top": [{"product_id": "P1"}]}

    async def fake_llm(payload):
        return '{"summary":"价格敏感","preferences":{"keywords":["坚果"]}}'

    monkeypatch.setattr(svc, "_invoke_llm", fake_llm)

    result = await svc.refresh_if_stale("U1")

    assert result["summary"] == "价格敏感"
    assert len(fake_client.saved) == 1
    cached = json.loads(await fake_redis.get(svc.PROFILE_CACHE_PREFIX + "U1"))
    assert cached["profile"]["summary"] == "价格敏感"


@pytest.mark.asyncio
async def test_refresh_invalid_json_keeps_old(fake_redis, fake_client, monkeypatch, settings):
    fake_client.profile = {
        "profile_json": json.dumps({"summary": "old"}),
        "profile_text": "old",
        "last_refresh_time": (datetime.now() - timedelta(hours=13)).strftime("%Y-%m-%d %H:%M:%S"),
    }

    async def bad_llm(payload):
        return "not a json"

    monkeypatch.setattr(svc, "_invoke_llm", bad_llm)

    result = await svc.refresh_if_stale("U1", force=True)

    assert result["summary"] == "old"
    assert fake_client.saved == []


@pytest.mark.asyncio
async def test_get_profile_text_reads_java_and_caches(fake_redis, fake_client):
    fake_client.profile = {
        "profile_json": json.dumps({"summary": "价格敏感"}),
        "profile_text": "价格敏感，偏好坚果",
        "last_refresh_time": "2026-11-29 10:00:00",
    }

    text = await svc.get_profile_text("U1")

    assert text == "价格敏感，偏好坚果"
    assert await fake_redis.get(svc.PROFILE_CACHE_PREFIX + "U1")


@pytest.mark.asyncio
async def test_get_profile_text_failure_returns_empty(fake_redis, fake_client):
    fake_client.raise_on_profile = True

    assert await svc.get_profile_text("U1") == ""
