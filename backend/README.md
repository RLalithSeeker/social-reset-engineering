# Social Reset — relay backend

FastAPI + SQLModel + SQLite relay that coordinates pairing and reset sessions
between Android devices. The server is **not** a policy engine: it validates
event *structure only*, never produces/alters signatures, and forwards the
client's exact bytes to the recipient over WebSocket.

## Run

```bash
cd backend
python -m venv .venv
.venv/Scripts/pip install -r requirements.txt
cp .env.example .env        # then set SR_SERVER_SECRET
.venv/Scripts/python -m uvicorn app.main:app --port 8099
```

`SR_SERVER_SECRET` is required (no default) — the app refuses to start without it.
`GROQ_API_KEY` is optional: without it the keeper route answers 503 and the app
uses its local keeper.

## Endpoints

| Method | Path                          | Auth      | Purpose                                                    |
|--------|-------------------------------|-----------|------------------------------------------------------------|
| POST   | `/v1/devices/register`        | none      | Register a device, get short-lived HS256 access token      |
| POST   | `/v1/pairing/sessions`        | Bearer    | Create one-time pairing session (returns code, 8+ chars)   |
| POST   | `/v1/pairing/sessions/{id}/join` | Bearer  | Second device joins with code                              |
| POST   | `/v1/pairing/sessions/{id}/complete` | Bearer | Mark pairing complete, closes session                    |
| POST   | `/v1/sessions`                | Bearer    | Create a reset session record (idempotent on `requestId`)  |
| POST   | `/v1/sessions/{id}/events`    | Bearer    | Relay a signed event; ONLY structure-validated             |
| GET    | `/v1/sessions/{id}`           | Bearer    | Coordination state — participants only                     |
| WS     | `/v1/ws/{deviceId}`           | Bearer header | Device event stream (auth before subscribe)            |
| POST   | `/v1/keeper/reply`            | Bearer    | Keeper AI: labels the reason and writes the words           |
| PUT    | `/v1/progress/{recipientDeviceId}` | Bearer | Share one signed weekly summary with a paired device (204) |
| GET    | `/v1/progress`                | Bearer    | Summaries addressed to the caller                          |
| DELETE | `/v1/progress`                | Bearer    | Remove everything the caller shared (204)                  |

There is **no** `/unlock` endpoint. An unlock grant is just a `UNLOCK_GRANT`
event relayed byte-for-byte to the peer. The keeper's `verdict` is only wording:
the phone decides with its own policy.

### Pairing is required

`POST /v1/sessions` and `PUT /v1/progress/...` answer 403 unless the two devices
completed a pairing (either one may have created it). Completed pairings are kept;
only open or joined ones expire. Databases from before this change have already
swept their pairings, so those devices must pair again.

### Event delivery

Events for an offline device are kept until `SR_EVENT_TTL_SECONDS` and sent, in
order, when its websocket connects. An event is marked delivered once the client
sends any text afterwards (such as `ping`) or closes cleanly; after a dropped
connection it is sent again, at most three times in total. Clients must dedupe.

### Keeper

- Every value in the request is treated as data. Requests are neither stored nor
  logged. Unknown fields are a 422.
- `minutes` never exceeds `capMinutes`. A reply that names more, or claims the app
  is open, is retried once and then refused with 503.
- `minutes` is always set on `pass`; on `ask` and `hold` it is what the user asked
  for, inside the cap, or null.
- A message about self-harm or danger returns `NEED` / `pass`, so no strictness
  answers it with a hold, and the reply always names emergency help.
- Groq's free tier allows 100 requests a day and 8,000 tokens a minute per model
  for the whole server (read from its response headers, December 2026).

### Progress payload

Flat JSON: strings, 64-bit integers, booleans or null, with `kind: "PROGRESS"`,
`v: 1` and `senderDeviceId` equal to the caller. The whole body is at most 4 KiB.

## Environment variables

