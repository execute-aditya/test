package com.waysync.app.core.network

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import retrofit2.Call
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query

@Serializable
data class OtpRequestDto(val phone: String)

@Serializable
data class OtpRequestResponseDto(
    val sent: Boolean = true,
    @SerialName("dev_otp") val devOtp: String? = null,
)

@Serializable
data class OtpVerifyRequestDto(val phone: String, val code: String)

@Serializable
data class RefreshRequestDto(
    @SerialName("refresh_token") val refreshToken: String,
)

@Serializable
data class UserDto(
    val id: String,
    val name: String,
    val phone: String? = null,
    val email: String? = null,
    @SerialName("default_mode") val defaultMode: String = "MOTORCYCLE",
    @SerialName("avatar_tone") val avatarTone: String = "TEAL",
    @SerialName("avatar_url") val avatarUrl: String? = null,
    @SerialName("created_at") val createdAt: String,
)

@Serializable
data class AuthTokensResponseDto(
    @SerialName("access_token") val accessToken: String,
    @SerialName("refresh_token") val refreshToken: String,
    @SerialName("token_type") val tokenType: String = "bearer",
    @SerialName("is_new_user") val isNewUser: Boolean = false,
    val user: UserDto,
)

@Serializable
data class UpdateProfileRequestDto(
    val name: String? = null,
    @SerialName("default_mode") val defaultMode: String? = null,
    @SerialName("avatar_tone") val avatarTone: String? = null,
)

@Serializable
data class FcmTokenRequestDto(
    @SerialName("fcm_token") val fcmToken: String,
)

@Serializable
data class CreateGroupRequestDto(
    val name: String,
    val description: String = "",
    @SerialName("expires_at") val expiresAt: String? = null,
)

@Serializable
data class UpdateGroupRequestDto(
    val name: String? = null,
    val description: String? = null,
    @SerialName("expires_at") val expiresAt: String? = null,
)

@Serializable
data class CreateInviteRequestDto(
    @SerialName("expires_at") val expiresAt: String? = null,
    @SerialName("max_uses") val maxUses: Int? = null,
)

@Serializable
data class InviteDto(
    val id: String,
    @SerialName("group_id") val groupId: String,
    val code: String,
    @SerialName("expires_at") val expiresAt: String? = null,
    @SerialName("max_uses") val maxUses: Int? = null,
    val uses: Int = 0,
)

@Serializable
data class GroupMemberDto(
    val user: UserDto,
    val role: String,
    @SerialName("joined_at") val joinedAt: String,
)

@Serializable
data class GroupDto(
    val id: String,
    val name: String,
    val description: String = "",
    @SerialName("owner_id") val ownerId: String,
    @SerialName("invite_code") val inviteCode: String = "",
    @SerialName("expires_at") val expiresAt: String? = null,
    @SerialName("created_at") val createdAt: String,
    val members: List<GroupMemberDto> = emptyList(),
)

@Serializable
data class UpdateMemberRoleRequestDto(val role: String)

@Serializable
data class CreateTripRequestDto(
    val name: String,
    @SerialName("activity_label") val activityLabel: String = "Ride",
    @SerialName("origin_lat") val originLat: Double? = null,
    @SerialName("origin_lng") val originLng: Double? = null,
    @SerialName("origin_name") val originName: String = "Current Location",
    @SerialName("dest_lat") val destLat: Double,
    @SerialName("dest_lng") val destLng: Double,
    @SerialName("dest_name") val destName: String,
    @SerialName("travel_mode") val travelMode: String = "MOTORCYCLE",
)

@Serializable
data class JoinTripRequestDto(
    @SerialName("travel_mode") val travelMode: String = "MOTORCYCLE",
)

@Serializable
data class UpdateTripMeRequestDto(
    @SerialName("travel_mode") val travelMode: String? = null,
    @SerialName("trip_role") val tripRole: String? = null,
)

