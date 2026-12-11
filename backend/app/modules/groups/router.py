from datetime import UTC, datetime
from uuid import uuid4
from fastapi import APIRouter, Depends, HTTPException, status
from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession
from sqlalchemy.orm import selectinload
from app.core.database import get_db
from app.core.security import get_current_user
from app.models.tables import Group, GroupMember, Invite, User
from app.modules.auth.schemas import UserResponse
from app.modules.groups.schemas import (
    CreateGroupRequest,
    CreateInviteRequest,
    GroupMemberResponse,
    GroupResponse,
    InviteResponse,
    UpdateGroupRequest,
    UpdateMemberRoleRequest,
)

router = APIRouter(tags=["groups"])
VALID_ROLES = {"OWNER", "ADMIN", "MEMBER"}


def _generate_invite_code() -> str:
    return f"WAY-{uuid4().hex[:6].upper()}"


def _to_group_response(group: Group) -> GroupResponse:
    invite_code = group.invites[-1].code if group.invites else ""
    members = [
        GroupMemberResponse(
            user=UserResponse.model_validate(m.user),
            role=m.role,
            joined_at=m.joined_at,
        )
        for m in group.members
    ]
    return GroupResponse(
        id=group.id,
        name=group.name,
        description=group.description,
        owner_id=group.owner_id,
        invite_code=invite_code,
        expires_at=group.expires_at,
        created_at=group.created_at,
        members=members,
    )


async def _load_group(db: AsyncSession, group_id: str) -> Group:
    stmt = (
        select(Group)
        .where(Group.id == group_id)
        .options(selectinload(Group.members).selectinload(GroupMember.user), selectinload(Group.invites))
        .execution_options(populate_existing=True)
    )
    group = (await db.execute(stmt)).scalar_one_or_none()
    if group is None:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Group not found")
    return group


def _require_member(group: Group, user_id: str) -> GroupMember:
    member = next((m for m in group.members if m.user_id == user_id), None)
    if member is None:
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Not a member of this group")
    return member


@router.post("/groups", response_model=GroupResponse, status_code=status.HTTP_201_CREATED)
async def create_group(
    body: CreateGroupRequest,
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
) -> GroupResponse:
    now = datetime.now(UTC)
    if body.expires_at is not None and body.expires_at.replace(tzinfo=UTC) <= now:
        raise HTTPException(status_code=status.HTTP_400_BAD_REQUEST, detail="Expiry must be in the future")

    group = Group(
        name=body.name.strip(),
        description=body.description.strip(),
        owner_id=current_user.id,
        expires_at=body.expires_at,
    )
    db.add(group)
    await db.flush()

    db.add(GroupMember(group_id=group.id, user_id=current_user.id, role="OWNER"))
    db.add(Invite(group_id=group.id, code=_generate_invite_code(), expires_at=body.expires_at))
    await db.commit()

    loaded = await _load_group(db, group.id)
    return _to_group_response(loaded)


@router.get("/groups", response_model=list[GroupResponse])
async def list_groups(
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
) -> list[GroupResponse]:
    now = datetime.now(UTC)
    stmt = (
        select(Group)
        .join(GroupMember, GroupMember.group_id == Group.id)
        .where(GroupMember.user_id == current_user.id)
        .options(selectinload(Group.members).selectinload(GroupMember.user), selectinload(Group.invites))
    )
    groups = (await db.execute(stmt)).scalars().unique().all()
    active = [
        g for g in groups if g.expires_at is None or g.expires_at.replace(tzinfo=UTC) > now
    ]
    return [_to_group_response(g) for g in active]


@router.get("/groups/{group_id}", response_model=GroupResponse)
async def get_group(
    group_id: str,
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
) -> GroupResponse:
    group = await _load_group(db, group_id)
    _require_member(group, current_user.id)
    return _to_group_response(group)


@router.patch("/groups/{group_id}", response_model=GroupResponse)
async def update_group(
    group_id: str,
    body: UpdateGroupRequest,
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
) -> GroupResponse:
    group = await _load_group(db, group_id)
    member = _require_member(group, current_user.id)
    if member.role not in {"OWNER", "ADMIN"}:
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Insufficient role")
    if body.name is not None:
        group.name = body.name.strip()
    if body.description is not None:
        group.description = body.description.strip()
    if body.expires_at is not None:
        group.expires_at = body.expires_at
    await db.commit()
    return _to_group_response(await _load_group(db, group_id))


