"""clientType 测试：PC/WAP 记录与支付渠道选择。"""

import pytest

from app.services import redis_service as redis_module
from app.services.redis_service import RedisService


class FakeRedis:
    def __init__(self):
        self.data = {}

    async def setex(self, key, ttl, value):
        self.data[key] = value

    async def get(self, key):
        return self.data.get(key)


@pytest.fixture
def fake_redis(monkeypatch):
    fake = FakeRedis()
    monkeypatch.setattr(redis_module.redis_service, "_client", fake)
    return fake


@pytest.mark.asyncio
async def test_save_and_get_client_type(fake_redis):
    service = RedisService()
    service._client = fake_redis
    await service.save_client_type("U1", "pc")
    assert await service.get_client_type("U1") == "pc"
    await service.save_client_type("U1", "mobile")
    assert await service.get_client_type("U1") == "mobile"


@pytest.mark.asyncio
async def test_invalid_client_type_falls_back_to_mobile(fake_redis):
    service = RedisService()
    service._client = fake_redis
    await service.save_client_type("U1", "ipad")
    assert await service.get_client_type("U1") == "mobile"
