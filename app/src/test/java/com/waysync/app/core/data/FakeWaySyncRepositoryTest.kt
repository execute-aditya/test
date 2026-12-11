package com.waysync.app.core.data

import com.waysync.app.core.model.*
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.Timeout
import java.util.concurrent.TimeUnit

class FakeWaySyncRepositoryTest {
    @get:Rule
    val timeoutRule: Timeout = Timeout(15, TimeUnit.SECONDS)
    private var now = Instant.parse("2026-12-11T06:11:00Z")
    private val clock = object : Clock() {
        override fun getZone() = ZoneOffset.UTC
        override fun withZone(zone: ZoneId): Clock = Clock.fixed(now, zone)
        override fun instant() = now
    }
    private val repo = FakeWaySyncRepository(clock)
    private val auth: AuthRepository = repo
    private val groups: GroupRepository = repo
    private val trips: TripRepository = repo
    private val settings: SettingsRepository = repo
    private val safety: SafetyRepository = repo
    private val active get() = trips.trips.value.single { it.status == TripStatus.ACTIVE }
    private val self get() = active.members.first { it.user.id == "aditya" }

    @Test fun samplesAndPresenceMatchTheTrip() {
        assertEquals("+91 98765 43210", auth.currentUser.value!!.phone)
        assertEquals(listOf("Sunday Riders Panvel", "Kalavantin Trek Crew", "Goa Road Trip", "Family Weekend"),
            groups.groups.value.map { it.name })
        assertEquals(now.plus(Duration.ofDays(2)), groups.groups.value[2].expiresAt)
        assertEquals("aditya", groups.groups.value.first().ownerId)
        assertEquals(GroupRole.ADMIN, groups.groups.value.first().members[1].role)
        assertEquals("Lonavala Sunday Run", active.name)
        assertEquals("Khopoli Chai Stop", active.activeSyncPoint!!.place.name)
        assertEquals(listOf("", "Rohan", "Sneha", "Imran", "Priya"), active.members.map { it.user.name })
        assertEquals(4, active.members.count { it.sharing == SharingState.SHARING })
        assertEquals(5, active.selectedRoutes.size)
        assertTrue(trips.trips.value.any { it.status == TripStatus.COMPLETED })
        assertEquals(Presence.LIVE, self.presence(now))
        assertEquals(Presence.STALE, self.presence(self.updatedAt!!.plusSeconds(15)))
        assertEquals(Presence.OFFLINE, self.presence(self.updatedAt!!.plusSeconds(120)))
    }

    @Test fun profileAndPrivacyChangesReachTripCollectors() = runBlocking {
        val changed = async(start = CoroutineStart.UNDISPATCHED) {
            trips.trips.first { list -> list.first().members.first().user.name == "Adi" }
        }
        auth.updateProfile("Adi", TravelMode.CAR)
        assertEquals("Adi", changed.await().first().members.first().user.name)
        assertEquals("Adi", groups.groups.value.first().members.first().user.name)
        assertEquals(TravelMode.MOTORCYCLE, self.mode)
        settings.updateSettings(settings.settings.value.copy(sharingPaused = true))
        assertEquals(SharingState.PAUSED, self.sharing)
        settings.updateSettings(settings.settings.value.copy(sharingPaused = false))
        assertEquals(SharingState.SHARING, self.sharing)
        auth.signOut()
        assertNull(auth.currentUser.value)
        assertEquals(SharingState.OFF, self.sharing)
        auth.signIn("+91 98765 43210")
        assertEquals("Adi", auth.currentUser.value!!.name)
    }

    @Test fun membershipIsIdempotentAndOwnershipIsUnique() = runBlocking {
        val joined = groups.joinGroup(" way-pedal1 ")
        assertEquals(joined, groups.joinGroup(joined.inviteCode))
        assertEquals(5, groups.groups.value.size)
        groups.leaveGroup(joined.id)
        assertEquals(4, groups.groups.value.size)
        assertTrue(runCatching { groups.joinGroup("BAD") }.isFailure)
        groups.changeRole("sunday", "rohan", GroupRole.OWNER)
        assertEquals("rohan", groups.groups.value.first().ownerId)
    }

