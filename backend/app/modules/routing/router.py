from fastapi import APIRouter, Depends, HTTPException, Query, status
from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession
from app.core.config import Settings, get_settings
from app.core.database import get_db
from app.core.security import get_current_user
from app.models.tables import Route, SyncPoint, Trip, TripEvent, TripMember, User
from app.modules.locations.store import location_store
from app.modules.routing.cache import route_cache
from app.modules.routing.provider import GeoCoord, RouteCandidate, decode_polyline
from app.modules.routing.providers import _build_synthetic_steps, build_routing_provider
from app.modules.routing.schemas import (
    RouteOptionResponse,
    RouteOptionsRequest,
    RouteStepResponse,
    SelectRouteRequest,
    TrafficSegmentResponse,
    WaypointInput,
)
from app.modules.trips.router import _get_trip_and_check_member, _load_trip_response
from app.modules.trips.schemas import TripResponse

router = APIRouter(tags=["routing"])
VALID_MODES = {"MOTORCYCLE", "CAR", "BICYCLE", "WALKING"}


async def _compute_route_options(
    trip: Trip,
    current_user: User,
    db: AsyncSession,
    settings: Settings,
    mode: str | None,
    avoid_tolls: bool,
    origin_lat: float | None,
    origin_lng: float | None,
    explicit_waypoints: list[WaypointInput] | None = None,
) -> list[RouteOptionResponse]:
    if not mode:
        mode = await db.scalar(
            select(TripMember.travel_mode).where(
                TripMember.trip_id == trip.id,
                TripMember.user_id == current_user.id,
            )
        )
    chosen_mode = (mode or current_user.default_mode).upper()
    if chosen_mode not in VALID_MODES:
        raise HTTPException(status_code=status.HTTP_400_BAD_REQUEST, detail="Invalid travel mode")

    if origin_lat is None or origin_lng is None:
        origin_ev = (
            await db.execute(
                select(TripEvent).where(
                    TripEvent.trip_id == trip.id,
                    TripEvent.type == "trip_origin",
                )
            )
        ).scalar_one_or_none()
        payload = (origin_ev.payload or {}) if origin_ev else {}
        if origin_lat is None:
            origin_lat = payload.get("origin_lat")
        if origin_lng is None:
            origin_lng = payload.get("origin_lng")

    if origin_lat is None or origin_lng is None or (origin_lat == 0.0 and origin_lng == 0.0):
        raise HTTPException(
            status_code=status.HTTP_422_UNPROCESSABLE_ENTITY,
            detail="Valid non-zero origin_lat and origin_lng are required",
        )

    if explicit_waypoints is not None:
        wp_coords = [GeoCoord(w.lat, w.lng) for w in explicit_waypoints]
        wp_labels = [w.label for w in explicit_waypoints]
    else:
        sp_rows = (
            await db.execute(
                select(SyncPoint)
                .where(
                    SyncPoint.trip_id == trip.id,
                    SyncPoint.status.in_(["ACTIVE", "UPCOMING"]),
                )
                .order_by(SyncPoint.order_index.asc())
            )
        ).scalars().all()
        wp_coords = [GeoCoord(sp.lat, sp.lng) for sp in sp_rows]
        wp_labels = [sp.name for sp in sp_rows]

    origin = GeoCoord(lat=origin_lat, lng=origin_lng)
    destination = GeoCoord(lat=trip.dest_lat, lng=trip.dest_lng)
    cache_key = route_cache.make_key(origin, destination, chosen_mode, avoid_tolls, wp_coords)
    cached = await route_cache.get(cache_key, settings)
    # Saved selections have user-specific IDs and no toll metadata. Only cache provider results.
    if cached is None and not avoid_tolls and not wp_coords:
        existing_rows = (
            await db.execute(
                select(Route).where(
                    Route.trip_id == trip.id,
                    Route.user_id == current_user.id,
                    Route.mode == chosen_mode,
                )
            )
        ).scalars().all()
        if existing_rows:
            cached = [
                RouteCandidate(
                    id=r.id,
                    name=f"{chosen_mode.title()} route",
                    mode=r.mode,
                    provider=r.provider,
                    polyline=r.polyline,
                    distance_m=r.distance_m,
                    duration_s=r.duration_s,
                    has_tolls=False,
                    steps=_build_synthetic_steps(
                        decode_polyline(r.polyline),
                        r.distance_m,
                        r.duration_s,
                        f"{chosen_mode.title()} route",
                        r.mode,
                    ),
                )
                for r in existing_rows
            ]
    if cached is None:
        provider = build_routing_provider(settings)
        cached = await provider.get_routes(
            origin,
            destination,
            chosen_mode,
            avoid_tolls,
            waypoints=wp_coords,
            waypoint_labels=wp_labels,
        )
        await route_cache.set(cache_key, cached, settings)

    return [
        RouteOptionResponse(
            id=c.id,
            trip_id=trip.id,
            user_id=current_user.id,
            mode=c.mode,
            provider=c.provider,
            name=c.name,
            polyline=c.polyline,
            distance_m=c.distance_m,
            duration_s=c.duration_s,
            has_tolls=c.has_tolls,
            note=c.note,
            steps=[
                RouteStepResponse(
                    step_index=s.step_index,
                    instruction=s.instruction,
                    maneuver=s.maneuver,
                    distance_m=s.distance_m,
                    duration_s=s.duration_s,
                    start_lat=s.start_lat,
                    start_lng=s.start_lng,
                    end_lat=s.end_lat,
                    end_lng=s.end_lng,
                )
                for s in c.steps
            ],
            traffic_segments=[
                TrafficSegmentResponse(
                    start_lat=ts.start_lat,
                    start_lng=ts.start_lng,
                    end_lat=ts.end_lat,
                    end_lng=ts.end_lng,
                    level=ts.level,
                    speed_kmh=ts.speed_kmh,
                )
                for ts in c.traffic_segments
            ],
            traffic_summary=c.traffic_summary,
            traffic_delay_s=c.traffic_delay_s,
        )
        for c in cached
    ]


