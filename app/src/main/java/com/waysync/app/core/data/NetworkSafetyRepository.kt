package com.waysync.app.core.data

import com.waysync.app.core.model.EmergencyContact
import com.waysync.app.core.model.SosEvent
import com.waysync.app.core.model.SosStatus
import com.waysync.app.core.network.EmergencyContactRequestDto
import com.waysync.app.core.network.SosTriggerRequestDto
import com.waysync.app.core.network.TokenStorage
import com.waysync.app.core.network.TripWebSocketClient
import com.waysync.app.core.network.TripWsEvent
import com.waysync.app.core.network.WaySyncApi
import com.waysync.app.core.network.toDomain
import java.io.IOException
import java.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Network-backed [SafetyRepository] for Phase 2 Slice 2D.
 * Observes live SOS alerts from [TripWebSocketClient] and delegates REST SOS/contact calls
 * to [WaySyncApi], falling back to [fallback] on [IOException] or unauthenticated dev sessions.
 */
class NetworkSafetyRepository(
    private val api: WaySyncApi,
    private val tokenStorage: TokenStorage,
    private val wsClient: TripWebSocketClient,
    private val fallback: FakeWaySyncRepository,
    scope: CoroutineScope? = null,
) : SafetyRepository {

    private val events = MutableStateFlow(fallback.sosEvents.value)
    override val sosEvents: StateFlow<List<SosEvent>> = events.asStateFlow()

    init {
        scope?.launch {
            wsClient.events.collect { event ->
                if (event is TripWsEvent.Alert) {
                    handleWsAlert(event)
                }
            }
        }
        scope?.launch {
            fallback.sosEvents.collect { local ->
                if (tokenStorage.accessToken() == null) {
                    events.value = local
                }
            }
        }
    }

    override suspend fun sendSos(tripId: String): SosEvent {
        if (tokenStorage.accessToken() != null) {
            try {
                val created = api.triggerSos(tripId, SosTriggerRequestDto()).toDomain()
                events.value = listOf(created) + events.value.filterNot { it.id == created.id }
                return created
            } catch (_: IOException) {
                // Fall back when local dev server is offline.
            }
        }
        return fallback.sendSos(tripId).also {
            events.value = fallback.sosEvents.value
        }
    }

    override suspend fun acknowledgeSos(eventId: String) {
        fallback.acknowledgeSos(eventId)
        events.value = events.value.map {
            if (it.id == eventId) it.copy(status = SosStatus.ACKNOWLEDGED) else it
        }
    }

    override suspend fun resolveSos(eventId: String) {
        if (tokenStorage.accessToken() != null) {
            try {
                val resolved = api.resolveSos(eventId).toDomain()
                events.value = events.value.map { if (it.id == eventId) resolved else it }
                return
            } catch (_: IOException) {
                // Fall back when local dev server is offline.
            }
        }
        fallback.resolveSos(eventId)
        events.value = fallback.sosEvents.value
    }

    suspend fun syncEmergencyContacts(contacts: List<EmergencyContact>) {
        if (tokenStorage.accessToken() == null) return
        runCatching {
            val existing = api.listEmergencyContacts()
            existing.forEach { api.deleteEmergencyContact(it.id) }
            contacts.forEach { contact ->
                api.addEmergencyContact(EmergencyContactRequestDto(contact.name, contact.phone))
            }
        }
    }

    private fun handleWsAlert(alert: TripWsEvent.Alert) {
        when (alert.alertKind) {
            "sos" -> {
                val id = alert.eventId ?: return
                val sos = SosEvent(
                    id = id,
                    tripId = alert.tripId,
                    userId = alert.userId,
                    location = if (alert.lat != null && alert.lng != null) {
                        com.waysync.app.core.model.GeoPoint(alert.lat, alert.lng)
                    } else null,
                    createdAt = Instant.now(),
                    status = SosStatus.SENT,
                )
                events.value = listOf(sos) + events.value.filterNot { it.id == id }
            }
            "sos_resolved" -> {
                val id = alert.eventId ?: return
                events.value = events.value.map {
                    if (it.id == id) it.copy(status = SosStatus.RESOLVED, resolvedAt = Instant.now()) else it
                }
            }
        }
    }
}
