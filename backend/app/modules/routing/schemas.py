from pydantic import BaseModel, Field


class RouteStepResponse(BaseModel):
    step_index: int
    instruction: str
    maneuver: str
    distance_m: int
    duration_s: int
    start_lat: float
    start_lng: float
    end_lat: float
    end_lng: float


class TrafficSegmentResponse(BaseModel):
    start_lat: float
    start_lng: float
    end_lat: float
    end_lng: float
    level: str
    speed_kmh: float = 0.0


class RouteOptionResponse(BaseModel):
    id: str
    trip_id: str
    user_id: str
    mode: str
    provider: str
    name: str
    polyline: str
    distance_m: int
    duration_s: int
    has_tolls: bool = False
    note: str | None = None
    steps: list[RouteStepResponse] = []
    traffic_segments: list[TrafficSegmentResponse] = []
    traffic_summary: str | None = None
    traffic_delay_s: int = 0


class WaypointInput(BaseModel):
    lat: float
    lng: float
    label: str = "Sync Point"


class RouteOptionsRequest(BaseModel):
    mode: str | None = None
    avoid_tolls: bool = False
    origin_lat: float | None = None
    origin_lng: float | None = None
    waypoints: list[WaypointInput] = []


class SelectRouteRequest(BaseModel):
    id: str | None = None
    mode: str = "MOTORCYCLE"
    provider: str = "fallback"
    polyline: str = Field(min_length=1)
    distance_m: int = Field(ge=0)
    duration_s: int = Field(ge=0)
    route_summary: str | None = None
