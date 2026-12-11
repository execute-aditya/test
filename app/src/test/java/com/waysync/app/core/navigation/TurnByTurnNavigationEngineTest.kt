package com.waysync.app.core.navigation

import com.waysync.app.core.data.FakeWaySyncRepository
import com.waysync.app.core.data.InMemorySessionStorage
import com.waysync.app.core.data.TripRepository
import com.waysync.app.core.location.TripSession
import com.waysync.app.core.model.GeoPoint
import com.waysync.app.core.model.Place
import com.waysync.app.core.model.RouteOption
import com.waysync.app.core.model.RouteStep
import com.waysync.app.core.model.TravelMode
import com.waysync.app.core.model.Trip
import com.waysync.app.core.model.TripMember
import com.waysync.app.core.model.TripRole
import com.waysync.app.core.model.TripStatus
import com.waysync.app.core.model.User
import java.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.Timeout
import java.util.concurrent.TimeUnit

class TurnByTurnNavigationEngineTest {
    @get:Rule
    val timeoutRule: Timeout = Timeout(15, TimeUnit.SECONDS)

    private class RecordingSpeaker : VoicePromptSpeaker {
        val spoken = mutableListOf<String>()
        var stopped = false

        override fun speak(text: String) {
            spoken.add(text)
        }

        override fun stop() {
            stopped = true
        }

        override fun shutdown() {}
    }

    private fun sampleTrip(): Trip {
        val user = User("u-1", "Aditya", "+91 98765 43210", TravelMode.MOTORCYCLE)
        val p0 = GeoPoint(18.990, 73.110)
        val p1 = GeoPoint(18.985, 73.115)
        val p2 = GeoPoint(18.980, 73.120)
        val steps = listOf(
            RouteStep(0, "Head southeast toward NH 48", "DEPART", 750, 60, p0, p1),
            RouteStep(1, "Arrive at destination", "ARRIVE", 750, 60, p1, p2),
        )
        val route = RouteOption(
            id = "r-1",
            tripId = "t-1",
            userId = user.id,
            mode = TravelMode.MOTORCYCLE,
            name = "NH 48",
            distanceMeters = 1500,
            durationSeconds = 120,
            polyline = listOf(p0, p1, p2),
            steps = steps,
        )
        return Trip(
            id = "t-1",
            groupId = "g-1",
            name = "Test Ride",
            activityLabel = "Ride",
            origin = Place("Start", p0),
            destination = Place("Finish", p2),
            status = TripStatus.ACTIVE,
            members = listOf(TripMember(user, TravelMode.MOTORCYCLE, TripRole.LEAD, Instant.now(), selectedRouteId = "r-1")),
            scheduledAt = Instant.now(),
            routes = listOf(route),
        )
    }

    @Test
    fun stepAdvancesWithin30MetersAndMuteStopsSpeech() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val speaker = RecordingSpeaker()
            val repo = FakeWaySyncRepository(sessionStorage = InMemorySessionStorage())
            val engine = TurnByTurnNavigationEngine(TripSession(), repo, speaker, scope)
            val trip = sampleTrip()

            engine.startNavigation(trip, "u-1")
            assertTrue(engine.state.value.isNavigating)
            assertEquals(0, engine.state.value.currentStepIndex)
            assertEquals(listOf("Head southeast toward NH 48"), speaker.spoken)

            // Move within 30 m of p1 (18.985, 73.115)
            engine.onLocationUpdate(GeoPoint(18.98505, 73.11505))
            assertEquals(1, engine.state.value.currentStepIndex)
            assertEquals("Arrive at destination", engine.state.value.currentStep?.instruction)
            assertEquals(listOf("Head southeast toward NH 48", "Arrive at destination"), speaker.spoken)

            engine.toggleMute()
            assertTrue(engine.state.value.isVoiceMuted)
            assertTrue(speaker.stopped)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun offRouteExceeding60MetersTriggersReroute() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val speaker = RecordingSpeaker()
            val baseRepo = FakeWaySyncRepository(sessionStorage = InMemorySessionStorage())
            var rerouteCalls = 0
            val spyingRepo = object : TripRepository by baseRepo {
                override suspend fun recalculateRoute(
                    tripId: String,
                    mode: TravelMode,
                    origin: GeoPoint,
                ): List<RouteOption> = getRouteOptions(tripId, mode, avoidTolls = false)

                override suspend fun getRouteOptions(
                    tripId: String,
                    mode: TravelMode,
                    avoidTolls: Boolean,
                ): List<RouteOption> {
                    rerouteCalls += 1
                    val p0 = GeoPoint(18.995, 73.110)
                    val p1 = GeoPoint(18.980, 73.120)
                    return listOf(
                        RouteOption(
                            id = "reroute-1",
                            tripId = tripId,
                            userId = "u-1",
                            mode = mode,
                            name = "Rerouted",
                            distanceMeters = 1800,
                            durationSeconds = 150,
                            polyline = listOf(p0, p1),
                        ),
                    )
                }
            }
            val engine = TurnByTurnNavigationEngine(TripSession(), spyingRepo, speaker, scope)
            engine.startNavigation(sampleTrip(), "u-1")

            // 1st fix > 65 m off polyline should not trigger reroute yet
            engine.onLocationUpdate(GeoPoint(18.995, 73.110))
            delay(30)
            assertEquals(0, rerouteCalls)
            assertFalse(engine.state.value.isOffRoute)

            // 2nd consecutive fix > 65 m triggers reroute
            engine.onLocationUpdate(GeoPoint(18.996, 73.111))
            delay(50)

            assertEquals(1, rerouteCalls)
            assertEquals("reroute-1", engine.state.value.activeRoute?.id)
            assertFalse(engine.state.value.isOffRoute)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun simulationModeStepsAlongPolyline() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val speaker = RecordingSpeaker()
            val repo = FakeWaySyncRepository(sessionStorage = InMemorySessionStorage())
            val engine = TurnByTurnNavigationEngine(TripSession(), repo, speaker, scope, simulationStepDelayMs = 15L)

            engine.startNavigation(sampleTrip(), "u-1")
            engine.toggleSimulation()
            assertTrue(engine.state.value.isSimulating)

            delay(600)
            assertEquals(1, engine.state.value.currentStepIndex)
            assertFalse(engine.state.value.isSimulating)
        } finally {
            scope.cancel()
        }
    }
}
