from datetime import datetime
from typing import Annotated, Literal

from pydantic import (
    BaseModel,
    ConfigDict,
    Field,
    StrictBool,
    StrictInt,
    StrictStr,
    field_validator,
    model_validator,
)


class DeviceRegisterRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")

    deviceId: str = Field(min_length=1, max_length=128)
    protocolVersion: int
    displayName: str = Field(default="", max_length=128)
    signingPublicKey: str = Field(min_length=1, max_length=2048)
    timestamp: int
    signature: str = Field(min_length=1, max_length=512)


class DeviceRegisterResponse(BaseModel):
    deviceId: str
    accessToken: str
    expiresAt: datetime


class PushTokenRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")

    token: str = Field(min_length=1, max_length=4096)


class PairingCreateRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")

    requestId: str | None = None
    creatorEphemeralPublicKey: str | None = Field(default=None, max_length=2048)


class PairingCreateResponse(BaseModel):
    sessionId: str
    code: str
    expiresAt: datetime


class PairingJoinRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")

    code: str
    deviceId: str = Field(min_length=1, max_length=128)
    signingPublicKey: str = Field(min_length=1, max_length=2048)
    ephemeralPublicKey: str = Field(min_length=1, max_length=2048)
    protocolVersion: int = 1
    requestId: str | None = None


class PairingJoinResponse(BaseModel):
    sessionId: str
    status: str
    peerDeviceId: str | None = None
    peerDisplayName: str | None = None
    peerSigningPublicKey: str | None = None
    peerEphemeralPublicKey: str | None = None


class PairingCompleteRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")

    requestId: str | None = None


class PairingCompleteResponse(BaseModel):
    sessionId: str
    status: str
    peerDeviceId: str | None = None
    peerDisplayName: str | None = None
    peerSigningPublicKey: str | None = None
    peerEphemeralPublicKey: str | None = None


class ResetSessionCreateRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")

    sessionId: str
    requestId: str
    requesterDeviceId: str
    peerDeviceId: str
    blockedPackage: str
    resetType: str
    ttl_seconds: int | None = None


class ResetSessionResponse(BaseModel):
    sessionId: str
    requesterDeviceId: str
    peerDeviceId: str
    blockedPackage: str
    resetType: str
    expiresAt: datetime
    state: str


class RelayEventRequest(BaseModel):
    # Structure-only validation: extra fields are tolerated and forwarded
    # byte-for-byte. The server must never reject a client's signed payload
    # because of unknown envelope fields.
    model_config = ConfigDict(extra="ignore")

    protocolVersion: int
    requestId: str | None = None
    eventId: str
    sessionId: str
    senderDeviceId: str
    recipientDeviceId: str
    sequence: int
    type: str
    timestamp: int
    nonce: str
    payload: dict
    signature: str


class RelayEventResponse(BaseModel):
    eventId: str
    status: str = "relayed"


Intent = Literal["NEED", "BREAK", "VAGUE", "URGE"]
Verdict = Literal["pass", "hold", "ask"]


class KeeperMessage(BaseModel):
    model_config = ConfigDict(extra="forbid")

    role: Literal["user", "keeper"]
    text: str = Field(min_length=1, max_length=500)


class KeeperReplyRequest(BaseModel):
    # extra="forbid" also keeps raw screen time from ever being sent by accident.
    model_config = ConfigDict(extra="forbid")

    mode: Literal["check_in", "talk"]
    messages: list[KeeperMessage] = Field(min_length=1, max_length=14)
    app: str | None = Field(default=None, max_length=100)
    cause: Literal["limit", "schedule"] | None = None
    name: str = Field(default="Keeper", max_length=60)
    personality: Literal[
        "GENTLE", "BLUNT", "PLAYFUL", "WITTY", "ENCOURAGING", "REFLECTIVE", "SKEPTICAL", "CONCISE"
    ] = "GENTLE"
    strictness: int = Field(default=3, ge=1, le=5)
    instructions: str = Field(default="", max_length=500)
    goals: str = Field(default="", max_length=500)
    notes: list[Annotated[str, Field(max_length=200)]] = Field(default_factory=list, max_length=10)
    capMinutes: int = Field(ge=0, le=240)
    localHour: int = Field(ge=0, le=23)

    @field_validator("personality", mode="before")
    @classmethod
    def _upper(cls, value):
        return value.upper() if isinstance(value, str) else value

    @model_validator(mode="after")
    def _answerable(self):
        if self.messages[-1].role != "user":
            raise ValueError("the last message must come from the user")
        if self.mode == "check_in" and self.capMinutes < 1:
            raise ValueError("a check-in needs capMinutes of at least 1")
        return self


class KeeperReplyResponse(BaseModel):
    intent: Intent | None = None
    minutes: int | None = None
    verdict: Verdict | None = None
    reply: str
    remember: str | None = None


# Flat, float-free values: the only scalars the phones' canonical JSON can sign, and a
# shape that always serializes, so a hostile peer cannot break the recipient's GET.
ProgressInt = Annotated[StrictInt, Field(ge=-(2**63), le=2**63 - 1)]
ProgressValue = StrictStr | StrictBool | ProgressInt | None


class ProgressPutRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")

    payload: dict[str, ProgressValue]
    signature: str = Field(min_length=1, max_length=1024)

    @field_validator("payload")
    @classmethod
    def _shape(cls, value):
        if value.get("kind") != "PROGRESS" or value.get("v") != 1:
            raise ValueError("payload must be kind PROGRESS, v 1")
        if not isinstance(value.get("senderDeviceId"), str):
            raise ValueError("payload needs senderDeviceId")
        # A lone surrogate is a valid str but cannot be sent back out as UTF-8.
        if any("\ud800" <= char <= "\udfff" for item in value.items() for part in item for char in str(part)):
            raise ValueError("payload text is not valid Unicode")
        return value


class ProgressItem(BaseModel):
    senderDeviceId: str
    payload: dict[str, ProgressValue]
    signature: str
    updatedAt: datetime


class ProgressListResponse(BaseModel):
    items: list[ProgressItem]
