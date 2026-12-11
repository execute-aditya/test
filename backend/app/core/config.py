from functools import lru_cache
from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    model_config = SettingsConfigDict(env_file=".env", env_file_encoding="utf-8", extra="ignore")

    env: str = "dev"
    database_url: str = "postgresql+asyncpg://waysync:waysync_dev_password@localhost:5432/waysync"
    redis_url: str = "redis://localhost:6379/0"
    jwt_secret: str = "waysync-dev-secret-key-change-in-prod-32bytes"
    jwt_algorithm: str = "HS256"
    access_token_expire_minutes: int = 30
    refresh_token_expire_days: int = 30
    sms_api_key: str = ""
    dev_otp_code: str = "123456"
    routing_provider: str = "fallback"
    google_routes_api_key: str = ""
    ors_api_key: str = ""
    firebase_credentials_path: str = ""


@lru_cache
def get_settings() -> Settings:
    return Settings()
