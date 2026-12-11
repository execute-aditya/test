package com.waysync.app.feature.trips

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.waysync.app.core.data.AuthRepository
import com.waysync.app.core.data.GroupRepository
import com.waysync.app.core.data.TripRepository
import com.waysync.app.core.location.CurrentLocationHelper
import com.waysync.app.core.location.TripSession
import com.waysync.app.core.model.*
import com.waysync.app.core.network.PhotonPlaceSearch
import com.waysync.app.core.network.TripSummaryDto
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Instant
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface SummaryState {
    data object Loading : SummaryState
    data object Failed : SummaryState
    data class Ready(val data: TripSummaryDto, val local: Trip?) : SummaryState
}

data class NewTripUiState(
    val groupId: String = "",
    val tripName: String = "",
    val originName: String = "Current Location",
    val originLocation: GeoPoint? = null,
    val isAcquiringGps: Boolean = false,
    val destinationName: String = "",
    val destinationLocation: GeoPoint? = null,
    val originSuggestions: List<Place> = emptyList(),
    val placeSuggestions: List<Place> = emptyList(),
    val activityLabel: String = "Motorcycle ride",
    val mode: TravelMode = TravelMode.MOTORCYCLE,
    val scheduledAt: Instant = Instant.now().plusSeconds(86400),
    val error: String? = null,
)

enum class HistoryFilter { ALL, THIS_MONTH, GROUP }

