from fastapi import APIRouter, Depends, HTTPException, status
from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession
from app.core.database import get_db
from app.core.security import get_current_user
from app.modules.locations.store import location_store
from app.models.tables import SyncPoint, SyncPointArrival, User
from app.modules.trips.router import _get_trip_and_check_member, _require_lead_or_admin
from app.modules.trips.sync_schemas import (
    CreateSyncPointRequest,
    SyncArrivalResponse,
    SyncPointResponse,
    UpdateSyncPointRequest,
)

router = APIRouter(tags=["sync-points"])


async def _to_sync_response(db: AsyncSession, sp: SyncPoint) -> SyncPointResponse:
    arrivals = (
        await db.execute(select(SyncPointArrival).where(SyncPointArrival.sync_point_id == sp.id))
    ).scalars().all()
    return SyncPointResponse(
        id=sp.id,
        trip_id=sp.trip_id,
        name=sp.name,
        lat=sp.lat,
        lng=sp.lng,
        order_index=sp.order_index,
        status=sp.status,
        radius_m=sp.radius_m,
        arrivals=[SyncArrivalResponse(user_id=a.user_id, arrived_at=a.arrived_at) for a in arrivals],
    )


@router.post("/trips/{trip_id}/sync-points", response_model=SyncPointResponse, status_code=status.HTTP_201_CREATED)
async def create_sync_point(
    trip_id: str,
    body: CreateSyncPointRequest,
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
) -> SyncPointResponse:
    trip, _ = await _get_trip_and_check_member(db, trip_id, current_user.id)

    existing = (
        await db.execute(select(SyncPoint).where(SyncPoint.trip_id == trip.id))
    ).scalars().all()
    has_active = any(sp.status == "ACTIVE" for sp in existing)
    sp = SyncPoint(
        trip_id=trip.id,
        name=body.name.strip(),
        lat=body.lat,
        lng=body.lng,
        order_index=len(existing),
        status="UPCOMING" if has_active else "ACTIVE",
        radius_m=body.radius_m,
    )
    db.add(sp)
    await db.commit()
    await db.refresh(sp)
    response = await _to_sync_response(db, sp)
    await location_store.broadcast(trip.id, {
        "v": 1,
        "type": "sync_point_added",
        "trip_id": trip.id,
        "user_id": current_user.id,
        "user_name": current_user.name,
        "sync_point": response.model_dump(mode="json"),
    })
    return response


@router.patch("/sync-points/{sync_point_id}", response_model=SyncPointResponse)
async def update_sync_point(
    sync_point_id: str,
    body: UpdateSyncPointRequest,
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
) -> SyncPointResponse:
    sp = (await db.execute(select(SyncPoint).where(SyncPoint.id == sync_point_id))).scalar_one_or_none()
    if sp is None:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Sync point not found")
    trip, gm = await _get_trip_and_check_member(db, sp.trip_id, current_user.id)
    await _require_lead_or_admin(db, trip, gm, current_user.id)

    if body.name is not None:
        sp.name = body.name.strip()
    if body.lat is not None:
        sp.lat = body.lat
    if body.lng is not None:
        sp.lng = body.lng
    if body.radius_m is not None:
        sp.radius_m = body.radius_m
    if body.status is not None:
        sp.status = body.status.upper()

    await db.commit()
    await db.refresh(sp)
    response = await _to_sync_response(db, sp)
    if sp.status == "CLOSED":
        await location_store.broadcast(trip.id, {
            "v": 1,
            "type": "sync_point_cleared",
            "trip_id": trip.id,
            "sync_point_id": sp.id,
        })
    return response


@router.delete("/sync-points/{sync_point_id}", status_code=status.HTTP_204_NO_CONTENT)
async def delete_sync_point(
    sync_point_id: str,
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
) -> None:
    sp = (await db.execute(select(SyncPoint).where(SyncPoint.id == sync_point_id))).scalar_one_or_none()
    if sp is None:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Sync point not found")
    trip, _ = await _get_trip_and_check_member(db, sp.trip_id, current_user.id)
    trip_id = sp.trip_id
    sp_id = sp.id
    await db.delete(sp)
    await db.commit()
    await location_store.broadcast(trip_id, {
        "v": 1,
        "type": "sync_point_cleared",
        "trip_id": trip_id,
        "sync_point_id": sp_id,
    })
