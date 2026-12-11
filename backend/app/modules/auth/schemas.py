from datetime import datetime
from pydantic import BaseModel, Field


class OtpRequest(BaseModel):
    phone: str = Field(min_length=6, max_length=32)


class OtpRequestResponse(BaseModel):
    sent: bool = True
    dev_otp: str | None = None


class OtpVerifyRequest(BaseModel):
    phone: str = Field(min_length=6, max_length=32)
    code: str = Field(min_length=4, max_length=8)


class RefreshRequest(BaseModel):
    refresh_token: str = Field(min_length=10)


class UserResponse(BaseModel):
    id: str
    name: str
    phone: str | None = None
    email: str | None = None
    default_mode: str
    avatar_tone: str
    avatar_url: str | None = None
    created_at: datetime

    model_config = {"from_attributes": True}


class AuthTokensResponse(BaseModel):
    access_token: str
    refresh_token: str
    token_type: str = "bearer"
    is_new_user: bool = False
    user: UserResponse


class UpdateProfileRequest(BaseModel):
    name: str | None = Field(default=None, min_length=1, max_length=120)
    default_mode: str | None = None
    avatar_tone: str | None = None
    avatar_url: str | None = None


class FcmTokenRequest(BaseModel):
    fcm_token: str = Field(min_length=1, max_length=512)