@Serializable
data class TripMemberDto(
    val user: UserDto,
    @SerialName("travel_mode") val travelMode: String = "MOTORCYCLE",
    @SerialName("trip_role") val tripRole: String = "REGULAR",
    @SerialName("selected_route_id") val selectedRouteId: String? = null,
    @SerialName("sharing_state") val sharingState: String = "OFF",
    @SerialName("joined_at") val joinedAt: String,
)

@Serializable
data class TripDto(
    val id: String,
    @SerialName("group_id") val groupId: String,
    val name: String,
    @SerialName("activity_label") val activityLabel: String = "Ride",
    @SerialName("origin_lat") val originLat: Double? = null,
    @SerialName("origin_lng") val originLng: Double? = null,
    @SerialName("origin_name") val originName: String? = null,
    @SerialName("dest_lat") val destLat: Double,
    @SerialName("dest_lng") val destLng: Double,
    @SerialName("dest_name") val destName: String,
    val status: String = "PLANNED",
    @SerialName("started_at") val startedAt: String? = null,
    @SerialName("ended_at") val endedAt: String? = null,
    val members: List<TripMemberDto> = emptyList(),
    @SerialName("sync_points") val syncPoints: List<SyncPointDto>? = null,
    val locations: List<LocationDto> = emptyList(),
    @SerialName("selected_routes") val selectedRoutes: List<RouteOptionDto> = emptyList(),
)

@Serializable
data class LocationDto(
    @SerialName("user_id") val userId: String,
    val lat: Double,
    val lng: Double,
    val speed: Double? = null,
    @SerialName("speed_kmh") val speedKmh: Double? = null,
    val bearing: Float? = null,
    @SerialName("battery_percent") val batteryPercent: Int? = null,
    @SerialName("is_charging") val isCharging: Boolean? = null,
    val ts: String,
)

@Serializable
data class RouteStepDto(
    @SerialName("step_index") val stepIndex: Int,
    val instruction: String,
    val maneuver: String,
    @SerialName("distance_m") val distanceM: Int,
    @SerialName("duration_s") val durationS: Int,
    @SerialName("start_lat") val startLat: Double,
    @SerialName("start_lng") val startLng: Double,
    @SerialName("end_lat") val endLat: Double,
    @SerialName("end_lng") val endLng: Double,
)

@Serializable
data class TrafficSegmentDto(
    @SerialName("start_lat") val startLat: Double,
    @SerialName("start_lng") val startLng: Double,
    @SerialName("end_lat") val endLat: Double,
    @SerialName("end_lng") val endLng: Double,
    val level: String,
    @SerialName("speed_kmh") val speedKmh: Float = 0f,
)

@Serializable
data class RouteOptionDto(
    val id: String,
    @SerialName("trip_id") val tripId: String,
    @SerialName("user_id") val userId: String,
    val mode: String,
    val provider: String = "fallback",
    val name: String,
    val polyline: String,
    @SerialName("distance_m") val distanceM: Int,
    @SerialName("duration_s") val durationS: Int,
    @SerialName("has_tolls") val hasTolls: Boolean = false,
    val note: String? = null,
    val steps: List<RouteStepDto> = emptyList(),
    @SerialName("traffic_segments") val trafficSegments: List<TrafficSegmentDto> = emptyList(),
    @SerialName("traffic_summary") val trafficSummary: String? = null,
    @SerialName("traffic_delay_s") val trafficDelayS: Int = 0,
)

@Serializable
data class WaypointDto(
    val lat: Double,
    val lng: Double,
    val label: String = "Sync Point",
)

@Serializable
data class RouteOptionsRequestDto(
    val mode: String? = null,
    @SerialName("avoid_tolls") val avoidTolls: Boolean = false,
    @SerialName("origin_lat") val originLat: Double? = null,
    @SerialName("origin_lng") val originLng: Double? = null,
    val waypoints: List<WaypointDto> = emptyList(),
)

@Serializable
data class SelectRouteRequestDto(
    val id: String? = null,
    val mode: String,
    val provider: String = "fallback",
    val polyline: String,
    @SerialName("distance_m") val distanceM: Int,
    @SerialName("duration_s") val durationS: Int,
    @SerialName("route_summary") val routeSummary: String? = null,
)

