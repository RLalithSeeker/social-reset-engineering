from functools import lru_cache

from pydantic import Field, SecretStr
from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    model_config = SettingsConfigDict(
        env_prefix="SR_",
        env_file=".env",
        env_file_encoding="utf-8",
        extra="ignore",
    )

    database_url: str = "sqlite:///./socialreset.db"
    server_secret: str = ""
    jwt_ttl_seconds: int = 300
    pairing_ttl_seconds: int = 300
    reset_session_ttl_seconds: int = 86400
    event_ttl_seconds: int = 86400
    cleanup_interval_seconds: int = 60
    max_request_bytes: int = 8192
    max_concurrent_ws_per_device: int = 2
    ws_idle_timeout_seconds: int = 120
    cors_allowed_origins: str = ""
    log_level: str = "INFO"
    groq_api_key: SecretStr = Field(default=SecretStr(""), validation_alias="GROQ_API_KEY")
    keeper_model: str = "openai/gpt-oss-120b"
    # Used when the first model is out of quota; empty turns it off.
    keeper_fallback_model: str = "openai/gpt-oss-20b"
    keeper_timeout_seconds: float = 6.0
    # For all devices together, so nobody can run up the provider bill with fresh identities.
    keeper_daily_limit: int = 1000
    new_devices_per_ip_per_hour: int = 30
    # The address can be made up behind some proxies, so there is a cap for everybody together too.
    new_devices_per_hour: int = 300
    # The JSON key of a Firebase service account. Empty: no push, phones hear of requests when they connect.
    fcm_service_account: SecretStr = SecretStr("")


@lru_cache
def get_settings() -> Settings:
    settings = Settings()
    if not settings.server_secret:
        raise RuntimeError("SR_SERVER_SECRET must be set (via env or .env)")
    return settings
