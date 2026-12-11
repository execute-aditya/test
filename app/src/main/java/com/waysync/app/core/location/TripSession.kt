package com.waysync.app.core.location

import com.waysync.app.core.model.GeoPoint
import com.waysync.app.core.model.TravelMode
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class TripSessionState(
    val activeTripId: String? = null,
    val activeTripName: String = "",
    val mode: TravelMode = TravelMode.MOTORCYCLE,
    val isTracking: Boolean = false,
    val lastPoint: GeoPoint? = null,
    val lastUpdatedAt: Instant? = null,
    val lastSpeedKmh: Int? = null,
    val lastBearingDeg: Float? = null,
    val accuracy: Float? = null,
    val batteryPercent: Int? = null,
    val isCharging: Boolean = false,
    val simulating: Boolean = false,
)

@Singleton
class TripSession @Inject constructor() {
    private val _state = MutableStateFlow(TripSessionState())
    val state: StateFlow<TripSessionState> = _state.asStateFlow()

    private val fixes = MutableSharedFlow<TripSessionState>(extraBufferCapacity = 128)
    val locationFlow = fixes.asSharedFlow()

    fun setSimulating(enabled: Boolean) {
        _state.update { it.copy(simulating = enabled) }
    }

    fun start(tripId: String, tripName: String, mode: TravelMode) {
        _state.update {
            (if (it.activeTripId == tripId) it else TripSessionState()).copy(
                activeTripId = tripId,
                activeTripName = tripName,
                mode = mode,
                isTracking = true,
            )
        }
    }

    fun updateLocation(
        point: GeoPoint, speedKmh: Int?, updatedAt: Instant, bearingDeg: Float? = null,
        accuracy: Float? = null, batteryPercent: Int? = null, isCharging: Boolean = false,
        simulated: Boolean = false,
    ) {
        val previous = _state.value
        if (!previous.isTracking || previous.simulating != simulated) return
        if (previous.lastUpdatedAt?.isAfter(updatedAt) == true) return
        val fix = previous.copy(
            lastPoint = point, lastSpeedKmh = speedKmh, lastUpdatedAt = updatedAt,
            lastBearingDeg = bearingDeg, accuracy = accuracy,
            batteryPercent = batteryPercent ?: previous.batteryPercent,
            isCharging = if (batteryPercent != null) isCharging else previous.isCharging,
        )
        _state.value = fix
        fixes.tryEmit(fix)
    }

    fun stop() {
        _state.value = TripSessionState()
    }
}
