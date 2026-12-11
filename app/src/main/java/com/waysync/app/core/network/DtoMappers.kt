package com.waysync.app.core.network

import com.waysync.app.core.model.AvatarTone
import com.waysync.app.core.model.GeoPoint
import com.waysync.app.core.model.Group
import com.waysync.app.core.model.GroupMember
import com.waysync.app.core.model.GroupRole
import com.waysync.app.core.model.Place
import com.waysync.app.core.model.SharingState
import com.waysync.app.core.model.TravelMode
import com.waysync.app.core.model.Trip
import com.waysync.app.core.model.TripMember
import com.waysync.app.core.model.TripRole
import com.waysync.app.core.model.TripStatus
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

internal fun TripMemberDto.toDomain(): TripMember {
    val mode = runCatching { TravelMode.valueOf(travelMode.uppercase()) }.getOrDefault(TravelMode.MOTORCYCLE)
    val role = runCatching { TripRole.valueOf(tripRole.uppercase()) }.getOrDefault(TripRole.REGULAR)
    val sharing = runCatching { SharingState.valueOf(sharingState.uppercase()) }.getOrDefault(SharingState.OFF)
    val joined = runCatching { Instant.parse(joinedAt) }.getOrElse { Instant.now() }
    return TripMember(
        user = user.toDomain(),
        mode = mode,
        role = role,
        joinedAt = joined,
        selectedRouteId = selectedRouteId,
        sharing = sharing,
    )
}

internal fun TripDto.toDomain(origin: Place = Place("Panvel", GeoPoint(18.990, 73.110))): Trip {
    val tripStatus = runCatching { TripStatus.valueOf(status.uppercase()) }.getOrDefault(TripStatus.PLANNED)
    val start = startedAt?.let { runCatching { Instant.parse(it) }.getOrNull() }
    val end = endedAt?.let { runCatching { Instant.parse(it) }.getOrNull() }
    return Trip(
        id = id,
        groupId = groupId,
        name = name,
        activityLabel = activityLabel,
        origin = origin,
        destination = Place(destName, GeoPoint(destLat, destLng)),
        status = tripStatus,
        members = members.map { it.toDomain() },
        scheduledAt = start ?: Instant.now(),
        startedAt = start,
        endedAt = end,
    )
}
