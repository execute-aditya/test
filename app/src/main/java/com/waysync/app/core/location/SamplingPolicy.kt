package com.waysync.app.core.location

import com.waysync.app.core.model.GeoPoint
import com.waysync.app.core.model.TravelMode
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

data class SamplingConfig(
    val intervalMillis: Long,
    val highAccuracy: Boolean,
)

object SamplingPolicy {
    private const val STATIONARY_SPEED_MPS = 0.8f
    private const val LOW_BATTERY_THRESHOLD = 20
    private const val MIN_DISTANCE_METERS = 10.0
    private const val HEARTBEAT_MILLIS = 30_000L

    fun configFor(
        mode: TravelMode,
        speedMps: Float,
        batteryPercent: Int,
    ): SamplingConfig {
        val baseInterval = if (speedMps < STATIONARY_SPEED_MPS) {
            45_000L
        } else {
            when (mode) {
                TravelMode.MOTORCYCLE, TravelMode.CAR -> 4_000L
                TravelMode.BICYCLE -> 5_000L
                TravelMode.WALKING -> 12_000L
            }
        }
        val lowBattery = batteryPercent in 0 until LOW_BATTERY_THRESHOLD
        return SamplingConfig(
            intervalMillis = if (lowBattery) maxOf(baseInterval, 15_000L) else baseInterval,
            highAccuracy = !lowBattery,
        )
    }

    fun shouldSend(
        lastSentPoint: GeoPoint?,
        lastSentAtMillis: Long?,
        candidate: GeoPoint,
        nowMillis: Long,
    ): Boolean {
        if (lastSentPoint == null || lastSentAtMillis == null) return true
        if ((nowMillis - lastSentAtMillis) >= HEARTBEAT_MILLIS) return true
        return distanceMeters(lastSentPoint, candidate) >= MIN_DISTANCE_METERS
    }

    fun distanceMeters(a: GeoPoint, b: GeoPoint): Double {
        val earthRadiusMeters = 6_371_000.0
        val dLat = Math.toRadians(b.latitude - a.latitude)
        val dLon = Math.toRadians(b.longitude - a.longitude)
        val h = sin(dLat / 2).pow(2) +
            cos(Math.toRadians(a.latitude)) * cos(Math.toRadians(b.latitude)) * sin(dLon / 2).pow(2)
        return 2 * earthRadiusMeters * atan2(sqrt(h), sqrt(1 - h))
    }
}
