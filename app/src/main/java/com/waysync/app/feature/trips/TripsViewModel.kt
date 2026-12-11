package com.waysync.app.feature.trips

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.waysync.app.core.data.AuthRepository
import com.waysync.app.core.data.GroupRepository
import com.waysync.app.core.data.TripRepository
import com.waysync.app.core.model.*
import com.waysync.app.core.network.TripSummaryDto
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Instant
import javax.inject.Inject
import kotlinx.coroutines.channels.Channel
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
    val tripName: String = "Lonavala Sunday Run",
    val destinationName: String = "Tiger Point, Lonavala",
    val destinationLocation: GeoPoint = GeoPoint(18.694, 73.376),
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
) : ViewModel() {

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
        draft.value = NewTripUiState(
            groupId = defaultGroup,
            mode = defaultMode,
            scheduledAt = Instant.now().plusSeconds(86400),
        )
    }

    fun selectGroup(groupId: String) = draft.update { it.copy(groupId = groupId, error = null) }
    fun setTripName(name: String) = draft.update { it.copy(tripName = name, error = null) }
    fun setDestination(name: String, point: GeoPoint = GeoPoint(18.694, 73.376)) =
        draft.update { it.copy(destinationName = name, destinationLocation = point, error = null) }

    fun setActivity(label: String) = draft.update { it.copy(activityLabel = label) }
    fun setMode(mode: TravelMode) = draft.update { it.copy(mode = mode) }
    fun cycleStartTime() = draft.update {
        val next = it.scheduledAt.plusSeconds(6 * 3600)
        it.copy(scheduledAt = next)
    }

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
            runCatching {
                tripRepo.createTrip(
                    groupId = gId,
                    name = current.tripName,
                    activityLabel = current.activityLabel,
                    origin = Place("Panvel", GeoPoint(18.990, 73.110)),
                    destination = Place(current.destinationName.trim(), current.destinationLocation),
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
