import ssl
import pytest
from httpx import ASGITransport, AsyncClient
from pydantic import ValidationError
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker, create_async_engine
from app.core.config import Settings
from app.core.database import build_async_db_config, get_db
from app.main import app


def test_supabase_url_normalization_strips_sslmode_and_sets_supavisor_connect_args():
    raw = (
        "postgres://postgres.proj:secret@aws-0-ap-south-1.pooler.supabase.com:6543"
        "/postgres?sslmode=require&channel_binding=require"
    )
    async_url, connect_args = build_async_db_config(raw)
    assert async_url == "postgresql+asyncpg://postgres.proj:secret@aws-0-ap-south-1.pooler.supabase.com:6543/postgres"
    assert isinstance(connect_args["ssl"], ssl.SSLContext)
    assert connect_args["ssl"].verify_mode == ssl.CERT_NONE
    assert connect_args["ssl"].check_hostname is False
    assert connect_args["statement_cache_size"] == 0

    direct_raw = (
        "postgresql://postgres:secret@db.proj.supabase.co:5432"
        "/postgres?sslmode=require&application_name=waysync"
    )
    direct_url, direct_args = build_async_db_config(direct_raw)
    assert direct_url == "postgresql+asyncpg://postgres:secret@db.proj.supabase.co:5432/postgres?application_name=waysync"
    assert isinstance(direct_args["ssl"], ssl.SSLContext)
    assert direct_args["statement_cache_size"] == 0


def test_settings_rejects_local_and_empty_database_urls_when_not_testing():
    for bad_url in (
        "",
        "postgresql+asyncpg://user:pass@localhost:5432/waysync",
        "postgresql://user:pass@127.0.0.1:5432/waysync",
        "sqlite+aiosqlite:///./local.db",
    ):
        with pytest.raises(ValidationError):
            Settings(testing=False, database_url=bad_url)

    valid = Settings(
        testing=False,
        database_url="postgresql://postgres.proj:secret@aws-0-ap-south-1.pooler.supabase.com:6543/postgres?sslmode=require",
    )
    assert valid.testing is False


async def test_v1_health_returns_ok_and_503_on_unreachable_db():
    engine = create_async_engine("sqlite+aiosqlite:///:memory:", echo=False)
    session_factory = async_sessionmaker(bind=engine, class_=AsyncSession, expire_on_commit=False)

    async def override_ok():
        async with session_factory() as session:
            yield session

    app.dependency_overrides[get_db] = override_ok
    try:
        async with AsyncClient(transport=ASGITransport(app=app), base_url="http://test") as client:
            ok_resp = await client.get("/v1/health")
            assert ok_resp.status_code == 200
            assert ok_resp.json() == {"status": "ok", "database": "supabase_connected"}

            class BrokenSession:
                async def execute(self, *_args, **_kwargs):
                    raise RuntimeError("Supabase pooler timeout")

            async def override_broken():
                yield BrokenSession()

            app.dependency_overrides[get_db] = override_broken
            err_resp = await client.get("/v1/health")
            assert err_resp.status_code == 503
            assert err_resp.json()["database"] == "unreachable"
    finally:
        app.dependency_overrides.clear()
        await engine.dispose()