@HiltViewModel
class TripsViewModel @Inject constructor(
    private val auth: AuthRepository,
    private val groupRepo: GroupRepository,
    private val tripRepo: TripRepository,
    private val tripSession: TripSession,
    private val photonSearch: PhotonPlaceSearch? = null,
    private val locationHelper: CurrentLocationHelper? = null,
) : ViewModel() {

    private var originSearchJob: Job? = null
    private var searchJob: Job? = null

    private val summaryState = MutableStateFlow<SummaryState>(SummaryState.Loading)
    val summary = summaryState.asStateFlow()

    fun loadSummary(tripId: String) {
        summaryState.value = SummaryState.Loading
        viewModelScope.launch {
            val data = runCatching { tripRepo.fetchTripSummary(tripId) }.getOrNull()
            summaryState.value = if (data == null || data.tripId != tripId) SummaryState.Failed
            else SummaryState.Ready(data, trips.value.find { it.id == tripId })
        }
    }

    private val draft = MutableStateFlow(NewTripUiState())
    val newTripState = draft.asStateFlow()

    val trips: StateFlow<List<Trip>> = tripRepo.trips
    val groups: StateFlow<List<Group>> = groupRepo.groups
    val currentUserId: String get() = auth.currentUser.value?.id.orEmpty()

    private val routeReady = Channel<String>(Channel.BUFFERED)
    val navigateToRoutes = routeReady.receiveAsFlow()

    fun initNewTrip(groupId: String?) {
        val defaultGroup = groupId?.takeIf { id -> groupRepo.groups.value.any { it.id == id } }
            ?: groupRepo.groups.value.firstOrNull()?.id.orEmpty()
        val defaultMode = auth.currentUser.value?.defaultMode ?: TravelMode.MOTORCYCLE
        val liveOrigin = tripSession.state.value.lastPoint
        draft.value = NewTripUiState(
            groupId = defaultGroup,
            originName = "Current Location",
            originLocation = liveOrigin,
            isAcquiringGps = liveOrigin == null && locationHelper != null,
            mode = defaultMode,
            scheduledAt = Instant.now().plusSeconds(86400),
        )
        if (liveOrigin == null && locationHelper != null) {
            viewModelScope.launch {
                val pt = locationHelper.fetchCurrentPoint()
                draft.update { cur ->
                    cur.copy(
                        isAcquiringGps = false,
                        originLocation = if (cur.originName == "Current Location" && cur.originLocation == null) pt else cur.originLocation,
                    )
                }
            }
        }
    }

    fun selectGroup(groupId: String) = draft.update { it.copy(groupId = groupId, error = null) }
    fun setTripName(name: String) = draft.update { it.copy(tripName = name, error = null) }

    fun setOrigin(name: String, point: GeoPoint? = null) {
        draft.update { it.copy(originName = name, originLocation = point, error = null) }
        if (point == null && name.trim().length >= 3 && name != "Current Location" && photonSearch != null) {
            originSearchJob?.cancel()
            originSearchJob = viewModelScope.launch {
                delay(350)
                val bias = tripSession.state.value.lastPoint
                val results = photonSearch.search(name, bias)
                draft.update { it.copy(originSuggestions = results) }
            }
        } else {
            draft.update { it.copy(originSuggestions = emptyList()) }
        }
    }

    fun selectOriginSuggestion(place: Place) {
        originSearchJob?.cancel()
        draft.update {
            it.copy(
                originName = place.name,
                originLocation = place.location,
                originSuggestions = emptyList(),
                error = null,
            )
        }
    }

    fun useCurrentLocationForOrigin() {
        originSearchJob?.cancel()
        val live = tripSession.state.value.lastPoint
        draft.update { it.copy(originName = "Current Location", originLocation = live, originSuggestions = emptyList(), error = null) }
        if (live == null && locationHelper != null) {
            viewModelScope.launch {
                val pt = locationHelper.fetchCurrentPoint() ?: return@launch
                draft.update { it.copy(originLocation = pt) }
            }
        }
    }

    fun setDestination(name: String, point: GeoPoint? = null) {
        val clearedPoint = point ?: if (name != draft.value.destinationName) null else draft.value.destinationLocation
        draft.update { it.copy(destinationName = name, destinationLocation = clearedPoint, error = null) }
        if (point == null && name.trim().length >= 3 && photonSearch != null) {
            searchJob?.cancel()
            searchJob = viewModelScope.launch {
                delay(350)
                val bias = tripSession.state.value.lastPoint ?: draft.value.originLocation
                val results = photonSearch.search(name, bias)
                draft.update { it.copy(placeSuggestions = results) }
            }
        } else {
            draft.update { it.copy(placeSuggestions = emptyList()) }
        }
    }

    fun selectPlaceSuggestion(place: Place) {
        searchJob?.cancel()
        draft.update {
            it.copy(
                destinationName = place.name,
                destinationLocation = place.location,
                placeSuggestions = emptyList(),
                error = null,
            )
        }
    }

    fun setActivity(label: String) = draft.update { it.copy(activityLabel = label) }
    fun setMode(mode: TravelMode) = draft.update { it.copy(mode = mode) }
    fun setStartTime(instant: Instant) = draft.update { it.copy(scheduledAt = instant) }

    fun createTripAndOpenRoutes() {
        val current = draft.value
        val gId = current.groupId.ifBlank { groupRepo.groups.value.firstOrNull()?.id.orEmpty() }
        if (gId.isBlank()) {
            draft.update { it.copy(error = "Create or join a group first.") }
            return
        }
        if (current.tripName.isBlank()) {
            draft.update { it.copy(error = "Enter a trip name.") }
            return
        }
        if (current.destinationName.isBlank()) {
            draft.update { it.copy(error = "Enter a destination.") }
            return
        }
        viewModelScope.launch {
            val resolvedOrigin = when {
                current.originName == "Current Location" -> {
                    draft.update { it.copy(isAcquiringGps = true, error = null) }
                    val fresh = locationHelper?.fetchCurrentPoint() ?: tripSession.state.value.lastPoint ?: current.originLocation
                    draft.update { it.copy(isAcquiringGps = false, originLocation = fresh ?: it.originLocation) }
                    fresh
                }
                current.originLocation != null -> current.originLocation
                else -> photonSearch?.search(current.originName)?.firstOrNull()?.location
            }
            if (resolvedOrigin == null) {
                draft.update { it.copy(error = "Waiting for GPS fix. Enter an origin address or enable location.") }
                return@launch
            }
            val resolvedDestPlace = if (current.destinationLocation != null) {
                Place(current.destinationName.trim(), current.destinationLocation)
            } else {
                photonSearch?.search(current.destinationName, resolvedOrigin)?.firstOrNull()
            }
            if (resolvedDestPlace == null) {
                draft.update { it.copy(error = "Could not find \"${current.destinationName.trim()}\". Pick a place from suggestions.") }
                return@launch
            }
            runCatching {
                tripRepo.createTrip(
                    groupId = gId,
                    name = current.tripName,
                    activityLabel = current.activityLabel,
                    origin = Place(current.originName.trim(), resolvedOrigin),
                    destination = resolvedDestPlace,
                    mode = current.mode,
                    scheduledAt = current.scheduledAt,
                )
            }.onSuccess { created ->
                loadRouteOptions(created.id, current.mode)
                routeReady.send(created.id)
            }.onFailure { err ->
                draft.update { it.copy(error = err.message ?: "Could not create trip.") }
            }
        }
    }

    fun switchModeOnTrip(tripId: String, mode: TravelMode) {
        viewModelScope.launch {
            runCatching {
                tripRepo.joinTrip(tripId, mode)
                tripRepo.getRouteOptions(tripId, mode, avoidTolls = false)
            }
        }
    }

    fun loadRouteOptions(tripId: String, mode: TravelMode? = null) {
        val chosenMode = mode ?: tripRepo.trips.value.firstOrNull { it.id == tripId }
            ?.members?.firstOrNull { it.user.id == currentUserId }?.mode
            ?: auth.currentUser.value?.defaultMode
            ?: TravelMode.MOTORCYCLE
        refreshRouteOptions(tripId, chosenMode, avoidTolls = false)
    }

    fun refreshRouteOptions(tripId: String, mode: TravelMode, avoidTolls: Boolean) {
        viewModelScope.launch {
            runCatching { tripRepo.getRouteOptions(tripId, mode, avoidTolls) }
        }
    }

    fun useRoute(tripId: String, routeId: String, onDone: () -> Unit) {
        viewModelScope.launch {
            runCatching {
                tripRepo.selectRoute(tripId, routeId)
                val target = tripRepo.trips.value.firstOrNull { it.id == tripId }
                if (target != null && target.status != TripStatus.ACTIVE && target.status != TripStatus.COMPLETED) {
                    val active = tripRepo.trips.value.firstOrNull { it.status == TripStatus.ACTIVE && it.id != tripId }
                    if (active != null) {
                        tripRepo.setTripStatus(active.id, TripStatus.PAUSED)
                    }
                    tripRepo.setTripStatus(tripId, TripStatus.ACTIVE)
                }
            }.onSuccess { onDone() }
        }
    }
}
