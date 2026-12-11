import asyncio
from fastapi.testclient import TestClient
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker, create_async_engine
from sqlalchemy.pool import StaticPool
from app.core.database import Base, get_db
from app.main import app


def _setup_sync_test_db():
    engine = create_async_engine(
        "sqlite+aiosqlite:///:memory:",
        connect_args={"check_same_thread": False},
        poolclass=StaticPool,
    )

    async def _init():
        async with engine.begin() as conn:
            await conn.run_sync(Base.metadata.create_all)

    asyncio.run(_init())
    session_factory = async_sessionmaker(bind=engine, class_=AsyncSession, expire_on_commit=False)

    async def override_get_db():
        async with session_factory() as session:
            yield session

    app.dependency_overrides[get_db] = override_get_db
    return engine


def test_trip_lifecycle_and_two_client_websocket_broadcast():
    engine = _setup_sync_test_db()
    try:
        with TestClient(app) as client:
            client.post("/v1/auth/otp/request", json={"phone": "+91 98765 43210"})
            lead = client.post(
                "/v1/auth/otp/verify",
                json={"phone": "+91 98765 43210", "code": "123456"},
            ).json()
            lead_headers = {"Authorization": f"Bearer {lead['access_token']}"}

            client.post("/v1/auth/otp/request", json={"phone": "+91 98765 43211"})
            rider = client.post(
                "/v1/auth/otp/verify",
                json={"phone": "+91 98765 43211", "code": "123456"},
            ).json()
            rider_headers = {"Authorization": f"Bearer {rider['access_token']}"}

            group = client.post(
                "/v1/groups",
                headers=lead_headers,
                json={"name": "Sunday Riders Panvel", "description": "Weekend ride"},
            ).json()
            client.post(f"/v1/invites/{group['invite_code']}/join", headers=rider_headers)

            created_trip = client.post(
                f"/v1/groups/{group['id']}/trips",
                headers=lead_headers,
                json={
                    "name": "Lonavala Sunday Run",
                    "activity_label": "Motorcycle ride",
                    "dest_lat": 18.694,
                    "dest_lng": 73.376,
                    "dest_name": "Tiger Point, Lonavala",
                    "travel_mode": "MOTORCYCLE",
                },
            )
            assert created_trip.status_code == 201
            trip_id = created_trip.json()["id"]
            assert created_trip.json()["status"] == "PLANNED"

            joined = client.post(
                f"/v1/trips/{trip_id}/join",
                headers=rider_headers,
                json={"travel_mode": "CAR"},
            )
            assert joined.status_code == 200
            assert len(joined.json()["members"]) == 2

            patched = client.patch(
                f"/v1/trips/{trip_id}/me",
                headers=rider_headers,
                json={"travel_mode": "BICYCLE", "trip_role": "SWEEP"},
            )
            assert patched.status_code == 200

            started = client.post(f"/v1/trips/{trip_id}/start", headers=lead_headers)
            assert started.status_code == 200
            assert started.json()["status"] == "ACTIVE"

            with client.websocket_connect(f"/v1/ws?trip_id={trip_id}&token={lead['access_token']}") as ws_lead:
                snap_lead = ws_lead.receive_json()
                assert snap_lead["v"] == 1
                assert snap_lead["type"] == "snapshot"

                with client.websocket_connect(
                    f"/v1/ws?trip_id={trip_id}&token={rider['access_token']}"
                ) as ws_rider:
                    snap_rider = ws_rider.receive_json()
                    assert snap_rider["type"] == "snapshot"

                    online_notice = ws_lead.receive_json()
                    assert online_notice["type"] == "member_state"
                    assert online_notice["user_id"] == rider["user"]["id"]
                    assert online_notice["state"] == "online"

                    ws_lead.send_json(
                        {
                            "type": "location",
                            "lat": 18.880,
                            "lng": 73.237,
                            "accuracy": 8.0,
                            "speed": 58.0,
                            "bearing": 145.0,
                        }
                    )
                    lead_loc = ws_lead.receive_json()
                    rider_loc = ws_rider.receive_json()
                    assert lead_loc["type"] == "member_location"
                    assert rider_loc["type"] == "member_location"
                    assert rider_loc["user_id"] == lead["user"]["id"]
                    assert rider_loc["lat"] == 18.880

                    ws_rider.send_json({"type": "ping"})
                    assert ws_rider.receive_json() == {"v": 1, "type": "pong"}

            paused = client.post(f"/v1/trips/{trip_id}/pause", headers=lead_headers)
            assert paused.status_code == 200
            assert paused.json()["status"] == "PAUSED"

            ended = client.post(f"/v1/trips/{trip_id}/end", headers=lead_headers)
            assert ended.status_code == 200
            assert ended.json()["status"] == "COMPLETED"
    finally:
        app.dependency_overrides.clear()
        asyncio.run(engine.dispose())
