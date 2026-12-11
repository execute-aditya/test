package com.waysync.app.core.location

import com.waysync.app.core.model.GeoPoint
import com.waysync.app.core.model.TravelMode
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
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
)

@Singleton
class TripSession @Inject constructor() {
    private val _state = MutableStateFlow(TripSessionState())
    val state: StateFlow<TripSessionState> = _state.asStateFlow()

    fun start(tripId: String, tripName: String, mode: TravelMode) {
        _state.update {
            it.copy(
                activeTripId = tripId,
                activeTripName = tripName,
                mode = mode,
                isTracking = true,
            )
        }
    }

    fun updateLocation(point: GeoPoint, speedKmh: Int?, updatedAt: Instant, bearingDeg: Float? = null) {
        _state.update {
            it.copy(
                lastPoint = point,
                lastSpeedKmh = speedKmh,
                lastUpdatedAt = updatedAt,
                lastBearingDeg = bearingDeg ?: it.lastBearingDeg,
            )
        }
    }

    fun stop() {
        _state.value = TripSessionState()
    }
}
