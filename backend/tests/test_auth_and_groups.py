import pytest
from httpx import ASGITransport, AsyncClient
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker, create_async_engine
from app.core.database import Base, get_db
from app.main import app


@pytest.fixture
async def client():
    engine = create_async_engine("sqlite+aiosqlite:///:memory:", echo=False)
    async with engine.begin() as conn:
        await conn.run_sync(Base.metadata.create_all)

    session_factory = async_sessionmaker(bind=engine, class_=AsyncSession, expire_on_commit=False)

    async def override_get_db():
        async with session_factory() as session:
            yield session

    app.dependency_overrides[get_db] = override_get_db
    transport = ASGITransport(app=app)
    async with AsyncClient(transport=transport, base_url="http://test") as ac:
        yield ac
    app.dependency_overrides.clear()
    await engine.dispose()


async def test_otp_signin_refresh_and_profile_update(client: AsyncClient):
    req = await client.post("/v1/auth/otp/request", json={"phone": "+91 98765 43210"})
    assert req.status_code == 200
    assert req.json()["dev_otp"] == "123456"

    bad = await client.post("/v1/auth/otp/verify", json={"phone": "+91 98765 43210", "code": "000000"})
    assert bad.status_code == 400

    verify = await client.post("/v1/auth/otp/verify", json={"phone": "+91 98765 43210", "code": "123456"})
    assert verify.status_code == 200
    tokens = verify.json()
    assert tokens["is_new_user"] is True
    assert tokens["user"]["name"] == ""
    access = tokens["access_token"]
    refresh = tokens["refresh_token"]

    me = await client.get("/v1/me", headers={"Authorization": f"Bearer {access}"})
    assert me.status_code == 200
    assert me.json()["phone"] == "+91 98765 43210"

    updated = await client.patch(
        "/v1/me",
        headers={"Authorization": f"Bearer {access}"},
        json={"name": "Aditya K", "default_mode": "BICYCLE", "avatar_tone": "NAVY"},
    )
    assert updated.status_code == 200
    assert updated.json()["name"] == "Aditya K"
    assert updated.json()["default_mode"] == "BICYCLE"
    assert updated.json()["avatar_tone"] == "NAVY"

    refreshed = await client.post("/v1/auth/refresh", json={"refresh_token": refresh})
    assert refreshed.status_code == 200
    assert refreshed.json()["user"]["name"] == "Aditya K"

    fcm = await client.post(
        "/v1/me/fcm-token",
        headers={"Authorization": f"Bearer {refreshed.json()['access_token']}"},
        json={"fcm_token": "fcm-test-token"},
    )
    assert fcm.status_code == 204

    await client.post("/v1/auth/otp/request", json={"phone": "+91 98765 43210"})
    returning = await client.post("/v1/auth/otp/verify", json={"phone": "+91 98765 43210", "code": "123456"})
    assert returning.status_code == 200
    assert returning.json()["is_new_user"] is False
    assert returning.json()["user"] == updated.json()


async def test_group_creation_and_join_via_invite_code(client: AsyncClient):
    await client.post("/v1/auth/otp/request", json={"phone": "+91 98765 43210"})
    owner_auth = (
        await client.post("/v1/auth/otp/verify", json={"phone": "+91 98765 43210", "code": "123456"})
    ).json()
    owner_headers = {"Authorization": f"Bearer {owner_auth['access_token']}"}

    created = await client.post(
        "/v1/groups",
        headers=owner_headers,
        json={"name": "Sunday Riders Panvel", "description": "Weekend rides"},
    )
    assert created.status_code == 201
    group = created.json()
    assert group["invite_code"].startswith("WAY-")
    assert len(group["members"]) == 1

    await client.post("/v1/auth/otp/request", json={"phone": "+91 98765 43211"})
    rider_auth = (
        await client.post("/v1/auth/otp/verify", json={"phone": "+91 98765 43211", "code": "123456"})
    ).json()
    rider_headers = {"Authorization": f"Bearer {rider_auth['access_token']}"}

    joined = await client.post(
        f"/v1/invites/{group['invite_code']}/join",
        headers=rider_headers,
    )
    assert joined.status_code == 200
    assert len(joined.json()["members"]) == 2

    listed = await client.get("/v1/groups", headers=rider_headers)
    assert listed.status_code == 200
    assert len(listed.json()) == 1
    assert listed.json()[0]["id"] == group["id"]

    owner_groups = await client.get("/v1/groups", headers=owner_headers)
    assert len(owner_groups.json()[0]["members"]) == 2

    # Owner promotes second member to ADMIN
    rider_id = rider_auth["user"]["id"]
    promoted = await client.patch(
        f"/v1/groups/{group['id']}/members/{rider_id}",
        headers=owner_headers,
        json={"role": "ADMIN"},
    )
    assert promoted.status_code == 200
    roles = {m["user"]["id"]: m["role"] for m in promoted.json()["members"]}
    assert roles[rider_id] == "ADMIN"
