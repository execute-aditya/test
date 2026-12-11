import os
import ssl
from collections.abc import AsyncGenerator
from typing import Any
from urllib.parse import parse_qsl, urlencode, urlparse, urlunparse
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker, create_async_engine
from sqlalchemy.orm import DeclarativeBase
from app.core.config import get_settings

_UNSUPPORTED_ASYNCPG_PARAMS = {"sslmode", "channel_binding"}
_LOCAL_HOSTS = {"", "localhost", "127.0.0.1", "::1"}


class Base(DeclarativeBase):
    pass


def _build_supabase_ssl_context(root_cert_path: str | None = None) -> ssl.SSLContext:
    cert_path = (root_cert_path or os.getenv("DB_SSL_ROOT_CERT", "")).strip()
    if cert_path and os.path.isfile(cert_path):
        return ssl.create_default_context(cafile=cert_path)
    ctx = ssl.create_default_context()
    ctx.check_hostname = False
    ctx.verify_mode = ssl.CERT_NONE
    return ctx


def build_async_db_config(
    raw_url: str,
    ssl_root_cert: str | None = None,
) -> tuple[str, dict[str, Any]]:
    """Normalize a Supabase/PostgreSQL URI for SQLAlchemy + asyncpg & Supavisor."""
    url = raw_url.strip()
    if not url:
        return "sqlite+aiosqlite:///:memory:", {}

    if url.startswith("postgres://"):
        url = "postgresql+asyncpg://" + url[len("postgres://"):]
    elif url.startswith("postgresql://"):
        url = "postgresql+asyncpg://" + url[len("postgresql://"):]

    parsed = urlparse(url)
    if parsed.scheme.startswith("sqlite"):
        return url, {}

    filtered_query = [
        (k, v)
        for k, v in parse_qsl(parsed.query, keep_blank_values=True)
        if k.lower() not in _UNSUPPORTED_ASYNCPG_PARAMS
    ]
    clean_url = urlunparse(parsed._replace(query=urlencode(filtered_query)))

    host = (parsed.hostname or "").lower()
    connect_args: dict[str, Any] = {}
    if host not in _LOCAL_HOSTS:
        connect_args = {
            "ssl": _build_supabase_ssl_context(ssl_root_cert),
            "statement_cache_size": 0,
        }
    return clean_url, connect_args


def _create_engine():
    settings = get_settings()
    async_url, connect_args = build_async_db_config(
        settings.database_url,
        ssl_root_cert=settings.db_ssl_root_cert,
    )
    if async_url.startswith("sqlite"):
        return create_async_engine(async_url, echo=False, connect_args=connect_args)
    return create_async_engine(
        async_url,
        echo=False,
        pool_pre_ping=True,
        pool_recycle=300,
        connect_args=connect_args,
    )


engine = _create_engine()
AsyncSessionLocal = async_sessionmaker(bind=engine, class_=AsyncSession, expire_on_commit=False)


async def get_db() -> AsyncGenerator[AsyncSession, None]:
    async with AsyncSessionLocal() as session:
        yield session
