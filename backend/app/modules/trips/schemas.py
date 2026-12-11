from datetime import datetime
from pydantic import BaseModel, Field
from app.modules.auth.schemas import UserResponse
from app.modules.trips.sync_schemas import SyncPointResponse


class CreateTripRequest(BaseModel):
    name: str = Field(min_length=1, max_length=140)
    activity_label: str = Field(default="Ride", max_length=64)
    origin_lat: float | None = None
    origin_lng: float | None = None
    origin_name: str = Field(default="Current Location", max_length=200)
    dest_lat: float
    dest_lng: float
    dest_name: str = Field(min_length=1, max_length=200)
    travel_mode: str = "MOTORCYCLE"


class JoinTripRequest(BaseModel):
    travel_mode: str = "MOTORCYCLE"


class UpdateTripMeRequest(BaseModel):
    travel_mode: str | None = None
    trip_role: str | None = None


class TripMemberResponse(BaseModel):
    user: UserResponse
    travel_mode: str
    trip_role: str
    selected_route_id: str | None = None
    sharing_state: str
    joined_at: datetime


class TripResponse(BaseModel):
    id: str
    group_id: str
    name: str
    activity_label: str
    origin_lat: float | None = None
    origin_lng: float | None = None
    origin_name: str | None = None
    dest_lat: float
    dest_lng: float
    dest_name: str
    status: str
    started_at: datetime | None = None
    ended_at: datetime | None = None
    members: list[TripMemberResponse] = []
    sync_points: list[SyncPointResponse] | None = None
    locations: list[dict] = []
    selected_routes: list[dict] = []
