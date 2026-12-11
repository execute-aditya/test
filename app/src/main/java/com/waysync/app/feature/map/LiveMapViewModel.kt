package com.waysync.app.feature.map

import androidx.lifecycle.ViewModel
import com.waysync.app.BuildConfig
import com.waysync.app.core.network.OutgoingLocationFrame
import com.waysync.app.core.network.PhotonPlaceSearch
import com.waysync.app.core.network.TripWebSocketClient
import com.waysync.app.core.network.TripWsEvent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.isActive
import androidx.lifecycle.viewModelScope
import com.waysync.app.core.data.AuthRepository
import com.waysync.app.core.data.SafetyRepository
import com.waysync.app.core.data.TripRepository
import com.waysync.app.core.location.TripSession
import com.waysync.app.core.location.TripSessionState
import com.waysync.app.core.model.*
import com.waysync.app.core.navigation.NavigationUiState
import com.waysync.app.core.navigation.TurnByTurnNavigationEngine
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Instant
import javax.inject.Inject
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class LiveMapUiState(
    val activeTrip: Trip? = null,
    val currentUserId: String = "",
    val joined: Boolean = false,
    val alertDismissed: Boolean = false,
    val focusedMemberId: String? = null,
    val showOnlyMyRoute: Boolean = false,
    val incomingSos: SosEvent? = null,
    val acknowledgedResponders: List<String> = emptyList(),
    val syncPointBanner: String? = null,
    val showSeparationPrompt6km: Boolean = false,
    val memberSyncDistances: List<Pair<String, Int>> = emptyList(),
    val arrivedNotification: String? = null,
    val regroupedSyncPoint: SyncPoint? = null,
    val routeUpdateBanner: String? = null,
    val availableRoutes: List<RouteOption> = emptyList(),
    val isLoadingRoutes: Boolean = false,
    val showTrafficOverlay: Boolean = true,
    val focusPoint: GeoPoint? = null,
)

private data class SyncOverlayState(
    val syncPointBanner: String? = null,
    val showSeparationPrompt6km: Boolean = false,
    val separationDismissed: Boolean = false,
    val arrivedNotification: String? = null,
    val regroupedSyncPointId: String? = null,
    val routeUpdateBanner: String? = null,
    val availableRoutes: List<RouteOption> = emptyList(),
    val isLoadingRoutes: Boolean = false,
    val showTrafficOverlay: Boolean = true,
    val focusPoint: GeoPoint? = null,
)

