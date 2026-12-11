import asyncio
from fastapi.testclient import TestClient
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker, create_async_engine
from sqlalchemy.pool import StaticPool
from app.core.database import Base, get_db
from app.main import app
from app.modules.locations.store import location_store


def _setup_db(db_path: str):
    location_store._memory_members.clear()
    location_store._last_eta_at.clear()
    location_store._last_separation_at.clear()
    engine = create_async_engine(
        f"sqlite+aiosqlite:///{db_path}",
        connect_args={"check_same_thread": False},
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


def test_sync_point_geofence_separation_sos_and_summary(tmp_path):
    engine = _setup_db(str(tmp_path / "test.db"))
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
            client.patch("/v1/me", headers=rider_headers, json={"name": "Rohan"})

            # Emergency contact CRUD
            contact = client.post(
                "/v1/me/emergency-contacts",
                headers=lead_headers,
                json={"name": "Mom", "phone": "+91 98200 11223"},
            )
            assert contact.status_code == 201
            contacts = client.get("/v1/me/emergency-contacts", headers=lead_headers).json()
            assert len(contacts) == 1

            group = client.post("/v1/groups", headers=lead_headers, json={"name": "Sunday Riders"}).json()
            client.post(f"/v1/invites/{group['invite_code']}/join", headers=rider_headers)

            trip = client.post(
                f"/v1/groups/{group['id']}/trips",
                headers=lead_headers,
                json={
                    "name": "Lonavala Sunday Run",
                    "origin_lat": 18.990,
                    "origin_lng": 73.110,
                    "dest_lat": 18.694,
                    "dest_lng": 73.376,
                    "dest_name": "Tiger Point",
                    "travel_mode": "MOTORCYCLE",
                },
            ).json()
            trip_id = trip["id"]
            client.post(f"/v1/trips/{trip_id}/join", headers=rider_headers, json={"travel_mode": "CAR"})
            client.post(f"/v1/trips/{trip_id}/start", headers=lead_headers)

            sp = client.post(
                f"/v1/trips/{trip_id}/sync-points",
                headers=lead_headers,
                json={"name": "Khopoli Chai Stop", "lat": 18.794, "lng": 73.314, "radius_m": 75},
            )
            assert sp.status_code == 201
            sp_id = sp.json()["id"]

            patched_sp = client.patch(
                f"/v1/sync-points/{sp_id}",
                headers=lead_headers,
                json={"radius_m": 100},
            )
            assert patched_sp.status_code == 200
            assert patched_sp.json()["radius_m"] == 100

            with client.websocket_connect(f"/v1/ws?trip_id={trip_id}&token={lead['access_token']}") as ws_lead:
                assert ws_lead.receive_json()["type"] == "snapshot"

                with client.websocket_connect(
                    f"/v1/ws?trip_id={trip_id}&token={rider['access_token']}"
                ) as ws_rider:
                    assert ws_rider.receive_json()["type"] == "snapshot"
                    assert ws_lead.receive_json()["type"] == "member_state"

                    def _recv_until(ws, pred, limit: int = 10):
                        seen = []
                        for _ in range(limit):
                            msg = ws.receive_json()
                            seen.append(msg)
                            if pred(msg):
                                return seen
                        raise AssertionError(f"Expected frame not received within {limit} frames; saw: {seen}")

                    # Lead arrives at sync point
                    ws_lead.send_json({"type": "location", "lat": 18.794, "lng": 73.314, "speed": 10.0})
                    events_lead = _recv_until(
                        ws_lead,
                        lambda e: e["type"] == "sync_point_update" and e["status"] == "ACTIVE",
                    )
                    assert any(e["type"] == "sync_point_update" and e["status"] == "ACTIVE" for e in events_lead)
                    _recv_until(
                        ws_rider,
                        lambda e: e["type"] == "sync_point_update" and e["status"] == "ACTIVE",
                    )

                    # Rider is > 500 m away -> triggers separated_online alert
                    ws_rider.send_json({"type": "location", "lat": 18.850, "lng": 73.250, "speed": 12.0})
                    rider_events = _recv_until(
                        ws_lead,
                        lambda e: e["type"] == "alert" and e["alert_kind"] == "separated_online",
                    )
                    assert any(
                        e["type"] == "alert" and e["alert_kind"] == "separated_online"
                        for e in rider_events
                    ), rider_events
                    _recv_until(
                        ws_rider,
                        lambda e: e["type"] == "alert" and e["alert_kind"] == "separated_online",
                    )

                    # Rider arrives at sync point -> all members arrived -> CLOSED
                    ws_rider.send_json({"type": "location", "lat": 18.794, "lng": 73.314, "speed": 2.0})
                    close_events = _recv_until(
                        ws_lead,
                        lambda e: e["type"] == "sync_point_update" and e["status"] == "CLOSED",
                    )
                    assert any(
                        e["type"] == "sync_point_update" and e["status"] == "CLOSED"
                        for e in close_events
                    ), close_events

            sos = client.post(
                f"/v1/trips/{trip_id}/sos",
                headers=lead_headers,
                json={"lat": 18.794, "lng": 73.314},
            )
            assert sos.status_code == 201
            sos_id = sos.json()["id"]

            acked = client.post(f"/v1/sos/{sos_id}/acknowledge", headers=rider_headers)
            assert acked.status_code == 200
            assert acked.json()["status"] == "ACKNOWLEDGED"
            assert acked.json()["responder_name"] == "Rohan"
            assert acked.json()["responders"] == ["Rohan"]

            active_sos = client.get(f"/v1/trips/{trip_id}/sos", headers=lead_headers)
            assert active_sos.status_code == 200
            assert len(active_sos.json()) == 1
            assert active_sos.json()[0]["responder_name"] == "Rohan"
            assert active_sos.json()[0]["responders"] == ["Rohan"]

            resolved = client.post(f"/v1/sos/{sos_id}/resolve", headers=lead_headers)
            assert resolved.status_code == 200
            assert resolved.json()["status"] == "RESOLVED"

            client.post(f"/v1/trips/{trip_id}/end", headers=lead_headers)

            summary = client.get(f"/v1/trips/{trip_id}/summary", headers=lead_headers)
            assert summary.status_code == 200
            assert summary.json()["member_count"] == 2
            assert summary.json()["sync_points"][0]["status"] == "CLOSED"

            history = client.get("/v1/me/trips", headers=lead_headers)
            assert history.status_code == 200
            assert len(history.json()) == 1

            deleted = client.delete(f"/v1/me/emergency-contacts/{contacts[0]['id']}", headers=lead_headers)
            assert deleted.status_code == 204
    finally:
        app.dependency_overrides.clear()
        asyncio.run(engine.dispose())
