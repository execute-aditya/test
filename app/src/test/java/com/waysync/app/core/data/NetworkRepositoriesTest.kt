package com.waysync.app.core.data

import com.waysync.app.core.model.AvatarTone
import com.waysync.app.core.model.GroupRole
import com.waysync.app.core.model.TravelMode
import com.waysync.app.core.network.*
import java.time.Instant
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.Timeout
import java.util.concurrent.TimeUnit
import retrofit2.Call

class NetworkRepositoriesTest {
    @get:Rule
    val timeoutRule: Timeout = Timeout(15, TimeUnit.SECONDS)

    private class FakeAuthApi : AuthApi {
        var lastRequestedPhone: String? = null
        override suspend fun requestOtp(body: OtpRequestDto): OtpRequestResponseDto {
            lastRequestedPhone = body.phone
            return OtpRequestResponseDto(sent = true, devOtp = "123456")
        }

        override suspend fun verifyOtp(body: OtpVerifyRequestDto): AuthTokensResponseDto {
            return AuthTokensResponseDto(
                accessToken = "access-123",
                refreshToken = "refresh-456",
                user = UserDto(
                    id = "u-1",
                    name = "Aditya",
                    phone = body.phone,
                    defaultMode = "MOTORCYCLE",
                    avatarTone = "TEAL",
                    createdAt = Instant.now().toString(),
                ),
            )
        }

        override fun refreshSync(body: RefreshRequestDto): Call<AuthTokensResponseDto> {
            throw UnsupportedOperationException("Not needed in this test")
        }
    }

    private class FakeWaySyncApi : WaySyncApi {
        var routeDelay = 0L
        var routeCalls = 0
        private var currentUser = UserDto(
            id = "u-1",
            name = "Aditya",
            phone = "+91 98765 43210",
            defaultMode = "MOTORCYCLE",
            avatarTone = "TEAL",
            createdAt = Instant.now().toString(),
        )
        private val groups = mutableListOf<GroupDto>()

        override suspend fun getMe(): UserDto = currentUser

        override suspend fun updateMe(body: UpdateProfileRequestDto): UserDto {
            currentUser = currentUser.copy(
                name = body.name ?: currentUser.name,
                defaultMode = body.defaultMode ?: currentUser.defaultMode,
                avatarTone = body.avatarTone ?: currentUser.avatarTone,
            )
            return currentUser
        }

        override suspend fun registerFcmToken(body: FcmTokenRequestDto) {}

        override suspend fun createGroup(body: CreateGroupRequestDto): GroupDto {
            val g = GroupDto(
                id = "g-${groups.size + 1}",
                name = body.name,
                description = body.description,
                ownerId = currentUser.id,
                inviteCode = "WAY-TEST01",
                expiresAt = body.expiresAt,
                createdAt = Instant.now().toString(),
                members = listOf(GroupMemberDto(currentUser, "OWNER", Instant.now().toString())),
            )
            groups.add(g)
            return g
        }

        override suspend fun listGroups(): List<GroupDto> = groups.toList()
        override suspend fun getGroup(id: String): GroupDto = groups.first { it.id == id }
        override suspend fun updateGroup(id: String, body: UpdateGroupRequestDto): GroupDto = getGroup(id)
        override suspend fun deleteGroup(id: String) { groups.removeAll { it.id == id } }
        override suspend fun createInvite(id: String, body: CreateInviteRequestDto): InviteDto =
            InviteDto("i-1", id, "WAY-TEST01")

        override suspend fun joinByCode(code: String): GroupDto = groups.first { it.inviteCode == code }
        override suspend fun changeMemberRole(groupId: String, userId: String, body: UpdateMemberRoleRequestDto): GroupDto =
            getGroup(groupId)
        override suspend fun removeMember(groupId: String, userId: String) {}

        private val trips = mutableListOf<TripDto>()

        override suspend fun createTrip(groupId: String, body: CreateTripRequestDto): TripDto {
            val t = TripDto(
                id = "t-${trips.size + 1}",
                groupId = groupId,
                name = body.name,
                activityLabel = body.activityLabel,
                destLat = body.destLat,
                destLng = body.destLng,
                destName = body.destName,
                status = "PLANNED",
                members = listOf(TripMemberDto(currentUser, body.travelMode, "LEAD", null, "OFF", Instant.now().toString())),
            )
            trips.add(t)
            return t
        }

