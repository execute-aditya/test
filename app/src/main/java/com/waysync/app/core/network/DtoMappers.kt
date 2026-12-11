package com.waysync.app.core.network

import com.waysync.app.core.model.AvatarTone
import com.waysync.app.core.model.Group
import com.waysync.app.core.model.GroupMember
import com.waysync.app.core.model.GroupRole
import com.waysync.app.core.model.TravelMode
import com.waysync.app.core.model.User
import java.time.Instant

internal fun UserDto.toDomain(): User {
    val mode = runCatching { TravelMode.valueOf(defaultMode.uppercase()) }
        .getOrDefault(TravelMode.MOTORCYCLE)
    val tone = runCatching { AvatarTone.valueOf(avatarTone.uppercase()) }
        .getOrDefault(AvatarTone.TEAL)
    return User(
        id = id,
        name = name,
        phone = phone.orEmpty(),
        defaultMode = mode,
        initials = name.trim().take(2).uppercase().ifBlank { "AD" },
        avatarTone = tone,
    )
}

internal fun GroupMemberDto.toDomain(): GroupMember {
    val mappedRole = runCatching { GroupRole.valueOf(role.uppercase()) }
        .getOrDefault(GroupRole.MEMBER)
    val joined = runCatching { Instant.parse(joinedAt) }.getOrElse { Instant.now() }
    return GroupMember(
        user = user.toDomain(),
        role = mappedRole,
        joinedAt = joined,
    )
}

internal fun GroupDto.toDomain(): Group {
    val created = runCatching { Instant.parse(createdAt) }.getOrElse { Instant.now() }
    val expires = expiresAt?.let { runCatching { Instant.parse(it) }.getOrNull() }
    return Group(
        id = id,
        name = name,
        description = description,
        members = members.map { it.toDomain() },
        inviteCode = inviteCode,
        createdAt = created,
        expiresAt = expires,
    )
}
