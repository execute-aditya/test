package com.waysync.app.core.navigation

import android.content.Context
import android.speech.tts.TextToSpeech
import com.waysync.app.core.data.TripRepository
import com.waysync.app.core.location.TripSession
import com.waysync.app.core.model.GeoPoint
import com.waysync.app.core.model.Place
import com.waysync.app.core.model.RouteOption
import com.waysync.app.core.model.RouteStep
import com.waysync.app.core.model.TravelMode
import com.waysync.app.core.model.Trip
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

interface VoicePromptSpeaker {
    fun speak(text: String)
    fun stop()
    fun shutdown()
}

private class AndroidTtsSpeaker(context: Context) : VoicePromptSpeaker {
    private var ready = false
    private var pendingText: String? = null
    private val tts = TextToSpeech(context.applicationContext) { status ->
        if (status == TextToSpeech.SUCCESS) {
            ready = true
            pendingText?.let {
                pendingText = null
                speak(it)
            }
        }
    }.apply {
        language = Locale.US
    }

    override fun speak(text: String) {
        if (!ready) {
            pendingText = text
            return
        }
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "waysync-nav-${System.currentTimeMillis()}")
    }

    override fun stop() {
        pendingText = null
        if (ready) tts.stop()
    }

    override fun shutdown() {
        tts.stop()
        tts.shutdown()
    }
}

data class NavigationUiState(
    val isNavigating: Boolean = false,
    val tripId: String? = null,
    val targetTitle: String = "",
    val activeRoute: RouteOption? = null,
    val steps: List<RouteStep> = emptyList(),
    val currentStepIndex: Int = 0,
    val distanceToNextTurnMeters: Int = 0,
    val remainingDistanceMeters: Int = 0,
    val remainingDurationSeconds: Int = 0,
    val estimatedArrivalText: String = "",
    val isVoiceMuted: Boolean = false,
    val isSimulating: Boolean = false,
    val isOffRoute: Boolean = false,
    val userLocation: GeoPoint? = null,
    val userBearingDeg: Float = 0f,
    val sosNavigationTargetName: String? = null,
) {
    val currentStep: RouteStep? get() = steps.getOrNull(currentStepIndex)
    val nextStep: RouteStep? get() = steps.getOrNull(currentStepIndex + 1)
}

object NavigationMath {
    private const val EARTH_RADIUS_M = 6_371_000.0

    fun distanceMeters(a: GeoPoint, b: GeoPoint): Double {
        val dLat = Math.toRadians(b.latitude - a.latitude)
        val dLng = Math.toRadians(b.longitude - a.longitude)
        val h = sin(dLat / 2).pow(2) +
            cos(Math.toRadians(a.latitude)) * cos(Math.toRadians(b.latitude)) * sin(dLng / 2).pow(2)
        return 2 * EARTH_RADIUS_M * atan2(sqrt(h), sqrt((1 - h).coerceAtLeast(0.0)))
    }

    fun bearingDegrees(from: GeoPoint, to: GeoPoint): Float {
        val lat1 = Math.toRadians(from.latitude)
        val lat2 = Math.toRadians(to.latitude)
        val dLng = Math.toRadians(to.longitude - from.longitude)
        val y = sin(dLng) * cos(lat2)
        val x = cos(lat1) * sin(lat2) - sin(lat1) * cos(lat2) * cos(dLng)
        val brng = (Math.toDegrees(atan2(y, x)) + 360.0) % 360.0
        return brng.toFloat()
    }

    fun distanceToSegmentMeters(p: GeoPoint, a: GeoPoint, b: GeoPoint): Double {
        val latScale = 111_320.0
        val lngScale = 111_320.0 * cos(Math.toRadians(a.latitude))
        val px = (p.longitude - a.longitude) * lngScale
        val py = (p.latitude - a.latitude) * latScale
        val bx = (b.longitude - a.longitude) * lngScale
        val by = (b.latitude - a.latitude) * latScale
        val lenSq = bx * bx + by * by
        if (lenSq <= 1e-6) return hypotMeters(px, py)
        val t = ((px * bx + py * by) / lenSq).coerceIn(0.0, 1.0)
        return hypotMeters(px - t * bx, py - t * by)
    }

    private fun hypotMeters(dx: Double, dy: Double): Double = sqrt(dx * dx + dy * dy)

