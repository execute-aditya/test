import os
import sys
from functools import lru_cache
from urllib.parse import urlparse
from pydantic import model_validator
from pydantic_settings import BaseSettings, SettingsConfigDict


def _is_test_runtime() -> bool:
    return bool(os.getenv("PYTEST_CURRENT_TEST")) or "pytest" in sys.modules


class Settings(BaseSettings):
    model_config = SettingsConfigDict(env_file=".env", env_file_encoding="utf-8", extra="ignore")

    env: str = "dev"
    testing: bool | None = None
    database_url: str = ""
    db_ssl_root_cert: str = ""
    redis_url: str = ""
    jwt_secret: str = "waysync-dev-secret-key-change-in-prod-32bytes"
    jwt_algorithm: str = "HS256"
    access_token_expire_minutes: int = 30
    refresh_token_expire_days: int = 30
    sms_api_key: str = ""
    dev_otp_code: str = "123456"
    routing_provider: str = ""
    google_routes_api_key: str = ""
    ors_api_key: str = ""
    firebase_credentials_path: str = ""

    @model_validator(mode="after")
    def _validate_remote_database(self) -> "Settings":
        if self.testing is None:
            self.testing = _is_test_runtime()
        if not self.routing_provider.strip():
            self.routing_provider = "fallback" if self.testing else "osrm"
        if self.testing:
            return self

        raw = self.database_url.strip()
        if not raw:
            raise ValueError(
                "DATABASE_URL is required and must be a remote Supabase PostgreSQL URL."
            )

        parsed = urlparse(raw)
        scheme = parsed.scheme.lower()
        host = (parsed.hostname or "").lower()
        if "sqlite" in scheme or host in {"", "localhost", "127.0.0.1", "::1"}:
            raise ValueError(
                "DATABASE_URL must be a remote PostgreSQL URL "
                "(localhost, 127.0.0.1, and sqlite are disallowed when TESTING is False)."
            )
        return self


@lru_cache
def get_settings() -> Settings:
    return Settings()
