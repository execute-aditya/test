from datetime import UTC, datetime
from fastapi import APIRouter, Depends, Query, WebSocket, WebSocketDisconnect
from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession
from app.core.config import Settings, get_settings
from app.core.database import get_db
from app.core.security import decode_token
from app.models.tables import LocationSample, TripMember, User
from app.modules.locations.store import location_store

router = APIRouter(tags=["locations"])


@router.websocket("/ws")
async def trip_websocket(
    websocket: WebSocket,
    trip_id: str = Query(...),
    token: str | None = Query(default=None),
    db: AsyncSession = Depends(get_db),
    settings: Settings = Depends(get_settings),
) -> None:
    raw_token = token
    if not raw_token:
        auth_header = websocket.headers.get("authorization", "")
        if auth_header.lower().startswith("bearer "):
            raw_token = auth_header[7:].strip()

    if not raw_token:
        await websocket.close(code=4401)
        return

    try:
        payload = decode_token(raw_token, expected_type="access", settings=settings)
    except Exception:
        await websocket.close(code=4401)
        return

    user_id = payload["sub"]
    user = (await db.execute(select(User).where(User.id == user_id))).scalar_one_or_none()
    member = (
        await db.execute(
            select(TripMember).where(
                TripMember.trip_id == trip_id,
                TripMember.user_id == user_id,
            )
        )
    ).scalar_one_or_none()
    if user is None or member is None:
        await websocket.close(code=4403)
        return

    await websocket.accept()
    location_store.register(trip_id, websocket)

    snapshot_members = await location_store.get_snapshot(trip_id, settings)
    await websocket.send_json(
        {
            "v": 1,
            "type": "snapshot",
            "trip_id": trip_id,
            "members": snapshot_members,
        }
    )
    await location_store.broadcast(
        trip_id,
        {
            "v": 1,
            "type": "member_state",
            "trip_id": trip_id,
            "user_id": user_id,
            "state": "online",
        },
        settings,
        exclude=websocket,
    )

    try:
        while True:
            frame = await websocket.receive_json()
            msg_type = frame.get("type")
            if msg_type == "ping":
                await websocket.send_json({"v": 1, "type": "pong"})
                continue

            if msg_type == "location":
                lat = float(frame["lat"])
                lng = float(frame["lng"])
                accuracy = frame.get("accuracy")
                speed = frame.get("speed")
                bearing = frame.get("bearing")
                ts = frame.get("ts") or datetime.now(UTC).isoformat()

                member_payload = {
                    "user_id": user_id,
                    "lat": lat,
                    "lng": lng,
                    "accuracy": accuracy,
                    "speed": speed,
                    "bearing": bearing,
                    "ts": ts,
                    "state": "online",
                }
                await location_store.set_member_location(trip_id, user_id, member_payload, settings)
                await location_store.broadcast(
                    trip_id,
                    {
                        "v": 1,
                        "type": "member_location",
                        "trip_id": trip_id,
                        **member_payload,
                    },
                    settings,
                )

                if location_store.should_persist_sample(trip_id, user_id):
                    sample = LocationSample(
                        trip_id=trip_id,
                        user_id=user_id,
                        lat=lat,
                        lng=lng,
                        speed=float(speed) if speed is not None else None,
                    )
                    db.add(sample)
                    await db.commit()
    except WebSocketDisconnect:
        pass
    finally:
        location_store.unregister(trip_id, websocket)
        await location_store.broadcast(
            trip_id,
            {
                "v": 1,
                "type": "member_state",
                "trip_id": trip_id,
                "user_id": user_id,
                "state": "offline",
            },
            settings,
        )
