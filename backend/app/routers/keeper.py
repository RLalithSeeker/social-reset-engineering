import logging

import httpx
from fastapi import APIRouter, Depends, HTTPException, Request

from app.config import get_settings
from app.logging import redact_device
from app.models import Device
from app.schemas import KeeperReplyRequest, KeeperReplyResponse
from app.security import RateLimiter, enforce_rate_limit, require_device
from app.services.keeper_service import KeeperUnavailable, keeper_reply

logger = logging.getLogger("socialreset")
router = APIRouter(prefix="/v1/keeper", tags=["keeper"])

KEEPER_PER_MIN = 20


def provider_client(request: Request) -> httpx.AsyncClient:
    """The app-wide client. Building one per request costs about a second and blocks the event loop."""
    return request.app.state.provider_client


@router.post("/reply", response_model=KeeperReplyResponse)
async def reply(
    payload: KeeperReplyRequest,
    device: Device = Depends(require_device),
    client: httpx.AsyncClient = Depends(provider_client),
) -> KeeperReplyResponse:
    enforce_rate_limit(device.device_id, "keeper", KEEPER_PER_MIN, 60)
    if not RateLimiter.check("keeper:all", get_settings().keeper_daily_limit, 86400):
        logger.warning("keeper_daily_limit")
        raise HTTPException(status_code=503, detail="keeper unavailable")
    try:
        return await keeper_reply(client, payload)
    except KeeperUnavailable as error:
        logger.warning("keeper_unavailable device=%s reason=%s", redact_device(device.device_id), error)
        raise HTTPException(status_code=503, detail="keeper unavailable") from None
