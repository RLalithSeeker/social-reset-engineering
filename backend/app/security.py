import base64
import binascii
import json
import time
from collections import defaultdict, deque
from dataclasses import dataclass, field

import jwt
from cryptography.exceptions import InvalidSignature, UnsupportedAlgorithm
from cryptography.hazmat.primitives.asymmetric import ec
from cryptography.hazmat.primitives.hashes import SHA256
from cryptography.hazmat.primitives.serialization import load_der_public_key
from fastapi import HTTPException, Request
from sqlmodel import Session, select

from app.config import get_settings
from app.db import get_engine
from app.models import Device

JWTAuthError = jwt.PyJWTError


def _lookup_device(device_id: str):
    with Session(get_engine()) as session:
        return session.exec(
            select(Device).where(Device.device_id == device_id)
        ).first()


# ---------------- Token helpers ----------------

def create_device_token(device_id: str) -> str:
    settings = get_settings()
    payload = {
        "sub": device_id,
        "exp": int(time.time()) + settings.jwt_ttl_seconds,
        "iat": int(time.time()),
    }
    return jwt.encode(payload, settings.server_secret, algorithm="HS256")


def decode_device_token(token: str) -> str:
    settings = get_settings()
    try:
        payload = jwt.decode(token, settings.server_secret, algorithms=["HS256"])
    except JWTAuthError:
        raise HTTPException(status_code=401, detail="invalid or expired token")
    return str(payload.get("sub", ""))


def require_device(request: Request):
    auth = request.headers.get("Authorization", "")
    token = auth.removeprefix("Bearer ").strip()
    if not token:
        raise HTTPException(status_code=401, detail="missing bearer token")
    device_id = decode_device_token(token)
    device = _lookup_device(device_id)
    if device is None:
        raise HTTPException(status_code=404, detail="device not registered")
    request.state.device = device
    return device


# ---------------- Proof of key ownership ----------------

REGISTER_MAX_SKEW_SECONDS = 600


def _b64url(value: str) -> bytes:
    return base64.b64decode(value + "=" * (-len(value) % 4), altchars=b"-_", validate=True)


def registration_message(device_id: str, public_key: str, timestamp: int) -> bytes:
    """The phone's CanonicalJson of the same fields: sorted keys, no spaces, raw UTF-8."""
    fields = {
        "kind": "REGISTER",
        "v": 1,
        "deviceId": device_id,
        "signingPublicKey": public_key,
        "timestamp": timestamp,
    }
    return json.dumps(fields, sort_keys=True, separators=(",", ":"), ensure_ascii=False).encode("utf-8")


def owns_key(device_id: str, public_key: str, timestamp: int, signature: str) -> bool:
    """True if the caller holds the private half of public_key. A device id and its public key are not secret."""
    if abs(time.time() - timestamp) > REGISTER_MAX_SKEW_SECONDS:
        return False
    try:
        key = load_der_public_key(_b64url(public_key))
        if not isinstance(key, ec.EllipticCurvePublicKey):
            return False
        key.verify(_b64url(signature), registration_message(device_id, public_key, timestamp), ec.ECDSA(SHA256()))
    except (ValueError, binascii.Error, InvalidSignature, UnsupportedAlgorithm):
        return False
    return True


# ---------------- Rate limiter ----------------

@dataclass
class _Bucket:
    capacity: int
    refill_seconds: float
    timestamps: deque[float] = field(default_factory=deque)
    _start: float = field(default_factory=time.monotonic)

    def allow(self) -> bool:
        now = time.monotonic()
        cutoff = now - self.refill_seconds
        while self.timestamps and self.timestamps[0] < cutoff:
            self.timestamps.popleft()
        if len(self.timestamps) < self.capacity:
            self.timestamps.append(now)
            return True
        return False


class RateLimiter:
    _buckets: dict = defaultdict(dict)
    _next_sweep: float = 0.0

    @classmethod
    def _sweep(cls) -> None:
        """Drop buckets nobody used within their window; every new device id makes some."""
        now = time.monotonic()
        if now < cls._next_sweep:
            return
        cls._next_sweep = now + 60
        for key, buckets in list(cls._buckets.items()):
            if all(not b.timestamps or b.timestamps[-1] < now - b.refill_seconds for b in buckets.values()):
                del cls._buckets[key]

    @classmethod
    def _bucket(cls, key: str, capacity: int, window: float) -> _Bucket:
        bucket = cls._buckets[key].get(capacity)
        if bucket is None:
            bucket = _Bucket(capacity=capacity, refill_seconds=window)
            cls._buckets[key][capacity] = bucket
        return bucket

    @classmethod
    def check(cls, key: str, capacity: int, window: float) -> bool:
        cls._sweep()
        return cls._bucket(key, capacity, window).allow()


def enforce_rate_limit(device_id: str | None, route: str, capacity: int, window: float) -> None:
    # The full id: a shortened one would let a look-alike id drain someone else's bucket.
    key = f"{route}:{device_id or 'anon'}"
    if not RateLimiter.check(key, capacity, window):
        raise HTTPException(status_code=429, detail="rate limit exceeded")
