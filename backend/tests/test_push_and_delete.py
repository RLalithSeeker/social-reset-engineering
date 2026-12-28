import json
import uuid

import httpx
import jwt
import pytest
from cryptography.hazmat.primitives.asymmetric import rsa
from cryptography.hazmat.primitives.serialization import Encoding, NoEncryption, PrivateFormat
from pydantic import SecretStr
from sqlmodel import Session, select

from app.config import get_settings
from app.db import get_engine
from app.models import Device, PairingSession, ProgressShare, PushToken, RelayedEvent, ResetSession
from app.services import push_service
from tests.conftest import auth_headers, event_envelope, pair, register_device


@pytest.fixture
def google(monkeypatch):
    """Google's two addresses, answered here. Yields every request that was made."""
    key = rsa.generate_private_key(public_exponent=65537, key_size=2048)
    pem = key.private_bytes(Encoding.PEM, PrivateFormat.PKCS8, NoEncryption()).decode()
    account = {"project_id": "proj", "client_email": "relay@proj.example", "private_key": pem}
    monkeypatch.setattr(get_settings(), "fcm_service_account", SecretStr(json.dumps(account)))
    monkeypatch.setattr(push_service, "_access", ("", 0.0))
    seen, answers = [], {"send": 200}

    def handle(request: httpx.Request) -> httpx.Response:
        seen.append(request)
        if request.url.host == "oauth2.googleapis.com":
            assertion = httpx.QueryParams(request.content.decode())["assertion"]
            jwt.decode(assertion, key.public_key(), algorithms=["RS256"], audience=push_service.TOKEN_URL)
            return httpx.Response(200, json={"access_token": "google-token", "expires_in": 3600})
        return httpx.Response(answers["send"], json={})

    return httpx.AsyncClient(transport=httpx.MockTransport(handle)), seen, answers


async def with_token(client, token="fcm-1"):
    device, access = await register_device(client)
    resp = await client.put("/v1/devices/me/push-token", json={"token": token}, headers=auth_headers(access))
    assert resp.status_code == 204
    return device, access


def tokens() -> dict:
    with Session(get_engine()) as session:
        return {row.device_id: row.token for row in session.exec(select(PushToken)).all()}


async def test_wake_says_nothing_but_look(client, google):
    provider, seen, _ = google
    device, _ = await with_token(client)
    await push_service.wake(provider, device)
    await push_service.wake(provider, device)
    assert [r.url.host for r in seen] == ["oauth2.googleapis.com", "fcm.googleapis.com", "fcm.googleapis.com"]
    message = json.loads(seen[1].content)["message"]
    assert message == {
        "token": "fcm-1",
        "data": {"wake": "1"},
        "android": {"priority": "HIGH", "ttl": "3600s", "collapse_key": "wake"},
    }
    assert seen[1].headers["authorization"] == "Bearer google-token"


async def test_a_dead_token_is_forgotten_and_an_outage_is_not(client, google):
    provider, _, answers = google
    device, _ = await with_token(client)
    answers["send"] = 503
    await push_service.wake(provider, device)
    assert tokens() == {device: "fcm-1"}
    answers["send"] = 404
    await push_service.wake(provider, device)
    assert tokens() == {}


async def test_no_account_or_no_token_sends_nothing(client, google, monkeypatch):
    provider, seen, _ = google
    device, _ = await register_device(client)
    await push_service.wake(provider, device)
    monkeypatch.setattr(get_settings(), "fcm_service_account", SecretStr(""))
    device, _ = await with_token(client)
    await push_service.wake(provider, device)
    assert seen == []


async def test_an_event_wakes_only_the_other_phone(client, monkeypatch):
    woken = []

    async def wake(_, device_id):
        woken.append(device_id)

    monkeypatch.setattr(push_service, "wake", wake)
    client._transport.app.state.provider_client = None
    asker, access = await register_device(client)
    friend, _ = await register_device(client)
    pair(asker, friend)
    session_id = await open_session(client, access, asker, friend)
    resp = await client.post(
        f"/v1/sessions/{session_id}/events", json=event_envelope(session_id, asker, friend), headers=auth_headers(access)
    )
    assert resp.status_code == 200
    assert woken == [friend]


async def open_session(client, access, me, friend) -> str:
    session_id = str(uuid.uuid4())
    body = {
        "sessionId": session_id, "requestId": str(uuid.uuid4()), "peerDeviceId": friend, "requesterDeviceId": me,
        "blockedPackage": "com.example.app", "resetType": "REQUEST_UNLOCK",
    }
    resp = await client.post("/v1/sessions", json=body, headers=auth_headers(access))
    assert resp.status_code in (200, 201), resp.text
    return session_id


async def test_a_token_has_one_owner(client):
    await with_token(client, "same")
    second, access = await with_token(client, "same")
    assert tokens() == {second: "same"}
    await client.put("/v1/devices/me/push-token", json={"token": "newer"}, headers=auth_headers(access))
    assert tokens() == {second: "newer"}


async def test_push_token_and_delete_need_the_phones_own_token(client):
    assert (await client.put("/v1/devices/me/push-token", json={"token": "x"})).status_code == 401
    assert (await client.delete("/v1/devices/me")).status_code == 401


async def test_delete_forgets_one_phone_and_leaves_the_others(client):
    me, access = await with_token(client, "mine")
    friend, friend_access = await with_token(client, "friend")
    third, _ = await register_device(client)
    pair(me, friend)
    pair(friend, third)
    session_id = await open_session(client, access, me, friend)
    with Session(get_engine()) as session:
        session.add(ProgressShare(sender_device_id=friend, recipient_device_id=me, payload_json="{}", signature="s"))
        session.add(ProgressShare(sender_device_id=friend, recipient_device_id=third, payload_json="{}", signature="s"))
        session.commit()
    assert session_id

    assert (await client.delete("/v1/devices/me", headers=auth_headers(access))).status_code == 204

    with Session(get_engine()) as session:
        assert {d.device_id for d in session.exec(select(Device)).all()} == {friend, third}
        assert [(p.creator_device_id, p.peer_device_id) for p in session.exec(select(PairingSession)).all()] == [(friend, third)]
        assert session.exec(select(ResetSession)).all() == []
        assert session.exec(select(RelayedEvent)).all() == []
        assert [p.recipient_device_id for p in session.exec(select(ProgressShare)).all()] == [third]
    assert tokens() == {friend: "friend"}
    # The old access token is worth nothing now.
    assert (await client.delete("/v1/devices/me", headers=auth_headers(access))).status_code == 404
    assert (await client.get("/v1/progress", headers=auth_headers(friend_access))).status_code == 200


async def test_new_phones_are_capped_for_everybody_together(client, monkeypatch):
    monkeypatch.setattr(get_settings(), "new_devices_per_hour", 2)
    await register_device(client)
    await register_device(client)
    with pytest.raises(AssertionError):
        await register_device(client)


async def test_healthz(client):
    assert (await client.get("/healthz")).json() == {"ok": True}
