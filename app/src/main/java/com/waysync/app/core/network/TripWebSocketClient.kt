package com.waysync.app.core.network

import com.waysync.app.BuildConfig
import com.waysync.app.core.model.GeoPoint
import com.waysync.app.core.model.Presence
import java.util.concurrent.TimeUnit
import java.time.Duration
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener

@Serializable
data class OutgoingLocationFrame(
    val type: String,
    val lat: Double,
    val lng: Double,
    val accuracy: Float? = null,
    val speed: Float? = null,
    @SerialName("speed_kmh") val speedKmh: Float? = null,
    val bearing: Float? = null,
    @SerialName("battery_percent") val batteryPercent: Int? = null,
    @SerialName("is_charging") val isCharging: Boolean? = null,
    @SerialName("recorded_at") val recordedAt: String? = null,
    val ts: String,
)

data class LiveMemberUpdate(
    val userId: String,
    val position: GeoPoint? = null,
    val speedKmh: Int? = null,
    val bearingDeg: Float? = null,
    val batteryPercent: Int? = null,
    val isCharging: Boolean = false,
    val updatedAt: Instant? = null,
    val state: String = "online",
)

sealed interface TripWsEvent {
    data class SyncPointAdded(
        val tripId: String,
        val point: SyncPointDto,
        val userName: String? = null,
    ) : TripWsEvent
    data class SyncPointArrived(
        val tripId: String,
        val syncPointId: String,
        val syncPointName: String,
        val userId: String,
        val userName: String?,
        val arrivedUserIds: Set<String>,
    ) : TripWsEvent
    data class SyncPointRegrouped(
        val tripId: String,
        val syncPointId: String,
        val syncPointName: String,
        val arrivedUserIds: Set<String>,
    ) : TripWsEvent
    data class SyncPointCleared(
        val tripId: String,
        val syncPointId: String,
    ) : TripWsEvent
    data class RouteUpdated(
        val tripId: String,
        val userId: String,
        val userName: String?,
        val routeSummary: String,
        val etaMinutes: Int,
        val distanceKm: Double,
        val polyline: String,
    ) : TripWsEvent
    data class Ended(val tripId: String) : TripWsEvent
    data class Snapshot(val tripId: String, val members: List<LiveMemberUpdate>) : TripWsEvent
    data class MemberLocation(val tripId: String, val update: LiveMemberUpdate) : TripWsEvent
    data class MemberState(val tripId: String, val userId: String, val state: String) : TripWsEvent
    data class EtaUpdate(
        val tripId: String,
        val syncPointId: String,
        val userId: String,
        val durationSeconds: Int,
        val distanceMeters: Int,
    ) : TripWsEvent
    data class SyncPointUpdate(
        val tripId: String,
        val syncPointId: String,
        val status: String,
        val arrivedUserIds: Set<String>,
    ) : TripWsEvent
    data class Alert(
        val tripId: String,
        val alertKind: String,
        val userId: String,
        val userName: String?,
        val eventId: String?,
        val lat: Double?,
        val lng: Double?,
        val distanceMeters: Double?,
        val responders: List<String> = emptyList(),
    ) : TripWsEvent
}

