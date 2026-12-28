"""Wakes a phone through Firebase Cloud Messaging.

The message carries nothing but "look": no names, no app, no request. Google learns that this phone was
woken, never why. The phone then connects and gets the signed event from the relay itself.
"""

import asyncio
import json
import logging
import time

import httpx
import jwt
from sqlmodel import Session, delete

from app.config import get_settings
from app.db import get_engine
from app.logging import redact_device
from app.models import PushToken

logger = logging.getLogger("socialreset")

TOKEN_URL = "https://oauth2.googleapis.com/token"
SCOPE = "https://www.googleapis.com/auth/firebase.messaging"

_access: tuple[str, float] = ("", 0.0)


def _account() -> dict | None:
    raw = get_settings().fcm_service_account.get_secret_value()
    return json.loads(raw) if raw else None


async def _access_token(client: httpx.AsyncClient, account: dict) -> str:
    global _access
    token, until = _access
    if time.time() < until:
        return token
    now = int(time.time())
    claims = {"iss": account["client_email"], "scope": SCOPE, "aud": TOKEN_URL, "iat": now, "exp": now + 3600}
    assertion = jwt.encode(claims, account["private_key"], algorithm="RS256")
    answer = await client.post(
        TOKEN_URL, data={"grant_type": "urn:ietf:params:oauth:grant-type:jwt-bearer", "assertion": assertion}
    )
    answer.raise_for_status()
    body = answer.json()
    _access = (body["access_token"], now + int(body["expires_in"]) - 120)
    return _access[0]


def _token_of(device_id: str) -> str | None:
    with Session(get_engine()) as session:
        row = session.get(PushToken, device_id)
        return row.token if row else None


def _forget(token: str) -> None:
    with Session(get_engine()) as session:
        session.exec(delete(PushToken).where(PushToken.token == token))
        session.commit()


async def wake(client: httpx.AsyncClient, device_id: str) -> None:
    """Never raises: the event is stored, and a phone that misses this finds it when it connects."""
    try:
        account = _account()
        token = await asyncio.to_thread(_token_of, device_id) if account else None
        if not account or not token:
            return
        answer = await client.post(
            f"https://fcm.googleapis.com/v1/projects/{account['project_id']}/messages:send",
            headers={"Authorization": f"Bearer {await _access_token(client, account)}"},
            json={
                "message": {
                    "token": token,
                    "data": {"wake": "1"},
                    "android": {"priority": "HIGH", "ttl": "3600s", "collapse_key": "wake"},
                }
            },
        )
        if answer.status_code == 404:
            # The app was removed from that phone, or its token was replaced.
            await asyncio.to_thread(_forget, token)
        logger.info("push status=%d device=%s", answer.status_code, redact_device(device_id))
    except Exception as error:
        logger.warning("push_failed device=%s reason=%s", redact_device(device_id), type(error).__name__)
