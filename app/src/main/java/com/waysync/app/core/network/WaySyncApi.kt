package com.waysync.app.core.network

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import retrofit2.Call
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Path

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
}