    fun distanceToPolylineMeters(point: GeoPoint, polyline: List<GeoPoint>): Double {
        if (polyline.isEmpty()) return 0.0
        if (polyline.size == 1) return distanceMeters(point, polyline.first())
        var minDist = Double.MAX_VALUE
        for (i in 0 until polyline.lastIndex) {
            val d = distanceToSegmentMeters(point, polyline[i], polyline[i + 1])
            if (d < minDist) minDist = d
        }
        return minDist
    }

    fun interpolateAlongPolyline(polyline: List<GeoPoint>, fraction: Double): GeoPoint {
        if (polyline.isEmpty()) return GeoPoint(0.0, 0.0)
        if (polyline.size == 1) return polyline.first()
        val f = fraction.coerceIn(0.0, 1.0)
        val segLengths = (0 until polyline.lastIndex).map { i -> distanceMeters(polyline[i], polyline[i + 1]) }
        val total = segLengths.sum()
        if (total <= 1e-3) return polyline.last()
        var target = total * f
        for (i in segLengths.indices) {
            val len = segLengths[i]
            if (target <= len || i == segLengths.lastIndex) {
                val localF = if (len <= 1e-3) 1.0 else (target / len).coerceIn(0.0, 1.0)
                val a = polyline[i]
                val b = polyline[i + 1]
                return GeoPoint(
                    a.latitude + (b.latitude - a.latitude) * localF,
                    a.longitude + (b.longitude - a.longitude) * localF,
                )
            }
            target -= len
        }
        return polyline.last()
    }
}