        override suspend fun listGroupTrips(groupId: String) = trips.filter { it.groupId == groupId }
        override suspend fun postLocation(tripId: String, frame: OutgoingLocationFrame) {}
        override suspend fun listAlerts(tripId: String) = emptyList<SosEventDto>()

        override suspend fun getTrip(tripId: String): TripDto = trips.first { it.id == tripId }

        override suspend fun startTrip(tripId: String): TripDto =
            getTrip(tripId).copy(status = "ACTIVE", startedAt = Instant.now().toString()).also { updated ->
                trips.replaceAll { if (it.id == tripId) updated else it }
            }

        override suspend fun pauseTrip(tripId: String): TripDto =
            getTrip(tripId).copy(status = "PAUSED").also { updated ->
                trips.replaceAll { if (it.id == tripId) updated else it }
            }

        override suspend fun endTrip(tripId: String): TripDto =
            getTrip(tripId).copy(status = "COMPLETED", endedAt = Instant.now().toString()).also { updated ->
                trips.replaceAll { if (it.id == tripId) updated else it }
            }

        override suspend fun joinTrip(tripId: String, body: JoinTripRequestDto): TripDto = getTrip(tripId)
        override suspend fun updateMyTripPlan(tripId: String, body: UpdateTripMeRequestDto): TripDto = getTrip(tripId)

        override suspend fun getRouteOptions(
            tripId: String,
            mode: String,
            avoidTolls: Boolean,
            originLat: Double?,
            originLng: Double?,
        ): List<RouteOptionDto> {
            routeCalls++
            delay(routeDelay)
            return listOf(RouteOptionDto(
                id = "rt-1",
                tripId = tripId,
                userId = currentUser.id,
                mode = mode,
                provider = "fallback",
                name = "Via Old Highway",
                polyline = "_p~iF~ps|U_ulLnnqC_mqNvxq`@",
                distanceM = 74_000,
                durationS = 6_720,
                hasTolls = false,
            ))
        }

        override suspend fun postRouteOptions(tripId: String, body: RouteOptionsRequestDto): List<RouteOptionDto> =
            getRouteOptions(tripId, body.mode ?: "MOTORCYCLE", body.avoidTolls, body.originLat, body.originLng)

        override suspend fun selectRoute(tripId: String, body: SelectRouteRequestDto): TripDto = getTrip(tripId)

        override suspend fun createSyncPoint(tripId: String, body: CreateSyncPointRequestDto): SyncPointDto =
            SyncPointDto(
                id = "sp-1",
                tripId = tripId,
                name = body.name,
                lat = body.lat,
                lng = body.lng,
                radiusM = body.radiusM,
            )

        override suspend fun deleteSyncPoint(syncPointId: String) {}

        override suspend fun getActiveSos(tripId: String): List<SosEventDto> = emptyList()

        override suspend fun triggerSos(tripId: String, body: SosTriggerRequestDto): SosEventDto =
            SosEventDto(
                id = "sos-1",
                tripId = tripId,
                userId = currentUser.id,
                lat = body.lat,
                lng = body.lng,
                createdAt = Instant.now().toString(),
            )

        override suspend fun acknowledgeSos(eventId: String): SosEventDto =
            SosEventDto(
                id = eventId,
                tripId = "t-1",
                userId = currentUser.id,
                status = "ACKNOWLEDGED",
                acknowledgedBy = currentUser.id,
                responderName = currentUser.name,
                createdAt = Instant.now().toString(),
            )

        override suspend fun resolveSos(eventId: String): SosEventDto =
            SosEventDto(
                id = eventId,
                tripId = "t-1",
                userId = currentUser.id,
                status = "RESOLVED",
                createdAt = Instant.now().toString(),
                resolvedAt = Instant.now().toString(),
            )

        override suspend fun listEmergencyContacts(): List<EmergencyContactDto> = emptyList()

        override suspend fun addEmergencyContact(body: EmergencyContactRequestDto): EmergencyContactDto =
            EmergencyContactDto(id = "ec-1", userId = currentUser.id, name = body.name, phone = body.phone)

        override suspend fun deleteEmergencyContact(contactId: String) {}

        override suspend fun getTripSummary(tripId: String): TripSummaryDto =
            TripSummaryDto(tripId = tripId, name = "Trip", status = "COMPLETED")

