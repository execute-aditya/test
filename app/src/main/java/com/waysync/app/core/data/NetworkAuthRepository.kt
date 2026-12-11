package com.waysync.app.core.data

import com.waysync.app.core.model.AvatarTone
import com.waysync.app.core.model.TravelMode
import com.waysync.app.core.model.User
import com.waysync.app.core.network.AuthApi
import com.waysync.app.core.network.OtpRequestDto
import com.waysync.app.core.network.OtpVerifyRequestDto
import com.waysync.app.core.network.TokenStorage
import com.waysync.app.core.network.UpdateProfileRequestDto
import com.waysync.app.core.network.WaySyncApi
import com.waysync.app.core.network.toDomain
import java.io.IOException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Network-backed [AuthRepository] for Phase 2 Slice 2A.
 * Persists JWTs in [TokenStorage] and mirrors profile/session flags into [SessionStorage].
 * Falls back to [fallback] only when the local dev backend is unreachable ([IOException]).
 */
class NetworkAuthRepository(
    private val authApi: AuthApi,
    private val api: WaySyncApi,
    private val tokenStorage: TokenStorage,
    private val sessionStorage: SessionStorage,
    private val fallback: FakeWaySyncRepository,
) : AuthRepository {

    private val user = MutableStateFlow(initialUser())
    override val currentUser: StateFlow<User?> = user.asStateFlow()

    private fun initialUser(): User? {
        val saved = sessionStorage.state.value
        if (!saved.isSignedIn) return null
        val name = saved.name.ifBlank { "Aditya" }
        return User(
            id = "aditya",
            name = name,
            phone = saved.phone.ifBlank { "+91 98765 43210" },
            defaultMode = saved.preferredMode,
            initials = name.take(2).uppercase(),
            avatarTone = saved.avatarTone,
        )
    }

    override suspend fun requestOtp(phone: String) {
        try {
            authApi.requestOtp(OtpRequestDto(phone))
        } catch (_: IOException) {
            fallback.requestOtp(phone)
        }
    }

    override suspend fun verifyOtp(phone: String, code: String): Boolean {
        return try {
            val response = authApi.verifyOtp(OtpVerifyRequestDto(phone, code))
            tokenStorage.saveTokens(response.accessToken, response.refreshToken)
            val domain = response.user.toDomain()
            applySignedInUser(domain)
            true
        } catch (_: IOException) {
            val ok = fallback.verifyOtp(phone, code)
            if (ok) user.value = fallback.currentUser.value
            ok
        } catch (_: Exception) {
            false
        }
    }

    override suspend fun signInWithGoogle() {
        // Google ID token exchange will be wired in a later slice; keep local dev sign-in working.
        fallback.signInWithGoogle()
        user.value = fallback.currentUser.value
    }

    override suspend fun signIn(phone: String) {
        fallback.signIn(phone)
        user.value = fallback.currentUser.value
    }

    override suspend fun updateProfile(name: String, defaultMode: TravelMode, avatarTone: AvatarTone?) {
        try {
            if (tokenStorage.accessToken() != null) {
                val updated = api.updateMe(
                    UpdateProfileRequestDto(
                        name = name.trim(),
                        defaultMode = defaultMode.name,
                        avatarTone = avatarTone?.name,
                    ),
                ).toDomain()
                applySignedInUser(updated)
                return
            }
        } catch (_: IOException) {
            // Fall through to local repository when dev backend is offline.
        }
        fallback.updateProfile(name, defaultMode, avatarTone)
        user.value = fallback.currentUser.value
    }

    override suspend fun signOut() {
        tokenStorage.clear()
        fallback.signOut()
        user.value = null
    }

    private fun applySignedInUser(account: User) {
        user.value = account
        sessionStorage.saveProfile(
            name = account.name,
            phone = account.phone,
            preferredMode = account.defaultMode,
            avatarTone = account.avatarTone,
        )
        sessionStorage.setSignedIn(true)
    }
}
