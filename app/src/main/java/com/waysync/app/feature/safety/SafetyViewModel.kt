package com.waysync.app.feature.safety

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.waysync.app.core.data.AuthRepository
import com.waysync.app.core.data.SafetyRepository
import com.waysync.app.core.data.SettingsRepository
import com.waysync.app.core.data.TripRepository
import com.waysync.app.core.model.EmergencyContact
import com.waysync.app.core.model.Place
import com.waysync.app.core.model.SosEvent
import com.waysync.app.core.model.Trip
import com.waysync.app.core.navigation.TurnByTurnNavigationEngine
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

@HiltViewModel
class SafetyViewModel @Inject constructor(
    private val auth: AuthRepository,
    private val safetyRepo: SafetyRepository,
    private val tripRepo: TripRepository,
    private val settingsRepo: SettingsRepository,
    private val navigationEngine: TurnByTurnNavigationEngine,
) : ViewModel() {

    val error = MutableStateFlow<String?>(null)
    val sosEvents: StateFlow<List<SosEvent>> = safetyRepo.sosEvents
    val trips: StateFlow<List<Trip>> = tripRepo.trips
    val currentUserId: String get() = auth.currentUser.value?.id ?: "aditya"
    val emergencyContacts: List<EmergencyContact> get() = settingsRepo.settings.value.emergencyContacts

    fun sendSos(tripId: String, onSent: (String) -> Unit) {
        viewModelScope.launch {
            error.value = null
            runCatching { safetyRepo.sendSos(tripId) }
                .onFailure { error.value = "SOS could not be confirmed. Check your connection and try again." }
                .onSuccess { onSent(it.id) }
        }
    }

    fun resolveSos(eventId: String, onResolved: () -> Unit) {
        viewModelScope.launch {
            error.value = null
            runCatching { safetyRepo.resolveSos(eventId) }
                .onFailure { error.value = "Could not resolve SOS. Please retry." }
                .onSuccess { onResolved() }
        }
    }

    fun acknowledgeSos(eventId: String, onDone: () -> Unit) {
        viewModelScope.launch {
            runCatching { safetyRepo.acknowledgeSos(eventId) }
                .onSuccess { onDone() }
        }
    }

    fun navigateToMember(trip: Trip, target: Place) {
        navigationEngine.startNavigation(trip, currentUserId, targetOverride = target)
    }
}
