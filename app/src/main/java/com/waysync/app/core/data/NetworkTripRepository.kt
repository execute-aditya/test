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
                    originLat = origin.location.latitude,
                    originLng = origin.location.longitude,
                    originName = origin.name.trim().ifBlank { "Current Location" },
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

    override suspend fun recalculateRoute(
        tripId: String,
        mode: TravelMode,
        origin: GeoPoint,
    ): List<RouteOption> {
        val waypoints = tripList.value.firstOrNull { it.id == tripId }
            ?.syncPoints.orEmpty()
            .filter { it.status != SyncStatus.CLOSED }
            .sortedBy { it.orderIndex }
            .map { WaypointDto(it.place.location.latitude, it.place.location.longitude, it.place.name) }
        val dtos = api.postRouteOptions(
            tripId = tripId,
            body = RouteOptionsRequestDto(
                mode = mode.name,
                avoidTolls = false,
                originLat = origin.latitude,
                originLng = origin.longitude,
                waypoints = waypoints,
            ),
        )
        val routes = dtos.map { it.toDomain() }
        if (routes.isNotEmpty()) {
            tripList.value = tripList.value.map { t ->
                if (t.id != tripId) t
                else t.copy(routes = t.routes.filterNot { it.mode == mode } + routes)
            }
        }
        return routes
    }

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

            val originPt = tripList.value.firstOrNull { it.id == tripId }
                ?.origin?.location
                ?.takeIf { !(it.latitude == 0.0 && it.longitude == 0.0) }
            // Only the wait expires. Keep the original call alive for the final StateFlow update.
            val request = async {
                try {
                    api.getRouteOptions(
                        tripId = tripId,
                        mode = mode.name,
                        avoidTolls = load.avoidTolls,
                        originLat = originPt?.latitude,
                        originLng = originPt?.longitude,
                    )
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    emptyList()
                }
            }
            val remote = request.await()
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
                routeSummary = selected.name,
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
        if (updated.status != TripStatus.ACTIVE) stopLiveTrip()
    }

    override suspend fun leaveTrip(tripId: String) {
        tripList.value = tripList.value.filterNot { it.id == tripId }
        stopLiveTrip()
    }

    override suspend fun addSyncPoint(tripId: String, place: Place, meetAt: Instant): SyncPoint {
        val created = api.createSyncPoint(
            tripId,
            CreateSyncPointRequestDto(place.name.trim(), place.location.latitude, place.location.longitude),
        ).toDomain(meetAt)
        mergePoint(created)
        return created
    }

    private fun mergePoint(point: SyncPoint) {
        tripList.update { trips -> trips.map { trip ->
            if (trip.id != point.tripId) trip else trip.copy(
                syncPoints = (trip.syncPoints.filterNot { it.id == point.id } + point).sortedBy { it.orderIndex },
            )
        } }
    }

    override suspend fun clearSyncPoint(tripId: String, syncPointId: String) {
        tripList.update { trips ->
            trips.map { trip ->
                if (trip.id != tripId) trip
                else trip.copy(syncPoints = trip.syncPoints.map { sp ->
                    if (sp.id == syncPointId) sp.copy(status = SyncStatus.CLOSED) else sp
                })
            }
        }
        runCatching { api.deleteSyncPoint(syncPointId) }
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

    override suspend fun refreshMyTrips() {
        if (tokenStorage.accessToken() == null) return
        val userId = userFlow?.value?.id
        runCatching {
            val dtos = api.listMyTrips()
            if (userId != userFlow?.value?.id) return
            localCache.saveTrips(dtos)
            mergeTrips(dtos)
        }
    }

    override suspend fun refreshGroupTrips(groupId: String) {
        val userId = userFlow?.value?.id
        val dtos = api.listGroupTrips(groupId)
        if (userId == userFlow?.value?.id) mergeTrips(dtos)
    }

    override suspend fun refreshTrip(tripId: String) {
        val userId = userFlow?.value?.id
        val dto = api.getTrip(tripId)
        if (userId == userFlow?.value?.id) mergeTrips(listOf(dto))
    }

    override suspend fun fetchTripSummary(tripId: String) = api.getTripSummary(tripId)

    override fun startLiveTrip(trip: Trip, mode: TravelMode) {
        wsClient.connect(trip.id)
        context?.let { runCatching { LocationTrackingService.start(it, trip.id, trip.name, mode) } }
    }

    override fun stopLiveTrip() {
        wsClient.disconnect()
        context?.let { LocationTrackingService.stop(it) }
    }

    override fun sendLocation(tripId: String, userId: String, frame: OutgoingLocationFrame) {
        val update = LiveMemberUpdate(
            userId = userId,
            position = GeoPoint(frame.lat, frame.lng),
            speedKmh = frame.speedKmh?.toInt() ?: frame.speed?.let { (it * 3.6).toInt() },
            bearingDeg = frame.bearing,
            batteryPercent = frame.batteryPercent,
            isCharging = frame.isCharging ?: false,
            updatedAt = Instant.parse(frame.ts),
        )
        applyWsEvent(TripWsEvent.MemberLocation(tripId, update))
        wsClient.sendLocation(tripId, frame)
    }

    override suspend fun postLocation(tripId: String, frame: OutgoingLocationFrame) =
        api.postLocation(tripId, frame)

    private fun mergeTrips(dtos: List<TripDto>) {
        val remote = dtos.associate { it.id to it.toDomain() }
        val detailed = dtos.filter { it.syncPoints != null }.map { it.id }.toSet()
        tripList.update { old ->
            val byId = old.associateBy { it.id }
            remote.values.map { mergeTrip(byId[it.id], it, it.id in detailed) } + old.filterNot { it.id in remote }
        }
    }

    private fun upsertTrip(updated: Trip) {
        tripList.update { trips ->
            val old = trips.firstOrNull { it.id == updated.id }
            if (old == null) trips + updated else trips.map {
                if (it.id == updated.id) mergeTrip(it, updated, false) else it
            }
        }
    }

    private fun mergeTrip(old: Trip?, fresh: Trip, detailed: Boolean): Trip {
        if (old == null) return fresh
        if (old.status == TripStatus.COMPLETED && fresh.status != TripStatus.COMPLETED) return old
        val points = if (!detailed) old.syncPoints else fresh.syncPoints.map { point ->
            val prior = old.syncPoints.find { it.id == point.id } ?: return@map point
            point.copy(meetAt = prior.meetAt, arrivals = prior.arrivals + point.arrivals)
        }
        val members = fresh.members.map { member ->
            val prior = old.members.find { it.user.id == member.user.id } ?: return@map member
            if (member.updatedAt != null && (prior.updatedAt == null || member.updatedAt > prior.updatedAt)) member
            else member.copy(
                position = prior.position,
                speedKmh = prior.speedKmh,
                bearingDeg = prior.bearingDeg,
                batteryPercent = prior.batteryPercent,
                isCharging = prior.isCharging,
                updatedAt = prior.updatedAt,
            )
        }
        return fresh.copy(
            origin = old.origin, scheduledAt = old.scheduledAt, members = members, syncPoints = points,
            routes = (old.routes + fresh.routes).distinctBy { it.id },
        )
    }

    private fun applyLocations(tripId: String, updates: List<LiveMemberUpdate>) {
        val byUser = updates.associateBy { it.userId }
        tripList.update { trips -> trips.map { trip ->
            if (trip.id != tripId || trip.status != TripStatus.ACTIVE) trip
            else trip.copy(members = trip.members.map member@{ member ->
                val fix = byUser[member.user.id] ?: return@member member
                if (fix.updatedAt != null && member.updatedAt?.isAfter(fix.updatedAt) == true) return@member member
                member.copy(
                    position = fix.position ?: member.position,
                    speedKmh = fix.speedKmh ?: member.speedKmh,
                    bearingDeg = fix.bearingDeg ?: member.bearingDeg,
                    batteryPercent = fix.batteryPercent ?: member.batteryPercent,
                    isCharging = if (fix.batteryPercent != null) fix.isCharging else member.isCharging,
                    updatedAt = fix.updatedAt ?: member.updatedAt,
                    sharing = if (fix.state == "online") SharingState.SHARING else SharingState.OFF,
                )
            })
        } }
    }

    internal fun applyWsEvent(event: TripWsEvent) {
        when (event) {
            is TripWsEvent.SyncPointAdded -> mergePoint(event.point.toDomain())
            is TripWsEvent.Ended -> tripList.update { trips -> trips.map { trip ->
                if (trip.id != event.tripId) trip else trip.copy(
                    status = TripStatus.COMPLETED,
                    members = trip.members.map { it.copy(sharing = SharingState.OFF) },
                )
            } }
            is TripWsEvent.Snapshot -> applyLocations(event.tripId, event.members)
            is TripWsEvent.MemberLocation -> applyLocations(event.tripId, listOf(event.update))
            is TripWsEvent.MemberState -> {
                tripList.update { trips -> trips.map { trip ->
                    if (trip.id != event.tripId) trip
                    else trip.copy(members = trip.members.map { member ->
                        if (member.user.id != event.userId) member
                        else member.copy(
                            sharing = if (event.state == "online") SharingState.SHARING else SharingState.OFF,
                        )
                    })
                } }
            }
            is TripWsEvent.EtaUpdate -> {
                val etaInstant = Instant.now().plusSeconds(event.durationSeconds.toLong())
                tripList.update { trips -> trips.map { trip ->
                    if (trip.id != event.tripId) trip
                    else trip.copy(syncPoints = trip.syncPoints.map { sp ->
                        if (sp.id != event.syncPointId) sp
                        else {
                            val current = sp.arrivals[event.userId]
                            val updated = current?.copy(eta = etaInstant) ?: SyncArrival(eta = etaInstant)
                            sp.copy(arrivals = sp.arrivals + (event.userId to updated))
                        }
                    })
                } }
            }
            is TripWsEvent.SyncPointUpdate -> {
                val nextStatus = runCatching { SyncStatus.valueOf(event.status.uppercase()) }
                    .getOrDefault(SyncStatus.ACTIVE)
                val now = Instant.now()
                tripList.update { trips -> trips.map { trip ->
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
                } }
            }
            is TripWsEvent.SyncPointArrived -> {
                val now = Instant.now()
                tripList.update { trips -> trips.map { trip ->
                    if (trip.id != event.tripId) trip
                    else trip.copy(syncPoints = trip.syncPoints.map { sp ->
                        if (sp.id != event.syncPointId) sp
                        else sp.copy(
                            arrivals = sp.arrivals + event.arrivedUserIds.associateWith { uid ->
                                val prev = sp.arrivals[uid]
                                prev?.copy(arrivedAt = prev.arrivedAt ?: now) ?: SyncArrival(now, now)
                            },
                        )
                    })
                } }
            }
            is TripWsEvent.SyncPointRegrouped -> {
                val now = Instant.now()
                tripList.update { trips -> trips.map { trip ->
                    if (trip.id != event.tripId) trip
                    else trip.copy(syncPoints = trip.syncPoints.map { sp ->
                        if (sp.id != event.syncPointId) sp
                        else sp.copy(
                            status = SyncStatus.CLOSED,
                            arrivals = sp.arrivals + event.arrivedUserIds.associateWith { uid ->
                                val prev = sp.arrivals[uid]
                                prev?.copy(arrivedAt = prev.arrivedAt ?: now) ?: SyncArrival(now, now)
                            },
                        )
                    })
                } }
            }
            is TripWsEvent.SyncPointCleared -> {
                tripList.update { trips -> trips.map { trip ->
                    if (trip.id != event.tripId) trip
                    else trip.copy(syncPoints = trip.syncPoints.map { sp ->
                        if (sp.id == event.syncPointId) sp.copy(status = SyncStatus.CLOSED) else sp
                    })
                } }
            }
            is TripWsEvent.RouteUpdated -> Unit
            is TripWsEvent.Alert -> Unit
        }
    }
}
