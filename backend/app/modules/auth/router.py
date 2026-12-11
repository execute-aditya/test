import logging
from fastapi import APIRouter, Depends, HTTPException, status
from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession
from app.core.config import Settings, get_settings
from app.core.database import get_db
from app.core.security import (
    create_access_token,
    create_refresh_token,
    decode_token,
    get_current_user,
)
from app.models.tables import User
from app.modules.auth.schemas import (
    AuthTokensResponse,
    FcmTokenRequest,
    OtpRequest,
    OtpRequestResponse,
    OtpVerifyRequest,
    RefreshRequest,
    UpdateProfileRequest,
    UserResponse,
)

logger = logging.getLogger("waysync.auth")
router = APIRouter(tags=["auth"])
_dev_otp_store: dict[str, str] = {}

VALID_MODES = {"MOTORCYCLE", "CAR", "BICYCLE", "WALKING"}
VALID_TONES = {"TEAL", "NAVY", "SLATE"}


async def _save_otp(phone: str, code: str, settings: Settings) -> None:
    _dev_otp_store[phone] = code
    try:
        import redis.asyncio as aioredis

        client = aioredis.from_url(settings.redis_url, socket_connect_timeout=0.5)
        await client.setex(f"otp:{phone}", 300, code)
        await client.aclose()
    except Exception:
        logger.debug("Redis unavailable; using in-memory OTP store for %s", phone)


async def _verify_otp_code(phone: str, code: str, settings: Settings) -> bool:
    try:
        import redis.asyncio as aioredis

        client = aioredis.from_url(settings.redis_url, socket_connect_timeout=0.5)
        stored = await client.get(f"otp:{phone}")
        if stored is not None:
            matched = stored.decode() == code
            if matched:
                await client.delete(f"otp:{phone}")
            await client.aclose()
            return matched
        await client.aclose()
    except Exception:
        pass
    expected = _dev_otp_store.get(phone)
    if expected is not None and expected == code:
        _dev_otp_store.pop(phone, None)
        return True
    return not settings.sms_api_key and code == settings.dev_otp_code


@router.post("/auth/otp/request", response_model=OtpRequestResponse)
async def request_otp(
    body: OtpRequest,
    settings: Settings = Depends(get_settings),
) -> OtpRequestResponse:
    phone = body.phone.strip()
    code = settings.dev_otp_code if not settings.sms_api_key else settings.dev_otp_code
    await _save_otp(phone, code, settings)
    if not settings.sms_api_key:
        logger.info("DEV OTP for %s: %s", phone, code)
        return OtpRequestResponse(sent=True, dev_otp=code)
    return OtpRequestResponse(sent=True)


@router.post("/auth/otp/verify", response_model=AuthTokensResponse)
async def verify_otp(
    body: OtpVerifyRequest,
    db: AsyncSession = Depends(get_db),
    settings: Settings = Depends(get_settings),
) -> AuthTokensResponse:
    phone = body.phone.strip()
    if not await _verify_otp_code(phone, body.code.strip(), settings):
        raise HTTPException(status_code=status.HTTP_400_BAD_REQUEST, detail="Invalid OTP code")

    result = await db.execute(select(User).where(User.phone == phone))
    user = result.scalar_one_or_none()
    is_new_user = user is None
    if user is None:
        user = User(name="", phone=phone)
        db.add(user)
        await db.commit()
        await db.refresh(user)

    return AuthTokensResponse(
        is_new_user=is_new_user,
        access_token=create_access_token(user.id, settings),
        refresh_token=create_refresh_token(user.id, settings),
        user=UserResponse.model_validate(user),
    )


@router.post("/auth/refresh", response_model=AuthTokensResponse)
async def refresh_tokens(
    body: RefreshRequest,
    db: AsyncSession = Depends(get_db),
    settings: Settings = Depends(get_settings),
) -> AuthTokensResponse:
    payload = decode_token(body.refresh_token, expected_type="refresh", settings=settings)
    result = await db.execute(select(User).where(User.id == payload["sub"]))
    user = result.scalar_one_or_none()
    if user is None:
        raise HTTPException(status_code=status.HTTP_401_UNAUTHORIZED, detail="User not found")
    return AuthTokensResponse(
        access_token=create_access_token(user.id, settings),
        refresh_token=create_refresh_token(user.id, settings),
        user=UserResponse.model_validate(user),
    )


@router.get("/me", response_model=UserResponse)
async def get_me(current_user: User = Depends(get_current_user)) -> UserResponse:
    return UserResponse.model_validate(current_user)


@router.patch("/me", response_model=UserResponse)
async def update_me(
    body: UpdateProfileRequest,
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
) -> UserResponse:
    if body.name is not None:
        clean = body.name.strip()
        if not clean:
            raise HTTPException(status_code=status.HTTP_400_BAD_REQUEST, detail="Name cannot be blank")
        current_user.name = clean
    if body.default_mode is not None:
        mode = body.default_mode.upper()
        if mode not in VALID_MODES:
            raise HTTPException(status_code=status.HTTP_400_BAD_REQUEST, detail="Invalid travel mode")
        current_user.default_mode = mode
    if body.avatar_tone is not None:
        tone = body.avatar_tone.upper()
        if tone not in VALID_TONES:
            raise HTTPException(status_code=status.HTTP_400_BAD_REQUEST, detail="Invalid avatar tone")
        current_user.avatar_tone = tone
    if body.avatar_url is not None:
        current_user.avatar_url = body.avatar_url

    await db.commit()
    await db.refresh(current_user)
    return UserResponse.model_validate(current_user)


@router.post("/me/fcm-token", status_code=status.HTTP_204_NO_CONTENT)
async def register_fcm_token(
    body: FcmTokenRequest,
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
) -> None:
    current_user.fcm_token = body.fcm_token
    await db.commit()
