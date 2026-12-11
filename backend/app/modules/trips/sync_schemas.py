from datetime import datetime
from pydantic import BaseModel, Field


class CreateSyncPointRequest(BaseModel):
    name: str = Field(min_length=1, max_length=140)
    lat: float
    lng: float
    radius_m: int = Field(default=100, ge=15, le=1000)


class UpdateSyncPointRequest(BaseModel):
    name: str | None = Field(default=None, min_length=1, max_length=140)
    lat: float | None = None
    lng: float | None = None
    radius_m: int | None = Field(default=None, ge=15, le=1000)
    status: str | None = None


class SyncArrivalResponse(BaseModel):
    user_id: str
    arrived_at: datetime


class SyncPointResponse(BaseModel):
    id: str
    trip_id: str
    name: str
    lat: float
    lng: float
    order_index: int
    status: str
    radius_m: int
    arrivals: list[SyncArrivalResponse] = []
