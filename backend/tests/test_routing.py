import asyncio
import pytest
from app.modules.routing import providers
from app.modules.routing.provider import GeoCoord
from httpx import ASGITransport, AsyncClient
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker, create_async_engine
from app.core.database import Base, get_db
from app.main import app
from app.modules.routing.cache import route_cache


@pytest.fixture
async def client():
    route_cache._memory.clear()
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


async def test_route_options_modes_tolls_cache_and_selection(client: AsyncClient):
    await client.post("/v1/auth/otp/request", json={"phone": "+91 98765 43210"})
    auth = (
        await client.post("/v1/auth/otp/verify", json={"phone": "+91 98765 43210", "code": "123456"})
    ).json()
    headers = {"Authorization": f"Bearer {auth['access_token']}"}

    group = (
        await client.post("/v1/groups", headers=headers, json={"name": "Sunday Riders"})
    ).json()
    trip = (
        await client.post(
            f"/v1/groups/{group['id']}/trips",
            headers=headers,
            json={
                "name": "Lonavala Sunday Run",
                "dest_lat": 18.694,
                "dest_lng": 73.376,
                "dest_name": "Tiger Point, Lonavala",
                "travel_mode": "CAR",
            },
        )
    ).json()
    trip_id = trip["id"]

    car_routes = (
        await client.get(f"/v1/trips/{trip_id}/route-options?mode=CAR&avoid_tolls=false", headers=headers)
    ).json()
    assert len(car_routes) == 3
    assert any(r["has_tolls"] for r in car_routes)
    for route in car_routes:
        steps = route["steps"]
        assert len(steps) >= 3
        assert steps[0]["maneuver"] == "DEPART"
        assert steps[-1]["maneuver"] == "ARRIVE"
        assert all(s["distance_m"] > 0 and s["instruction"] for s in steps)

    # Cached response should return the exact same route IDs and steps on repeat call
    car_routes_cached = (
        await client.get(f"/v1/trips/{trip_id}/route-options?mode=CAR&avoid_tolls=false", headers=headers)
    ).json()
    assert [r["id"] for r in car_routes] == [r["id"] for r in car_routes_cached]
    assert car_routes_cached[0]["steps"] == car_routes[0]["steps"]

    no_toll_routes = (
        await client.get(f"/v1/trips/{trip_id}/route-options?mode=CAR&avoid_tolls=true", headers=headers)
    ).json()
    assert all(not r["has_tolls"] for r in no_toll_routes)

    walk_routes = (
        await client.get(f"/v1/trips/{trip_id}/route-options?mode=WALKING", headers=headers)
    ).json()
    assert walk_routes[0]["duration_s"] > car_routes[0]["duration_s"]

    chosen = no_toll_routes[0]
    selected = await client.put(
        f"/v1/trips/{trip_id}/me/route",
        headers=headers,
        json={
            "id": chosen["id"],
            "mode": chosen["mode"],
            "provider": chosen["provider"],
            "polyline": chosen["polyline"],
            "distance_m": chosen["distance_m"],
            "duration_s": chosen["duration_s"],
        },
    )
    assert selected.status_code == 200
    saved_id = selected.json()["members"][0]["selected_route_id"]
    assert saved_id is not None

    route_cache._memory.clear()
    restored = await client.get(f"/v1/trips/{trip_id}/route-options", headers=headers)
    assert restored.status_code == 200
    assert [route["id"] for route in restored.json()] == [saved_id]
    assert restored.json()[0]["polyline"] == chosen["polyline"]
    assert not route_cache._memory  # A personal selection must not leak into the shared cache.


@pytest.mark.parametrize("provider_type", [providers.GoogleRoutesProvider, providers.OpenRouteServiceProvider])
async def test_provider_deadline_falls_back_without_retry(monkeypatch, provider_type):
    calls = 0

    async def slow_post(self, *args, **kwargs):
        nonlocal calls
        calls += 1
        await asyncio.sleep(10)

    assert providers.ROUTING_TIMEOUT_SECONDS == 2.5
    monkeypatch.setattr(providers, "ROUTING_TIMEOUT_SECONDS", 0.1)
    monkeypatch.setattr(AsyncClient, "post", slow_post)
    provider = provider_type("test", providers.FallbackRoutingProvider())
    async with asyncio.timeout(2):
        routes = await provider.get_routes(GeoCoord(18.99, 73.11), GeoCoord(18.69, 73.37), "MOTORCYCLE")
    assert calls == 1
    assert len(routes) >= 2
    assert all(route.provider == "fallback" for route in routes)