@HiltViewModel
class LiveMapViewModel @Inject constructor(
    private val auth: AuthRepository,
    private val tripRepo: TripRepository,
    private val safetyRepo: SafetyRepository,
    private val tripSession: TripSession,
    private val navigationEngine: TurnByTurnNavigationEngine,
    private val photonSearch: PhotonPlaceSearch? = null,
    private val wsClient: TripWebSocketClient? = null,
) : ViewModel() {

    constructor(
        auth: AuthRepository,
        tripRepo: TripRepository,
        safetyRepo: SafetyRepository,
        tripSession: TripSession,
        navigationEngine: TurnByTurnNavigationEngine,
        photonSearch: PhotonPlaceSearch? = null,
    ) : this(auth, tripRepo, safetyRepo, tripSession, navigationEngine, photonSearch, null)

    val sessionState: StateFlow<TripSessionState> = tripSession.state
    val navState: StateFlow<NavigationUiState> = navigationEngine.state

    private val alertDismissed = MutableStateFlow(false)
    private val focusedMemberId = MutableStateFlow<String?>(null)
    private val showOnlyMyRoute = MutableStateFlow(false)
    private val syncOverlay = MutableStateFlow(SyncOverlayState())
    private var separationStartedAtMs: Long? = null
    private var lastSyncSignature: String? = null

    private val _syncSearch = MutableStateFlow("")
    val syncSearch = _syncSearch.asStateFlow()

    private val selectedId = MutableStateFlow<String?>(null)
    private val joinedId = MutableStateFlow<String?>(null)
    private var liveJob: Job? = null
    private val completed = Channel<String>(Channel.BUFFERED)
    val completedTrips = completed.receiveAsFlow()
    val error = MutableStateFlow<String?>(null)

    fun selectTrip(id: String?) {
        if (id != null && id != selectedId.value) {
            stopSession()
            selectedId.value = id
        }
    }

    private val baseUiState: StateFlow<LiveMapUiState> = combine(
        auth.currentUser,
        tripRepo.trips,
        safetyRepo.sosEvents,
        alertDismissed,
        focusedMemberId,
        showOnlyMyRoute,
        selectedId,
        joinedId,
    ) { values ->
        val user = values[0] as User?
        @Suppress("UNCHECKED_CAST")
        val trips = values[1] as List<Trip>
        @Suppress("UNCHECKED_CAST")
        val sosList = values[2] as List<SosEvent>
        val dismissed = values[3] as Boolean
        val focused = values[4] as String?
        val mineOnly = values[5] as Boolean

        val selected = values[6] as String?
        val active = if (selected != null) {
            trips.firstOrNull { it.id == selected && it.status in listOf(TripStatus.ACTIVE, TripStatus.PAUSED) }
        } else trips.firstOrNull { it.status == TripStatus.ACTIVE } ?: trips.firstOrNull { it.status == TripStatus.PAUSED }
        val userId = user?.id.orEmpty()
        val incoming = sosList.firstOrNull {
            it.tripId == active?.id && it.userId != userId && it.status != SosStatus.RESOLVED
        }
        val myAckedSos = sosList.firstOrNull {
            it.tripId == active?.id && it.userId == userId && it.status == SosStatus.ACKNOWLEDGED
        }
        val ackedResponders = myAckedSos?.responders?.takeIf { it.isNotEmpty() }
            ?: listOfNotNull(myAckedSos?.responderName?.takeIf(String::isNotBlank))

        LiveMapUiState(
            joined = active != null && active.id == values[7],
            activeTrip = active,
            currentUserId = userId,
            alertDismissed = dismissed,
            focusedMemberId = focused,
            showOnlyMyRoute = mineOnly,
            incomingSos = incoming,
            acknowledgedResponders = ackedResponders,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LiveMapUiState())

    val uiState: StateFlow<LiveMapUiState> = combine(baseUiState, syncOverlay) { base, overlay ->
        val trip = base.activeTrip
        val activeSp = trip?.syncPoints?.firstOrNull { it.status == SyncStatus.ACTIVE }
            ?: trip?.syncPoints?.firstOrNull { it.status == SyncStatus.UPCOMING }
        val distances = if (trip != null && activeSp != null) {
            trip.members.mapNotNull { m ->
                val pos = m.position ?: return@mapNotNull null
                val distM = com.waysync.app.core.navigation.NavigationMath.distanceMeters(pos, activeSp.place.location).toInt()
                m.user.name to distM
            }
        } else emptyList()
        val allWithin100m = trip != null && activeSp != null &&
            trip.members.isNotEmpty() &&
            trip.members.all { m ->
                val arrived = m.user.id in activeSp.arrivals
                val within = m.position?.let {
                    com.waysync.app.core.navigation.NavigationMath.distanceMeters(it, activeSp.place.location) <= 100.0
                } == true
                arrived || within
            }
        val regrouped = if (allWithin100m || (activeSp != null && overlay.regroupedSyncPointId == activeSp.id)) {
            activeSp
        } else null
        base.copy(
            syncPointBanner = overlay.syncPointBanner,
            showSeparationPrompt6km = overlay.showSeparationPrompt6km && !overlay.separationDismissed,
            memberSyncDistances = distances,
            arrivedNotification = overlay.arrivedNotification,
            regroupedSyncPoint = regrouped,
            routeUpdateBanner = overlay.routeUpdateBanner,
            availableRoutes = overlay.availableRoutes,
            isLoadingRoutes = overlay.isLoadingRoutes,
            showTrafficOverlay = overlay.showTrafficOverlay,
            focusPoint = overlay.focusPoint,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LiveMapUiState())

    val trips: StateFlow<List<Trip>> = tripRepo.trips

    val incomingSosId = uiState.map {
        val sos = it.incomingSos
        if (it.joined && sos != null && sos.status == SosStatus.SENT) sos.id else null
    }.distinctUntilChanged()

    init {
        viewModelScope.launch {
            tripSession.locationFlow.collect { fix ->
                val id = joinedId.value ?: return@collect
                val user = auth.currentUser.value ?: return@collect
                if (fix.activeTripId != id) return@collect
                val point = fix.lastPoint ?: return@collect
                navigationEngine.onLocationUpdate(point, fix.lastBearingDeg)
                tripRepo.sendLocation(id, user.id, fix.frame())
            }
        }
        viewModelScope.launch {
            combine(selectedId, trips, auth.currentUser) { id, list, user ->
                Triple(id, list.firstOrNull { it.id == id }?.status, user?.id)
            }.distinctUntilChanged().collect { (id, status, user) ->
                if (id == null) return@collect
                if (user == null || status == TripStatus.COMPLETED) {
                    stopSession()
                    selectedId.value = null
                    if (user != null) completed.send(id)
                } else if (status == TripStatus.PAUSED) stopSession()
            }
        }
        viewModelScope.launch {
            wsClient?.events?.collect { event ->
                val activeId = selectedId.value ?: return@collect
                when (event) {
                    is TripWsEvent.SyncPointAdded -> if (event.tripId == activeId) {
                        val author = event.userName?.takeIf(String::isNotBlank) ?: "A member"
                        syncOverlay.value = syncOverlay.value.copy(
                            syncPointBanner = "$author pinned a Sync Point: ${event.point.name}",
                        )
                    }
                    is TripWsEvent.SyncPointArrived -> if (event.tripId == activeId) {
                        val member = event.userName?.takeIf(String::isNotBlank) ?: "A member"
                        syncOverlay.value = syncOverlay.value.copy(
                            arrivedNotification = "$member arrived at ${event.syncPointName}",
                        )
                    }
                    is TripWsEvent.SyncPointRegrouped -> if (event.tripId == activeId) {
                        syncOverlay.value = syncOverlay.value.copy(
                            arrivedNotification = "Everyone has regrouped at ${event.syncPointName}!",
                            regroupedSyncPointId = event.syncPointId,
                        )
                    }
                    is TripWsEvent.SyncPointCleared -> if (event.tripId == activeId) {
                        syncOverlay.value = syncOverlay.value.copy(
                            regroupedSyncPointId = null,
                            arrivedNotification = null,
                        )
                    }
                    is TripWsEvent.RouteUpdated -> if (event.tripId == activeId && event.userId != auth.currentUser.value?.id) {
                        val who = event.userName?.takeIf(String::isNotBlank) ?: "A member"
                        syncOverlay.value = syncOverlay.value.copy(
                            routeUpdateBanner = "$who changed route: ${event.routeSummary} (${event.etaMinutes} min)",
                        )
                    }
                    else -> Unit
                }
            }
        }
        viewModelScope.launch {
            trips.collect { list ->
                val activeId = selectedId.value ?: return@collect
                val trip = list.firstOrNull { it.id == activeId && it.status == TripStatus.ACTIVE } ?: return@collect
                val sig = trip.syncPoints
                    .filter { it.status != SyncStatus.CLOSED }
                    .sortedBy { it.orderIndex }
                    .joinToString(";") { "${it.id}:${it.place.location.latitude},${it.place.location.longitude}" }
                if (lastSyncSignature == null) {
                    lastSyncSignature = sig
                } else if (lastSyncSignature != sig) {
                    lastSyncSignature = sig
                    recalculateThroughSyncPoints(trip)
                }

                // 6 km separation check sustained for >= 15 seconds
                val positions = trip.members.mapNotNull { it.position }
                val maxSpreadKm = if (positions.size >= 2) {
                    var best = 0.0
                    for (i in positions.indices) {
                        for (j in i + 1 until positions.size) {
                            best = maxOf(best, positions[i].distanceKmTo(positions[j]))
                        }
                    }
                    best
                } else 0.0
                val nowMs = System.currentTimeMillis()
                if (maxSpreadKm > 6.0) {
                    val started = separationStartedAtMs ?: nowMs.also { separationStartedAtMs = it }
                    if (nowMs - started >= 15_000L && !syncOverlay.value.showSeparationPrompt6km) {
                        syncOverlay.value = syncOverlay.value.copy(showSeparationPrompt6km = true)
                    }
                } else {
                    separationStartedAtMs = null
                    if (syncOverlay.value.showSeparationPrompt6km || syncOverlay.value.separationDismissed) {
                        syncOverlay.value = syncOverlay.value.copy(
                            showSeparationPrompt6km = false,
                            separationDismissed = false,
                        )
                    }
                }
            }
        }
        viewModelScope.launch {
            combine(navState, safetyRepo.sosEvents, uiState) { nav, sosList, ui ->
                Triple(nav.sosNavigationTargetName, sosList, ui)
            }.collect { (targetName, sosList, ui) ->
                val activeTrip = ui.activeTrip
                if (targetName != null && activeTrip != null) {
                    val anyActive = sosList.any { it.tripId == activeTrip.id && it.status != SosStatus.RESOLVED }
                    if (!anyActive) {
                        navigationEngine.clearSosAndResumeTrip(activeTrip, ui.currentUserId)
                    }
                }
            }
        }
    }

    private fun TripSessionState.frame() = OutgoingLocationFrame(
        type = "location",
        lat = checkNotNull(lastPoint).latitude,
        lng = lastPoint.longitude,
        speed = lastSpeedKmh?.div(3.6f),
        speedKmh = lastSpeedKmh?.toFloat(),
        bearing = lastBearingDeg,
        accuracy = accuracy,
        batteryPercent = batteryPercent,
        isCharging = isCharging,
        recordedAt = lastUpdatedAt?.toString(),
        ts = checkNotNull(lastUpdatedAt).toString(),
    )

    private suspend fun poll(action: suspend () -> Unit) {
        while (currentCoroutineContext().isActive) {
            try {
                action()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Keep the last snapshot until the next refresh.
            }
            delay(4_000)
        }
    }

    // Navigation calls this from the resumed map entry only. The live session survives sheets.
    suspend fun monitorMap(tripId: String?) {
        if (tripId == null) {
            poll { tripRepo.refreshMyTrips() }
            return
        }
        selectTrip(tripId)
        poll {
            val trip = trips.value.find { it.id == tripId } ?: return@poll
            if (trip.status == TripStatus.ACTIVE && joinedId.value != tripId) {
                val user = auth.currentUser.value ?: return@poll
                val mode = trip.members.find { it.user.id == user.id }?.mode ?: user.defaultMode
                try {
                    tripRepo.joinTrip(tripId, mode)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    error.value = "Could not join the trip. Retrying…"
                    tripRepo.refreshTrip(tripId)
                    return@poll
                }
                if (selectedId.value != tripId || auth.currentUser.value?.id != user.id) return@poll
                val joined = trips.value.find { it.id == tripId && it.status == TripStatus.ACTIVE } ?: return@poll
                joinedId.value = tripId
                error.value = null
                tripSession.start(tripId, joined.name, mode)
                tripRepo.startLiveTrip(joined, mode)
                liveJob = viewModelScope.launch {
                    launch { poll { safetyRepo.refreshAlerts(tripId) } }
                    launch {
                        delay(4_000)
                        poll {
                            val fix = sessionState.value
                            if (fix.activeTripId == tripId && fix.lastPoint != null) {
                                tripRepo.postLocation(tripId, fix.frame())
                            }
                        }
                    }
                }
            }
            tripRepo.refreshTrip(tripId)
        }
    }

    fun permissionGranted() {
        val trip = trips.value.find { it.id == joinedId.value && it.status == TripStatus.ACTIVE } ?: return
        tripRepo.startLiveTrip(trip, sessionState.value.mode)
    }

    private fun stopSession() {
        joinedId.value = null
        liveJob?.cancel()
        liveJob = null
        navigationEngine.stopNavigation()
        tripSession.stop()
        tripRepo.stopLiveTrip()
    }

    override fun onCleared() = stopSession()

    fun dismissAlert() {
        alertDismissed.value = true
    }

    fun focusMemberRoute(memberId: String?) {
        focusedMemberId.value = memberId
    }

    fun toggleLayers() {
        showOnlyMyRoute.value = !showOnlyMyRoute.value
    }

    fun recenter() {
        focusedMemberId.value = null
        showOnlyMyRoute.value = false
    }

    fun startNavigation(trip: Trip, targetOverride: Place? = null) {
        val userId = uiState.value.currentUserId
        navigationEngine.startNavigation(trip, userId, targetOverride)
        if (targetOverride == null && trip.origin.name.equals("Current Location", ignoreCase = true)) {
            val live = tripSession.state.value.lastPoint
            val routeStart = navigationEngine.state.value.activeRoute?.polyline?.firstOrNull()
            if (live != null && routeStart != null &&
                com.waysync.app.core.navigation.NavigationMath.distanceMeters(routeStart, live) > 80.0
            ) {
                val mode = trip.members.firstOrNull { it.user.id == userId }?.mode ?: TravelMode.MOTORCYCLE
                viewModelScope.launch {
                    val fresh = runCatching { tripRepo.recalculateRoute(trip.id, mode, live) }.getOrNull().orEmpty()
                    if (fresh.isNotEmpty()) {
                        val updatedTrip = trip.copy(
                            origin = trip.origin.copy(location = live),
                            routes = trip.routes.filterNot { it.mode == mode } + fresh,
                        )
                        navigationEngine.startNavigation(updatedTrip, userId, targetOverride = null)
                    }
                }
            }
        }
    }

    fun stopNavigation() {
        navigationEngine.stopNavigation()
    }

    fun toggleNavMute() {
        navigationEngine.toggleMute()
    }

    fun toggleSimulation(trip: Trip) {
        if (!BuildConfig.DEBUG || joinedId.value != trip.id) return
        if (!navigationEngine.state.value.isNavigating) {
            navigationEngine.startNavigation(trip, uiState.value.currentUserId)
        }
        navigationEngine.toggleSimulation()
    }

    fun clearSosAndResumeTrip(trip: Trip) {
        navigationEngine.clearSosAndResumeTrip(trip, uiState.value.currentUserId)
    }

    fun pauseOrResume(trip: Trip) {
        viewModelScope.launch {
            val next = if (trip.status == TripStatus.ACTIVE) TripStatus.PAUSED else TripStatus.ACTIVE
            runCatching { tripRepo.setTripStatus(trip.id, next) }
        }
    }

    fun endTrip(tripId: String) {
        viewModelScope.launch {
            runCatching { tripRepo.setTripStatus(tripId, TripStatus.COMPLETED) }
                .onFailure { error.value = "Unable to end trip. Check your connection or trip role." }
        }
    }

    private val _syncPlaceSuggestions = MutableStateFlow<List<Place>>(emptyList())
    val syncPlaceSuggestions: StateFlow<List<Place>> = _syncPlaceSuggestions.asStateFlow()
    private var syncSearchJob: Job? = null

    fun searchSyncPlaces(query: String) {
        syncSearchJob?.cancel()
        if (query.trim().length < 3 || photonSearch == null) {
            _syncPlaceSuggestions.value = emptyList()
            return
        }
        syncSearchJob = viewModelScope.launch {
            delay(250)
            _syncPlaceSuggestions.value = photonSearch.search(query, tripSession.state.value.lastPoint)
        }
    }

    fun clearSyncPlaceSuggestions() {
        syncSearchJob?.cancel()
        _syncPlaceSuggestions.value = emptyList()
    }

    fun addSyncPoint(tripId: String, name: String, location: GeoPoint, onAdded: () -> Unit) {
        if (name.isBlank()) return
        viewModelScope.launch {
            runCatching {
                tripRepo.addSyncPoint(tripId, Place(name.trim(), location), Instant.now().plusSeconds(15 * 60))
            }.onSuccess { onAdded() }.onFailure { error.value = "Could not add sync point. Check your connection or trip role." }
        }
    }

    fun markArrived(tripId: String, syncPointId: String, userId: String) {
        viewModelScope.launch {
            runCatching { tripRepo.markArrived(tripId, syncPointId, userId) }
        }
    }

    fun dismissSyncBanner() {
        syncOverlay.value = syncOverlay.value.copy(syncPointBanner = null, arrivedNotification = null, routeUpdateBanner = null)
    }

    fun toggleTrafficOverlay() {
        syncOverlay.value = syncOverlay.value.copy(showTrafficOverlay = !syncOverlay.value.showTrafficOverlay)
    }

    fun focusOnPoint(point: GeoPoint?) {
        syncOverlay.value = syncOverlay.value.copy(focusPoint = point)
    }

    fun loadMidTripRoutes(trip: Trip) {
        val userId = auth.currentUser.value?.id.orEmpty()
        val live = tripSession.state.value.lastPoint
            ?: trip.members.firstOrNull { it.user.id == userId }?.position
            ?: trip.origin.location.takeIf { !(it.latitude == 0.0 && it.longitude == 0.0) }
            ?: return
        val mode = trip.members.firstOrNull { it.user.id == userId }?.mode ?: TravelMode.MOTORCYCLE
        syncOverlay.value = syncOverlay.value.copy(isLoadingRoutes = true)
        viewModelScope.launch {
            val fresh = runCatching { tripRepo.recalculateRoute(trip.id, mode, live) }.getOrNull().orEmpty()
            syncOverlay.value = syncOverlay.value.copy(
                availableRoutes = fresh.ifEmpty { trip.routes },
                isLoadingRoutes = false,
            )
        }
    }

    fun switchRouteMidTrip(trip: Trip, route: RouteOption) {
        val userId = auth.currentUser.value?.id.orEmpty()
        viewModelScope.launch {
            runCatching { tripRepo.selectRoute(trip.id, route.id) }
            val updatedTrip = trip.copy(
                routes = (listOf(route) + trip.routes.filterNot { it.id == route.id }),
                members = trip.members.map { m ->
                    if (m.user.id == userId) m.copy(selectedRouteId = route.id) else m
                },
            )
            navigationEngine.startNavigation(updatedTrip, userId, targetOverride = null)
            syncOverlay.value = syncOverlay.value.copy(
                routeUpdateBanner = "Route updated: ${route.name}",
                availableRoutes = emptyList(),
            )
        }
    }

    fun dismissSeparation6km() {
        syncOverlay.value = syncOverlay.value.copy(separationDismissed = true, showSeparationPrompt6km = false)
    }

    fun pinSyncPointAhead(trip: Trip) {
        val userId = auth.currentUser.value?.id.orEmpty()
        val live = tripSession.state.value.lastPoint
            ?: trip.members.firstOrNull { it.user.id == userId }?.position
            ?: trip.origin.location
        val poly = trip.routes.firstOrNull()?.polyline.orEmpty()
        val aheadPoint = if (poly.size >= 2) {
            poly.firstOrNull { live.distanceKmTo(it) >= 3.0 } ?: poly[poly.size / 2]
        } else {
            GeoPoint(
                (live.latitude + trip.destination.location.latitude) / 2.0,
                (live.longitude + trip.destination.location.longitude) / 2.0,
            )
        }
        dismissSeparation6km()
        addSyncPoint(trip.id, "Regroup Ahead", aheadPoint) {}
    }

    fun resumeTripFromSyncPoint(trip: Trip, syncPointId: String) {
        viewModelScope.launch {
            runCatching { tripRepo.clearSyncPoint(trip.id, syncPointId) }
            syncOverlay.value = syncOverlay.value.copy(regroupedSyncPointId = null, arrivedNotification = null)
            recalculateThroughSyncPoints(trip)
        }
    }

    private fun recalculateThroughSyncPoints(trip: Trip) {
        val userId = auth.currentUser.value?.id.orEmpty()
        val live = tripSession.state.value.lastPoint
            ?: trip.members.firstOrNull { it.user.id == userId }?.position
            ?: trip.origin.location.takeIf { !(it.latitude == 0.0 && it.longitude == 0.0) }
            ?: return
        val mode = trip.members.firstOrNull { it.user.id == userId }?.mode ?: TravelMode.MOTORCYCLE
        viewModelScope.launch {
            val fresh = runCatching { tripRepo.recalculateRoute(trip.id, mode, live) }.getOrNull().orEmpty()
            if (fresh.isNotEmpty() && navigationEngine.state.value.isNavigating) {
                val updatedTrip = trip.copy(
                    origin = trip.origin.copy(location = live),
                    routes = trip.routes.filterNot { it.mode == mode } + fresh,
                )
                navigationEngine.startNavigation(updatedTrip, userId, targetOverride = null)
            }
        }
    }
}

fun GeoPoint.distanceKmTo(other: GeoPoint): Double {
    val earthRadiusKm = 6371.0
    val dLat = Math.toRadians(other.latitude - latitude)
    val dLon = Math.toRadians(other.longitude - longitude)
    val a = sin(dLat / 2).pow(2) +
        cos(Math.toRadians(latitude)) * cos(Math.toRadians(other.latitude)) * sin(dLon / 2).pow(2)
    val c = 2 * atan2(sqrt(a), sqrt(1 - a))
    return earthRadiusKm * c
}
