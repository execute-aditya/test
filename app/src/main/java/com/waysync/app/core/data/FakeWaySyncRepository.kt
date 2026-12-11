package com.waysync.app.core.data

import com.waysync.app.core.model.*
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** One in-memory store per application. Every operation is local, including SOS delivery. */
class FakeWaySyncRepository(
    private val clock: Clock = Clock.systemUTC(),
    private val scope: CoroutineScope? = null,
    private val sessionStorage: SessionStorage = InMemorySessionStorage(SessionState(isSignedIn = true)),
) : AuthRepository, GroupRepository, TripRepository, SafetyRepository, SettingsRepository {
    private val lock = Mutex()
    private val seed = SampleData(clock.instant())
    private val initialSession = sessionStorage.state.value
    private var profile = seed.aditya.let { base ->
        val savedName = initialSession.name.takeIf { it.isNotBlank() } ?: base.name
        val savedPhone = initialSession.phone.takeIf { it.isNotBlank() } ?: base.phone
        val savedMode = if (initialSession.name.isNotBlank() || initialSession.phone.isNotBlank()) {
            initialSession.preferredMode
        } else base.defaultMode
        val savedTone = if (initialSession.name.isNotBlank() || initialSession.phone.isNotBlank()) {
            initialSession.avatarTone
        } else base.avatarTone
        base.copy(
            name = savedName,
            phone = savedPhone,
            defaultMode = savedMode,
            initials = savedName.take(2).uppercase(),
            avatarTone = savedTone,
        )
    }
    private var pendingPhone: String? = null
    private val user = MutableStateFlow<User?>(if (initialSession.isSignedIn) profile else null)
    private val groupList = MutableStateFlow(seed.groups)
    private val tripList = MutableStateFlow(seed.trips)
    private val preferences = MutableStateFlow(
        UserSettings(
            emergencyContacts = if (initialSession.emergencyContactName.isNotBlank() &&
                initialSession.emergencyContactPhone.isNotBlank()
            ) {
                listOf(EmergencyContact(initialSession.emergencyContactName, initialSession.emergencyContactPhone))
            } else emptyList(),
        ),
    )
    private val inbox = MutableStateFlow(seed.notifications)
    private val alerts = MutableStateFlow<List<SosEvent>>(emptyList())
    private val invitations = mutableMapOf(seed.invitation.inviteCode to seed.invitation)

    override val currentUser = user.asStateFlow()
    override val groups = groupList.asStateFlow()
    override val trips = tripList.asStateFlow()
    override val settings = preferences.asStateFlow()
    override val notifications = inbox.asStateFlow()
    override val sosEvents = alerts.asStateFlow()

    init {
        if (initialSession.isSignedIn) {
            updateAccount(profile)
        }
        seed.groups.forEach(::scheduleExpiry)
    }

    private fun id() = UUID.randomUUID().toString()
    private fun me() = checkNotNull(user.value) { "Sign in first" }

    private fun scheduleExpiry(group: Group) {
        val expiry = group.expiresAt ?: return
        scope?.launch {
            delay(Duration.between(clock.instant(), expiry).toMillis().coerceAtLeast(0) + 1)
            expireGroups()
        }
    }

    internal suspend fun expireGroups() = lock.withLock {
        val expired = groups.value.filter { it.isExpired(clock.instant()) }.map { it.id }
        groupList.value = groups.value.filterNot { it.id in expired }
        tripList.value = trips.value.filterNot { it.groupId in expired && it.status != TripStatus.COMPLETED }
        alerts.value = alerts.value.filter { event -> trips.value.any { it.id == event.tripId } }
    }

    private fun group(id: String): Group {
        val account = me()
        return groups.value.first {
            it.id == id && !it.isExpired(clock.instant()) && it.members.any { m -> m.user.id == account.id }
        }
    }

    private fun trip(id: String): Trip {
        val trip = trips.value.first { it.id == id }
        group(trip.groupId)
        check(trip.status != TripStatus.COMPLETED)
        return trip
    }

    private fun save(trip: Trip) {
        tripList.value = trips.value.map { if (it.id == trip.id) trip else it }
    }

    private fun notify(trip: Trip, type: NotificationType, message: String) {
        if (type == NotificationType.ARRIVAL && !settings.value.notifySyncPoints) return
        inbox.value = listOf(AppNotification(id(), type, message, clock.instant(), trip.groupId, trip.id)) + inbox.value
    }

    private fun updateAccount(account: User) {
        profile = account
        user.value = account
        groupList.value = groups.value.map { group ->
            group.copy(members = group.members.map { if (it.user.id == account.id) it.copy(user = account) else it })
        }
        tripList.value = trips.value.map { trip ->
            trip.copy(members = trip.members.map { if (it.user.id == account.id) it.copy(user = account) else it })
        }
    }

    override suspend fun requestOtp(phone: String) = lock.withLock {
        require(phone.matches(Regex("""\+91 [0-9]{5} [0-9]{5}""")))
        pendingPhone = phone
    }

    override suspend fun verifyOtp(phone: String, code: String) = lock.withLock {
        // Local demo challenge. Any six digits work once for the requested phone.
        if (phone != pendingPhone || !code.matches(Regex("[0-9]{6}"))) return@withLock false
        pendingPhone = null
        val updated = profile.copy(phone = phone)
        updateAccount(updated)
        sessionStorage.saveProfile(updated.name, updated.phone, updated.defaultMode, updated.avatarTone)
        sessionStorage.setSignedIn(true)
        true
    }

    override suspend fun signInWithGoogle() = lock.withLock {
        pendingPhone = null
        updateAccount(profile)
        sessionStorage.saveProfile(profile.name, profile.phone, profile.defaultMode, profile.avatarTone)
        sessionStorage.setSignedIn(true)
    }

    override suspend fun signIn(phone: String) = lock.withLock {
        require(phone.isNotBlank())
        pendingPhone = null
        val updated = profile.copy(phone = phone.trim())
        updateAccount(updated)
        sessionStorage.saveProfile(updated.name, updated.phone, updated.defaultMode, updated.avatarTone)
        sessionStorage.setSignedIn(true)
    }

    override suspend fun updateProfile(name: String, defaultMode: TravelMode, avatarTone: AvatarTone?) = lock.withLock {
        require(name.isNotBlank())
        val cleanName = name.trim()
        val updated = me().copy(
            name = cleanName,
            defaultMode = defaultMode,
            initials = cleanName.take(2).uppercase(),
            avatarTone = avatarTone ?: me().avatarTone,
        )
        updateAccount(updated)
        sessionStorage.saveProfile(updated.name, updated.phone, updated.defaultMode, updated.avatarTone)
        sessionStorage.setSignedIn(true)
    }

    override suspend fun signOut() = lock.withLock {
        pendingPhone = null
        user.value = null
        sessionStorage.setSignedIn(false)
        preferences.value = settings.value.copy(sharingPaused = true)
        tripList.value = trips.value.map { it.withSharing() }
    }

    override suspend fun createGroup(name: String, description: String, expiresAt: Instant?) = lock.withLock {
        val now = clock.instant()
        require(name.isNotBlank() && (expiresAt == null || expiresAt > now))
        val group = Group(id(), name.trim(), description.trim(), listOf(GroupMember(me(), GroupRole.OWNER, now)),
            "WAY-" + id().take(6).uppercase(), now, expiresAt)
        groupList.value = groups.value + group
        scheduleExpiry(group)
        group
    }

    override suspend fun joinGroup(inviteCode: String) = lock.withLock {
        val code = inviteCode.trim().uppercase()
        val account = me()
        val now = clock.instant()
        val group = requireNotNull(groups.value.find { it.inviteCode == code } ?: invitations[code]) {
            "Invalid group code"
        }
        require(!group.isExpired(now)) { "Invitation expired" }
        if (group.members.any { it.user.id == account.id }) return@withLock group
        val joined = group.copy(members = group.members + GroupMember(account, GroupRole.MEMBER, now))
        groupList.value = groups.value + joined
        scheduleExpiry(joined)
        joined
    }

    override suspend fun leaveGroup(groupId: String) = lock.withLock {
        val group = group(groupId)
        check(group.ownerId != me().id) { "Transfer ownership first" }
        invitations[group.inviteCode] = group.copy(members = group.members.filterNot { it.user.id == me().id })
        groupList.value = groups.value - group
        tripList.value = trips.value.filterNot { it.groupId == groupId && it.status != TripStatus.COMPLETED }
    }

    override suspend fun changeRole(groupId: String, userId: String, role: GroupRole) = lock.withLock {
        val group = group(groupId)
        check(group.ownerId == me().id)
        require(group.members.any { it.user.id == userId } && userId != group.ownerId)
        val updated = group.copy(members = group.members.map {
            when {
                it.user.id == userId -> it.copy(role = role)
                role == GroupRole.OWNER && it.role == GroupRole.OWNER -> it.copy(role = GroupRole.ADMIN)
                else -> it
            }
        })
        groupList.value = groups.value.map { if (it.id == groupId) updated else it }
    }

    override suspend fun createTrip(
        groupId: String, name: String, activityLabel: String, origin: Place,
        destination: Place, mode: TravelMode, scheduledAt: Instant,
    ) = lock.withLock {
        group(groupId)
        require(name.isNotBlank() && destination.name.isNotBlank())
        val member = TripMember(me(), mode, TripRole.LEAD, clock.instant())
        val id = id()
        val trip = Trip(id, groupId, name.trim(), activityLabel, origin, destination, TripStatus.PLANNED,
            listOf(member), scheduledAt, routes = routeOptions(id, member, origin, destination))
        tripList.value = trips.value + trip
        trip
    }

    override suspend fun joinTrip(tripId: String, mode: TravelMode) = lock.withLock {
        val trip = trip(tripId)
        val account = me()
        val existing = trip.members.find { it.user.id == account.id }
        if (existing?.mode == mode) return@withLock
        val member = existing?.copy(mode = mode, selectedRouteId = null)
            ?: TripMember(account, mode, TripRole.REGULAR, clock.instant())
        val routes = trip.routes.filterNot { it.userId == account.id } +
            routeOptions(tripId, member, trip.origin, trip.destination)
        val points = trip.syncPoints.map {
            if (it.status == SyncStatus.CLOSED || account.id in it.arrivals) it
            else it.copy(arrivals = it.arrivals + (account.id to SyncArrival(it.meetAt)))
        }
        save(trip.copy(members = trip.members.filterNot { it.user.id == account.id } + member,
            routes = routes, syncPoints = points).withSharing())
    }

    override suspend fun getRouteOptions(
        tripId: String,
        mode: TravelMode,
        avoidTolls: Boolean,
    ): List<RouteOption> = lock.withLock {
        val t = trips.value.first { it.id == tripId }
        val accountId = user.value?.id ?: profile.id
        val existing = t.routes.filter { it.userId == accountId && it.mode == mode }
        val base = existing.ifEmpty {
            val member = t.members.firstOrNull { it.user.id == accountId } ?: t.members.first()
            routeOptions(tripId, member.copy(mode = mode), t.origin, t.destination)
        }
        if (avoidTolls) base.filterNot { it.hasTolls }.ifEmpty { base } else base
    }

    override suspend fun selectRoute(tripId: String, routeId: String) = lock.withLock {
        val trip = trip(tripId)
        val member = trip.members.first { it.user.id == me().id }
        require(trip.routes.any { it.id == routeId && it.userId == member.user.id && it.mode == member.mode })
        save(trip.copy(members = trip.members.map {
            if (it == member) it.copy(selectedRouteId = routeId) else it
        }))
    }

    private fun Trip.withSharing(): Trip = copy(members = members.map { member ->
        val state = when {
            status == TripStatus.PAUSED && member.sharing == SharingState.SHARING -> SharingState.OFF
            status == TripStatus.PAUSED -> member.sharing
            status != TripStatus.ACTIVE -> SharingState.OFF
            member.user.id != profile.id && member.sharing == SharingState.OFF -> SharingState.SHARING
            member.user.id != profile.id -> member.sharing
            currentUser.value == null -> SharingState.OFF
            settings.value.sharingPaused -> SharingState.PAUSED
            else -> SharingState.SHARING
        }
        member.copy(sharing = state)
    })

    private fun Trip.requireLead() {
        val groupRole = group(groupId).members.first { it.user.id == me().id }.role
        val member = members.first { it.user.id == me().id }
        check(member.role == TripRole.LEAD || groupRole != GroupRole.MEMBER)
    }

    override suspend fun setTripStatus(tripId: String, status: TripStatus) = lock.withLock {
        val trip = trip(tripId)
        trip.requireLead()
        val now = clock.instant()
        val updated = when (status) {
            TripStatus.ACTIVE -> {
                check(trip.status == TripStatus.PLANNED || trip.status == TripStatus.PAUSED)
                check(trips.value.none { it.status == TripStatus.ACTIVE }) { "Pause or end the active trip first" }
                if (trip.startedAt == null) notify(trip, NotificationType.TRIP_STARTED, "${trip.name} started")
                trip.copy(status = status, startedAt = trip.startedAt ?: now)
            }
            TripStatus.PAUSED -> {
                check(trip.status == TripStatus.ACTIVE)
                trip.copy(status = status)
            }
            TripStatus.COMPLETED -> {
                check(trip.startedAt != null)
                val route = trip.selectedRoutes.find { it.userId == me().id }
                trip.copy(status = status, endedAt = now, distanceMeters = route?.distanceMeters,
                    syncPoints = trip.syncPoints.map { it.copy(status = SyncStatus.CLOSED) })
            }
            TripStatus.PLANNED -> error("Cannot reset a trip")
        }
        save(updated.withSharing())
    }

    override suspend fun leaveTrip(tripId: String) = lock.withLock {
        val trip = trip(tripId)
        check(trip.members.any { it.user.id == me().id })
        tripList.value = trips.value - trip
        alerts.value = alerts.value.filterNot { it.tripId == tripId }
    }

    override suspend fun addSyncPoint(tripId: String, place: Place, meetAt: Instant) = lock.withLock {
        val trip = trip(tripId)
        trip.requireLead()
        require(place.name.isNotBlank())
        val status = if (trip.activeSyncPoint == null) SyncStatus.ACTIVE else SyncStatus.UPCOMING
        val arrivals = trip.members.associate { member ->
            val minutes = when (member.mode) {
                TravelMode.MOTORCYCLE -> 12L
                TravelMode.CAR -> 15L
                TravelMode.BICYCLE -> 24L
                TravelMode.WALKING -> 39L
            }
            member.user.id to SyncArrival(clock.instant().plusSeconds(minutes * 60))
        }
        val point = SyncPoint(id(), tripId, place, meetAt, trip.syncPoints.size, status, arrivals)
        save(trip.copy(syncPoints = trip.syncPoints + point))
        point
    }

    override suspend fun markArrived(tripId: String, syncPointId: String, userId: String) = lock.withLock {
        val trip = trip(tripId)
        check(trip.status == TripStatus.ACTIVE)
        val point = checkNotNull(trip.activeSyncPoint)
        require(point.id == syncPointId)
        val member = trip.members.first { it.user.id == userId }
        val arrival = point.arrivals.getValue(userId)
        if (arrival.arrivedAt != null) return@withLock
        val arrivals = point.arrivals + (userId to arrival.copy(arrivedAt = clock.instant()))
        val done = arrivals.values.all { it.arrivedAt != null }
        val points = trip.syncPoints.map {
            when {
                it.id == point.id -> it.copy(arrivals = arrivals, status = if (done) SyncStatus.CLOSED else it.status)
                done && it.orderIndex == point.orderIndex + 1 -> it.copy(status = SyncStatus.ACTIVE)
                else -> it
            }
        }
        save(trip.copy(syncPoints = points))
        notify(trip, NotificationType.ARRIVAL, "${member.user.name} arrived at ${point.place.name}")
    }

    override suspend fun sendSos(tripId: String) = lock.withLock {
        val trip = trip(tripId)
        check(trip.status == TripStatus.ACTIVE)
        val member = trip.members.first { it.user.id == me().id }
        val event = SosEvent(id(), tripId, member.user.id, member.position, clock.instant(),
            deliveredTo = trip.members.filter { it != member && it.sharing == SharingState.SHARING }
                .map { it.user.id }.toSet())
        alerts.value = listOf(event) + alerts.value
        event
    }

    override suspend fun acknowledgeSos(eventId: String) = lock.withLock {
        val event = sosEvents.value.first { it.id == eventId }
        check(event.userId != me().id && event.status != SosStatus.RESOLVED)
        check(trip(event.tripId).members.any { it.user.id == me().id })
        alerts.value = alerts.value.map { if (it == event) it.copy(status = SosStatus.ACKNOWLEDGED) else it }
    }

    override suspend fun resolveSos(eventId: String) = lock.withLock {
        val event = sosEvents.value.first { it.id == eventId }
        check(event.userId == me().id)
        alerts.value = alerts.value.map {
            if (it == event) it.copy(status = SosStatus.RESOLVED, resolvedAt = clock.instant()) else it
        }
    }

    override suspend fun updateSettings(settings: UserSettings) = lock.withLock {
        me()
        require(settings.separationMeters > 0 && settings.historyDays >= 0)
        preferences.value = settings
        val contact = settings.emergencyContacts.firstOrNull()
        sessionStorage.saveEmergencyContact(contact?.name.orEmpty(), contact?.phone.orEmpty())
        tripList.value = trips.value.map { it.withSharing() }
    }

    override suspend fun markRead(notificationId: String) = lock.withLock {
        inbox.value = notifications.value.map { if (it.id == notificationId) it.copy(isRead = true) else it }
    }

    override suspend fun markAllRead() = lock.withLock {
        inbox.value = notifications.value.map { it.copy(isRead = true) }
    }
}
