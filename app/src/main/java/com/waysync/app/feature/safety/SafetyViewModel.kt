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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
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

    val error = MutableStateFlow<String?>(null)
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
        viewModelScope.launch {
            error.value = null
            try {
                safetyRepo.resolveSos(eventId)
                onResolved()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (http: HttpException) {
                error.value = formatHttpError(http, "Could not resolve SOS")
            } catch (_: IOException) {
                error.value = "Network error: check your connection and try again."
            } catch (t: Throwable) {
                error.value = t.message ?: "Could not resolve SOS."
            }
        }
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
        navigationEngine.startNavigation(trip, currentUserId, targetOverride = target)
    }
}
