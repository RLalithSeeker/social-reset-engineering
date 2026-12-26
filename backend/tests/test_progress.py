import json

import pytest

from tests.conftest import auth_headers, pair, register_device


def share(sender: str, **changes) -> dict:
    payload = {"kind": "PROGRESS", "v": 1, "senderDeviceId": sender, "weekStart": "2026-12-21", "streak": 4}
    return {"payload": payload | changes, "signature": "c2ln"}


async def two_devices(client, paired: bool = True):
    a, token_a = await register_device(client)
    b, token_b = await register_device(client)
    if paired:
        pair(a, b)
    return a, auth_headers(token_a), b, auth_headers(token_b)


async def test_upsert_keeps_one_row_and_only_the_recipient_reads_it(client) -> None:
    a, auth_a, b, auth_b = await two_devices(client)
    for streak in (4, 5):
        resp = await client.put(f"/v1/progress/{b}", headers=auth_a, json=share(a, streak=streak))
        assert resp.status_code == 204

    items = (await client.get("/v1/progress", headers=auth_b)).json()["items"]
    assert len(items) == 1
    assert items[0]["senderDeviceId"] == a
    assert items[0]["payload"] == share(a, streak=5)["payload"]
    assert items[0]["signature"] == "c2ln"
    assert items[0]["updatedAt"].endswith("Z")
    assert (await client.get("/v1/progress", headers=auth_a)).json() == {"items": []}


async def test_unpaired_or_spoofed_sender_is_403(client) -> None:
    a, auth_a, b, auth_b = await two_devices(client, paired=False)
    assert (await client.put(f"/v1/progress/{b}", headers=auth_a, json=share(a))).status_code == 403
    pair(a, b, status="joined")
    assert (await client.put(f"/v1/progress/{b}", headers=auth_a, json=share(a))).status_code == 403
    pair(b, a)
    assert (await client.put(f"/v1/progress/{b}", headers=auth_a, json=share(b))).status_code == 403
    assert (await client.put(f"/v1/progress/{b}", headers=auth_a, json=share(a))).status_code == 204


async def test_delete_removes_only_what_the_caller_shared(client) -> None:
    a, auth_a, b, auth_b = await two_devices(client)
    await client.put(f"/v1/progress/{b}", headers=auth_a, json=share(a))
    await client.put(f"/v1/progress/{a}", headers=auth_b, json=share(b))
    assert (await client.delete("/v1/progress", headers=auth_a)).status_code == 204
    assert (await client.get("/v1/progress", headers=auth_b)).json()["items"] == []
    assert len((await client.get("/v1/progress", headers=auth_a)).json()["items"]) == 1


async def test_four_kilobyte_cap_declared_and_streamed(client) -> None:
    a, auth_a, b, _ = await two_devices(client)
    big = json.dumps(share(a, note="x" * 4096)).encode()

    async def chunks():
        yield big[:3000]
        yield big[3000:]

    headers = auth_a | {"Content-Type": "application/json"}
    for content in (big, chunks()):
        assert (await client.put(f"/v1/progress/{b}", headers=headers, content=content)).status_code == 413


@pytest.mark.parametrize(
    "value", ["NaN", "1e999", "1.5", '"\\ud800"', "[" * 1500 + "]" * 1500, '{"a":1}', "9" * 20]
)
async def test_values_that_would_break_the_recipient_are_refused(client, value) -> None:
    a, auth_a, b, auth_b = await two_devices(client)
    raw = json.dumps(share(a, x="VALUE")).replace('"VALUE"', value)
    resp = await client.put(
        f"/v1/progress/{b}", headers=auth_a | {"Content-Type": "application/json"}, content=raw
    )
    listed = await client.get("/v1/progress", headers=auth_b)
    assert listed.status_code == 200
    assert resp.status_code in (400, 422)
    assert listed.json()["items"] == []


@pytest.mark.parametrize("change", [{"kind": "UNLOCK_GRANT"}, {"v": 2}, {"senderDeviceId": 5}])
async def test_other_signed_payloads_are_not_accepted_as_progress(client, change) -> None:
    a, auth_a, b, _ = await two_devices(client)
    assert (await client.put(f"/v1/progress/{b}", headers=auth_a, json=share(a, **change))).status_code == 422


async def test_all_routes_need_a_token(client) -> None:
    assert (await client.put("/v1/progress/x", json=share("a"))).status_code == 401
    assert (await client.get("/v1/progress")).status_code == 401
    assert (await client.delete("/v1/progress")).status_code == 401
