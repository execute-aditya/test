package com.waysync.app.core.location

import com.waysync.app.core.model.GeoPoint
import com.waysync.app.core.model.Presence
import com.waysync.app.core.model.TravelMode
import com.waysync.app.core.network.TripWebSocketClient
import java.time.Instant
import org.junit.Assert.*
import org.junit.Test

class SamplingPolicyAndWsTest {

    @Test
    fun adaptiveSamplingPolicyAdjustsByModeSpeedAndBattery() {
        val motoFast = SamplingPolicy.configFor(TravelMode.MOTORCYCLE, speedMps = 15f, batteryPercent = 80)
        assertEquals(4_000L, motoFast.intervalMillis)
        assertTrue(motoFast.highAccuracy)

        val bikeFast = SamplingPolicy.configFor(TravelMode.BICYCLE, speedMps = 5f, batteryPercent = 60)
        assertEquals(5_000L, bikeFast.intervalMillis)

        val walk = SamplingPolicy.configFor(TravelMode.WALKING, speedMps = 1.4f, batteryPercent = 50)
        assertEquals(12_000L, walk.intervalMillis)

        val stationary = SamplingPolicy.configFor(TravelMode.CAR, speedMps = 0.2f, batteryPercent = 90)
        assertEquals(45_000L, stationary.intervalMillis)

        val lowBattery = SamplingPolicy.configFor(TravelMode.MOTORCYCLE, speedMps = 15f, batteryPercent = 15)
        assertFalse(lowBattery.highAccuracy)
        assertTrue(lowBattery.intervalMillis >= 15_000L)
    }

    @Test
    fun sendFilteringChecksDistanceDeltaAndHeartbeat() {
        val origin = GeoPoint(18.880, 73.237)
        val nearby = GeoPoint(18.88002, 73.23702)
        val far = GeoPoint(18.881, 73.238)

        assertTrue(SamplingPolicy.shouldSend(null, null, origin, 1_000L))
        assertFalse(SamplingPolicy.shouldSend(origin, 1_000L, nearby, 10_000L))
        assertTrue(SamplingPolicy.shouldSend(origin, 1_000L, nearby, 32_000L))
        assertTrue(SamplingPolicy.shouldSend(origin, 1_000L, far, 5_000L))
    }

    @Test
    fun wsUrlBuilderAndStalenessMatchBlueprint() {
        val url = TripWebSocketClient.buildWsUrl("http://10.0.2.2:8000/v1/", "trip-1", "jwt-abc")
        assertEquals("ws://10.0.2.2:8000/v1/ws?trip_id=trip-1&token=jwt-abc", url)

        val wssUrl = TripWebSocketClient.buildWsUrl("https://waysync-api.onrender.com/v1/", "trip-2", "jwt-xyz")
        assertEquals("wss://waysync-api.onrender.com/v1/ws?trip_id=trip-2&token=jwt-xyz", wssUrl)

        val now = Instant.parse("2026-12-11T06:00:00Z")
        assertEquals(Presence.LIVE, TripWebSocketClient.presenceFromTimestamp(now.minusSeconds(5), now, true))
        assertEquals(Presence.STALE, TripWebSocketClient.presenceFromTimestamp(now.minusSeconds(30), now, true))
        assertEquals(Presence.OFFLINE, TripWebSocketClient.presenceFromTimestamp(now.minusSeconds(130), now, true))
        assertEquals(Presence.OFFLINE, TripWebSocketClient.presenceFromTimestamp(now, now, false))
    }
}