    @Test fun tripLifecycleAndExpiryStopSharing() = runBlocking {
        val original = active
        val team = groups.createGroup("Day ride", "Panvel", now.plusSeconds(60))
        val next = trips.createTrip(team.id, "Hill ride", "Cycling", original.origin,
            original.destination, TravelMode.BICYCLE, now)
        assertTrue(runCatching { trips.selectRoute(next.id, original.routes.first().id) }.isFailure)
        trips.selectRoute(next.id, next.routes.last().id)
        trips.setTripStatus(original.id, TripStatus.PAUSED)
        assertTrue(trips.trips.value.first().members.none { it.sharing == SharingState.SHARING })
        trips.setTripStatus(original.id, TripStatus.ACTIVE)
        assertEquals(SharingState.SHARING, self.sharing)
        trips.setTripStatus(original.id, TripStatus.COMPLETED)
        assertEquals(now, trips.trips.value.first().endedAt)
        assertTrue(runCatching { trips.setTripStatus(original.id, TripStatus.ACTIVE) }.isFailure)
        trips.setTripStatus(next.id, TripStatus.ACTIVE)
        assertEquals(next.routes.last(), active.selectedRoutes.single())
        now = now.plusSeconds(61)
        repo.expireGroups()
        assertFalse(groups.groups.value.any { it.id == team.id })
        assertFalse(trips.trips.value.any { it.status == TripStatus.ACTIVE })
    }

    @Test fun arrivalsAdvanceTheQueueAndPublishNotifications() = runBlocking {
        val point = active.activeSyncPoint!!
        val next = trips.addSyncPoint(active.id, active.destination, now.plusSeconds(1800))
        assertEquals(SyncStatus.UPCOMING, next.status)
        val count = settings.notifications.value.size
        val arrivals = point.arrivals
        assertEquals(ArrivalStatus.ARRIVED, arrivals.getValue("rohan").status(point.meetAt))
        assertEquals(ArrivalStatus.RUNNING_LATE, arrivals.getValue("aditya").status(point.meetAt))
        assertEquals(ArrivalStatus.ON_TIME, arrivals.getValue("imran").status(point.meetAt))
        active.members.forEach { trips.markArrived(active.id, point.id, it.user.id) }
        assertEquals(count + 4, settings.notifications.value.size)
        assertEquals(next.id, active.activeSyncPoint!!.id)
        assertEquals(SyncStatus.CLOSED, active.syncPoints.first().status)
        settings.markRead(settings.notifications.value.first().id)
        assertTrue(settings.notifications.value.first().isRead)
        settings.markAllRead()
        assertTrue(settings.notifications.value.all { it.isRead })
    }

    @Test fun sosAndLeaveAreLocalStateTransitions() = runBlocking {
        assertTrue(safety.sosEvents.value.isEmpty())
        val event = safety.sendSos(active.id)
        assertEquals(setOf("rohan", "sneha", "imran"), event.deliveredTo)
        safety.resolveSos(event.id)
        assertEquals(now, safety.sosEvents.value.first().resolvedAt)
        trips.leaveTrip(active.id)
        assertFalse(trips.trips.value.any { it.status == TripStatus.ACTIVE })
    }

    @Test fun sessionStoragePersistsProfileAndSignOutAcrossInstances() = runBlocking {
        val storage = InMemorySessionStorage()
        val firstRepo = FakeWaySyncRepository(clock, sessionStorage = storage)
        assertNull(firstRepo.currentUser.value)

        firstRepo.requestOtp("+91 98765 00001")
        assertTrue(firstRepo.verifyOtp("+91 98765 00001", "123456"))
        firstRepo.updateProfile("Karan", TravelMode.CAR, AvatarTone.SLATE)
        firstRepo.updateSettings(UserSettings(emergencyContacts = listOf(EmergencyContact("Dad", "+91 98000 11111"))))

        val restartedRepo = FakeWaySyncRepository(clock, sessionStorage = storage)
        assertEquals("Karan", restartedRepo.currentUser.value?.name)
        assertEquals("+91 98765 00001", restartedRepo.currentUser.value?.phone)
        assertEquals(TravelMode.CAR, restartedRepo.currentUser.value?.defaultMode)
        assertEquals(AvatarTone.SLATE, restartedRepo.currentUser.value?.avatarTone)
        assertEquals("Dad", restartedRepo.settings.value.emergencyContacts.single().name)

        restartedRepo.signOut()
        val afterLogoutRepo = FakeWaySyncRepository(clock, sessionStorage = storage)
        assertNull(afterLogoutRepo.currentUser.value)
    }
}
