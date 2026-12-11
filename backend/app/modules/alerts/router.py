from datetime import UTC, datetime
from fastapi import APIRouter, Depends, HTTPException, status
from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession
from app.core.config import Settings, get_settings
from app.core.database import get_db
from app.core.security import get_current_user
from app.models.tables import EmergencyContact, EmergencyEvent, TripEvent, TripMember, User
from app.modules.alerts.schemas import (
    EmergencyContactRequest,
    EmergencyContactResponse,
    SosEventResponse,
    SosTriggerRequest,
)
from app.modules.locations.store import location_store
from app.modules.notifications.service import notification_service
from app.modules.trips.router import _get_trip_and_check_member

router = APIRouter(tags=["alerts"])


@router.get("/trips/{trip_id}/alerts", response_model=list[SosEventResponse])
async def list_alerts(
    trip_id: str,
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
) -> list[SosEventResponse]:
    await _get_trip_and_check_member(db, trip_id, current_user.id)
    rows = await db.scalars(
        select(EmergencyEvent).where(EmergencyEvent.trip_id == trip_id)
        .order_by(EmergencyEvent.created_at.desc())
    )
    return [SosEventResponse.model_validate(event) for event in rows]


@router.get("/trips/{trip_id}/sos", response_model=list[SosEventResponse])
async def get_active_sos(
    trip_id: str,
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
) -> list[SosEventResponse]:
    await _get_trip_and_check_member(db, trip_id, current_user.id)
    rows = (
        await db.scalars(
            select(EmergencyEvent)
            .where(EmergencyEvent.trip_id == trip_id, EmergencyEvent.status != "RESOLVED")
            .order_by(EmergencyEvent.created_at.desc())
        )
    ).all()
    ack_events = (
        await db.scalars(
            select(TripEvent)
            .where(TripEvent.trip_id == trip_id, TripEvent.type == "sos_acknowledged")
            .order_by(TripEvent.created_at.asc())
        )
    ).all()
    responders_by_event: dict[str, list[str]] = {}
    last_ack_by_event: dict[str, str | None] = {}
    for te in ack_events:
        payload = te.payload or {}
        eid = payload.get("event_id")
        if not eid:
            continue
        r_name = (payload.get("responder_name") or "").strip()
        r_list = responders_by_event.setdefault(eid, [])
        if r_name and r_name not in r_list:
            r_list.append(r_name)
        last_ack_by_event[eid] = payload.get("responder_id")
    out: list[SosEventResponse] = []
    for event in rows:
        resp = SosEventResponse.model_validate(event)
        r_list = responders_by_event.get(event.id, [])
        resp.responders = r_list
        resp.acknowledged_by = last_ack_by_event.get(event.id)
        resp.responder_name = r_list[-1] if r_list else None
        out.append(resp)
    return out


@router.post("/trips/{trip_id}/alerts", response_model=SosEventResponse, status_code=201)
@router.post("/trips/{trip_id}/sos", response_model=SosEventResponse, status_code=status.HTTP_201_CREATED)
async def trigger_sos(
    trip_id: str,
    body: SosTriggerRequest,
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
    settings: Settings = Depends(get_settings),
) -> SosEventResponse:
    trip, _ = await _get_trip_and_check_member(db, trip_id, current_user.id)
    event = EmergencyEvent(
        trip_id=trip.id,
        user_id=current_user.id,
        lat=body.lat,
        lng=body.lng,
        status="SENT",
    )
    db.add(event)
    await db.commit()
    await db.refresh(event)

    await location_store.broadcast(
        trip.id,
        {
            "v": 1,
            "type": "sos_alert",
            "alert_kind": "sos",
            "trip_id": trip.id,
            "event_id": event.id,
            "user_id": current_user.id,
            "user_name": current_user.name,
            "lat": event.lat,
            "lng": event.lng,
            "created_at": event.created_at.isoformat(),
        },
        settings,
    )

    tokens = (
        await db.execute(
            select(User.fcm_token)
            .join(TripMember, TripMember.user_id == User.id)
            .where(TripMember.trip_id == trip.id, User.id != current_user.id)
        )
    ).scalars().all()
    await notification_service.send_push(
        tokens=[t for t in tokens if t],
        title=f"SOS: {current_user.name} needs help",
        body=f"Emergency alert triggered on {trip.name}",
        data={"type": "sos", "trip_id": trip.id, "sos_event_id": event.id},
        settings=settings,
        high_priority=True,
    )
    return SosEventResponse.model_validate(event)