@Serializable
data class CreateSyncPointRequestDto(
    val name: String,
    val lat: Double,
    val lng: Double,
    @SerialName("radius_m") val radiusM: Int = 100,
)

@Serializable
data class SyncArrivalDto(
    @SerialName("user_id") val userId: String,
    @SerialName("arrived_at") val arrivedAt: String,
)

@Serializable
data class SyncPointDto(
    val id: String,
    @SerialName("trip_id") val tripId: String,
    val name: String,
    val lat: Double,
    val lng: Double,
    @SerialName("order_index") val orderIndex: Int = 0,
    val status: String = "ACTIVE",
    @SerialName("radius_m") val radiusM: Int = 75,
    val arrivals: List<SyncArrivalDto> = emptyList(),
)

@Serializable
data class SosTriggerRequestDto(
    val lat: Double? = null,
    val lng: Double? = null,
)

@Serializable
data class SosEventDto(
    val id: String,
    @SerialName("trip_id") val tripId: String,
    @SerialName("user_id") val userId: String,
    val lat: Double? = null,
    val lng: Double? = null,
    val status: String = "SENT",
    @SerialName("acknowledged_by") val acknowledgedBy: String? = null,
    @SerialName("responder_name") val responderName: String? = null,
    val responders: List<String> = emptyList(),
    @SerialName("created_at") val createdAt: String,
    @SerialName("resolved_at") val resolvedAt: String? = null,
)

@Serializable
data class EmergencyContactRequestDto(val name: String, val phone: String)

@Serializable
data class EmergencyContactDto(
    val id: String,
    @SerialName("user_id") val userId: String,
    val name: String,
    val phone: String,
)

@Serializable
data class MemberSummaryDto(
    @SerialName("user_id") val userId: String,
    val name: String,
    @SerialName("travel_mode") val travelMode: String,
    @SerialName("distance_m") val distanceM: Int,
    @SerialName("arrived_count") val arrivedCount: Int,
)

@Serializable
data class TripSummaryDto(
    @SerialName("trip_id") val tripId: String,
    val name: String,
    val status: String,
    @SerialName("started_at") val startedAt: String? = null,
    @SerialName("ended_at") val endedAt: String? = null,
    @SerialName("duration_seconds") val durationSeconds: Int = 0,
    @SerialName("distance_m") val distanceM: Int = 0,
    @SerialName("member_count") val memberCount: Int = 0,
    @SerialName("sync_points") val syncPoints: List<SyncPointDto> = emptyList(),
    val members: List<MemberSummaryDto> = emptyList(),
    @SerialName("destination_name") val destinationName: String = "",
)

interface AuthApi {
    @POST("auth/otp/request")
    suspend fun requestOtp(@Body body: OtpRequestDto): OtpRequestResponseDto

    @POST("auth/otp/verify")
    suspend fun verifyOtp(@Body body: OtpVerifyRequestDto): AuthTokensResponseDto

    @POST("auth/refresh")
    fun refreshSync(@Body body: RefreshRequestDto): Call<AuthTokensResponseDto>
}

interface WaySyncApi {
    @GET("me")
    suspend fun getMe(): UserDto

    @PATCH("me")
    suspend fun updateMe(@Body body: UpdateProfileRequestDto): UserDto

    @POST("me/fcm-token")
    suspend fun registerFcmToken(@Body body: FcmTokenRequestDto)

    @POST("groups")
    suspend fun createGroup(@Body body: CreateGroupRequestDto): GroupDto

    @GET("groups")
    suspend fun listGroups(): List<GroupDto>

    @GET("groups/{id}")
    suspend fun getGroup(@Path("id") id: String): GroupDto

    @PATCH("groups/{id}")
    suspend fun updateGroup(@Path("id") id: String, @Body body: UpdateGroupRequestDto): GroupDto

    @DELETE("groups/{id}")
    suspend fun deleteGroup(@Path("id") id: String)

    @POST("groups/{id}/invites")
    suspend fun createInvite(@Path("id") id: String, @Body body: CreateInviteRequestDto): InviteDto

    @POST("invites/{code}/join")
    suspend fun joinByCode(@Path("code") code: String): GroupDto

