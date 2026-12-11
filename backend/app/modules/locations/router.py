from datetime import UTC, datetime
from fastapi import APIRouter, Depends, HTTPException, Query, WebSocket, WebSocketDisconnect
from pydantic import BaseModel, Field, ValidationError
from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession
from app.core.config import Settings, get_settings
from app.core.database import get_db
from app.core.security import decode_token, get_current_user
from app.models.tables import LocationSample, SyncPoint, SyncPointArrival, Trip, TripMember, User
from app.modules.locations.store import location_store
from app.modules.notifications.service import notification_service
from app.modules.routing.provider import GeoCoord
from app.modules.routing.providers import build_routing_provider, geodesic_meters

router = APIRouter(tags=["locations"])
SEPARATION_THRESHOLD_METERS = 6_000


async def _process_sync_and_separation(
    trip_id: str,
    user: User,
    member: TripMember,
    lat: float,
    lng: float,
    db: AsyncSession,
    settings: Settings,
) -> None:
    origin = GeoCoord(lat=lat, lng=lng)

    # 1. Active sync point ETA + arrival geofence
    active_sp = (
        await db.execute(
            select(SyncPoint)
            .where(SyncPoint.trip_id == trip_id, SyncPoint.status == "ACTIVE")
            .order_by(SyncPoint.order_index.asc())
        )
    ).scalars().first()

    if active_sp is not None:
        dist_m = geodesic_meters(origin, GeoCoord(active_sp.lat, active_sp.lng))
        if location_store.should_refresh_eta(trip_id, user.id):
            provider = build_routing_provider(settings)
            eta = await provider.get_eta(origin, GeoCoord(active_sp.lat, active_sp.lng), member.travel_mode)
            await location_store.broadcast(
                trip_id,
                {
                    "v": 1,
                    "type": "eta_update",
                    "trip_id": trip_id,
                    "sync_point_id": active_sp.id,
                    "user_id": user.id,
                    "duration_s": eta.duration_s,
                    "distance_m": eta.distance_m,
                },
                settings,
            )

        if dist_m <= active_sp.radius_m:
            existing = (
                await db.execute(
                    select(SyncPointArrival).where(
                        SyncPointArrival.sync_point_id == active_sp.id,
                        SyncPointArrival.user_id == user.id,
                    )
                )
            ).scalar_one_or_none()
            if existing is None:
                db.add(SyncPointArrival(sync_point_id=active_sp.id, user_id=user.id))
                await db.flush()

                all_members = (
                    await db.execute(select(TripMember).where(TripMember.trip_id == trip_id))
                ).scalars().all()
                arrivals = (
                    await db.execute(
                        select(SyncPointArrival).where(SyncPointArrival.sync_point_id == active_sp.id)
                    )
                ).scalars().all()
                arrived_ids = {a.user_id for a in arrivals}
                all_arrived = all(m.user_id in arrived_ids for m in all_members)

                if all_arrived:
                    active_sp.status = "CLOSED"
                    next_sp = (
                        await db.execute(
                            select(SyncPoint)
                            .where(
                                SyncPoint.trip_id == trip_id,
                                SyncPoint.status == "UPCOMING",
                                SyncPoint.order_index > active_sp.order_index,
                            )
                            .order_by(SyncPoint.order_index.asc())
                        )
                    ).scalars().first()
                    if next_sp is not None:
                        next_sp.status = "ACTIVE"

                await db.commit()
                await location_store.broadcast(
                    trip_id,
                    {
                        "v": 1,
                        "type": "sync_point_update",
                        "trip_id": trip_id,
                        "sync_point_id": active_sp.id,
                        "user_id": user.id,
                        "status": active_sp.status,
                        "arrived_user_ids": sorted(arrived_ids),
                    },
                    settings,
                )
                await location_store.broadcast(
                    trip_id,
                    {
                        "v": 1,
                        "type": "sync_point_arrived",
                        "trip_id": trip_id,
                        "sync_point_id": active_sp.id,
                        "sync_point_name": active_sp.name,
                        "user_id": user.id,
                        "user_name": user.name,
                        "arrived_user_ids": sorted(arrived_ids),
                    },
                    settings,
                )
                if all_arrived:
                    await location_store.broadcast(
                        trip_id,
                        {
                            "v": 1,
                            "type": "sync_point_regrouped",
                            "trip_id": trip_id,
                            "sync_point_id": active_sp.id,
                            "sync_point_name": active_sp.name,
                            "arrived_user_ids": sorted(arrived_ids),
                        },
                        settings,
                    )
                tokens = (
                    await db.execute(
                        select(User.fcm_token)
                        .join(TripMember, TripMember.user_id == User.id)
                        .where(TripMember.trip_id == trip_id, User.id != user.id)
                    )
                ).scalars().all()
                await notification_service.send_push(
                    tokens=[t for t in tokens if t],
                    title=f"{user.name} arrived at {active_sp.name}",
                    body="Sync point arrival update",
                    data={"type": "arrival", "trip_id": trip_id, "sync_point_id": active_sp.id},
                    settings=settings,
                )

    # 2. Inter-member separation check
    snapshot = await location_store.get_snapshot(trip_id, settings)
    others = [m for m in snapshot if m.get("user_id") != user.id and m.get("lat") is not None]
    if others:
        nearest_m = min(
            geodesic_meters(origin, GeoCoord(float(o["lat"]), float(o["lng"])))
            for o in others
        )
        if nearest_m > SEPARATION_THRESHOLD_METERS and location_store.should_emit_separation(trip_id, user.id):
            await location_store.broadcast(
                trip_id,
                {
                    "v": 1,
                    "type": "alert",
                    "alert_kind": "separated_online",
                    "trip_id": trip_id,
                    "user_id": user.id,
                    "user_name": user.name,
                    "distance_m": nearest_m,
                },
                settings,
            )


