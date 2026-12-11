package com.waysync.app.core.network

import com.waysync.app.core.model.AvatarTone
import com.waysync.app.core.model.GeoPoint
import com.waysync.app.core.model.Group
import com.waysync.app.core.model.GroupMember
import com.waysync.app.core.model.GroupRole
import com.waysync.app.core.model.Place
import com.waysync.app.core.model.RouteOption
import com.waysync.app.core.model.RouteStep
import com.waysync.app.core.model.SharingState
import com.waysync.app.core.model.SosEvent
import com.waysync.app.core.model.SosStatus
import com.waysync.app.core.model.SyncArrival
import com.waysync.app.core.model.SyncPoint
import com.waysync.app.core.model.SyncStatus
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
        initials = name.trim().take(2).uppercase(),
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

internal fun TripDto.toDomain(origin: Place? = null): Trip {
    val resolvedOrigin = origin ?: Place(
        name = originName?.takeIf(String::isNotBlank) ?: "Current Location",
        location = if (originLat != null && originLng != null) GeoPoint(originLat, originLng) else GeoPoint(0.0, 0.0),
    )
    val tripStatus = runCatching { TripStatus.valueOf(status.uppercase()) }.getOrDefault(TripStatus.PLANNED)
    val start = startedAt?.let { runCatching { Instant.parse(it) }.getOrNull() }
    val end = endedAt?.let { runCatching { Instant.parse(it) }.getOrNull() }
    return Trip(
        id = id,
        groupId = groupId,
        name = name,
        activityLabel = activityLabel,
        origin = resolvedOrigin,
        destination = Place(destName, GeoPoint(destLat, destLng)),
        status = tripStatus,
        members = members.map { member ->
            val fix = locations.firstOrNull { it.userId == member.user.id }
            member.toDomain().copy(
                position = fix?.let { GeoPoint(it.lat, it.lng) },
                updatedAt = fix?.let { runCatching { Instant.parse(it.ts) }.getOrNull() },
                speedKmh = fix?.speedKmh?.toInt() ?: fix?.speed?.let { (it * 3.6).toInt() },
                bearingDeg = fix?.bearing,
                batteryPercent = fix?.batteryPercent,
                isCharging = fix?.isCharging ?: false,
            )
        },
        syncPoints = syncPoints.orEmpty().map { it.toDomain() },
        routes = selectedRoutes.map { it.toDomain() },
        scheduledAt = start ?: Instant.now(),
        startedAt = start,
        endedAt = end,
    )
}

internal fun RouteStepDto.toDomain(): RouteStep = RouteStep(
    stepIndex = stepIndex,
    instruction = instruction,
    maneuver = maneuver,
    distanceMeters = distanceM,
    durationSeconds = durationS,
    startLocation = GeoPoint(startLat, startLng),
    endLocation = GeoPoint(endLat, endLng),
)

internal fun RouteOptionDto.toDomain(): RouteOption {
    val travelMode = runCatching { TravelMode.valueOf(mode.uppercase()) }.getOrDefault(TravelMode.MOTORCYCLE)
    return RouteOption(
        id = id,
        tripId = tripId,
        userId = userId,
        mode = travelMode,
        name = name,
        distanceMeters = distanceM,
        durationSeconds = durationS,
        polyline = decodePolyline(polyline),
        hasTolls = hasTolls,
        steps = steps.map { it.toDomain() },
        trafficSegments = trafficSegments.map {
            com.waysync.app.core.model.TrafficSegment(
                start = GeoPoint(it.startLat, it.startLng),
                end = GeoPoint(it.endLat, it.endLng),
                level = runCatching {
                    com.waysync.app.core.model.TrafficLevel.valueOf(it.level.uppercase())
                }.getOrDefault(com.waysync.app.core.model.TrafficLevel.GREEN),
                speedKmh = it.speedKmh,
            )
        },
        trafficSummary = trafficSummary,
        trafficDelaySeconds = trafficDelayS,
    )
}

internal fun encodePolyline(points: List<GeoPoint>): String {
    val out = StringBuilder()
    var prevLat = 0
    var prevLng = 0
    for (pt in points) {
        val latE5 = Math.round(pt.latitude * 1e5).toInt()
        val lngE5 = Math.round(pt.longitude * 1e5).toInt()
        for (delta in intArrayOf(latE5 - prevLat, lngE5 - prevLng)) {
            var v = if (delta < 0) (delta shl 1).inv() else (delta shl 1)
            while (v >= 0x20) {
                out.append(((0x20 or (v and 0x1F)) + 63).toChar())
                v = v shr 5
            }
            out.append((v + 63).toChar())
        }
        prevLat = latE5
        prevLng = lngE5
    }
    return out.toString()
}

internal fun decodePolyline(encoded: String): List<GeoPoint> {
    if (encoded.isBlank()) return emptyList()
    val path = mutableListOf<GeoPoint>()
    var index = 0
    var lat = 0
    var lng = 0
    while (index < encoded.length) {
        var result = 0
        var shift = 0
        var b: Int
        do {
            b = encoded[index++].code - 63
            result = result or ((b and 0x1F) shl shift)
            shift += 5
        } while (b >= 0x20 && index < encoded.length)
        lat += if ((result and 1) != 0) (result shr 1).inv() else (result shr 1)

        if (index >= encoded.length) break
        result = 0
        shift = 0
        do {
            b = encoded[index++].code - 63
            result = result or ((b and 0x1F) shl shift)
            shift += 5
        } while (b >= 0x20 && index < encoded.length)
        lng += if ((result and 1) != 0) (result shr 1).inv() else (result shr 1)

        path.add(GeoPoint(lat / 1e5, lng / 1e5))
    }
    return path
}

internal fun SyncPointDto.toDomain(meetAt: Instant = Instant.now().plusSeconds(900)): SyncPoint {
    val st = runCatching { SyncStatus.valueOf(status.uppercase()) }.getOrDefault(SyncStatus.ACTIVE)
    return SyncPoint(
        id = id,
        tripId = tripId,
        place = Place(name, GeoPoint(lat, lng)),
        meetAt = meetAt,
        orderIndex = orderIndex,
        status = st,
        arrivals = arrivals.associate { a ->
            val at = runCatching { Instant.parse(a.arrivedAt) }.getOrElse { Instant.now() }
            a.userId to SyncArrival(eta = at, arrivedAt = at)
        },
        radiusMeters = radiusM,
    )
}

internal fun SosEventDto.toDomain(): SosEvent {
    val st = runCatching { SosStatus.valueOf(status.uppercase()) }.getOrDefault(SosStatus.SENT)
    val created = runCatching { Instant.parse(createdAt) }.getOrElse { Instant.now() }
    val resolved = resolvedAt?.let { runCatching { Instant.parse(it) }.getOrNull() }
    return SosEvent(
        id = id,
        tripId = tripId,
        userId = userId,
        location = if (lat != null && lng != null) GeoPoint(lat, lng) else null,
        createdAt = created,
        status = st,
        acknowledgedBy = acknowledgedBy,
        responderName = responderName,
        responders = responders.ifEmpty { listOfNotNull(responderName) },
        resolvedAt = resolved,
    )
}
