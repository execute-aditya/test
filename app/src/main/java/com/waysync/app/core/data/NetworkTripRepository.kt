package com.waysync.app.core.data

import android.content.Context
import com.waysync.app.core.location.LocationTrackingService
import com.waysync.app.core.location.SamplingPolicy
import com.waysync.app.core.model.*
import com.waysync.app.core.network.*
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Network-backed [TripRepository] for Phase 2 Slice 2B.
 * Coordinates REST trip lifecycle, [TripWebSocketClient] live member updates,
 * and [LocationTrackingService] foreground tracking.
 */
class NetworkTripRepository(
    private val context: Context?,
    private val api: WaySyncApi,
    private val tokenStorage: TokenStorage,
    private val wsClient: TripWebSocketClient,
    private val fallback: FakeWaySyncRepository,
    scope: CoroutineScope? = null,
    private val userFlow: StateFlow<User?>? = null,
    private val localCache: WaySyncLocalCache = InMemoryLocalCache(),
) : TripRepository {

    private val routeScope = scope ?: CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val routeLoads = mutableMapOf<RouteKey, RouteLoad>()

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
            tripList.update { trips ->
                if (trips.any { it.id == tempId }) trips.map { if (it.id == tempId) created else it }
                else trips.filterNot { it.id == created.id } + created
            }
            startRouteLoad(created.id, mode, avoidTolls = false)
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
    ): List<RouteOption> = startRouteLoad(tripId, mode, avoidTolls).initial.await()

    private fun startRouteLoad(tripId: String, mode: TravelMode, avoidTolls: Boolean): RouteLoad {
        val trip = tripList.value.firstOrNull { it.id == tripId }
        val userId = userFlow?.value?.id ?: trip?.members?.firstOrNull()?.user?.id.orEmpty()
        val key = RouteKey(tripId, userId, mode)
        return synchronized(routeLoads) {
            val existing = routeLoads[key]
            if (existing != null && existing.avoidTolls == avoidTolls) {
                existing
            } else {
                RouteLoad(avoidTolls).also { next ->
                    routeLoads[key] = next
                    routeScope.launch { fetchRoutes(key, next) }.invokeOnCompletion { error ->
                        synchronized(routeLoads) { routeLoads.remove(key, next) }
                        if (error != null) next.initial.completeExceptionally(error)
                        else next.initial.complete(emptyList())
                    }
                }
            }
        }
    }

    private data class RouteKey(val tripId: String, val userId: String, val mode: TravelMode)
    private class RouteLoad(val avoidTolls: Boolean) {
        val initial = CompletableDeferred<List<RouteOption>>()
    }

    private suspend fun fetchRoutes(key: RouteKey, load: RouteLoad) {
        val (tripId, userId, mode) = key
        val cacheKey = "$userId:${mode.name}:${load.avoidTolls}"
        coroutineScope {
            val cached = localCache.loadRouteOptions(tripId, cacheKey).map { it.toDomain() }
            if (cached.isNotEmpty()) publishRoutes(key, load, cached)

            // Only the wait expires. Keep the original call alive for the final StateFlow update.
            val request = async {
                try {
                    api.getRouteOptions(tripId, mode.name, load.avoidTolls)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    emptyList()
                }
            }
            val early = withTimeoutOrNull(1_500L) { request.await() }
            if (early.isNullOrEmpty() && cached.isEmpty()) {
                val trip = tripList.value.firstOrNull { it.id == tripId }
                val local = trip?.routes.orEmpty().filter {
                    it.userId == userId && it.mode == mode && (!load.avoidTolls || !it.hasTolls)
                }
                publishRoutes(key, load, local.ifEmpty { trip?.let { listOf(it.preview(key)) }.orEmpty() })
            }
            val remote = early ?: request.await()
            if (remote.isNotEmpty() && (userFlow == null || userFlow.value?.id == userId)) {
                localCache.saveRouteOptions(tripId, cacheKey, remote)
                publishRoutes(key, load, remote.map { it.toDomain() })
            }
        }
    }

    private fun publishRoutes(key: RouteKey, load: RouteLoad, options: List<RouteOption>) {
        synchronized(routeLoads) {
            if (routeLoads[key] === load && (userFlow == null || userFlow.value?.id == key.userId)) {
                tripList.update { trips ->
                    trips.map { trip ->
                        if (trip.id != key.tripId) trip
                        else trip.copy(routes = trip.routes.filterNot {
                            it.mode == key.mode && it.userId == key.userId
                        } + options)
                    }
                }
            }
        }
        load.initial.complete(options)
    }

    private fun Trip.preview(key: RouteKey): RouteOption {
        val meters = SamplingPolicy.distanceMeters(origin.location, destination.location).toInt()
        val metersPerSecond = when (key.mode) {
            TravelMode.WALKING -> 1.4
            TravelMode.BICYCLE -> 4.5
            TravelMode.CAR, TravelMode.MOTORCYCLE -> 12.0
        }
        return RouteOption(
            id = "preview-$id-${key.mode.name}",
            tripId = id,
            userId = key.userId,
            mode = key.mode,
            name = "Estimate to ${destination.name}",
            distanceMeters = meters,
            durationSeconds = (meters / metersPerSecond).toInt(),
            polyline = listOf(origin.location, destination.location),
            isEstimate = true,
        )
    }

    override suspend fun selectRoute(tripId: String, routeId: String) {
        val selected = tripList.value.firstOrNull { it.id == tripId }
            ?.routes?.firstOrNull { it.id == routeId }
            ?: error("Route options have changed")
        require(!selected.isEstimate) { "Waiting for a navigable route" }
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
