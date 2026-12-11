package com.waysync.app.feature

import com.waysync.app.core.data.FakeWaySyncRepository
import com.waysync.app.core.data.GroupRepository
import com.waysync.app.core.location.TripSession
import com.waysync.app.core.navigation.TurnByTurnNavigationEngine
import com.waysync.app.core.navigation.VoicePromptSpeaker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import com.waysync.app.core.model.BatteryMode
import com.waysync.app.core.model.SosStatus
import com.waysync.app.core.model.TravelMode
import com.waysync.app.core.model.TripStatus
import com.waysync.app.feature.groups.AddGroupTab
import com.waysync.app.feature.groups.GroupFilter
import com.waysync.app.feature.groups.GroupsViewModel
import com.waysync.app.feature.home.HomeViewModel
import com.waysync.app.feature.map.LiveMapViewModel
import com.waysync.app.feature.profile.ProfileViewModel
import com.waysync.app.feature.safety.SafetyViewModel
import com.waysync.app.feature.trips.TripsViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.Timeout
import java.util.concurrent.TimeUnit

@OptIn(ExperimentalCoroutinesApi::class)
class WaySyncViewModelsTest {
    @get:Rule
    val timeoutRule: Timeout = Timeout(15, TimeUnit.SECONDS)

    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun homeViewModelExposesActiveTripAndNotificationActions() = runTest(dispatcher) {
        val repo = FakeWaySyncRepository()
        val vm = HomeViewModel(repo, repo, repo, repo)
        val job = launch { vm.homeState.collect() }
        advanceUntilIdle()

        assertEquals("", vm.homeState.value.userName)
        repo.updateProfile("Meera", TravelMode.CAR)
        advanceUntilIdle()
        assertEquals("Meera", vm.homeState.value.userName)
        assertEquals("Lonavala Sunday Run", vm.homeState.value.activeTrip?.name)
        assertEquals(2, vm.homeState.value.unreadCount)

        vm.markAllRead()
        advanceUntilIdle()
        assertEquals(0, vm.homeState.value.unreadCount)
        job.cancel()
    }

    @Test
    fun groupRefreshUpdatesBothScreensWithoutOverlappingRequests() = runTest(dispatcher) {
        val repo = FakeWaySyncRepository()
        val full = repo.groups.value.first()
        val groups = object : GroupRepository by repo {
            override val groups = MutableStateFlow(listOf(full.copy(members = full.members.take(1))))
            var calls = 0
            override suspend fun refreshGroups() {
                calls++
                kotlinx.coroutines.delay(5_000)
                groups.value = listOf(full)
            }
        }
        val vm = GroupsViewModel(repo, groups, repo)
        backgroundScope.launch { vm.groupsState.collect() }
        vm.refreshGroups()
        testScheduler.advanceTimeBy(4_000)
        assertEquals(1, vm.groupsState.value.groups.single().members.size)
        vm.refreshGroups()
        testScheduler.advanceTimeBy(1_001)
        assertEquals(1, groups.calls)
        assertEquals(full.members, vm.groupsState.value.groups.single().members)
        assertEquals(full.members, vm.allGroups.value.single().members)
        vm.refreshGroups()
        advanceUntilIdle()
        assertEquals(2, groups.calls)
    }

    @Test
    fun groupsViewModelFiltersCreatesAndJoins() = runTest(dispatcher) {
        val repo = FakeWaySyncRepository()
        val vm = GroupsViewModel(repo, repo, repo)
        val job = launch { vm.groupsState.collect() }
        advanceUntilIdle()

        assertEquals(4, vm.groupsState.value.groups.size)
        vm.setFilter(GroupFilter.EXPIRING)
        advanceUntilIdle()
        assertEquals(listOf("Goa Road Trip"), vm.groupsState.value.groups.map { it.name })

        vm.setFilter(GroupFilter.ALL)
        vm.setAddTab(AddGroupTab.JOIN)
        vm.fillSampleQrCode()
        vm.joinGroup()
        advanceUntilIdle()

        val joinedId = vm.groupOpened.first()
        assertTrue(repo.groups.value.any { it.id == joinedId && it.name == "Matheran Pedal Club" })
        job.cancel()
    }

    @Test
    fun tripsLiveMapSafetyAndProfileFlowsWorkEndToEnd() = runTest(dispatcher) {
        val repo = FakeWaySyncRepository()
        val tripSession = TripSession()
        val navScope = CoroutineScope(SupervisorJob() + dispatcher)
        val navEngine = TurnByTurnNavigationEngine(
            tripSession = tripSession,
            tripRepo = repo,
            speaker = object : VoicePromptSpeaker {
                override fun speak(text: String) {}
                override fun stop() {}
                override fun shutdown() {}
            },
            scope = navScope,
        )
        val tripsVm = TripsViewModel(repo, repo, repo, tripSession)
        val mapVm = LiveMapViewModel(repo, repo, repo, tripSession, navEngine, null)
        val safetyVm = SafetyViewModel(repo, repo, repo, repo, navEngine, backgroundScope)
        val profileVm = ProfileViewModel(repo, repo, repo, repo)

        val mapJob = launch { mapVm.uiState.collect() }
        val profJob = launch { profileVm.profileState.collect() }
        advanceUntilIdle()

        val activeId = mapVm.uiState.value.activeTrip!!.id
        var sentEventId = ""
        safetyVm.sendSos(activeId) { sentEventId = it }
        testScheduler.runCurrent()
        assertTrue(sentEventId.isNotBlank())

        var resolved = false
        safetyVm.resolveSos(sentEventId) { resolved = true }
        advanceUntilIdle()
        assertTrue(resolved)
        assertEquals(SosStatus.RESOLVED, repo.sosEvents.value.first { it.id == sentEventId }.status)

        tripsVm.initNewTrip("sunday")
        tripsVm.setTripName("Sahyadri Dawn Ride")
        tripsVm.setOrigin("Panvel", com.waysync.app.core.model.GeoPoint(18.990, 73.110))
        tripsVm.setDestination("Nashik", com.waysync.app.core.model.GeoPoint(19.997, 73.789))
        tripsVm.setMode(TravelMode.CAR)
        tripsVm.createTripAndOpenRoutes()
        advanceUntilIdle()
        val newTripId = tripsVm.navigateToRoutes.first()
        val newRouteId = repo.trips.value.first { it.id == newTripId }.routes.first().id

        var launchedMap = false
        tripsVm.useRoute(newTripId, newRouteId) { launchedMap = true }
        advanceUntilIdle()
        assertTrue(launchedMap)
        assertEquals(TripStatus.ACTIVE, repo.trips.value.first { it.id == newTripId }.status)

        profileVm.setBatteryMode(BatteryMode.PRECISE)
        advanceUntilIdle()
        assertEquals(BatteryMode.PRECISE, repo.settings.value.batteryMode)

        mapJob.cancel()
        profJob.cancel()
        navScope.cancel()
    }
}