@Singleton
class TripWebSocketClient @Inject constructor(
    private val client: OkHttpClient,
    private val tokenStorage: TokenStorage,
    private val json: Json,
) {
    private val socketClient = client.newBuilder().pingInterval(25, TimeUnit.SECONDS).build()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _events = MutableSharedFlow<TripWsEvent>(extraBufferCapacity = 64)
    val events: SharedFlow<TripWsEvent> = _events.asSharedFlow()

    private val _connected = MutableStateFlow(false)
    val connected: StateFlow<Boolean> = _connected.asStateFlow()

    @Volatile private var activeTripId: String? = null
    @Volatile private var socket: WebSocket? = null
    @Volatile private var pendingLocation: OutgoingLocationFrame? = null
    private var reconnectJob: Job? = null
    private var backoffMillis = 1_000L

    @Synchronized
    fun connect(tripId: String) {
        if (activeTripId == tripId && (socket != null || reconnectJob?.isActive == true)) return
        disconnect()
        activeTripId = tripId
        backoffMillis = 1_000L
        openSocket(tripId)
    }

    @Synchronized
    fun disconnect() {
        activeTripId = null
        pendingLocation = null
        reconnectJob?.cancel()
        reconnectJob = null
        socket?.close(1000, "Trip stopped")
        socket = null
        _connected.value = false
    }

    @Synchronized
    fun sendLocation(tripId: String, frame: OutgoingLocationFrame) {
        if (tripId != activeTripId) return
        val ws = socket
        if (ws != null && _connected.value) {
            val sent = ws.send(json.encodeToString(OutgoingLocationFrame.serializer(), frame))
            if (!sent) {
                pendingLocation = frame
            }
        } else {
            // Bounded 1-slot buffer: keep only the latest coordinate while offline.
            pendingLocation = frame
        }
    }

    private fun openSocket(tripId: String) {
        val token = tokenStorage.accessToken() ?: return
        val wsUrl = buildWsUrl(BuildConfig.API_BASE_URL, tripId, token)
        val request = Request.Builder().url(wsUrl).build()

        socket?.cancel()
        socket = socketClient.newWebSocket(
            request,
            object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) = synchronized(this@TripWebSocketClient) {
                    if (socket !== webSocket) return@synchronized
                    _connected.value = true
                    backoffMillis = 1_000L
                    pendingLocation?.let { latest ->
                        pendingLocation = null
                        webSocket.send(json.encodeToString(OutgoingLocationFrame.serializer(), latest))
                    }
                    Unit
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    if (socket === webSocket) parseEvent(text)?.let { _events.tryEmit(it) }
                }

                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    webSocket.close(code, reason)
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    lostConnection(webSocket)
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    lostConnection(webSocket)
                }
            },
        )
    }

    @Synchronized
    private fun lostConnection(closed: WebSocket) {
        if (socket !== closed) return
        _connected.value = false
        socket = null
        val tripId = activeTripId ?: return
        reconnectJob?.cancel()
        reconnectJob = scope.launch {
            delay(backoffMillis)
            synchronized(this@TripWebSocketClient) {
                if (activeTripId == tripId && socket == null) {
                    backoffMillis = (backoffMillis * 2).coerceAtMost(15_000L)
                    openSocket(tripId)
                }
            }
        }
    }

    internal fun parseEvent(text: String): TripWsEvent? = runCatching {
        val obj = json.parseToJsonElement(text).jsonObject
        val type = obj["type"]?.jsonPrimitive?.content ?: return null
        val tripId = obj["trip_id"]?.jsonPrimitive?.content.orEmpty()
        when (type) {
            "trip_ended" -> TripWsEvent.Ended(tripId)
            "sync_point_added" -> TripWsEvent.SyncPointAdded(
                tripId = tripId,
                point = json.decodeFromJsonElement(SyncPointDto.serializer(), obj.getValue("sync_point")),
                userName = obj["user_name"]?.jsonPrimitive?.content,
            )
            "sync_point_arrived" -> {
                val spId = obj["sync_point_id"]?.jsonPrimitive?.content ?: return null
                val spName = obj["sync_point_name"]?.jsonPrimitive?.content ?: "Sync Point"
                val userId = obj["user_id"]?.jsonPrimitive?.content.orEmpty()
                val userName = obj["user_name"]?.jsonPrimitive?.content
                val arrived = obj["arrived_user_ids"]?.jsonArray?.mapNotNull {
                    it.jsonPrimitive.content
                }?.toSet().orEmpty()
                TripWsEvent.SyncPointArrived(tripId, spId, spName, userId, userName, arrived)
            }
            "sync_point_regrouped" -> {
                val spId = obj["sync_point_id"]?.jsonPrimitive?.content ?: return null
                val spName = obj["sync_point_name"]?.jsonPrimitive?.content ?: "Sync Point"
                val arrived = obj["arrived_user_ids"]?.jsonArray?.mapNotNull {
                    it.jsonPrimitive.content
                }?.toSet().orEmpty()
                TripWsEvent.SyncPointRegrouped(tripId, spId, spName, arrived)
            }
            "sync_point_cleared" -> {
                val spId = obj["sync_point_id"]?.jsonPrimitive?.content ?: return null
                TripWsEvent.SyncPointCleared(tripId, spId)
            }
            "route_updated" -> {
                val userId = obj["user_id"]?.jsonPrimitive?.content ?: return null
                TripWsEvent.RouteUpdated(
                    tripId = tripId,
                    userId = userId,
                    userName = obj["user_name"]?.jsonPrimitive?.content,
                    routeSummary = obj["route_summary"]?.jsonPrimitive?.content ?: "Updated route",
                    etaMinutes = obj["eta_minutes"]?.jsonPrimitive?.content?.toIntOrNull() ?: 0,
                    distanceKm = obj["distance_km"]?.jsonPrimitive?.doubleOrNull ?: 0.0,
                    polyline = obj["polyline"]?.jsonPrimitive?.content.orEmpty(),
                )
            }
            "room_state", "snapshot" -> {
                val members = obj["members"]?.jsonArray?.mapNotNull { el ->
                    parseMember(el.jsonObject)
                }.orEmpty()
                TripWsEvent.Snapshot(tripId, members)
            }
            "location_update", "member_location" -> {
                val update = parseMember(obj) ?: return null
                TripWsEvent.MemberLocation(tripId, update)
            }
            "member_state" -> {
                val userId = obj["user_id"]?.jsonPrimitive?.content ?: return null
                val state = obj["state"]?.jsonPrimitive?.content ?: "offline"
                TripWsEvent.MemberState(tripId, userId, state)
            }
            "eta_update" -> {
                val spId = obj["sync_point_id"]?.jsonPrimitive?.content ?: return null
                val userId = obj["user_id"]?.jsonPrimitive?.content ?: return null
                val dur = obj["duration_s"]?.jsonPrimitive?.content?.toIntOrNull() ?: 0
                val dist = obj["distance_m"]?.jsonPrimitive?.content?.toIntOrNull() ?: 0
                TripWsEvent.EtaUpdate(tripId, spId, userId, dur, dist)
            }
            "sync_point_update" -> {
                val spId = obj["sync_point_id"]?.jsonPrimitive?.content ?: return null
                val status = obj["status"]?.jsonPrimitive?.content ?: "ACTIVE"
                val arrived = obj["arrived_user_ids"]?.jsonArray?.mapNotNull {
                    it.jsonPrimitive.content
                }?.toSet().orEmpty()
                TripWsEvent.SyncPointUpdate(tripId, spId, status, arrived)
            }
            "sos_alert", "sos_acknowledged", "sos_resolved", "alert" -> {
                val kind = when (type) {
                    "sos_alert" -> "sos"
                    "sos_acknowledged" -> "sos_acknowledged"
                    "sos_resolved" -> "sos_resolved"
                    else -> obj["alert_kind"]?.jsonPrimitive?.content ?: return null
                }
                val userId = obj["user_id"]?.jsonPrimitive?.content
                    ?: obj["responder_id"]?.jsonPrimitive?.content.orEmpty()
                val userName = obj["user_name"]?.jsonPrimitive?.content
                    ?: obj["responder_name"]?.jsonPrimitive?.content
                val responders = obj["responders"]?.jsonArray
                    ?.mapNotNull { it.jsonPrimitive.content.takeIf(String::isNotBlank) }
                    .orEmpty()
                TripWsEvent.Alert(
                    tripId = tripId,
                    alertKind = kind,
                    userId = userId,
                    userName = userName,
                    eventId = obj["event_id"]?.jsonPrimitive?.content,
                    lat = obj["lat"]?.jsonPrimitive?.doubleOrNull,
                    lng = obj["lng"]?.jsonPrimitive?.doubleOrNull,
                    distanceMeters = obj["distance_m"]?.jsonPrimitive?.doubleOrNull,
                    responders = responders,
                )
            }
            else -> null
        }
    }.getOrNull()

    private fun parseMember(obj: JsonObject): LiveMemberUpdate? {
        val userId = obj["user_id"]?.jsonPrimitive?.content ?: return null
        val lat = obj["lat"]?.jsonPrimitive?.doubleOrNull
        val lng = obj["lng"]?.jsonPrimitive?.doubleOrNull
        val speedMps = obj["speed"]?.jsonPrimitive?.doubleOrNull
        val speedKmh = obj["speed_kmh"]?.jsonPrimitive?.doubleOrNull?.toInt()
            ?: speedMps?.let { (it * 3.6).toInt() }
        val bearing = obj["bearing"]?.jsonPrimitive?.doubleOrNull?.toFloat()
        val batteryPct = obj["battery_percent"]?.jsonPrimitive?.content?.toIntOrNull()
        val isCharging = obj["is_charging"]?.jsonPrimitive?.content?.toBooleanStrictOrNull() ?: false
        val ts = (obj["recorded_at"] ?: obj["ts"])?.jsonPrimitive?.content?.let {
            runCatching { Instant.parse(it) }.getOrNull()
        }
        val state = obj["state"]?.jsonPrimitive?.content ?: "online"
        return LiveMemberUpdate(
            userId = userId,
            position = if (lat != null && lng != null) GeoPoint(lat, lng) else null,
            speedKmh = speedKmh,
            bearingDeg = bearing,
            batteryPercent = batteryPct,
            isCharging = isCharging,
            updatedAt = ts,
            state = state,
        )
    }

    companion object {
        fun buildWsUrl(apiBaseUrl: String, tripId: String, token: String): String {
            val base = apiBaseUrl.trimEnd('/').removeSuffix("/v1")
            val wsBase = when {
                base.startsWith("https://") -> "wss://" + base.removePrefix("https://")
                base.startsWith("http://") -> "ws://" + base.removePrefix("http://")
                else -> base
            }
            return "$wsBase/v1/ws?trip_id=$tripId&token=$token"
        }

        fun presenceFromTimestamp(serverTs: Instant?, now: Instant, sharing: Boolean): Presence {
            if (!sharing || serverTs == null) return Presence.OFFLINE
            val ageSeconds = Duration.between(serverTs, now).seconds
            return when {
                ageSeconds < 15 -> Presence.LIVE
                ageSeconds < 120 -> Presence.STALE
                else -> Presence.OFFLINE
            }
        }
    }
}
