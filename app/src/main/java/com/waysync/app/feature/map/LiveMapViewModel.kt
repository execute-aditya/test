package com.waysync.app.feature.map

import androidx.lifecycle.ViewModel
import com.waysync.app.BuildConfig
import com.waysync.app.core.network.OutgoingLocationFrame
import com.waysync.app.core.network.PhotonPlaceSearch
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
)

@HiltViewModel
class LiveMapViewModel @Inject constructor(
    private val auth: AuthRepository,
    private val tripRepo: TripRepository,
    private val safetyRepo: SafetyRepository,
    private val tripSession: TripSession,
    private val navigationEngine: TurnByTurnNavigationEngine,
    private val photonSearch: PhotonPlaceSearch? = null,
) : ViewModel() {

    val sessionState: StateFlow<TripSessionState> = tripSession.state
    val navState: StateFlow<NavigationUiState> = navigationEngine.state

    private val alertDismissed = MutableStateFlow(false)
    private val focusedMemberId = MutableStateFlow<String?>(null)
    private val showOnlyMyRoute = MutableStateFlow(false)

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

    val uiState: StateFlow<LiveMapUiState> = combine(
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
        type = "location", lat = checkNotNull(lastPoint).latitude, lng = lastPoint.longitude,
        speed = lastSpeedKmh?.div(3.6f), bearing = lastBearingDeg, accuracy = accuracy,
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
