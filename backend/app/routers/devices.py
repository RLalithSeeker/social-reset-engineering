import logging
from datetime import datetime, timezone

from fastapi import APIRouter, Depends, HTTPException, Request, Response
from sqlmodel import Session, delete, or_, select

from app.config import get_settings
from app.db import get_session
from app.logging import redact_device
from app.models import Device, PairingSession, ProgressShare, PushToken, RelayedEvent, ResetSession, _now
from app.schemas import DeviceRegisterRequest, DeviceRegisterResponse, PushTokenRequest
from app.security import create_device_token, enforce_rate_limit, owns_key, require_device

logger = logging.getLogger("socialreset")
router = APIRouter(prefix="/v1/devices", tags=["devices"])

# Per-device register limit
REGISTER_PER_MIN = 3


@router.post("/register", response_model=DeviceRegisterResponse)
def register_device(
    payload: DeviceRegisterRequest,
    request: Request,
    session: Session = Depends(get_session),
) -> DeviceRegisterResponse:
    settings = get_settings()
    device_id = payload.deviceId

    # Before the rate limit, so a stranger cannot use up a device's attempts.
    if not owns_key(device_id, payload.signingPublicKey, payload.timestamp, payload.signature):
        raise HTTPException(status_code=403, detail="signature does not match signingPublicKey")

    enforce_rate_limit(device_id, "register", REGISTER_PER_MIN, 60)

    if payload.protocolVersion not in (1,):
        raise HTTPException(status_code=400, detail="unsupported protocolVersion")

    existing = session.exec(select(Device).where(Device.device_id == device_id)).first()
    if existing is None:
        address = request.client.host if request.client else None
        enforce_rate_limit(address, "new-device", settings.new_devices_per_ip_per_hour, 3600)
        enforce_rate_limit("everybody", "new-device-total", settings.new_devices_per_hour, 3600)
        device = Device(
            device_id=device_id,
            protocol_version=payload.protocolVersion,
            display_name=payload.displayName,
            signing_public_key=payload.signingPublicKey,
        )
        session.add(device)
        session.commit()
        session.refresh(device)
        logger.info("device_registered device=%s", redact_device(device_id))
    elif existing.signing_public_key != payload.signingPublicKey:
        raise HTTPException(
            status_code=409,
            detail="deviceId already bound to a different signing key",
        )
    else:
        device = existing
        # The signature proves it is the same phone, and its owner may choose another name.
        if device.display_name != payload.displayName:
            device.display_name = payload.displayName
            session.add(device)
            session.commit()

    token = create_device_token(device_id)
    expires_at = datetime.now(timezone.utc).timestamp() + settings.jwt_ttl_seconds
    return DeviceRegisterResponse(
        deviceId=device_id,
        accessToken=token,
        expiresAt=datetime.fromtimestamp(expires_at, tz=timezone.utc),
    )


@router.put("/me/push-token", status_code=204)
def put_push_token(
    body: PushTokenRequest,
    device: Device = Depends(require_device),
    session: Session = Depends(get_session),
) -> Response:
    enforce_rate_limit(device.device_id, "push_token", 10, 60)
    # A phone that was reset keeps its token but has a new id: only the latest owner may be woken by it.
    session.exec(delete(PushToken).where(PushToken.token == body.token, PushToken.device_id != device.device_id))
    session.merge(PushToken(device_id=device.device_id, token=body.token, updated_at=_now()))
    session.commit()
    return Response(status_code=204)


@router.delete("/me", status_code=204)
def delete_device(
    device: Device = Depends(require_device),
    session: Session = Depends(get_session),
) -> Response:
    """Forgets a phone: everything it sent, received or agreed on, and the phone itself."""
    me = device.device_id
    owned = (
        (ProgressShare, ProgressShare.sender_device_id, ProgressShare.recipient_device_id),
        (RelayedEvent, RelayedEvent.sender_device_id, RelayedEvent.recipient_device_id),
        (ResetSession, ResetSession.requester_device_id, ResetSession.peer_device_id),
        (PairingSession, PairingSession.creator_device_id, PairingSession.peer_device_id),
    )
    for table, first, second in owned:
        session.exec(delete(table).where(or_(first == me, second == me)))
    session.exec(delete(PushToken).where(PushToken.device_id == me))
    session.exec(delete(Device).where(Device.device_id == me))
    session.commit()
    logger.info("device_deleted device=%s", redact_device(me))
    return Response(status_code=204)