@Singleton
class TurnByTurnNavigationEngine private constructor(
    private val tripSession: TripSession,
    private val tripRepo: TripRepository,
    private val speaker: VoicePromptSpeaker,
    private val scope: CoroutineScope,
    private val simulationStepDelayMs: Long,
) {
    @Inject
    constructor(
        @ApplicationContext context: Context,
        tripSession: TripSession,
        tripRepo: TripRepository,
    ) : this(
        tripSession = tripSession,
        tripRepo = tripRepo,
        speaker = AndroidTtsSpeaker(context),
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
        simulationStepDelayMs = 2_000L,
    )

    internal constructor(
        tripSession: TripSession,
        tripRepo: TripRepository,
        speaker: VoicePromptSpeaker,
        scope: CoroutineScope,
        simulationStepDelayMs: Long = 50L,
        @Suppress("UNUSED_PARAMETER") testMarker: Boolean = true,
    ) : this(tripSession, tripRepo, speaker, scope, simulationStepDelayMs)

    private val _state = MutableStateFlow(NavigationUiState())
    val state: StateFlow<NavigationUiState> = _state.asStateFlow()

    private var simJob: Job? = null
    private var lastRerouteAtMillis: Long = 0L
    private var consecutiveOffRouteCount: Int = 0
    private var activeMode: TravelMode = TravelMode.MOTORCYCLE
    private var savedTripRoute: RouteOption? = null
    private val spokenThresholds = mutableMapOf<Int, MutableSet<Int>>()

    fun startSosNavigation(trip: Trip, currentUserId: String, target: Place) {
        if (savedTripRoute == null) {
            savedTripRoute = _state.value.activeRoute
        }
        startNavigation(trip, currentUserId, targetOverride = target)
        _state.update { it.copy(sosNavigationTargetName = target.name) }
    }

    fun clearSosAndResumeTrip(trip: Trip, currentUserId: String) {
        val restored = savedTripRoute
        savedTripRoute = null
        if (restored != null) {
            val tripWithRestored = trip.copy(
                routes = trip.routes.filterNot { it.id == restored.id } + restored,
            )
            startNavigation(tripWithRestored, currentUserId, targetOverride = null)
        } else {
            startNavigation(trip, currentUserId, targetOverride = null)
        }
    }

    fun startNavigation(trip: Trip, currentUserId: String, targetOverride: Place? = null) {
        val me = trip.members.firstOrNull { it.user.id == currentUserId }
        activeMode = me?.mode ?: TravelMode.MOTORCYCLE

        val baseRoute = if (targetOverride != null) {
            val start = me?.position ?: trip.origin.location
            val path = listOf(
                start,
                GeoPoint((start.latitude + targetOverride.location.latitude) / 2.0, (start.longitude + targetOverride.location.longitude) / 2.0),
                targetOverride.location,
            )
            val dist = NavigationMath.distanceMeters(start, targetOverride.location).toInt().coerceAtLeast(300)
            val dur = (dist / 12.0).toInt().coerceAtLeast(60)
            RouteOption(
                id = "sos-nav-${trip.id}",
                tripId = trip.id,
                userId = currentUserId,
                mode = activeMode,
                name = "Direct to ${targetOverride.name}",
                distanceMeters = dist,
                durationSeconds = dur,
                polyline = path,
                steps = synthesizeSteps(path, dist, dur, targetOverride.name),
            )
        } else {
            val chosen = trip.routes.firstOrNull { it.id == me?.selectedRouteId }
                ?: trip.routes.firstOrNull { it.userId == currentUserId }
                ?: trip.routes.firstOrNull()
            if (chosen != null) {
                if (chosen.steps.isNotEmpty()) chosen
                else chosen.copy(steps = synthesizeSteps(chosen.polyline, chosen.distanceMeters, chosen.durationSeconds, chosen.name))
            } else {
                val start = me?.position ?: trip.origin.location
                val path = listOf(start, trip.destination.location)
                val dist = NavigationMath.distanceMeters(start, trip.destination.location).toInt().coerceAtLeast(500)
                val dur = (dist / 12.0).toInt().coerceAtLeast(120)
                RouteOption(
                    id = "direct-${trip.id}",
                    tripId = trip.id,
                    userId = currentUserId,
                    mode = activeMode,
                    name = "To ${trip.destination.name}",
                    distanceMeters = dist,
                    durationSeconds = dur,
                    polyline = path,
                    steps = synthesizeSteps(path, dist, dur, trip.destination.name),
                )
            }
        }

        val initialPos = tripSession.state.value.lastPoint
            ?: me?.position
            ?: baseRoute.polyline.firstOrNull()
            ?: trip.origin.location
        val initialBearing = if (baseRoute.polyline.size >= 2) {
            NavigationMath.bearingDegrees(baseRoute.polyline[0], baseRoute.polyline[1])
        } else 0f

        simJob?.cancel()
        tripSession.setSimulating(false)
        lastRerouteAtMillis = 0L
        consecutiveOffRouteCount = 0
        spokenThresholds.clear()

        val firstStep = baseRoute.steps.firstOrNull()
        val firstDist = firstStep?.let { NavigationMath.distanceMeters(initialPos, it.endLocation).toInt() }
            ?: baseRoute.distanceMeters

        _state.value = NavigationUiState(
            isNavigating = true,
            tripId = trip.id,
            targetTitle = targetOverride?.name ?: trip.destination.name,
            activeRoute = baseRoute,
            steps = baseRoute.steps,
            currentStepIndex = 0,
            distanceToNextTurnMeters = firstDist,
            remainingDistanceMeters = baseRoute.distanceMeters,
            remainingDurationSeconds = baseRoute.durationSeconds,
            estimatedArrivalText = formatEta(baseRoute.durationSeconds),
            isVoiceMuted = _state.value.isVoiceMuted,
            isSimulating = false,
            isOffRoute = false,
            userLocation = initialPos,
            userBearingDeg = tripSession.state.value.lastBearingDeg ?: initialBearing,
        )

        if (!_state.value.isVoiceMuted && firstStep != null) {
            speaker.speak(firstStep.instruction)
        }
    }

    fun onLocationUpdate(point: GeoPoint, bearingDeg: Float? = null) {
        val current = _state.value
        if (!current.isNavigating) return
        val route = current.activeRoute ?: return
        val steps = current.steps
        if (steps.isEmpty()) return

        var stepIdx = current.currentStepIndex.coerceIn(0, steps.lastIndex)
        var step = steps[stepIdx]
        var distToTurn = NavigationMath.distanceMeters(point, step.endLocation).toInt()
        var advanced = false

        while (distToTurn <= STEP_ADVANCE_RADIUS_M && stepIdx < steps.lastIndex) {
            stepIdx += 1
            step = steps[stepIdx]
            distToTurn = NavigationMath.distanceMeters(point, step.endLocation).toInt()
            advanced = true
        }

        if (advanced && !current.isVoiceMuted) {
            if (stepIdx == steps.lastIndex && distToTurn <= STEP_ADVANCE_RADIUS_M) {
                if (spokenThresholds.getOrPut(stepIdx) { mutableSetOf() }.add(35)) {
                    speaker.speak("You have arrived at ${current.targetTitle}")
                }
            } else {
                spokenThresholds.getOrPut(stepIdx) { mutableSetOf() }.add(35)
                speaker.speak(step.instruction)
            }
        } else if (!current.isVoiceMuted) {
            val upcomingIdx = (stepIdx + 1).coerceAtMost(steps.lastIndex)
            val upcomingStep = steps[upcomingIdx]
            val isFinal = upcomingIdx == steps.lastIndex
            speakForThreshold(upcomingIdx, upcomingStep, distToTurn, isFinal, current.targetTitle)
        }

        val tailDistance = (stepIdx + 1 until steps.size).sumOf { steps[it].distanceMeters }
        val remainingDist = (distToTurn + tailDistance).coerceAtLeast(0)
        val speedMps = (route.distanceMeters.toDouble() / route.durationSeconds.coerceAtLeast(1)).coerceAtLeast(2.0)
        val remainingDur = (remainingDist / speedMps).toInt().coerceAtLeast(0)

        val polyDist = NavigationMath.distanceToPolylineMeters(point, route.polyline)
        if (polyDist > OFF_ROUTE_THRESHOLD_M) {
            consecutiveOffRouteCount += 1
        } else {
            consecutiveOffRouteCount = 0
        }
        val offRoute = consecutiveOffRouteCount >= 2

        val computedBearing = bearingDeg ?: current.userLocation?.let { prev ->
            if (NavigationMath.distanceMeters(prev, point) > 2.0) NavigationMath.bearingDegrees(prev, point)
            else current.userBearingDeg
        } ?: current.userBearingDeg

        _state.update {
            it.copy(
                currentStepIndex = stepIdx,
                distanceToNextTurnMeters = distToTurn,
                remainingDistanceMeters = remainingDist,
                remainingDurationSeconds = remainingDur,
                estimatedArrivalText = formatEta(remainingDur),
                isOffRoute = offRoute,
                userLocation = point,
                userBearingDeg = computedBearing,
            )
        }

        if (offRoute) {
            triggerReroute(route.tripId)
        }
    }

    private fun triggerReroute(tripId: String) {
        val now = System.currentTimeMillis()
        if (now - lastRerouteAtMillis < REROUTE_COOLDOWN_MS) return
        lastRerouteAtMillis = now

        scope.launch {
            val origin = _state.value.userLocation
            val alternatives = runCatching {
                if (origin != null) tripRepo.recalculateRoute(tripId, activeMode, origin)
                else tripRepo.getRouteOptions(tripId, activeMode, avoidTolls = false)
            }.getOrNull().orEmpty()
            val updated = alternatives.firstOrNull() ?: return@launch
            val withSteps = if (updated.steps.isNotEmpty()) updated else updated.copy(
                steps = synthesizeSteps(updated.polyline, updated.distanceMeters, updated.durationSeconds, updated.name),
            )
            _state.update { cur ->
                if (!cur.isNavigating) return@update cur
                val pos = cur.userLocation ?: withSteps.polyline.firstOrNull()
                val firstDist = pos?.let { p ->
                    withSteps.steps.firstOrNull()?.let { s -> NavigationMath.distanceMeters(p, s.endLocation).toInt() }
                } ?: withSteps.distanceMeters
                cur.copy(
                    activeRoute = withSteps,
                    steps = withSteps.steps,
                    currentStepIndex = 0,
                    distanceToNextTurnMeters = firstDist,
                    remainingDistanceMeters = withSteps.distanceMeters,
                    remainingDurationSeconds = withSteps.durationSeconds,
                    estimatedArrivalText = formatEta(withSteps.durationSeconds),
                    isOffRoute = false,
                )
            }
            if (!_state.value.isVoiceMuted) {
                speaker.speak("Recalculating route")
            }
        }
    }

    fun toggleMute() {
        _state.update { cur ->
            val muted = !cur.isVoiceMuted
            if (muted) speaker.stop()
            cur.copy(isVoiceMuted = muted)
        }
    }

    fun toggleSimulation() {
        val current = _state.value
        if (!current.isNavigating) return
        if (current.isSimulating) {
            simJob?.cancel()
            simJob = null
            tripSession.setSimulating(false)
            _state.update { it.copy(isSimulating = false) }
            return
        }

        val poly = current.activeRoute?.polyline ?: return
        if (poly.size < 2) return

        tripSession.setSimulating(true)
        _state.update { it.copy(isSimulating = true) }
        simJob = scope.launch {
            // Include maneuver vertices even when the route is much longer than the demo.
            val stride = (poly.size / 24).coerceAtLeast(1)
            val turns = current.steps.map { it.endLocation }.toSet()
            val points = poly.filterIndexed { index, point ->
                index % stride == 0 || point in turns || index == poly.lastIndex
            }
            var prev = points.first()
            for (pt in points) {
                if (!isActive || !_state.value.isNavigating) break
                val bearing = if (pt == prev) current.userBearingDeg else NavigationMath.bearingDegrees(prev, pt)
                prev = pt
                if (tripSession.state.value.activeTripId == current.tripId) {
                    tripSession.updateLocation(pt, 36, java.time.Instant.now(), bearing, simulated = true)
                } else {
                    onLocationUpdate(pt, bearing)
                }
                delay(simulationStepDelayMs)
            }
            tripSession.setSimulating(false)
            _state.update { it.copy(isSimulating = false) }
        }
    }

    fun stopNavigation() {
        simJob?.cancel()
        simJob = null
        tripSession.setSimulating(false)
        speaker.stop()
        _state.value = NavigationUiState(isVoiceMuted = _state.value.isVoiceMuted)
    }

    private fun synthesizeSteps(
        polyline: List<GeoPoint>,
        totalDistanceM: Int,
        totalDurationS: Int,
        routeName: String,
    ): List<RouteStep> {
        if (polyline.size < 2) return emptyList()
        val segs = polyline.size - 1
        return (0 until segs).map { i ->
            val maneuver = when {
                i == 0 -> "DEPART"
                i == segs - 1 -> "ARRIVE"
                i % 2 == 1 -> "TURN_RIGHT"
                else -> "TURN_LEFT"
            }
            val instruction = when (maneuver) {
                "DEPART" -> "Head toward $routeName"
                "ARRIVE" -> "Arrive at $routeName"
                "TURN_RIGHT" -> "Turn right toward $routeName"
                else -> "Turn left onto $routeName"
            }
            RouteStep(
                stepIndex = i,
                instruction = instruction,
                maneuver = maneuver,
                distanceMeters = (totalDistanceM / segs).coerceAtLeast(50),
                durationSeconds = (totalDurationS / segs).coerceAtLeast(15),
                startLocation = polyline[i],
                endLocation = polyline[i + 1],
            )
        }
    }

    private fun speakForThreshold(
        stepIdx: Int,
        upcomingStep: RouteStep,
        distToTurn: Int,
        isFinalStep: Boolean,
        targetTitle: String,
    ) {
        val threshold = when {
            distToTurn <= 35 -> 35
            distToTurn <= 150 -> 150
            distToTurn <= 500 -> 500
            else -> return
        }
        val bucket = spokenThresholds.getOrPut(stepIdx) { mutableSetOf() }
        if (!bucket.add(threshold)) return
        val spoken = when {
            isFinalStep && threshold == 35 -> "You have arrived at $targetTitle"
            upcomingStep.maneuver == "SYNC_POINT" || upcomingStep.instruction.startsWith("Arriving at Sync Point:") -> {
                val cueDist = if (distToTurn <= 110) 100 else threshold
                "In $cueDist meters, ${upcomingStep.instruction.replaceFirstChar { it.lowercase() }}"
            }
            threshold == 35 -> upcomingStep.instruction
            else -> "In $threshold meters, ${upcomingStep.instruction.replaceFirstChar { it.lowercase() }}"
        }
        speaker.speak(spoken)
    }

    private fun formatEta(remainingSeconds: Int): String {
        val arrival = Instant.now().plusSeconds(remainingSeconds.toLong())
        return ETA_FORMATTER.format(arrival.atZone(ZoneId.systemDefault()))
    }

    companion object {
        const val STEP_ADVANCE_RADIUS_M = 35.0
        const val OFF_ROUTE_THRESHOLD_M = 65.0
        const val REROUTE_COOLDOWN_MS = 10_000L
        private val ETA_FORMATTER = DateTimeFormatter.ofPattern("h:mm a", Locale.US)
    }
}
