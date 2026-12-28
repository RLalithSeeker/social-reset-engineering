import json
import uuid
from datetime import timedelta

import pytest
from starlette.testclient import TestClient
from starlette.websockets import WebSocketDisconnect

from sqlmodel import Session, select

from app.db import get_engine
from app.main import app
from app.models import RelayedEvent, _now

from tests.conftest import auth_headers, event_envelope, pair, register_device_sync


def test_ws_unauthenticated_subscribe_rejected() -> None:
    with TestClient(app) as client:
        with pytest.raises(WebSocketDisconnect) as exc:
            with client.websocket_connect("/v1/ws/device-unauth") as ws:
                ws.receive_text()
        assert exc.value.code in (1008, 1006)


def test_ws_token_device_mismatch_rejected() -> None:
    device_id = f"dev-{uuid.uuid4()}"
    with TestClient(app) as client:
        _, token = register_device_sync(client, device_id)
        with pytest.raises(WebSocketDisconnect) as exc:
            with client.websocket_connect(
                "/v1/ws/other-device",
                headers={"Authorization": f"Bearer {token}"},
            ) as ws:
                ws.receive_text()
        assert exc.value.code in (1008, 1006)


def test_ws_query_token_rejected() -> None:
    device_id = f"dev-{uuid.uuid4()}"
    with TestClient(app) as client:
        _, token = register_device_sync(client, device_id)
        with pytest.raises(WebSocketDisconnect) as exc:
            with client.websocket_connect(f"/v1/ws/{device_id}?token={token}") as ws:
                ws.receive_text()
        assert exc.value.code in (1008, 1006)


def test_ws_relay_pushes_to_connected_recipient() -> None:
    with TestClient(app) as client:
        device_a, token_a = register_device_sync(client, f"dev-{uuid.uuid4()}")
        device_b, token_b = register_device_sync(client, f"dev-{uuid.uuid4()}")
        pair(device_a, device_b)
        session_id = f"res-{uuid.uuid4()}"
        created = client.post(
            "/v1/sessions",
            headers={"Authorization": f"Bearer {token_a}"},
            json={
                "sessionId": session_id,
                "requestId": f"req-{uuid.uuid4()}",
                "requesterDeviceId": device_a,
                "peerDeviceId": device_b,
                "blockedPackage": "com.example.social",
                "resetType": "FRIEND_ACCEPTED",
            },
        )
        assert created.status_code == 201

        envelope = event_envelope(session_id, device_a, device_b)
        with client.websocket_connect(
            f"/v1/ws/{device_b}",
            headers={"Authorization": f"Bearer {token_b}"},
        ) as ws:
            relayed = client.post(
                f"/v1/sessions/{session_id}/events",
                headers={"Authorization": f"Bearer {token_a}"},
                json=envelope,
            )
            assert relayed.status_code == 200
            raw = ws.receive_bytes()
            forwarded = json.loads(raw)
            assert forwarded["eventId"] == envelope["eventId"]
            assert forwarded["signature"] == envelope["signature"]
            assert forwarded["payload"] == envelope["payload"]


class Offline:
    """A sends to B while B may be away."""

    def __init__(self, client) -> None:
        self.client = client
        self.a, self.token_a = register_device_sync(client)
        self.b, self.token_b = register_device_sync(client)
        pair(self.a, self.b)
        self.session_id = f"res-{uuid.uuid4()}"
        created = client.post(
            "/v1/sessions",
            headers=auth_headers(self.token_a),
            json={
                "sessionId": self.session_id,
                "requestId": self.session_id,
                "requesterDeviceId": self.a,
                "peerDeviceId": self.b,
                "blockedPackage": "com.example.social",
                "resetType": "FRIEND_ACCEPTED",
            },
        )
        assert created.status_code == 201

    def send(self, event_id: str) -> None:
        resp = self.client.post(
            f"/v1/sessions/{self.session_id}/events",
            headers=auth_headers(self.token_a),
            json=event_envelope(self.session_id, self.a, self.b, event_id=event_id),
        )
        assert resp.status_code == 200

    def connect(self):
        return self.client.websocket_connect(f"/v1/ws/{self.b}", headers=auth_headers(self.token_b))


def received(ws, count: int) -> list[str]:
    return [json.loads(ws.receive_bytes())["eventId"] for _ in range(count)]


def nothing_waiting(ws) -> bool:
    ws.send_text("ping")
    return ws.receive().get("text") == "pong"


def test_ws_backlog_arrives_in_order_once_and_before_live_events() -> None:
    with TestClient(app) as client:
        link = Offline(client)
        for event_id in ("e1", "e2", "e3"):
            link.send(event_id)
        with link.connect() as ws:
            link.send("e4")
            assert received(ws, 4) == ["e1", "e2", "e3", "e4"]
            assert nothing_waiting(ws)
        with link.connect() as ws:
            assert nothing_waiting(ws)
        link.send("e1")
        with link.connect() as ws:
            assert nothing_waiting(ws)


def test_ws_backlog_skips_expired_events_and_other_devices() -> None:
    with TestClient(app) as client:
        link = Offline(client)
        link.send("old")
        with Session(get_engine()) as session:
            row = session.exec(select(RelayedEvent)).one()
            row.expires_at = _now() - timedelta(seconds=1)
            session.add(row)
            session.commit()
        link.send("fresh")
        with client.websocket_connect(f"/v1/ws/{link.a}", headers=auth_headers(link.token_a)) as ws:
            assert nothing_waiting(ws)
        with link.connect() as ws:
            assert received(ws, 1) == ["fresh"]
            assert nothing_waiting(ws)


@pytest.mark.parametrize("code", [1000, 1005, 1006])
def test_ws_event_that_nobody_confirmed_is_repeated_but_not_forever(code: int) -> None:
    with TestClient(app) as client:
        link = Offline(client)
        link.send("e1")
        for _ in range(3):
            with link.connect() as ws:
                assert received(ws, 1) == ["e1"]
                ws.close(code=code)
        with link.connect() as ws:
            assert nothing_waiting(ws)
