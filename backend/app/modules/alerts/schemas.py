from datetime import datetime
from pydantic import BaseModel, Field


class SosTriggerRequest(BaseModel):
    lat: float | None = None
    lng: float | None = None


class SosEventResponse(BaseModel):
    id: str
    trip_id: str
    user_id: str
    lat: float | None = None
    lng: float | None = None
    status: str
    acknowledged_by: str | None = None
    responder_name: str | None = None
    responders: list[str] = Field(default_factory=list)
    created_at: datetime
    resolved_at: datetime | None = None

    model_config = {"from_attributes": True}


class EmergencyContactRequest(BaseModel):
    name: str = Field(min_length=1, max_length=120)
    phone: str = Field(min_length=6, max_length=32)


class EmergencyContactResponse(BaseModel):
    id: str
    user_id: str
    name: str
    phone: str

    model_config = {"from_attributes": True}