    @PATCH("groups/{id}/members/{userId}")
    suspend fun changeMemberRole(
        @Path("id") groupId: String,
        @Path("userId") userId: String,
        @Body body: UpdateMemberRoleRequestDto,
    ): GroupDto

    @DELETE("groups/{id}/members/{userId}")
    suspend fun removeMember(
        @Path("id") groupId: String,
        @Path("userId") userId: String,
    )

    @POST("groups/{id}/trips")
    suspend fun createTrip(
        @Path("id") groupId: String,
        @Body body: CreateTripRequestDto,
    ): TripDto

    @GET("groups/{id}/trips")
    suspend fun listGroupTrips(@Path("id") groupId: String): List<TripDto>

    @POST("trips/{id}/locations")
    suspend fun postLocation(@Path("id") tripId: String, @Body frame: OutgoingLocationFrame)

    @GET("trips/{id}")
    suspend fun getTrip(@Path("id") tripId: String): TripDto

    @POST("trips/{id}/start")
    suspend fun startTrip(@Path("id") tripId: String): TripDto

    @POST("trips/{id}/pause")
    suspend fun pauseTrip(@Path("id") tripId: String): TripDto

    @POST("trips/{id}/end")
    suspend fun endTrip(@Path("id") tripId: String): TripDto

    @POST("trips/{id}/join")
    suspend fun joinTrip(
        @Path("id") tripId: String,
        @Body body: JoinTripRequestDto,
    ): TripDto

    @PATCH("trips/{id}/me")
    suspend fun updateMyTripPlan(
        @Path("id") tripId: String,
        @Body body: UpdateTripMeRequestDto,
    ): TripDto

    @GET("trips/{id}/route-options")
    suspend fun getRouteOptions(
        @Path("id") tripId: String,
        @Query("mode") mode: String,
        @Query("avoid_tolls") avoidTolls: Boolean = false,
        @Query("origin_lat") originLat: Double? = null,
        @Query("origin_lng") originLng: Double? = null,
    ): List<RouteOptionDto>

    @POST("trips/{id}/route-options")
    suspend fun postRouteOptions(
        @Path("id") tripId: String,
        @Body body: RouteOptionsRequestDto,
    ): List<RouteOptionDto>

    @PUT("trips/{id}/me/route")
    suspend fun selectRoute(
        @Path("id") tripId: String,
        @Body body: SelectRouteRequestDto,
    ): TripDto

    @POST("trips/{id}/sync-points")
    suspend fun createSyncPoint(
        @Path("id") tripId: String,
        @Body body: CreateSyncPointRequestDto,
    ): SyncPointDto

    @DELETE("sync-points/{id}")
    suspend fun deleteSyncPoint(@Path("id") syncPointId: String)

    @GET("trips/{id}/alerts")
    suspend fun listAlerts(@Path("id") tripId: String): List<SosEventDto>

    @GET("trips/{id}/sos")
    suspend fun getActiveSos(@Path("id") tripId: String): List<SosEventDto>

    @POST("trips/{id}/sos")
    suspend fun triggerSos(
        @Path("id") tripId: String,
        @Body body: SosTriggerRequestDto,
    ): SosEventDto

    @POST("sos/{id}/acknowledge")
    suspend fun acknowledgeSos(@Path("id") eventId: String): SosEventDto

    @POST("sos/{id}/resolve")
    suspend fun resolveSos(@Path("id") eventId: String): SosEventDto

    @GET("me/emergency-contacts")
    suspend fun listEmergencyContacts(): List<EmergencyContactDto>

    @POST("me/emergency-contacts")
    suspend fun addEmergencyContact(@Body body: EmergencyContactRequestDto): EmergencyContactDto

    @DELETE("me/emergency-contacts/{id}")
    suspend fun deleteEmergencyContact(@Path("id") contactId: String)

    @GET("trips/{id}/summary")
    suspend fun getTripSummary(@Path("id") tripId: String): TripSummaryDto

    @GET("me/trips")
    suspend fun listMyTrips(): List<TripDto>
}
