package com.waysync.app.core.data

import com.waysync.app.core.model.*
import java.time.Instant
import com.waysync.app.core.network.OutgoingLocationFrame
import com.waysync.app.core.network.TripSummaryDto
import kotlinx.coroutines.flow.StateFlow

interface AuthRepository {
    val currentUser: StateFlow<User?>
    suspend fun requestOtp(phone: String)
    suspend fun verifyOtp(phone: String, code: String): Boolean
    suspend fun signInWithGoogle()
    suspend fun signIn(phone: String)
    suspend fun updateProfile(name: String, defaultMode: TravelMode, avatarTone: AvatarTone? = null)
    suspend fun signOut()
}

interface GroupRepository {
    val groups: StateFlow<List<Group>>
    suspend fun refreshGroups() {}
    suspend fun createGroup(name: String, description: String, expiresAt: Instant? = null): Group
    suspend fun joinGroup(inviteCode: String): Group
    suspend fun leaveGroup(groupId: String)
    suspend fun changeRole(groupId: String, userId: String, role: GroupRole)
}

interface TripRepository {
    val trips: StateFlow<List<Trip>>
    suspend fun refreshMyTrips() {}
    suspend fun refreshGroupTrips(groupId: String) {}
    suspend fun refreshTrip(tripId: String) {}
    suspend fun fetchTripSummary(tripId: String): TripSummaryDto? = null
    fun startLiveTrip(trip: Trip, mode: TravelMode) {}
    fun stopLiveTrip() {}
    fun sendLocation(tripId: String, userId: String, frame: OutgoingLocationFrame) {}
    suspend fun postLocation(tripId: String, frame: OutgoingLocationFrame) {}
    suspend fun createTrip(
        groupId: String, name: String, activityLabel: String, origin: Place,
        destination: Place, mode: TravelMode, scheduledAt: Instant,
    ): Trip
    suspend fun joinTrip(tripId: String, mode: TravelMode)
    suspend fun getRouteOptions(tripId: String, mode: TravelMode, avoidTolls: Boolean = false): List<RouteOption>
    suspend fun recalculateRoute(tripId: String, mode: TravelMode, origin: GeoPoint): List<RouteOption> =
        getRouteOptions(tripId, mode, avoidTolls = false)
    suspend fun selectRoute(tripId: String, routeId: String)
    suspend fun setTripStatus(tripId: String, status: TripStatus)
    suspend fun leaveTrip(tripId: String)
    suspend fun addSyncPoint(tripId: String, place: Place, meetAt: Instant): SyncPoint
    suspend fun clearSyncPoint(tripId: String, syncPointId: String) {}
    suspend fun markArrived(tripId: String, syncPointId: String, userId: String)
}

interface SafetyRepository {
    val sosEvents: StateFlow<List<SosEvent>>
    suspend fun refreshAlerts(tripId: String) {}
    suspend fun sendSos(tripId: String): SosEvent
    suspend fun acknowledgeSos(eventId: String)
    suspend fun resolveSos(eventId: String)
}

interface SettingsRepository {
    val settings: StateFlow<UserSettings>
    val notifications: StateFlow<List<AppNotification>>
    suspend fun updateSettings(settings: UserSettings)
    suspend fun markRead(notificationId: String)
    suspend fun markAllRead()
}