@router.get("/trips/{trip_id}/route-options", response_model=list[RouteOptionResponse])
async def get_route_options(
    trip_id: str,
    mode: str | None = Query(default=None),
    avoid_tolls: bool = Query(default=False),
    origin_lat: float | None = Query(default=None),
    origin_lng: float | None = Query(default=None),
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
    settings: Settings = Depends(get_settings),
) -> list[RouteOptionResponse]:
    trip, _ = await _get_trip_and_check_member(db, trip_id, current_user.id)
    return await _compute_route_options(
        trip=trip,
        current_user=current_user,
        db=db,
        settings=settings,
        mode=mode,
        avoid_tolls=avoid_tolls,
        origin_lat=origin_lat,
        origin_lng=origin_lng,
    )


@router.post("/trips/{trip_id}/route-options", response_model=list[RouteOptionResponse])
async def post_route_options(
    trip_id: str,
    body: RouteOptionsRequest,
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
    settings: Settings = Depends(get_settings),
) -> list[RouteOptionResponse]:
    trip, _ = await _get_trip_and_check_member(db, trip_id, current_user.id)
    return await _compute_route_options(
        trip=trip,
        current_user=current_user,
        db=db,
        settings=settings,
        mode=body.mode,
        avoid_tolls=body.avoid_tolls,
        origin_lat=body.origin_lat,
        origin_lng=body.origin_lng,
        explicit_waypoints=body.waypoints or None,
    )


@router.put("/trips/{trip_id}/me/route", response_model=TripResponse)
async def select_my_route(
    trip_id: str,
    body: SelectRouteRequest,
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
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Not a trip member")

    mode = body.mode.upper()
    if mode not in VALID_MODES:
        raise HTTPException(status_code=status.HTTP_400_BAD_REQUEST, detail="Invalid travel mode")

    route = Route(
        trip_id=trip.id,
        user_id=current_user.id,
        mode=mode,
        provider=body.provider,
        polyline=body.polyline,
        distance_m=body.distance_m,
        duration_s=body.duration_s,
    )
    db.add(route)
    await db.flush()

    tm.travel_mode = mode
    tm.selected_route_id = route.id
    await db.commit()
    await db.refresh(trip)
    await location_store.broadcast(
        trip.id,
        {
            "v": 1,
            "type": "route_updated",
            "trip_id": trip.id,
            "user_id": current_user.id,
            "user_name": current_user.name,
            "route_summary": body.route_summary or f"{mode.title()} route",
            "eta_minutes": max(1, body.duration_s // 60),
            "distance_km": round(body.distance_m / 1000.0, 1),
            "polyline": body.polyline,
        },
    )
    return await _load_trip_response(db, trip)
