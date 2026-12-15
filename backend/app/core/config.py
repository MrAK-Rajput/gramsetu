"""Application settings loaded from environment variables."""

from functools import lru_cache
from typing import Literal

from pydantic import model_validator
from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    """Runtime configuration for the GramSetu backend service."""

    model_config = SettingsConfigDict(
        env_file=(".env", "../.env"),
        env_file_encoding="utf-8",
        extra="ignore",
    )

    app_env: Literal["development", "staging", "production"] = "development"
    app_name: str = "GramSetu Backend"
    app_version: str = "0.1.0"
    api_v1_prefix: str = "/v1"
    cors_origins: str = "http://localhost:3000"

    database_url: str = "postgresql+asyncpg://gramsetu:change-me@localhost:5432/gramsetu"

    jwt_secret: str = "dev-only-insecure-secret-key-min-32-bytes!!"
    jwt_algorithm: str = "HS256"
    jwt_access_ttl_min: int = 30
    jwt_refresh_ttl_days: int = 14
    jwt_guest_ttl_min: int = 60

    pin_max_failed_attempts: int = 5
    pin_lockout_seconds: int = 300
    auth_rate_limit_max_requests: int = 30
    auth_rate_limit_window_seconds: int = 60

    object_storage_endpoint: str = "http://localhost:9000"
    object_storage_public_url: str = "http://localhost:9000"
    object_storage_bucket: str = "gramsetu-media"
    object_storage_access_key: str = "change-me"
    object_storage_secret_key: str = "change-me"
    object_storage_region: str = "us-east-1"
    max_upload_size_mb: int = 5
    media_presign_ttl_seconds: int = 900

    ai_service_url: str = "http://127.0.0.1:8001"
    ai_service_api_key: str = "change-me"
    enable_background_workers: bool = False
    background_worker_interval_seconds: int = 30
    feed_refresh_interval_seconds: int = 3600
    media_orphan_max_age_hours: int = 24
    imd_weather_feed_url: str | None = None
    imd_weather_api_key: str | None = None
    agmarknet_mandi_feed_url: str | None = None
    agmarknet_api_key: str | None = None
    public_feed_ttl_seconds: int = 3600

    @model_validator(mode="after")
    def validate_non_dev_secret(self) -> "Settings":
        """Reject placeholder or short JWT, AI service, and storage secrets outside development."""
        if self.app_env != "development":
            if (
                self.jwt_secret == "change-me"
                or self.jwt_secret.startswith("dev-only-")
                or len(self.jwt_secret) < 32
            ):
                raise ValueError(
                    "JWT_SECRET must be a strong >=32-byte secret outside development."
                )
            for field_name, secret_val in (
                ("AI_SERVICE_API_KEY", self.ai_service_api_key),
                ("OBJECT_STORAGE_SECRET_KEY", self.object_storage_secret_key),
            ):
                if (
                    secret_val == "change-me"
                    or secret_val.startswith("dev-only-")
                    or len(secret_val) < 16
                ):
                    raise ValueError(
                        f"{field_name} must be a strong >=16-char secret outside development."
                    )
        return self

    @property
    def cors_origin_list(self) -> list[str]:
        """Parse comma-separated CORS origins into a clean list."""
        return [origin.strip() for origin in self.cors_origins.split(",") if origin.strip()]


@lru_cache(maxsize=1)
def get_settings() -> Settings:
    """Return cached settings instance."""
    return Settings()