class LocationFrame(BaseModel):
    lat: float = Field(ge=-90, le=90)
    lng: float = Field(ge=-180, le=180)
    accuracy: float | None = Field(default=None, ge=0, allow_inf_nan=False)
    speed: float | None = Field(default=None, allow_inf_nan=False)
    speed_kmh: float | None = Field(default=None, ge=0, allow_inf_nan=False)
    bearing: float | None = Field(default=None, allow_inf_nan=False)
    battery_percent: int | None = Field(default=None, ge=0, le=100)
    is_charging: bool | None = None
    recorded_at: datetime | None = None
    ts: datetime | None = None


async def _record_location(
    trip_id: str, user: User, frame: LocationFrame, db: AsyncSession, settings: Settings,
) -> None:
    member = await db.scalar(
        select(TripMember).join(Trip, Trip.id == TripMember.trip_id).where(
            TripMember.trip_id == trip_id, TripMember.user_id == user.id,
            Trip.status == "ACTIVE", TripMember.sharing_state == "SHARING",
        ).execution_options(populate_existing=True)
    )
    if member is None:
        raise HTTPException(status_code=403, detail="Active sharing membership required")
    ts = frame.recorded_at or frame.ts or datetime.now(UTC)
    if ts.tzinfo is None:
        ts = ts.replace(tzinfo=UTC)
    computed_kmh = (
        frame.speed_kmh
        if frame.speed_kmh is not None
        else (round(frame.speed * 3.6, 1) if frame.speed is not None else None)
    )
    payload = {
        **frame.model_dump(exclude={"ts", "recorded_at"}),
        "speed_kmh": computed_kmh,
        "user_id": user.id,
        "ts": ts.astimezone(UTC).isoformat(),
        "recorded_at": ts.astimezone(UTC).isoformat(),
        "state": "online",
    }
    # REST retries the newest socket frame. Do not rewind a pin or double-count a fix.
    if not await location_store.set_member_location(trip_id, user.id, payload, settings):
        return
    await location_store.broadcast(trip_id, {
        "v": 1, "type": "member_location", "trip_id": trip_id, **payload,
    }, settings)
    if location_store.should_persist_sample(trip_id, user.id):
        db.add(LocationSample(
            trip_id=trip_id, user_id=user.id, lat=frame.lat, lng=frame.lng, speed=frame.speed,
        ))
        await db.commit()
    await _process_sync_and_separation(trip_id, user, member, frame.lat, frame.lng, db, settings)


@router.post("/trips/{trip_id}/locations", status_code=204)
async def post_location(
    trip_id: str,
    body: LocationFrame,
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
    settings: Settings = Depends(get_settings),
) -> None:
    await _record_location(trip_id, current_user, body, db, settings)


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
    if user is None or member is None or member.sharing_state != "SHARING":
        await websocket.close(code=4403)
        return

    await db.commit()  # Release the connection while the socket waits for frames.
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
                try:
                    await _record_location(trip_id, user, LocationFrame.model_validate(frame), db, settings)
                except ValidationError:
                    await websocket.send_json({"type": "error", "detail": "Invalid location"})
                except HTTPException:
                    await websocket.close(code=4403)
                    return
                finally:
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
        await location_store.broadcast(
            trip_id,
            {
                "v": 1,
                "type": "alert",
                "alert_kind": "member_offline",
                "trip_id": trip_id,
                "user_id": user_id,
                "user_name": user.name,
            },
            settings,
        )
