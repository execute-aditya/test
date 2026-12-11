package com.waysync.app.core.data

import com.waysync.app.core.model.EmergencyContact
import com.waysync.app.core.model.GeoPoint
import com.waysync.app.core.model.SosEvent
import com.waysync.app.core.model.SosStatus
import com.waysync.app.core.model.Trip
import com.waysync.app.core.network.EmergencyContactRequestDto
import com.waysync.app.core.network.SosTriggerRequestDto
import com.waysync.app.core.network.TokenStorage
import com.waysync.app.core.network.TripWebSocketClient
import com.waysync.app.core.network.TripWsEvent
import com.waysync.app.core.network.WaySyncApi
import com.waysync.app.core.network.toDomain
import com.waysync.app.core.location.TripSession
import kotlinx.coroutines.flow.update
import java.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class NetworkSafetyRepository(
    private val api: WaySyncApi,
    private val tokenStorage: TokenStorage,
    private val wsClient: TripWebSocketClient,
    private val tripSession: TripSession,
    scope: CoroutineScope? = null,
    private val tripsFlow: StateFlow<List<Trip>>? = null,
) : SafetyRepository {

    private val events = MutableStateFlow<List<SosEvent>>(emptyList())
    override val sosEvents: StateFlow<List<SosEvent>> = events.asStateFlow()

    init {
        scope?.launch {
            wsClient.events.collect { event ->
                if (event is TripWsEvent.Alert) {
                    handleWsAlert(event)
                }
            }
        }
    }

    override suspend fun refreshAlerts(tripId: String) {
        val active = api.getActiveSos(tripId).map { it.toDomain() }
        val activeIds = active.map { it.id }.toSet()
        active.forEach(::mergeAlert)
        events.update { list ->
            list.map { existing ->
                if (existing.tripId == tripId && existing.status != SosStatus.RESOLVED && existing.id !in activeIds) {
                    existing.copy(status = SosStatus.RESOLVED, resolvedAt = Instant.now())
                } else {
                    existing
                }
            }
        }
    }

    // A response already in flight must not undo a local acknowledgement or a resolution.
    internal fun mergeAlert(event: SosEvent) {
        events.update { list ->
            val prior = list.find { it.id == event.id }
            if (prior != null && prior.status.ordinal > event.status.ordinal) list
            else (list.filterNot { it.id == event.id } + event).sortedByDescending { it.createdAt }
        }
    }

    override suspend fun sendSos(tripId: String): SosEvent {
        val trip = tripsFlow?.value?.firstOrNull { it.id == tripId }
        val point = tripSession.state.value.takeIf { it.activeTripId == tripId }?.lastPoint
            ?: trip?.members?.firstOrNull { it.position != null }?.position
            ?: trip?.origin?.location
            ?: GeoPoint(18.990, 73.110)
        val body = SosTriggerRequestDto(point.latitude, point.longitude)
        return api.triggerSos(tripId, body).toDomain().also(::mergeAlert)
    }

    override suspend fun acknowledgeSos(eventId: String) {
        events.update { list ->
            list.map {
                if (it.id == eventId && it.status == SosStatus.SENT) it.copy(status = SosStatus.ACKNOWLEDGED) else it
            }
        }
        runCatching { api.acknowledgeSos(eventId).toDomain().also(::mergeAlert) }
    }

    override suspend fun resolveSos(eventId: String) {
        mergeAlert(api.resolveSos(eventId).toDomain())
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
                mergeAlert(sos)
            }
            "sos_acknowledged" -> {
                val id = alert.eventId ?: return
                events.update { list ->
                    list.map {
                        if (it.id == id && it.status != SosStatus.RESOLVED) {
                            it.copy(
                                status = SosStatus.ACKNOWLEDGED,
                                acknowledgedBy = alert.userId.ifBlank { it.acknowledgedBy },
                                responderName = alert.userName ?: it.responderName,
                            )
                        } else it
                    }
                }
            }
            "sos_resolved" -> {
                val id = alert.eventId ?: return
                mergeAlert(SosEvent(id, alert.tripId, alert.userId, null, Instant.now(),
                    status = SosStatus.RESOLVED, resolvedAt = Instant.now()))
            }
        }
    }
}
