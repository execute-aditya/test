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
import com.waysync.app.core.model.TravelMode
import com.waysync.app.core.model.Trip
import com.waysync.app.core.navigation.TurnByTurnNavigationEngine
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import retrofit2.HttpException

@HiltViewModel
class SafetyViewModel @Inject constructor(
    private val auth: AuthRepository,
    private val safetyRepo: SafetyRepository,
    private val tripRepo: TripRepository,
    private val settingsRepo: SettingsRepository,
    private val navigationEngine: TurnByTurnNavigationEngine,
) : ViewModel() {
    private var pollingScopeOverride: CoroutineScope? = null

    constructor(
        auth: AuthRepository,
        safetyRepo: SafetyRepository,
        tripRepo: TripRepository,
        settingsRepo: SettingsRepository,
        navigationEngine: TurnByTurnNavigationEngine,
        pollingScope: CoroutineScope,
    ) : this(auth, safetyRepo, tripRepo, settingsRepo, navigationEngine) {
        pollingScopeOverride = pollingScope
    }

    val error = MutableStateFlow<String?>(null)
    val activeSentSosEventId = MutableStateFlow<String?>(null)
    val isResolvingSos = MutableStateFlow(false)
    private var sosAckPollJob: Job? = null
    val sosEvents: StateFlow<List<SosEvent>> = safetyRepo.sosEvents
    val trips: StateFlow<List<Trip>> = tripRepo.trips
    val currentUserId: String get() = auth.currentUser.value?.id.orEmpty()
    val emergencyContacts: List<EmergencyContact> get() = settingsRepo.settings.value.emergencyContacts

    fun sendSos(tripId: String, onSent: (String) -> Unit) {
        viewModelScope.launch {
            error.value = null
            try {
                val trip = tripRepo.trips.value.firstOrNull { it.id == tripId }
                val uid = currentUserId
                if (trip != null && uid.isNotBlank() && trip.members.none { it.user.id == uid }) {
                    val mode = auth.currentUser.value?.defaultMode ?: TravelMode.MOTORCYCLE
                    runCatching { tripRepo.joinTrip(tripId, mode) }
                }
                val sent = safetyRepo.sendSos(tripId)
                activeSentSosEventId.value = sent.id
                startSentSosPolling(tripId, sent.id)
                onSent(sent.id)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (http: HttpException) {
                error.value = formatHttpError(http, "Could not send SOS")
            } catch (_: IOException) {
                error.value = "Network error: check your connection and try again."
            } catch (t: Throwable) {
                error.value = t.message ?: "Could not send SOS."
            }
        }
    }

    fun resolveSos(eventId: String, onResolved: () -> Unit) {
        val targetId = eventId.ifBlank { activeSentSosEventId.value.orEmpty() }
        if (targetId.isBlank()) {
            error.value = "No active SOS event to resolve."
            return
        }
        viewModelScope.launch {
            error.value = null
            isResolvingSos.value = true
            try {
                safetyRepo.resolveSos(targetId)
                if (activeSentSosEventId.value == targetId) {
                    activeSentSosEventId.value = null
                    sosAckPollJob?.cancel()
                }
                onResolved()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (http: HttpException) {
                error.value = formatHttpError(http, "Could not resolve SOS")
            } catch (_: IOException) {
                error.value = "Network error: check your connection and try again."
            } catch (t: Throwable) {
                error.value = t.message ?: "Could not resolve SOS."
            } finally {
                isResolvingSos.value = false
            }
        }
    }

    private fun startSentSosPolling(tripId: String, eventId: String) {
        sosAckPollJob?.cancel()
        val scope = pollingScopeOverride ?: viewModelScope
        sosAckPollJob = scope.launch {
            while (isActive && activeSentSosEventId.value == eventId) {
                delay(3_000L)
                if (activeSentSosEventId.value != eventId) break
                runCatching { safetyRepo.refreshAlerts(tripId) }
            }
        }
    }

    override fun onCleared() {
        sosAckPollJob?.cancel()
        super.onCleared()
    }

    private fun formatHttpError(http: HttpException, prefix: String): String {
        val raw = runCatching { http.response()?.errorBody()?.string() }.getOrNull().orEmpty()
        val detail = runCatching { JSONObject(raw).optString("detail") }.getOrNull().orEmpty()
        return if (detail.isNotBlank()) "HTTP ${http.code()}: $detail" else "$prefix (HTTP ${http.code()})"
    }

    fun acknowledgeSos(eventId: String, onDone: () -> Unit) {
        viewModelScope.launch {
            runCatching { safetyRepo.acknowledgeSos(eventId) }
                .onSuccess { onDone() }
        }
    }

    fun navigateToMember(trip: Trip, target: Place) {
        navigationEngine.startSosNavigation(trip, currentUserId, target)
    }
}