@router.post("/sos/{event_id}/acknowledge", response_model=SosEventResponse)
async def acknowledge_sos(
    event_id: str,
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
    settings: Settings = Depends(get_settings),
) -> SosEventResponse:
    event = (await db.execute(select(EmergencyEvent).where(EmergencyEvent.id == event_id))).scalar_one_or_none()
    if event is None:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="SOS event not found")
    await _get_trip_and_check_member(db, event.trip_id, current_user.id)
    if event.status != "RESOLVED":
        event.status = "ACKNOWLEDGED"

    existing_acks = (
        await db.scalars(
            select(TripEvent)
            .where(TripEvent.trip_id == event.trip_id, TripEvent.type == "sos_acknowledged")
            .order_by(TripEvent.created_at.asc())
        )
    ).all()
    responders: list[str] = []
    already_acked = False
    for te in existing_acks:
        payload = te.payload or {}
        if payload.get("event_id") != event.id:
            continue
        if payload.get("responder_id") == current_user.id:
            already_acked = True
        r_name = (payload.get("responder_name") or "").strip()
        if r_name and r_name not in responders:
            responders.append(r_name)

    if not already_acked:
        db.add(
            TripEvent(
                trip_id=event.trip_id,
                user_id=current_user.id,
                type="sos_acknowledged",
                payload={
                    "event_id": event.id,
                    "responder_id": current_user.id,
                    "responder_name": current_user.name,
                },
            )
        )
        if current_user.name.strip() and current_user.name.strip() not in responders:
            responders.append(current_user.name.strip())

    await db.commit()
    await db.refresh(event)

    await location_store.broadcast(
        event.trip_id,
        {
            "v": 1,
            "type": "sos_acknowledged",
            "alert_kind": "sos_acknowledged",
            "event_id": event.id,
            "trip_id": event.trip_id,
            "responder_id": current_user.id,
            "responder_name": current_user.name,
            "responders": responders,
        },
        settings,
    )
    resp = SosEventResponse.model_validate(event)
    resp.acknowledged_by = current_user.id
    resp.responder_name = current_user.name
    resp.responders = responders
    return resp


@router.post("/trips/{trip_id}/alerts/{event_id}/resolve", response_model=SosEventResponse)
@router.post("/sos/{event_id}/resolve", response_model=SosEventResponse)
async def resolve_sos(
    event_id: str,
    trip_id: str | None = None,
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
    settings: Settings = Depends(get_settings),
) -> SosEventResponse:
    event = (await db.execute(select(EmergencyEvent).where(EmergencyEvent.id == event_id))).scalar_one_or_none()
    if event is None or (trip_id is not None and event.trip_id != trip_id):
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="SOS event not found")
    if event.user_id != current_user.id:
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Only sender can resolve SOS")

    event.status = "RESOLVED"
    event.resolved_at = datetime.now(UTC)
    await db.commit()
    await db.refresh(event)

    await location_store.broadcast(
        event.trip_id,
        {
            "v": 1,
            "type": "sos_resolved",
            "alert_kind": "sos_resolved",
            "trip_id": event.trip_id,
            "event_id": event.id,
            "user_id": current_user.id,
        },
        settings,
    )
    return SosEventResponse.model_validate(event)


@router.get("/me/emergency-contacts", response_model=list[EmergencyContactResponse])
async def list_emergency_contacts(
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
) -> list[EmergencyContactResponse]:
    rows = (
        await db.execute(select(EmergencyContact).where(EmergencyContact.user_id == current_user.id))
    ).scalars().all()
    return [EmergencyContactResponse.model_validate(r) for r in rows]


@router.post("/me/emergency-contacts", response_model=EmergencyContactResponse, status_code=status.HTTP_201_CREATED)
async def add_emergency_contact(
    body: EmergencyContactRequest,
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
) -> EmergencyContactResponse:
    existing = (
        await db.execute(
            select(EmergencyContact).where(
                EmergencyContact.user_id == current_user.id,
                EmergencyContact.phone == body.phone.strip(),
            )
        )
    ).scalar_one_or_none()
    if existing is not None:
        existing.name = body.name.strip()
        await db.commit()
        await db.refresh(existing)
        return EmergencyContactResponse.model_validate(existing)

    contact = EmergencyContact(
        user_id=current_user.id,
        name=body.name.strip(),
        phone=body.phone.strip(),
    )
    db.add(contact)
    await db.commit()
    await db.refresh(contact)
    return EmergencyContactResponse.model_validate(contact)


@router.delete("/me/emergency-contacts/{contact_id}", status_code=status.HTTP_204_NO_CONTENT)
async def delete_emergency_contact(
    contact_id: str,
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
) -> None:
    contact = (
        await db.execute(
            select(EmergencyContact).where(
                EmergencyContact.id == contact_id,
                EmergencyContact.user_id == current_user.id,
            )
        )
    ).scalar_one_or_none()
    if contact is None:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Contact not found")
    await db.delete(contact)
    await db.commit()
