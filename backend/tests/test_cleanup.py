from datetime import datetime, timedelta, timezone

from sqlalchemy import text
from sqlmodel import Session, create_engine, select

from app import db
from app.db import get_engine
from app.models import PairingSession, RelayedEvent, ResetSession
from app.services.cleanup import run_cleanup
from app.services.pairing_service import are_paired
from tests.conftest import pair


def _old() -> datetime:
    return datetime.now(timezone.utc).replace(tzinfo=None) - timedelta(days=3)


def test_cleanup_removes_expired_pairings_sessions_and_relay_payloads() -> None:
    old = _old()
    with Session(get_engine()) as session:
        session.add(
            PairingSession(
                session_id="pair-expired",
                code_hash="hash",
                status="open",
                created_at=old,
                expires_at=old,
            )
        )
        session.add(
            ResetSession(
                session_id="reset-expired",
                request_id="req-expired",
                requester_device_id="dev-a",
                peer_device_id="dev-b",
                blocked_package="com.example.app",
                reset_type="FRIEND_ACCEPTED",
                created_at=old,
                expires_at=old,
                state="ACTIVE",
            )
        )
        session.add(
            RelayedEvent(
                event_id="evt-expired",
                session_id="reset-expired",
                sender_device_id="dev-a",
                recipient_device_id="dev-b",
                protocol_version=1,
                type="RESET_ACCEPTED",
                created_at=old,
                expires_at=old,
                raw_payload=b'{"deviceId":"dev-a","token":"sensitive"}',
            )
        )
        session.commit()

    assert run_cleanup() == 3

    with Session(get_engine()) as session:
        assert session.exec(select(PairingSession)).all() == []
        assert session.exec(select(ResetSession)).all() == []
        assert session.exec(select(RelayedEvent)).all() == []


def test_cleanup_keeps_completed_pairings() -> None:
    pair("dev-a", "dev-b")
    assert run_cleanup() == 0
    with Session(get_engine()) as session:
        assert are_paired(session, "dev-b", "dev-a")
        assert not are_paired(session, "dev-a", "dev-c")


def test_v1_database_gains_the_new_columns_and_keeps_its_rows(tmp_path, monkeypatch) -> None:
    engine = create_engine(f"sqlite:///{tmp_path / 'v1.db'}")
    with engine.begin() as conn:
        conn.execute(text("CREATE TABLE pairing_sessions (id INTEGER PRIMARY KEY, session_id VARCHAR)"))
        conn.execute(text("CREATE TABLE relayed_events (id INTEGER PRIMARY KEY, event_id VARCHAR)"))
        conn.execute(text("INSERT INTO relayed_events (event_id) VALUES ('evt-1')"))
    monkeypatch.setattr(db, "engine", engine)
    db.create_all()
    db.create_all()
    with engine.connect() as conn:
        rows = conn.execute(text("SELECT event_id, delivered_at, delivery_attempts FROM relayed_events")).all()
        assert rows == [("evt-1", None, 0)]
        assert conn.execute(text("SELECT count(*) FROM progress_shares")).scalar() == 0
    engine.dispose()
