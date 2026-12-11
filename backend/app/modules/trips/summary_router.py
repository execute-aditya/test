from datetime import datetime
from fastapi import APIRouter, Depends
from pydantic import BaseModel
from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession
from app.core.database import get_db
from app.core.security import get_current_user
from app.models.tables import GroupMember, LocationSample, Route, SyncPoint, SyncPointArrival, Trip, TripMember, User
from app.modules.routing.providers import _haversine_meters
from app.modules.routing.provider import GeoCoord
from app.modules.trips.router import _get_trip_and_check_member, _load_trips_responses
from app.modules.trips.schemas import TripResponse
from app.modules.trips.sync_schemas import SyncArrivalResponse, SyncPointResponse

router = APIRouter(tags=["trip-summary"])


class MemberSummaryResponse(BaseModel):
    user_id: str
    name: str
    travel_mode: str
    distance_m: int
    arrived_count: int


class TripSummaryResponse(BaseModel):
    trip_id: str
    name: str
    status: str
    started_at: datetime | None = None
    ended_at: datetime | None = None
    duration_seconds: int
    distance_m: int
    member_count: int
    destination_name: str
    sync_points: list[SyncPointResponse] = []
    members: list[MemberSummaryResponse] = []


@router.get("/trips/{trip_id}/summary", response_model=TripSummaryResponse)
async def get_trip_summary(
    trip_id: str,
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
) -> TripSummaryResponse:
    trip, _ = await _get_trip_and_check_member(db, trip_id, current_user.id)

    samples = (
        await db.execute(
            select(LocationSample)
            .where(LocationSample.trip_id == trip.id)
            .order_by(LocationSample.ts.asc())
        )
    ).scalars().all()
    routes = (await db.execute(select(Route).where(Route.trip_id == trip.id))).scalars().all()
    route_by_id = {r.id: r for r in routes}

    tm_rows = (
        await db.execute(
            select(TripMember, User)
            .join(User, User.id == TripMember.user_id)
            .where(TripMember.trip_id == trip.id)
        )
    ).all()

    sync_points = (
        await db.execute(
            select(SyncPoint).where(SyncPoint.trip_id == trip.id).order_by(SyncPoint.order_index.asc())
        )
    ).scalars().all()
    arrivals = (
        await db.execute(
            select(SyncPointArrival).where(
                SyncPointArrival.sync_point_id.in_([sp.id for sp in sync_points])
            )
        )
    ).scalars().all() if sync_points else []

    arrivals_by_sp: dict[str, list[SyncArrivalResponse]] = {}
    arrivals_by_user: dict[str, int] = {}
    for arr in arrivals:
        arrivals_by_sp.setdefault(arr.sync_point_id, []).append(
            SyncArrivalResponse(user_id=arr.user_id, arrived_at=arr.arrived_at)
        )
        arrivals_by_user[arr.user_id] = arrivals_by_user.get(arr.user_id, 0) + 1

    def _sample_distance(user_id: str) -> int:
        pts = [s for s in samples if s.user_id == user_id]
        if len(pts) < 2:
            return 0
        total = 0
        for i in range(1, len(pts)):
            total += _haversine_meters(
                GeoCoord(pts[i - 1].lat, pts[i - 1].lng),
                GeoCoord(pts[i].lat, pts[i].lng),
            )
        return total

    member_summaries: list[MemberSummaryResponse] = []
    for tm, user in tm_rows:
        dist = _sample_distance(user.id)
        if dist == 0 and tm.selected_route_id and tm.selected_route_id in route_by_id:
            dist = route_by_id[tm.selected_route_id].distance_m
        member_summaries.append(
            MemberSummaryResponse(
                user_id=user.id,
                name=user.name,
                travel_mode=tm.travel_mode,
                distance_m=dist,
                arrived_count=arrivals_by_user.get(user.id, 0),
            )
        )

    duration_s = 0
    if trip.started_at and trip.ended_at:
        duration_s = max(0, int((trip.ended_at - trip.started_at).total_seconds()))
    total_dist = max([m.distance_m for m in member_summaries], default=0)

    return TripSummaryResponse(
        trip_id=trip.id,
        name=trip.name,
        status=trip.status,
        started_at=trip.started_at,
        ended_at=trip.ended_at,
        duration_seconds=duration_s,
        distance_m=total_dist,
        member_count=len(member_summaries),
        destination_name=trip.dest_name,
        sync_points=[
            SyncPointResponse(
                id=sp.id,
                trip_id=sp.trip_id,
                name=sp.name,
                lat=sp.lat,
                lng=sp.lng,
                order_index=sp.order_index,
                status=sp.status,
                radius_m=sp.radius_m,
                arrivals=arrivals_by_sp.get(sp.id, []),
            )
            for sp in sync_points
        ],
        members=member_summaries,
    )


@router.get("/me/trips", response_model=list[TripResponse])
async def list_my_trips(
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
) -> list[TripResponse]:
    trips = (
        await db.execute(
            select(Trip)
            .join(GroupMember, GroupMember.group_id == Trip.group_id)
            .where(
                GroupMember.user_id == current_user.id,
                (Trip.status == "ACTIVE") | Trip.id.in_(
                    select(TripMember.trip_id).where(TripMember.user_id == current_user.id)
                ),
            )
            .order_by(Trip.started_at.desc())
        )
    ).scalars().all()
    return await _load_trips_responses(db, list(trips))
