from datetime import UTC, datetime
from fastapi import APIRouter, Depends, HTTPException, status
from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession
from app.core.database import get_db
from app.core.security import get_current_user
from app.models.tables import Group, GroupMember, Trip, TripEvent, TripMember, User
from app.modules.auth.schemas import UserResponse
from app.modules.locations.store import location_store
from app.models.tables import Route, SyncPoint, SyncPointArrival
from app.modules.trips.sync_schemas import SyncArrivalResponse, SyncPointResponse
from app.modules.trips.schemas import (
    CreateTripRequest,
    JoinTripRequest,
    TripMemberResponse,
    TripResponse,
    UpdateTripMeRequest,
)

router = APIRouter(tags=["trips"])
VALID_MODES = {"MOTORCYCLE", "CAR", "BICYCLE", "WALKING"}
VALID_ROLES = {"LEAD", "SWEEP", "REGULAR"}


async def _load_trips_responses(db: AsyncSession, trips: list[Trip]) -> list[TripResponse]:
    if not trips:
        return []
    trip_ids = [t.id for t in trips]
    rows = (
        await db.execute(
            select(TripMember, User)
            .join(User, User.id == TripMember.user_id)
            .where(TripMember.trip_id.in_(trip_ids))
        )
    ).all()
    members_by_trip: dict[str, list[TripMemberResponse]] = {}
    for tm, user in rows:
        members_by_trip.setdefault(tm.trip_id, []).append(
            TripMemberResponse(
                user=UserResponse.model_validate(user),
                travel_mode=tm.travel_mode,
                trip_role=tm.trip_role,
                selected_route_id=tm.selected_route_id,
                sharing_state=tm.sharing_state,
                joined_at=tm.joined_at,
            )
        )
    origin_rows = (
        await db.execute(
            select(TripEvent).where(
                TripEvent.trip_id.in_(trip_ids),
                TripEvent.type == "trip_origin",
            )
        )
    ).scalars().all()
    origins_by_trip: dict[str, dict] = {
        ev.trip_id: (ev.payload or {}) for ev in origin_rows
    }
    return [
        TripResponse(
            id=t.id,
            group_id=t.group_id,
            name=t.name,
            activity_label=t.activity_label,
            origin_lat=origins_by_trip.get(t.id, {}).get("origin_lat"),
            origin_lng=origins_by_trip.get(t.id, {}).get("origin_lng"),
            origin_name=origins_by_trip.get(t.id, {}).get("origin_name"),
            dest_lat=t.dest_lat,
            dest_lng=t.dest_lng,
            dest_name=t.dest_name,
            status=t.status,
            started_at=t.started_at,
            ended_at=t.ended_at,
            members=members_by_trip.get(t.id, []),
        )
        for t in trips
    ]


async def _load_trip_response(db: AsyncSession, trip: Trip) -> TripResponse:
    return (await _load_trips_responses(db, [trip]))[0]


async def _get_trip_and_check_member(
    db: AsyncSession, trip_id: str, user_id: str
) -> tuple[Trip, GroupMember]:
    trip = (await db.execute(select(Trip).where(Trip.id == trip_id))).scalar_one_or_none()
    if trip is None:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Trip not found")
    gm = (
        await db.execute(
            select(GroupMember).where(
                GroupMember.group_id == trip.group_id,
                GroupMember.user_id == user_id,
            )
        )
    ).scalar_one_or_none()
    if gm is None:
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Not a group member")
    return trip, gm


async def _require_lead_or_admin(
    db: AsyncSession, trip: Trip, gm: GroupMember, user_id: str
) -> None:
    tm = (
        await db.execute(
            select(TripMember).where(
                TripMember.trip_id == trip.id,
                TripMember.user_id == user_id,
            )
        )
    ).scalar_one_or_none()
    is_lead = tm is not None and tm.trip_role == "LEAD"
    if not is_lead and gm.role not in {"OWNER", "ADMIN"}:
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Lead or admin required")


@router.get("/groups/{group_id}/trips", response_model=list[TripResponse])
async def list_group_trips(
    group_id: str,
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
) -> list[TripResponse]:
    gm = (
        await db.execute(
            select(GroupMember).where(
                GroupMember.group_id == group_id,
                GroupMember.user_id == current_user.id,
            )
        )
    ).scalar_one_or_none()
    if gm is None:
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Not a group member")
    trips = (await db.execute(select(Trip).where(Trip.group_id == group_id))).scalars().all()
    return await _load_trips_responses(db, list(trips))


