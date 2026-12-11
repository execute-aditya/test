package com.waysync.app.feature.map

import androidx.lifecycle.ViewModel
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
    val currentUserId: String = "aditya",
    val alertDismissed: Boolean = false,
    val focusedMemberId: String? = null,
    val showOnlyMyRoute: Boolean = false,
    val incomingSos: SosEvent? = null,
)

@HiltViewModel
class LiveMapViewModel @Inject constructor(
    auth: AuthRepository,
    private val tripRepo: TripRepository,
    safetyRepo: SafetyRepository,
    tripSession: TripSession,
    private val navigationEngine: TurnByTurnNavigationEngine,
) : ViewModel() {

    val sessionState: StateFlow<TripSessionState> = tripSession.state
    val navState: StateFlow<NavigationUiState> = navigationEngine.state

    private val alertDismissed = MutableStateFlow(false)
    private val focusedMemberId = MutableStateFlow<String?>(null)
    private val showOnlyMyRoute = MutableStateFlow(false)

    private val _syncSearch = MutableStateFlow("")
    val syncSearch = _syncSearch.asStateFlow()

    val uiState: StateFlow<LiveMapUiState> = combine(
        auth.currentUser,
        tripRepo.trips,
        safetyRepo.sosEvents,
        alertDismissed,
        focusedMemberId,
        showOnlyMyRoute,
    ) { values ->
        val user = values[0] as User?
        @Suppress("UNCHECKED_CAST")
        val trips = values[1] as List<Trip>
        @Suppress("UNCHECKED_CAST")
        val sosList = values[2] as List<SosEvent>
        val dismissed = values[3] as Boolean
        val focused = values[4] as String?
        val mineOnly = values[5] as Boolean

        val active = trips.firstOrNull { it.status == TripStatus.ACTIVE }
            ?: trips.firstOrNull { it.status == TripStatus.PAUSED }
        val userId = user?.id ?: "aditya"
        val incoming = sosList.firstOrNull { it.userId != userId && it.status != SosStatus.RESOLVED }

        LiveMapUiState(
            activeTrip = active,
            currentUserId = userId,
            alertDismissed = dismissed,
            focusedMemberId = focused,
            showOnlyMyRoute = mineOnly,
            incomingSos = incoming,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LiveMapUiState())

    val trips: StateFlow<List<Trip>> = tripRepo.trips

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
        navigationEngine.startNavigation(trip, uiState.value.currentUserId, targetOverride)
    }

    fun stopNavigation() {
        navigationEngine.stopNavigation()
    }

    fun toggleNavMute() {
        navigationEngine.toggleMute()
    }

    fun toggleSimulation(trip: Trip) {
        if (!navigationEngine.state.value.isNavigating) {
            navigationEngine.startNavigation(trip, uiState.value.currentUserId)
        }
        navigationEngine.toggleSimulation()
    }

    fun pauseOrResume(trip: Trip) {
        viewModelScope.launch {
            val next = if (trip.status == TripStatus.ACTIVE) TripStatus.PAUSED else TripStatus.ACTIVE
            runCatching { tripRepo.setTripStatus(trip.id, next) }
        }
    }

    fun endTrip(tripId: String, onEnded: () -> Unit) {
        viewModelScope.launch {
            runCatching { tripRepo.setTripStatus(tripId, TripStatus.COMPLETED) }
                .onSuccess { onEnded() }
        }
    }

    fun addSyncPoint(tripId: String, name: String, location: GeoPoint, onAdded: () -> Unit) {
        if (name.isBlank()) return
        viewModelScope.launch {
            runCatching {
                tripRepo.addSyncPoint(tripId, Place(name.trim(), location), Instant.now().plusSeconds(15 * 60))
            }.onSuccess { onAdded() }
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
