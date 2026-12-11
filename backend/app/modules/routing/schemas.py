from pydantic import BaseModel, Field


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


class SelectRouteRequest(BaseModel):
    id: str | None = None
    mode: str = "MOTORCYCLE"
    provider: str = "fallback"
    polyline: str = Field(min_length=1)
    distance_m: int = Field(ge=0)
    duration_s: int = Field(ge=0)