@router.post("/groups/{group_id}/trips", response_model=TripResponse, status_code=status.HTTP_201_CREATED)
async def create_trip(
    group_id: str,
    body: CreateTripRequest,
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
) -> TripResponse:
    group = (await db.execute(select(Group).where(Group.id == group_id))).scalar_one_or_none()
    if group is None:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Group not found")
    gm = (
        await db.execute(
            select(GroupMember).where(
                GroupMember.group_id == group_id,
                GroupMember.user_id == current_user.id,
            )
        )
    ).scalar_one_or_none()
    if gm is None:
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Not a group member")

    mode = body.travel_mode.upper()
    if mode not in VALID_MODES:
        raise HTTPException(status_code=status.HTTP_400_BAD_REQUEST, detail="Invalid travel mode")

    if (
        body.origin_lat is None
        or body.origin_lng is None
        or (body.origin_lat == 0.0 and body.origin_lng == 0.0)
        or not (-90.0 <= body.origin_lat <= 90.0)
        or not (-180.0 <= body.origin_lng <= 180.0)
    ):
        raise HTTPException(
            status_code=status.HTTP_422_UNPROCESSABLE_ENTITY,
            detail="Valid non-zero origin_lat and origin_lng are required",
        )

    trip = Trip(
        group_id=group_id,
        name=body.name.strip(),
        activity_label=body.activity_label.strip() or "Ride",
        dest_lat=body.dest_lat,
        dest_lng=body.dest_lng,
        dest_name=body.dest_name.strip(),
        status="PLANNED",
    )
    db.add(trip)
    await db.flush()

    db.add(
        TripEvent(
            trip_id=trip.id,
            user_id=current_user.id,
            type="trip_origin",
            payload={
                "origin_lat": body.origin_lat,
                "origin_lng": body.origin_lng,
                "origin_name": body.origin_name.strip() or "Current Location",
            },
        )
    )

    db.add(
        TripMember(
            trip_id=trip.id,
            user_id=current_user.id,
            travel_mode=mode,
            trip_role="LEAD",
            sharing_state="OFF",
        )
    )
    await db.commit()
    await db.refresh(trip)
    return await _load_trip_response(db, trip)


@router.get("/trips/{trip_id}", response_model=TripResponse)
async def get_trip(
    trip_id: str,
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
) -> TripResponse:
    trip, _ = await _get_trip_and_check_member(db, trip_id, current_user.id)
    response = await _load_trip_response(db, trip)
    rows = (await db.execute(
        select(SyncPoint, SyncPointArrival)
        .outerjoin(SyncPointArrival, SyncPointArrival.sync_point_id == SyncPoint.id)
        .where(SyncPoint.trip_id == trip.id)
        .order_by(SyncPoint.order_index)
    )).all()
    points: dict[str, SyncPointResponse] = {}
    for point, arrival in rows:
        if point.id not in points:
            points[point.id] = SyncPointResponse.model_validate(point, from_attributes=True)
        if arrival:
            points[point.id].arrivals.append(
                SyncArrivalResponse(user_id=arrival.user_id, arrived_at=arrival.arrived_at)
            )
    response.sync_points = list(points.values())
    if trip.status == "ACTIVE" and any(m.user.id == current_user.id for m in response.members):
        response.locations = await location_store.get_snapshot(trip.id)
        route_ids = [m.selected_route_id for m in response.members if m.selected_route_id]
        if route_ids:
            routes = await db.scalars(select(Route).where(Route.trip_id == trip.id, Route.id.in_(route_ids)))
            response.selected_routes = [
                dict(id=r.id, trip_id=r.trip_id, user_id=r.user_id, mode=r.mode, provider=r.provider,
                     name=trip.dest_name, polyline=r.polyline, distance_m=r.distance_m, duration_s=r.duration_s)
                for r in routes
            ]
    return response


@router.post("/trips/{trip_id}/start", response_model=TripResponse)
async def start_trip(
    trip_id: str,
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
) -> TripResponse:
    trip, gm = await _get_trip_and_check_member(db, trip_id, current_user.id)
    await _require_lead_or_admin(db, trip, gm, current_user.id)
    if trip.status == "COMPLETED":
        raise HTTPException(status_code=status.HTTP_400_BAD_REQUEST, detail="Trip already completed")

    trip.status = "ACTIVE"
    if trip.started_at is None:
        trip.started_at = datetime.now(UTC)

    members = (
        await db.execute(select(TripMember).where(TripMember.trip_id == trip.id))
    ).scalars().all()
    for m in members:
        m.sharing_state = "SHARING"

    await db.commit()
    await db.refresh(trip)
    return await _load_trip_response(db, trip)


