from datetime import datetime
from pydantic import BaseModel, Field
from app.modules.auth.schemas import UserResponse


class CreateGroupRequest(BaseModel):
    name: str = Field(min_length=1, max_length=120)
    description: str = ""
    expires_at: datetime | None = None


class UpdateGroupRequest(BaseModel):
    name: str | None = Field(default=None, min_length=1, max_length=120)
    description: str | None = None
    expires_at: datetime | None = None


class CreateInviteRequest(BaseModel):
    expires_at: datetime | None = None
    max_uses: int | None = Field(default=None, ge=1)


class InviteResponse(BaseModel):
    id: str
    group_id: str
    code: str
    expires_at: datetime | None = None
    max_uses: int | None = None
    uses: int

    model_config = {"from_attributes": True}


class GroupMemberResponse(BaseModel):
    user: UserResponse
    role: str
    joined_at: datetime


class GroupResponse(BaseModel):
    id: str
    name: str
    description: str
    owner_id: str
    invite_code: str
    expires_at: datetime | None = None
    created_at: datetime
    members: list[GroupMemberResponse]


class UpdateMemberRoleRequest(BaseModel):
    role: str
