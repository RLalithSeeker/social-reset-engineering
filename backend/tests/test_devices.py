import time
import uuid

import pytest
from httpx import AsyncClient
from sqlmodel import Session, select

from app import db
from app.config import get_settings
from app.models import Device
from app.security import RateLimiter
from tests.conftest import new_key, register_device, registration

URL = "/v1/devices/register"


async def test_register_new_device_returns_token(client: AsyncClient) -> None:
    _, token = await register_device(client)
    assert len(token) > 20


async def test_register_same_device_same_key_is_ok(client: AsyncClient) -> None:
    device_id, key = f"dev-{uuid.uuid4()}", new_key()
    _, token1 = await register_device(client, device_id, key)
    _, token2 = await register_device(client, device_id, key)
    assert token1 and token2


async def test_a_phone_may_change_its_name(client: AsyncClient) -> None:
    key = new_key()
    await client.post("/v1/devices/register", json=registration("renamed-device-01", key))
    answer = await client.post("/v1/devices/register", json=registration("renamed-device-01", key) | {"displayName": "Sam"})
    assert answer.status_code == 200
    with Session(db.engine) as session:
        assert session.exec(select(Device.display_name).where(Device.device_id == "renamed-device-01")).one() == "Sam"


async def test_register_same_device_different_key_conflicts(client: AsyncClient) -> None:
    device_id = f"dev-{uuid.uuid4()}"
    await register_device(client, device_id)
    resp = await client.post(URL, json=registration(device_id, new_key()))
    assert resp.status_code == 409


async def test_knowing_the_public_key_is_not_enough(client: AsyncClient) -> None:
    device_id, key = f"dev-{uuid.uuid4()}", new_key()
    await register_device(client, device_id, key)
    stolen = registration(device_id, key)
    stolen["signature"] = registration(device_id, new_key())["signature"]
    for _ in range(5):
        assert (await client.post(URL, json=stolen)).status_code == 403
    # and the stranger's attempts did not lock the owner out
    await register_device(client, device_id, key)


@pytest.mark.parametrize("change", [
    {"deviceId": "dev-other"},
    {"signature": "!!not base64!!"},
    {"signature": "AAAA"},
    {"signingPublicKey": "AAAA"},
    {"signingPublicKey": "\u00e9\u00e9"},
])
async def test_tampered_registration_is_refused(client: AsyncClient, change: dict) -> None:
    assert (await client.post(URL, json=registration("dev-1", new_key()) | change)).status_code == 403


@pytest.mark.parametrize("offset", [-3600, 3600])
async def test_old_or_future_proof_is_refused(client: AsyncClient, offset: int) -> None:
    body = registration("dev-1", new_key(), int(time.time()) + offset)
    assert (await client.post(URL, json=body)).status_code == 403


async def test_new_devices_are_limited_per_address_but_known_ones_are_not(client: AsyncClient, monkeypatch) -> None:
    monkeypatch.setattr(get_settings(), "new_devices_per_ip_per_hour", 1)
    key = new_key()
    device_id, _ = await register_device(client, key=key)
    assert (await client.post("/v1/devices/register", json=registration("dev-other", new_key()))).status_code == 429
    assert (await client.post("/v1/devices/register", json=registration(device_id, key))).status_code == 200


def test_idle_rate_limit_buckets_are_dropped() -> None:
    RateLimiter._next_sweep = 0
    RateLimiter.check("old", 1, 0.0)
    time.sleep(0.02)
    RateLimiter._next_sweep = 0
    RateLimiter.check("new", 1, 60)
    assert set(RateLimiter._buckets) == {"new"}
