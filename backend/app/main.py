import asyncio
import json
import os
import logging
from contextlib import asynccontextmanager

import httpx
from fastapi import FastAPI, HTTPException, Request, Response, status
from fastapi.exceptions import RequestValidationError
from starlette.middleware import Middleware
from starlette.middleware.cors import CORSMiddleware

from app.config import get_settings
from app.db import create_all, init_engine
from app.logging import setup_logging
from app.routers import devices, keeper, pairing, progress, sessions, ws
from app.services.cleanup import cleanup_loop

logger = logging.getLogger("socialreset")


# Routes whose cap differs from SR_MAX_REQUEST_BYTES. The keeper cap fits every field
# of a full check-in at its maximum length in a non-Latin script.
ROUTE_MAX_BYTES = {"/v1/keeper/": 65536, "/v1/progress": 4096}


class MaxBodySizeMiddleware:
    """Reject bodies over the route's cap (413), declared or streamed."""

    def __init__(self, app, max_bytes: int) -> None:
        self.app = app
        self.max_bytes = max_bytes

    async def __call__(self, scope, receive, send) -> None:
        if scope["type"] != "http":
            await self.app(scope, receive, send)
            return

        max_bytes = next(
            (cap for prefix, cap in ROUTE_MAX_BYTES.items() if scope["path"].startswith(prefix)),
            self.max_bytes,
        )
        headers = dict(scope.get("headers", []))
        content_length = headers.get(b"content-length")
        if content_length is not None:
            try:
                length = int(content_length)
            except (TypeError, ValueError):
                length = 0
            if length > max_bytes:
                response = Response(
                    content=b'{"detail":"request body too large"}',
                    status_code=status.HTTP_413_REQUEST_ENTITY_TOO_LARGE,
                    media_type="application/json",
                )
                await response(scope, receive, send)
                return

        received = 0

        async def capped_receive():
            nonlocal received
            message = await receive()
            received += len(message.get("body", b""))
            if received > max_bytes:
                raise HTTPException(status_code=413, detail="request body too large")
            return message

        await self.app(scope, capped_receive, send)


async def validation_error(_: Request, error: RequestValidationError) -> Response:
    """422 without echoing the input, which may be private or not encodable."""
    detail = [{"loc": e["loc"], "msg": e["msg"], "type": e["type"]} for e in error.errors()]
    return Response(json.dumps({"detail": detail}), status_code=422, media_type="application/json")


async def stay_awake(url: str) -> None:
    """The free host puts a server to sleep after 15 minutes without a request from outside. Sleeping, it answers a friend late."""
    async with httpx.AsyncClient(timeout=30) as client:
        while True:
            await asyncio.sleep(600)
            try:
                await client.get(url + "/healthz")
            except httpx.HTTPError:
                pass  # The next one comes in ten minutes.


@asynccontextmanager
async def lifespan(app: FastAPI):
    settings = get_settings()
    init_engine()
    create_all()
    tasks = []
    if settings.cleanup_interval_seconds > 0:
        tasks.append(asyncio.create_task(cleanup_loop()))
    # Set by Render only.
    if url := os.environ.get("RENDER_EXTERNAL_URL"):
        tasks.append(asyncio.create_task(stay_awake(url)))
    async with httpx.AsyncClient(timeout=settings.keeper_timeout_seconds) as app.state.provider_client:
        yield
    for task in tasks:
        task.cancel()
    await asyncio.gather(*tasks, return_exceptions=True)


def create_app() -> FastAPI:
    setup_logging(get_settings().log_level)
    settings = get_settings()

    allowed_origins = [
        origin.strip()
        for origin in settings.cors_allowed_origins.split(",")
        if origin.strip()
    ]

    app = FastAPI(
        title="Social Reset Relay",
        version="1.0.0",
        lifespan=lifespan,
        middleware=[
            Middleware(CORSMiddleware, allow_origins=allowed_origins, allow_methods=["*"], allow_headers=["*"]),
        ],
    )
    app.add_middleware(MaxBodySizeMiddleware, max_bytes=settings.max_request_bytes)

    app.add_exception_handler(RequestValidationError, validation_error)

    @app.get("/healthz", include_in_schema=False)
    def healthz() -> dict:
        """For the host and the uptime check. Does not touch the database, which may sleep."""
        return {"ok": True}

    app.include_router(devices.router)
    app.include_router(pairing.router)
    app.include_router(sessions.router)
    app.include_router(ws.router)
    app.include_router(keeper.router)
    app.include_router(progress.router)
    return app


app = create_app()