        override suspend fun listMyTrips(): List<TripDto> = trips.toList()
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    @Test
    fun slowRoutesShareOneRequestAndReplacePreviewAfterTimeout() = runTest {
        val api = FakeWaySyncApi().apply { routeDelay = 2_500 }
        val tokens = InMemoryTokenStorage().apply { saveTokens("access", "refresh") }
        val ws = TripWebSocketClient(okhttp3.OkHttpClient(), tokens, kotlinx.serialization.json.Json)
        val repo = NetworkTripRepository(null, api, tokens, ws, FakeWaySyncRepository(), scope = backgroundScope)
        val trip = repo.createTrip(
            "g-1", "Sunday ride", "Ride",
            com.waysync.app.core.model.Place("Panvel", com.waysync.app.core.model.GeoPoint(18.99, 73.11)),
            com.waysync.app.core.model.Place("Tiger Point", com.waysync.app.core.model.GeoPoint(18.69, 73.37)),
            TravelMode.CAR, Instant.now(),
        )
        testScheduler.runCurrent()
        assertEquals(1, api.routeCalls) // Trip creation started prefetch before the screen opened.
        val first = async { repo.getRouteOptions(trip.id, TravelMode.CAR, false) }
        val second = async { repo.getRouteOptions(trip.id, TravelMode.CAR, false) }
        val routes = first.await()
        assertEquals(2_500L, testScheduler.currentTime)
        assertEquals("rt-1", routes.single().id)
        assertEquals(routes, second.await())
        assertEquals(routes, repo.trips.value.single().routes)
        assertEquals(1, api.routeCalls)
        val before = testScheduler.currentTime
        assertEquals("rt-1", repo.getRouteOptions(trip.id, TravelMode.CAR, false).single().id)
        assertEquals(before, testScheduler.currentTime)
    }

    @Test
    fun networkAuthAndGroupRepositoriesPersistTokensAndSyncSession() = runBlocking {
        val authApi = FakeAuthApi()
        val api = FakeWaySyncApi()
        val tokens = InMemoryTokenStorage()
        val session = InMemorySessionStorage()
        val fallback = FakeWaySyncRepository(sessionStorage = session)

        val authRepo = NetworkAuthRepository(authApi, api, tokens, session, fallback)
        val groupRepo = NetworkGroupRepository(api, tokens, fallback)

        assertNull(authRepo.currentUser.value)

        authRepo.requestOtp("+91 98765 43210")
        assertEquals("+91 98765 43210", authApi.lastRequestedPhone)

        assertTrue(authRepo.verifyOtp("+91 98765 43210", "123456"))
        assertEquals("access-123", tokens.accessToken())
        assertEquals("refresh-456", tokens.refreshToken())
        assertTrue(session.state.value.isSignedIn)

        assertTrue(session.state.value.isProfileComplete)
        assertEquals("Aditya", session.state.value.displayName)
        val restored = NetworkAuthRepository(authApi, api, tokens, session, fallback)
        assertEquals(authRepo.currentUser.value, restored.currentUser.value)

        authRepo.updateProfile("Aditya K", TravelMode.BICYCLE, AvatarTone.NAVY)
        assertEquals("Aditya K", authRepo.currentUser.value?.name)
        assertEquals(TravelMode.BICYCLE, session.state.value.preferredMode)

        val created = groupRepo.createGroup("Weekend Riders", "Panvel")
        assertEquals("WAY-TEST01", created.inviteCode)
        assertEquals(GroupRole.OWNER, created.members.single().role)

        val wsClient = TripWebSocketClient(okhttp3.OkHttpClient(), tokens, kotlinx.serialization.json.Json)
        val tripRepo = NetworkTripRepository(null, api, tokens, wsClient, fallback)
        val createdTrip = tripRepo.createTrip(
            groupId = created.id,
            name = "Lonavala Sunday Run",
            activityLabel = "Ride",
            origin = com.waysync.app.core.model.Place("Panvel", com.waysync.app.core.model.GeoPoint(18.990, 73.110)),
            destination = com.waysync.app.core.model.Place("Tiger Point", com.waysync.app.core.model.GeoPoint(18.694, 73.376)),
            mode = TravelMode.MOTORCYCLE,
            scheduledAt = Instant.now(),
        )
        val routeOptions = tripRepo.getRouteOptions(createdTrip.id, TravelMode.MOTORCYCLE, avoidTolls = false)
        assertEquals(1, routeOptions.size)
        assertEquals(3, routeOptions.single().polyline.size)

        authRepo.signOut()
        assertNull(tokens.accessToken())
        assertNull(authRepo.currentUser.value)
        assertFalse(session.state.value.isSignedIn)
    }
}
