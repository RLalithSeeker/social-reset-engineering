from sqlalchemy import inspect, text
from sqlmodel import Session, SQLModel, create_engine

from app.config import get_settings


engine = None

# Columns added after a table first shipped; create_all only creates whole tables.
ADDED_COLUMNS = (
    ("pairing_sessions", "creator_ephemeral_public_key", "VARCHAR"),
    ("relayed_events", "delivered_at", "DATETIME"),
    ("relayed_events", "delivery_attempts", "INTEGER NOT NULL DEFAULT 0"),
)


def get_engine():
    global engine
    if engine is None:
        engine = create_engine(
            get_settings().database_url, connect_args={"check_same_thread": False}
        )
    return engine


def init_engine() -> None:
    global engine
    settings = get_settings()
    engine = create_engine(settings.database_url, connect_args={"check_same_thread": False})


def create_all() -> None:
    SQLModel.metadata.create_all(get_engine())
    migrate_sqlite()


def migrate_sqlite() -> None:
    engine = get_engine()
    if engine.dialect.name != "sqlite":
        return
    inspector = inspect(engine)
    for table, column, ddl in ADDED_COLUMNS:
        if column not in {existing["name"] for existing in inspector.get_columns(table)}:
            with engine.begin() as conn:
                conn.execute(text(f"ALTER TABLE {table} ADD COLUMN {column} {ddl}"))


def get_session() -> Session:
    session = Session(get_engine())
    try:
        yield session
    finally:
        session.close()
