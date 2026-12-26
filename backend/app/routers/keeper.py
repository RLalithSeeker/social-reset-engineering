import logging
from collections.abc import AsyncIterator

import httpx
from fastapi import APIRouter, Depends, HTTPException

from app.config import get_settings
from app.logging import redact_device
from app.models import Device
from app.schemas import KeeperReplyRequest, KeeperReplyResponse
from app.security import enforce_rate_limit, require_device
from app.services.keeper_service import KeeperUnavailable, keeper_reply

logger = logging.getLogger("socialreset")
router = APIRouter(prefix="/v1/keeper", tags=["keeper"])

KEEPER_PER_MIN = 20


async def provider_client() -> AsyncIterator[httpx.AsyncClient]:
    async with httpx.AsyncClient(timeout=get_settings().keeper_timeout_seconds) as client:
        yield client


@router.post("/reply", response_model=KeeperReplyResponse)
async def reply(
    payload: KeeperReplyRequest,
    device: Device = Depends(require_device),
    client: httpx.AsyncClient = Depends(provider_client),
) -> KeeperReplyResponse:
    enforce_rate_limit(device.device_id, "keeper", KEEPER_PER_MIN, 60)
    try:
        return await keeper_reply(client, payload)
    except KeeperUnavailable as error:
        logger.warning("keeper_unavailable device=%s reason=%s", redact_device(device.device_id), error)
        raise HTTPException(status_code=503, detail="keeper unavailable") from None