@router.post("/trips/{trip_id}/pause", response_model=TripResponse)
async def pause_trip(
    trip_id: str,
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
) -> TripResponse:
    trip, gm = await _get_trip_and_check_member(db, trip_id, current_user.id)
    await _require_lead_or_admin(db, trip, gm, current_user.id)
    if trip.status != "ACTIVE":
        raise HTTPException(status_code=status.HTTP_400_BAD_REQUEST, detail="Trip is not active")

    trip.status = "PAUSED"
    members = (
        await db.execute(select(TripMember).where(TripMember.trip_id == trip.id))
    ).scalars().all()
    for m in members:
        if m.sharing_state == "SHARING":
            m.sharing_state = "OFF"

    await db.commit()
    await db.refresh(trip)
    return await _load_trip_response(db, trip)


@router.post("/trips/{trip_id}/end", response_model=TripResponse)
async def end_trip(
    trip_id: str,
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
) -> TripResponse:
    trip, gm = await _get_trip_and_check_member(db, trip_id, current_user.id)
    await _require_lead_or_admin(db, trip, gm, current_user.id)
    if trip.status == "COMPLETED":
        raise HTTPException(status_code=status.HTTP_400_BAD_REQUEST, detail="Trip already completed")

    trip.status = "COMPLETED"
    trip.ended_at = datetime.now(UTC)
    if trip.started_at is None:
        trip.started_at = trip.ended_at

    members = (
        await db.execute(select(TripMember).where(TripMember.trip_id == trip.id))
    ).scalars().all()
    for m in members:
        m.sharing_state = "OFF"

    await db.commit()
    await location_store.broadcast(trip.id, {
        "v": 1, "type": "trip_ended", "trip_id": trip.id, "ended_at": trip.ended_at.isoformat(),
    })
    await db.refresh(trip)
    return await _load_trip_response(db, trip)


@router.post("/trips/{trip_id}/join", response_model=TripResponse)
async def join_trip(
    trip_id: str,
    body: JoinTripRequest,
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
) -> TripResponse:
    trip, _ = await _get_trip_and_check_member(db, trip_id, current_user.id)
    if trip.status == "COMPLETED":
        raise HTTPException(status_code=status.HTTP_400_BAD_REQUEST, detail="Trip already completed")

    mode = body.travel_mode.upper()
    if mode not in VALID_MODES:
        raise HTTPException(status_code=status.HTTP_400_BAD_REQUEST, detail="Invalid travel mode")

    tm = (
        await db.execute(
            select(TripMember).where(
                TripMember.trip_id == trip.id,
                TripMember.user_id == current_user.id,
            )
        )
    ).scalar_one_or_none()
    if tm is None:
        tm = TripMember(
            trip_id=trip.id,
            user_id=current_user.id,
            travel_mode=mode,
            trip_role="REGULAR",
            sharing_state="SHARING" if trip.status == "ACTIVE" else "OFF",
        )
        db.add(tm)
    else:
        tm.travel_mode = mode
        if trip.status == "ACTIVE":
            tm.sharing_state = "SHARING"

    await db.commit()
    return await _load_trip_response(db, trip)


@router.patch("/trips/{trip_id}/me", response_model=TripResponse)
async def update_my_trip_plan(
    trip_id: str,
    body: UpdateTripMeRequest,
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
) -> TripResponse:
    trip, _ = await _get_trip_and_check_member(db, trip_id, current_user.id)
    tm = (
        await db.execute(
            select(TripMember).where(
                TripMember.trip_id == trip.id,
                TripMember.user_id == current_user.id,
            )
        )
    ).scalar_one_or_none()
    if tm is None:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Not joined to trip")

    if body.travel_mode is not None:
        mode = body.travel_mode.upper()
        if mode not in VALID_MODES:
            raise HTTPException(status_code=status.HTTP_400_BAD_REQUEST, detail="Invalid travel mode")
        tm.travel_mode = mode
    if body.trip_role is not None:
        role = body.trip_role.upper()
        if role not in VALID_ROLES:
            raise HTTPException(status_code=status.HTTP_400_BAD_REQUEST, detail="Invalid trip role")
        tm.trip_role = role

    await db.commit()
    return await _load_trip_response(db, trip)
