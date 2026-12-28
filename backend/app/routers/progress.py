import json
import logging
from datetime import timezone

from fastapi import APIRouter, Depends, HTTPException, Response
from sqlalchemy.dialects import postgresql, sqlite
from sqlmodel import Session, delete, select

from app.db import get_session
from app.logging import redact_device
from app.models import Device, ProgressShare, _now
from app.schemas import ProgressItem, ProgressListResponse, ProgressPutRequest
from app.security import enforce_rate_limit, require_device
from app.services.pairing_service import are_paired

logger = logging.getLogger("socialreset")
router = APIRouter(prefix="/v1/progress", tags=["progress"])

PROGRESS_PER_MIN = 30


@router.put("/{recipient_device_id}", status_code=204)
def put_progress(
    recipient_device_id: str,
    body: ProgressPutRequest,
    device: Device = Depends(require_device),
    session: Session = Depends(get_session),
) -> Response:
    enforce_rate_limit(device.device_id, "progress_put", PROGRESS_PER_MIN, 60)
    if body.payload["senderDeviceId"] != device.device_id:
        raise HTTPException(status_code=403, detail="senderDeviceId does not match authenticated device")
    if not are_paired(session, device.device_id, recipient_device_id):
        raise HTTPException(status_code=403, detail="devices are not paired")

    values = {
        "payload_json": json.dumps(body.payload),
        "signature": body.signature,
        "updated_at": _now(),
    }
    insert = postgresql.insert if session.get_bind().dialect.name == "postgresql" else sqlite.insert
    session.exec(
        insert(ProgressShare)
        .values(sender_device_id=device.device_id, recipient_device_id=recipient_device_id, **values)
        .on_conflict_do_update(index_elements=["sender_device_id", "recipient_device_id"], set_=values)
    )
    session.commit()
    logger.info(
        "progress_shared sender=%s recipient=%s",
        redact_device(device.device_id),
        redact_device(recipient_device_id),
    )
    return Response(status_code=204)


@router.get("", response_model=ProgressListResponse)
def list_progress(
    device: Device = Depends(require_device),
    session: Session = Depends(get_session),
) -> ProgressListResponse:
    enforce_rate_limit(device.device_id, "progress_get", PROGRESS_PER_MIN, 60)
    rows = session.exec(
        select(ProgressShare)
        .where(ProgressShare.recipient_device_id == device.device_id)
        .order_by(ProgressShare.sender_device_id)
    ).all()
    return ProgressListResponse(
        items=[
            ProgressItem(
                senderDeviceId=row.sender_device_id,
                payload=json.loads(row.payload_json),
                signature=row.signature,
                updatedAt=row.updated_at.replace(tzinfo=timezone.utc),
            )
            for row in rows
        ]
    )


@router.delete("", status_code=204)
def delete_progress(
    device: Device = Depends(require_device),
    session: Session = Depends(get_session),
) -> Response:
    session.exec(delete(ProgressShare).where(ProgressShare.sender_device_id == device.device_id))
    session.commit()
    return Response(status_code=204)