@router.delete("/groups/{group_id}", status_code=status.HTTP_204_NO_CONTENT)
async def delete_group(
    group_id: str,
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
) -> None:
    group = await _load_group(db, group_id)
    if group.owner_id != current_user.id:
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Only owner can delete group")
    await db.delete(group)
    await db.commit()


@router.post("/groups/{group_id}/invites", response_model=InviteResponse, status_code=status.HTTP_201_CREATED)
async def create_invite(
    group_id: str,
    body: CreateInviteRequest,
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
) -> InviteResponse:
    group = await _load_group(db, group_id)
    member = _require_member(group, current_user.id)
    if member.role not in {"OWNER", "ADMIN"}:
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Insufficient role")
    invite = Invite(
        group_id=group.id,
        code=_generate_invite_code(),
        expires_at=body.expires_at,
        max_uses=body.max_uses,
    )
    db.add(invite)
    await db.commit()
    await db.refresh(invite)
    return InviteResponse.model_validate(invite)


@router.post("/invites/{code}/join", response_model=GroupResponse)
async def join_by_code(
    code: str,
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
) -> GroupResponse:
    normalized = code.strip().upper()
    invite = (await db.execute(select(Invite).where(Invite.code == normalized))).scalar_one_or_none()
    if invite is None:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Invalid group code")

    now = datetime.now(UTC)
    if invite.expires_at is not None and invite.expires_at.replace(tzinfo=UTC) <= now:
        raise HTTPException(status_code=status.HTTP_410_GONE, detail="Invitation expired")
    if invite.max_uses is not None and invite.uses >= invite.max_uses:
        raise HTTPException(status_code=status.HTTP_410_GONE, detail="Invitation exhausted")

    group = await _load_group(db, invite.group_id)
    if group.expires_at is not None and group.expires_at.replace(tzinfo=UTC) <= now:
        raise HTTPException(status_code=status.HTTP_410_GONE, detail="Group expired")

    if any(m.user_id == current_user.id for m in group.members):
        return _to_group_response(group)

    db.add(GroupMember(group_id=group.id, user_id=current_user.id, role="MEMBER"))
    invite.uses += 1
    await db.commit()
    return _to_group_response(await _load_group(db, group.id))


@router.patch("/groups/{group_id}/members/{user_id}", response_model=GroupResponse)
async def change_member_role(
    group_id: str,
    user_id: str,
    body: UpdateMemberRoleRequest,
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
) -> GroupResponse:
    role = body.role.upper()
    if role not in VALID_ROLES:
        raise HTTPException(status_code=status.HTTP_400_BAD_REQUEST, detail="Invalid role")
    group = await _load_group(db, group_id)
    if group.owner_id != current_user.id:
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Only owner can change roles")
    target = next((m for m in group.members if m.user_id == user_id), None)
    if target is None or user_id == group.owner_id:
        raise HTTPException(status_code=status.HTTP_400_BAD_REQUEST, detail="Invalid target member")

    if role == "OWNER":
        owner_member = next(m for m in group.members if m.user_id == group.owner_id)
        owner_member.role = "ADMIN"
        group.owner_id = user_id
    target.role = role
    await db.commit()
    return _to_group_response(await _load_group(db, group_id))


@router.delete("/groups/{group_id}/members/{user_id}", status_code=status.HTTP_204_NO_CONTENT)
async def remove_member(
    group_id: str,
    user_id: str,
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
) -> None:
    group = await _load_group(db, group_id)
    actor = _require_member(group, current_user.id)
    if user_id == group.owner_id:
        raise HTTPException(status_code=status.HTTP_400_BAD_REQUEST, detail="Transfer ownership first")
    if user_id != current_user.id and actor.role not in {"OWNER", "ADMIN"}:
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Insufficient role")
    target = next((m for m in group.members if m.user_id == user_id), None)
    if target is None:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Member not found")
    await db.delete(target)
    await db.commit()
