package com.waysync.app.core.data

import android.content.Context
import com.waysync.app.core.location.LocationTrackingService
import com.waysync.app.core.model.*
import com.waysync.app.core.network.*
import java.io.IOException
import java.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Network-backed [TripRepository] for Phase 2 Slice 2B.
 * Coordinates REST trip lifecycle, [TripWebSocketClient] live member updates,
 * and [LocationTrackingService] foreground tracking, with [IOException] fallback
 * to [FakeWaySyncRepository] when offline or unauthenticated.
 */
class NetworkTripRepository(
    private val context: Context?,
    private val api: WaySyncApi,
    private val tokenStorage: TokenStorage,
    private val wsClient: TripWebSocketClient,
    private val fallback: FakeWaySyncRepository,
    scope: CoroutineScope? = null,
) : TripRepository {

    private val tripList = MutableStateFlow(fallback.trips.value)
    override val trips: StateFlow<List<Trip>> = tripList.asStateFlow()

    init {
        scope?.launch {
            wsClient.events.collect { event ->
                applyWsEvent(event)
            }
        }
        scope?.launch {
            fallback.trips.collect { localTrips ->
                if (tokenStorage.accessToken() == null) {
                    tripList.value = localTrips
                }
            }
        }
    }

    override suspend fun createTrip(
        groupId: String,
        name: String,
        activityLabel: String,
        origin: Place,
        destination: Place,
        mode: TravelMode,
        scheduledAt: Instant,
    ): Trip {
        if (tokenStorage.accessToken() != null) {
            try {
                val created = api.createTrip(
                    groupId = groupId,
                    body = CreateTripRequestDto(
                        name = name.trim(),
                        activityLabel = activityLabel,
                        destLat = destination.location.latitude,
                        destLng = destination.location.longitude,
                        destName = destination.name.trim(),
                        travelMode = mode.name,
                    ),
                ).toDomain(origin)
                tripList.value = tripList.value + created
                return created
            } catch (_: IOException) {
                // Fall back when local dev server is offline.
            }
        }
        return fallback.createTrip(groupId, name, activityLabel, origin, destination, mode, scheduledAt).also {
            tripList.value = fallback.trips.value
        }
    }

    override suspend fun joinTrip(tripId: String, mode: TravelMode) {
        if (tokenStorage.accessToken() != null) {
            try {
                val updated = api.joinTrip(tripId, JoinTripRequestDto(mode.name)).toDomain()
                upsertTrip(updated)
                return
            } catch (_: IOException) {
                // Fall back when local dev server is offline.
            }
        }
        fallback.joinTrip(tripId, mode)
        tripList.value = fallback.trips.value
    }

    override suspend fun getRouteOptions(
        tripId: String,
        mode: TravelMode,
        avoidTolls: Boolean,
    ): List<RouteOption> {
        if (tokenStorage.accessToken() != null) {
            try {
                val remote = api.getRouteOptions(tripId, mode.name, avoidTolls).map { it.toDomain() }
                tripList.value = tripList.value.map { t ->
                    if (t.id != tripId) t
                    else t.copy(routes = t.routes.filterNot { it.mode == mode } + remote)
                }
                return remote
            } catch (_: IOException) {
                // Fall back when local dev server is offline.
            }
        }
        return fallback.getRouteOptions(tripId, mode, avoidTolls)
    }

    override suspend fun selectRoute(tripId: String, routeId: String) {
        if (tokenStorage.accessToken() != null) {
            val selected = tripList.value.firstOrNull { it.id == tripId }
                ?.routes?.firstOrNull { it.id == routeId }
            if (selected != null) {
                try {
                    val updated = api.selectRoute(
                        tripId = tripId,
                        body = SelectRouteRequestDto(
                            id = selected.id,
                            mode = selected.mode.name,
                            polyline = encodePolyline(selected.polyline),
                            distanceM = selected.distanceMeters,
                            durationS = selected.durationSeconds,
                        ),
                    ).toDomain()
                    upsertTrip(updated)
                    return
                } catch (_: IOException) {
                    // Fall back when local dev server is offline.
                }
            }
        }
        fallback.selectRoute(tripId, routeId)
        if (tokenStorage.accessToken() == null) {
            tripList.value = fallback.trips.value
        }
    }

    override suspend fun setTripStatus(tripId: String, status: TripStatus) {
        if (tokenStorage.accessToken() != null) {
            try {
                val updated = when (status) {
                    TripStatus.ACTIVE -> api.startTrip(tripId).toDomain()
                    TripStatus.PAUSED -> api.pauseTrip(tripId).toDomain()
                    TripStatus.COMPLETED -> api.endTrip(tripId).toDomain()
                    TripStatus.PLANNED -> error("Cannot reset a trip")
                }
                upsertTrip(updated)
                syncTrackingService(updated)
                return
            } catch (_: IOException) {
                // Fall back when local dev server is offline.
            }
        }
        fallback.setTripStatus(tripId, status)
        tripList.value = fallback.trips.value
        tripList.value.firstOrNull { it.id == tripId }?.let(::syncTrackingService)
    }

    override suspend fun leaveTrip(tripId: String) {
        fallback.leaveTrip(tripId)
        tripList.value = fallback.trips.value
        context?.let { LocationTrackingService.stop(it) }
    }

    override suspend fun addSyncPoint(tripId: String, place: Place, meetAt: Instant): SyncPoint {
        if (tokenStorage.accessToken() != null) {
            try {
                val created = api.createSyncPoint(
                    tripId = tripId,
                    body = CreateSyncPointRequestDto(
                        name = place.name.trim(),
                        lat = place.location.latitude,
                        lng = place.location.longitude,
                    ),
                ).toDomain(meetAt)
                tripList.value = tripList.value.map { t ->
                    if (t.id != tripId) t else t.copy(syncPoints = t.syncPoints + created)
                }
                return created
            } catch (_: IOException) {
                // Fall back when local dev server is offline.
            }
        }
        return fallback.addSyncPoint(tripId, place, meetAt).also {
            if (tokenStorage.accessToken() == null) tripList.value = fallback.trips.value
        }
    }

    override suspend fun markArrived(tripId: String, syncPointId: String, userId: String) {
        fallback.markArrived(tripId, syncPointId, userId)
        if (tokenStorage.accessToken() == null) {
            tripList.value = fallback.trips.value
        }
    }

    suspend fun refreshMyTrips() {
        if (tokenStorage.accessToken() == null) return
        runCatching {
            val remote = api.listMyTrips().map { it.toDomain() }
            remote.forEach(::upsertTrip)
        }
    }

    suspend fun fetchTripSummary(tripId: String): TripSummaryDto? {
        if (tokenStorage.accessToken() == null) return null
        return runCatching { api.getTripSummary(tripId) }.getOrNull()
    }

    private fun syncTrackingService(trip: Trip) {
        val ctx = context ?: return
        if (trip.status == TripStatus.ACTIVE) {
            val mode = trip.members.firstOrNull()?.mode ?: TravelMode.MOTORCYCLE
            runCatching { LocationTrackingService.start(ctx, trip.id, trip.name, mode) }
        } else {
            LocationTrackingService.stop(ctx)
        }
    }

    private fun upsertTrip(updated: Trip) {
        val existing = tripList.value.firstOrNull { it.id == updated.id }
        val merged = if (existing != null) {
            updated.copy(
                routes = existing.routes,
                syncPoints = existing.syncPoints,
            )
        } else updated
        tripList.value = if (existing != null) {
            tripList.value.map { if (it.id == merged.id) merged else it }
        } else {
            tripList.value + merged
        }
    }

    private fun applyWsEvent(event: TripWsEvent) {
        when (event) {
            is TripWsEvent.Snapshot -> {
                val byUser = event.members.associateBy { it.userId }
                tripList.value = tripList.value.map { trip ->
                    if (trip.id != event.tripId) trip
                    else trip.copy(members = trip.members.map { member ->
                        val update = byUser[member.user.id] ?: return@map member
                        member.copy(
                            position = update.position ?: member.position,
                            speedKmh = update.speedKmh ?: member.speedKmh,
                            updatedAt = update.updatedAt ?: member.updatedAt,
                            sharing = if (update.state == "online") SharingState.SHARING else SharingState.OFF,
                        )
                    })
                }
            }
            is TripWsEvent.MemberLocation -> {
                val update = event.update
                tripList.value = tripList.value.map { trip ->
                    if (trip.id != event.tripId) trip
                    else trip.copy(members = trip.members.map { member ->
                        if (member.user.id != update.userId) member
                        else member.copy(
                            position = update.position ?: member.position,
                            speedKmh = update.speedKmh ?: member.speedKmh,
                            updatedAt = update.updatedAt ?: member.updatedAt,
                            sharing = SharingState.SHARING,
                        )
                    })
                }
            }
            is TripWsEvent.MemberState -> {
                tripList.value = tripList.value.map { trip ->
                    if (trip.id != event.tripId) trip
                    else trip.copy(members = trip.members.map { member ->
                        if (member.user.id != event.userId) member
                        else member.copy(
                            sharing = if (event.state == "online") SharingState.SHARING else SharingState.OFF,
                        )
                    })
                }
            }
            is TripWsEvent.EtaUpdate -> {
                val etaInstant = Instant.now().plusSeconds(event.durationSeconds.toLong())
                tripList.value = tripList.value.map { trip ->
                    if (trip.id != event.tripId) trip
                    else trip.copy(syncPoints = trip.syncPoints.map { sp ->
                        if (sp.id != event.syncPointId) sp
                        else {
                            val current = sp.arrivals[event.userId]
                            val updated = current?.copy(eta = etaInstant) ?: SyncArrival(eta = etaInstant)
                            sp.copy(arrivals = sp.arrivals + (event.userId to updated))
                        }
                    })
                }
            }
            is TripWsEvent.SyncPointUpdate -> {
                val nextStatus = runCatching { SyncStatus.valueOf(event.status.uppercase()) }
                    .getOrDefault(SyncStatus.ACTIVE)
                val now = Instant.now()
                tripList.value = tripList.value.map { trip ->
                    if (trip.id != event.tripId) trip
                    else trip.copy(syncPoints = trip.syncPoints.map { sp ->
                        if (sp.id != event.syncPointId) sp
                        else sp.copy(
                            status = nextStatus,
                            arrivals = sp.arrivals + event.arrivedUserIds.associateWith { uid ->
                                val prev = sp.arrivals[uid]
                                prev?.copy(arrivedAt = prev.arrivedAt ?: now) ?: SyncArrival(now, now)
                            },
                        )
                    })
                }
            }
            is TripWsEvent.Alert -> Unit
        }
    }
}
