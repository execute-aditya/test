package com.waysync.app.core.model

import java.time.Duration
import java.time.Instant

enum class TravelMode { MOTORCYCLE, CAR, BICYCLE, WALKING }
enum class AvatarTone { TEAL, NAVY, SLATE }
enum class GroupRole { OWNER, ADMIN, MEMBER }
enum class TripRole { LEAD, SWEEP, REGULAR }
enum class TripStatus { PLANNED, ACTIVE, PAUSED, COMPLETED }
enum class SharingState { OFF, SHARING, PAUSED }
enum class Presence { LIVE, STALE, OFFLINE }
enum class SyncStatus { UPCOMING, ACTIVE, CLOSED }
enum class ArrivalStatus { ON_TIME, RUNNING_LATE, ARRIVED }
enum class BatteryMode { SAVER, BALANCED, PRECISE }
enum class NotificationType { INVITE, SEPARATION, ARRIVAL, MEMBER_JOINED, TRIP_STARTED, SOS }
enum class SosStatus { SENT, ACKNOWLEDGED, RESOLVED }

data class GeoPoint(val latitude: Double, val longitude: Double)
data class Place(val name: String, val location: GeoPoint)

data class User(
    val id: String,
    val name: String,
    val phone: String,
    val defaultMode: TravelMode,
    val initials: String = name.take(2).uppercase(),
    val avatarTone: AvatarTone = AvatarTone.TEAL,
)

data class GroupMember(val user: User, val role: GroupRole, val joinedAt: Instant)

data class Group(
    val id: String,
    val name: String,
    val description: String,
    val members: List<GroupMember>,
    val inviteCode: String,
    val createdAt: Instant,
    val expiresAt: Instant? = null,
) {
    val ownerId get() = members.single { it.role == GroupRole.OWNER }.user.id
    fun isExpired(now: Instant) = expiresAt?.let { it <= now } ?: false
}

data class TripMember(
    val user: User,
    val mode: TravelMode,
    val role: TripRole,
    val joinedAt: Instant,
    val selectedRouteId: String? = null,
    val sharing: SharingState = SharingState.OFF,
    val position: GeoPoint? = null,
    val updatedAt: Instant? = null,
    val speedKmh: Int? = null,
    val batteryPercent: Int? = null,
    val bearingDeg: Float? = null,
    val isCharging: Boolean = false,
) {
    fun presence(now: Instant): Presence {
        if (sharing != SharingState.SHARING || updatedAt == null) return Presence.OFFLINE
        val age = Duration.between(updatedAt, now).seconds
        return when {
            age < 15 -> Presence.LIVE
            age < 120 -> Presence.STALE
            else -> Presence.OFFLINE
        }
    }
}

data class RouteStep(
    val stepIndex: Int,
    val instruction: String,
    val maneuver: String,
    val distanceMeters: Int,
    val durationSeconds: Int,
    val startLocation: GeoPoint,
    val endLocation: GeoPoint,
)

enum class TrafficLevel { GREEN, AMBER, RED }

data class TrafficSegment(
    val start: GeoPoint,
    val end: GeoPoint,
    val level: TrafficLevel,
    val speedKmh: Float = 0f,
)

data class RouteOption(
    val id: String,
    val tripId: String,
    val userId: String,
    val mode: TravelMode,
    val name: String,
    val distanceMeters: Int,
    val durationSeconds: Int,
    val polyline: List<GeoPoint>,
    val hasTolls: Boolean = false,
    val steps: List<RouteStep> = emptyList(),
    val isEstimate: Boolean = false,
    val trafficSegments: List<TrafficSegment> = emptyList(),
    val trafficSummary: String? = null,
    val trafficDelaySeconds: Int = 0,
)

data class SyncArrival(val eta: Instant, val arrivedAt: Instant? = null) {
    fun status(meetAt: Instant) = when {
        arrivedAt != null -> ArrivalStatus.ARRIVED
        eta > meetAt -> ArrivalStatus.RUNNING_LATE
        else -> ArrivalStatus.ON_TIME
    }
}

data class SyncPoint(
    val id: String,
    val tripId: String,
    val place: Place,
    val meetAt: Instant,
    val orderIndex: Int,
    val status: SyncStatus,
    val arrivals: Map<String, SyncArrival>,
    val radiusMeters: Int = 75,
)

data class Trip(
    val id: String,
    val groupId: String,
    val name: String,
    val activityLabel: String,
    val origin: Place,
    val destination: Place,
    val status: TripStatus,
    val members: List<TripMember>,
    val scheduledAt: Instant,
    val startedAt: Instant? = null,
    val endedAt: Instant? = null,
    val routes: List<RouteOption> = emptyList(),
    val syncPoints: List<SyncPoint> = emptyList(),
    val distanceMeters: Int? = null,
) {
    val activeSyncPoint get() = syncPoints.firstOrNull { it.status == SyncStatus.ACTIVE }
    val selectedRoutes get() = routes.filter { route ->
        members.any { it.user.id == route.userId && it.selectedRouteId == route.id }
    }
}

data class SosEvent(
    val id: String,
    val tripId: String,
    val userId: String,
    val location: GeoPoint?,
    val createdAt: Instant,
    val status: SosStatus = SosStatus.SENT,
    val deliveredTo: Set<String> = emptySet(),
    val acknowledgedBy: String? = null,
    val responderName: String? = null,
    val responders: List<String> = emptyList(),
    val resolvedAt: Instant? = null,
)

fun formatSosRespondersBanner(responders: List<String>): String? {
    val clean = responders.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
    return when (clean.size) {
        0 -> null
        1 -> "${clean[0]} received the SOS and is on their way to you"
        else -> "${clean.joinToString(", ")} received the SOS and they're on their way to you"
    }
}

data class AppNotification(
    val id: String,
    val type: NotificationType,
    val message: String,
    val createdAt: Instant,
    val groupId: String,
    val tripId: String? = null,
    val isRead: Boolean = false,
)

data class EmergencyContact(val name: String, val phone: String)

data class UserSettings(
    val sharingPaused: Boolean = false,
    val showSpeed: Boolean = true,
    val batteryMode: BatteryMode = BatteryMode.BALANCED,
    val separationMeters: Int = 500,
    val notifySyncPoints: Boolean = true,
    val notifySeparation: Boolean = true,
    val notifyInvites: Boolean = true,
    val historyDays: Int = 90,
    val emergencyContacts: List<EmergencyContact> = emptyList(),
)