| Variable                    | Default                       | Notes                       |
|-----------------------------|-------------------------------|-----------------------------|
| `SR_SERVER_SECRET`          | *(required)*                  | HS256 signing secret, no default |
| `SR_DATABASE_URL`           | `sqlite:///./socialreset.db` | SQLAlchemy URL              |
| `SR_JWT_TTL_SECONDS`        | `300`                         | Device token lifetime       |
| `SR_PAIRING_TTL_SECONDS`    | `300`                         | Pairing code lifetime       |
| `SR_RESET_SESSION_TTL_SECONDS` | `86400`                    | Reset session lifetime      |
| `SR_EVENT_TTL_SECONDS`      | `86400`                       | Relayed event retention     |
| `SR_CLEANUP_INTERVAL_SECONDS` | `60`                        | TTL sweep period (0=off)    |
| `SR_MAX_REQUEST_BYTES`      | `8192`                        | Reject bodies over this (413)|
| `SR_MAX_CONCURRENT_WS_PER_DEVICE` | `2`                     | Max sockets per device      |
| `SR_WS_IDLE_TIMEOUT_SECONDS`| `120`                         | Idle disconnect (no traffic)|
| `SR_CORS_ALLOWED_ORIGINS`   | *(empty → deny all)*          | Comma-separated origins     |
| `SR_LOG_LEVEL`              | `INFO`                        | JSON structured logging     |
| `GROQ_API_KEY`              | *(empty → keeper answers 503)* | Provider key, never logged |
| `SR_KEEPER_MODEL`           | `openai/gpt-oss-120b`         | Needs strict JSON schema support |
| `SR_KEEPER_FALLBACK_MODEL`  | `openai/gpt-oss-20b`          | Tried once when the first model is out of quota; empty = off |
| `SR_KEEPER_TIMEOUT_SECONDS` | `6`                           | Total, including the one retry |
| `SR_KEEPER_DAILY_LIMIT`     | `1000`                        | AI answers a day for all devices together |
| `SR_NEW_DEVICES_PER_IP_PER_HOUR` | `30`                     | First registrations from one address |

## Security posture

- No secret in source; `.env.example` lists names only.
- Device tokens: JWT HS256, short-lived, subject = `deviceId`.
- WS auth **before** subscribe + subject/path mismatch rejected.
- Rate limits (per-device, in-memory token bucket): pairing create 5/min,
  event relay 60/min, register 3/min, keeper 20/min, progress 30/min → `429`.
- Max request body 8 KiB (keeper 64 KiB, progress 4 KiB) → `413`, also for
  bodies streamed without a length.
- An event's `senderDeviceId` must be the authenticated device, and an `eventId`
  cannot be reused for different content.
- Structured JSON logs; deviceId redacted to 8 chars; no code/token/key
  material / payload bodies are logged.
- TTL sweep expires pairing sessions, reset sessions and relayed events.
- CORS default-deny; allowed origins come from `SR_CORS_ALLOWED_ORIGINS`.
- Idempotency: `requestId` on write routes; relay idempotent on `eventId`.

## Tests

```bash
.venv/Scripts/python -m pytest -q
```

Use the venv: `requirements.txt` pins a `pytest` / `pytest-asyncio` pair that work
together, and a global install may not. The provider is mocked; no key is needed.

## Not implemented / deviations

- WS auth supports the `Authorization` header **or** a first JSON message; a token
  in the query string is refused.
- Device registration is open. New devices are limited per address and the keeper has
  one daily limit for everyone, so someone with many addresses can still use up that day's AI
  answers (the app then answers from the phone), but not run up a larger bill.
- Behind a proxy, start uvicorn with `--proxy-headers --forwarded-allow-ips <proxy>`;
  otherwise all phones share the proxy's address and its registration limit.
- Rate limiter is per-process in-memory (fine for a demo; swap for Redis to
  scale across workers).
- `protocolVersion` supported set is `{1}`.