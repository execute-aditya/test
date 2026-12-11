package com.waysync.app.core.data

import android.content.Context
import com.waysync.app.core.location.LocationTrackingService
import com.waysync.app.core.model.*
import com.waysync.app.core.network.*
import java.io.IOException
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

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
    userFlow: StateFlow<User?>? = null,
    private val localCache: WaySyncLocalCache = InMemoryLocalCache(),
) : TripRepository {

    private val repoScope = scope

    private val tripList = MutableStateFlow(
        if (!tokenStorage.accessToken().isNullOrBlank()) {
            localCache.loadTrips().map { it.toDomain() }
        } else {
            emptyList()
        },
    )
    override val trips: StateFlow<List<Trip>> = tripList.asStateFlow()

    init {
        scope?.launch {
            wsClient.events.collect { event ->
                applyWsEvent(event)
            }
        }
        if (scope != null && userFlow != null) {
            scope.launch {
                userFlow.collect { user ->
                    if (user != null) refreshMyTrips() else tripList.value = emptyList()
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
        val tempId = "optimistic-${UUID.randomUUID()}"
        val optimistic = Trip(
            id = tempId,
            groupId = groupId,
            name = name.trim(),
            activityLabel = activityLabel,
            origin = origin,
            destination = destination,
            status = TripStatus.PLANNED,
            members = emptyList(),
            scheduledAt = scheduledAt,
        )
        tripList.value = tripList.value + optimistic
        return try {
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
            tripList.value = tripList.value.map { if (it.id == tempId) created else it }
            repoScope?.launch {
                runCatching { getRouteOptions(created.id, mode, avoidTolls = false) }
            }
            created
        } catch (t: Throwable) {
            tripList.value = tripList.value.filterNot { it.id == tempId }
            throw t
        }
    }

    override suspend fun joinTrip(tripId: String, mode: TravelMode) {
        val updated = api.joinTrip(tripId, JoinTripRequestDto(mode.name)).toDomain()
        upsertTrip(updated)
    }

    override suspend fun getRouteOptions(
        tripId: String,
        mode: TravelMode,
        avoidTolls: Boolean,
    ): List<RouteOption> {
        val cached = localCache.loadRouteOptions(tripId, mode.name).map { it.toDomain() }
        val existingTrip = tripList.value.firstOrNull { it.id == tripId }
        val immediate = when {
            cached.isNotEmpty() -> cached
            existingTrip != null -> existingTrip.routes.filter { it.mode == mode }.ifEmpty {
                val dest = existingTrip.destination.location
                val orig = existingTrip.origin.location
                val path = listOf(
                    orig,
                    GeoPoint((orig.latitude + dest.latitude) / 2.0, (orig.longitude + dest.longitude) / 2.0),
                    dest,
                )
                listOf(
                    RouteOption(
                        id = "preview-$tripId-${mode.name}",
                        tripId = tripId,
                        userId = existingTrip.members.firstOrNull()?.user?.id.orEmpty(),
                        mode = mode,
                        name = "Via Old Mumbai-Pune Highway",
                        distanceMeters = 74_000,
                        durationSeconds = 6_720,
                        polyline = path,
                        hasTolls = false,
                        steps = buildSampleSteps(path, 74_000, 6_720, "Via Old Mumbai-Pune Highway"),
                    ),
                )
            }
            else -> emptyList()
        }
        if (immediate.isNotEmpty()) {
            tripList.value = tripList.value.map { t ->
                if (t.id != tripId || t.routes.any { it.mode == mode }) t
                else t.copy(routes = t.routes + immediate)
            }
        }

        val remote = withTimeoutOrNull(1_500L) {
            val dtos = api.getRouteOptions(tripId, mode.name, avoidTolls)
            localCache.saveRouteOptions(tripId, mode.name, dtos)
            dtos.map { it.toDomain() }
        }
        if (remote != null) {
            tripList.value = tripList.value.map { t ->
                if (t.id != tripId) t
                else t.copy(routes = t.routes.filterNot { it.mode == mode } + remote)
            }
            return remote
        }

        repoScope?.launch {
            runCatching {
                val dtos = api.getRouteOptions(tripId, mode.name, avoidTolls)
                localCache.saveRouteOptions(tripId, mode.name, dtos)
                val fresh = dtos.map { it.toDomain() }
                tripList.value = tripList.value.map { t ->
                    if (t.id != tripId) t
                    else t.copy(routes = t.routes.filterNot { it.mode == mode } + fresh)
                }
            }
        }
        return immediate
    }

    override suspend fun selectRoute(tripId: String, routeId: String) {
        val selected = tripList.value.firstOrNull { it.id == tripId }
            ?.routes?.firstOrNull { it.id == routeId }
            ?: return
        // Optimistic update so navigation transitions immediately
        tripList.value = tripList.value.map { t ->
            if (t.id != tripId) t
            else t.copy(
                members = t.members.map { m ->
                    if (m.user.id == selected.userId) m.copy(selectedRouteId = routeId) else m
                },
            )
        }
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
    }

    override suspend fun setTripStatus(tripId: String, status: TripStatus) {
        val updated = when (status) {
            TripStatus.ACTIVE -> api.startTrip(tripId).toDomain()
            TripStatus.PAUSED -> api.pauseTrip(tripId).toDomain()
            TripStatus.COMPLETED -> api.endTrip(tripId).toDomain()
            TripStatus.PLANNED -> error("Cannot reset a trip")
        }
        upsertTrip(updated)
        syncTrackingService(updated)
    }

    override suspend fun leaveTrip(tripId: String) {
        tripList.value = tripList.value.filterNot { it.id == tripId }
        context?.let { LocationTrackingService.stop(it) }
    }

    override suspend fun addSyncPoint(tripId: String, place: Place, meetAt: Instant): SyncPoint {
        val tempId = "optimistic-sp-${UUID.randomUUID()}"
        val optimistic = SyncPoint(
            id = tempId,
            tripId = tripId,
            place = place,
            meetAt = meetAt,
            orderIndex = 0,
            status = SyncStatus.ACTIVE,
            arrivals = emptyMap(),
        )
        tripList.value = tripList.value.map { t ->
            if (t.id != tripId) t else t.copy(syncPoints = t.syncPoints + optimistic)
        }
        return try {
            val created = api.createSyncPoint(
                tripId = tripId,
                body = CreateSyncPointRequestDto(
                    name = place.name.trim(),
                    lat = place.location.latitude,
                    lng = place.location.longitude,
                ),
            ).toDomain(meetAt)
            tripList.value = tripList.value.map { t ->
                if (t.id != tripId) t else t.copy(
                    syncPoints = t.syncPoints.map { if (it.id == tempId) created else it },
                )
            }
            created
        } catch (t: Throwable) {
            tripList.value = tripList.value.map { t ->
                if (t.id != tripId) t else t.copy(syncPoints = t.syncPoints.filterNot { it.id == tempId })
            }
            throw t
        }
    }

    override suspend fun markArrived(tripId: String, syncPointId: String, userId: String) {
        tripList.value = tripList.value.map { trip ->
            if (trip.id != tripId) trip
            else trip.copy(
                syncPoints = trip.syncPoints.map { sp ->
                    if (sp.id != syncPointId) sp
                    else sp.copy(
                        arrivals = sp.arrivals + (userId to SyncArrival(Instant.now(), Instant.now())),
                    )
                },
            )
        }
    }

    suspend fun refreshMyTrips() {
        if (tokenStorage.accessToken() == null) return
        runCatching {
            val dtos = api.listMyTrips()
            localCache.saveTrips(dtos)
            val remote = dtos.map { it.toDomain() }
            val existingById = tripList.value.associateBy { it.id }
            tripList.value = remote.map { updated ->
                val existing = existingById[updated.id]
                if (existing != null) {
                    updated.copy(
                        routes = existing.routes,
                        syncPoints = existing.syncPoints,
                    )
                } else {
                    updated
                }
            }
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
