import uuid

from httpx import AsyncClient

from tests.conftest import auth_headers, new_key, register_device, registration


async def test_pairing_create_rate_limited_6th(client: AsyncClient) -> None:
    _, token = await register_device(client)
    for _ in range(5):
        resp = await client.post(
            "/v1/pairing/sessions",
            headers=auth_headers(token),
            json={"requestId": f"pair-{uuid.uuid4()}"},
        )
        assert resp.status_code == 201

    sixth = await client.post(
        "/v1/pairing/sessions",
        headers=auth_headers(token),
        json={"requestId": f"pair-{uuid.uuid4()}"},
    )
    assert sixth.status_code == 429


async def test_register_rate_limited_4th(client: AsyncClient) -> None:
    device_id, key = f"dev-{uuid.uuid4()}", new_key()
    for _ in range(3):
        await register_device(client, device_id, key)
    fourth = await client.post("/v1/devices/register", json=registration(device_id, key))
    assert fourth.status_code == 429
