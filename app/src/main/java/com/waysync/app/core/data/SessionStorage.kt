package com.waysync.app.core.data

import android.content.Context
import android.content.SharedPreferences
import com.waysync.app.core.model.AvatarTone
import com.waysync.app.core.model.TravelMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class SessionState(
    val hasCompletedOnboarding: Boolean = false,
    val isSignedIn: Boolean = false,
    val name: String = "",
    val phone: String = "",
    val preferredMode: TravelMode = TravelMode.MOTORCYCLE,
    val avatarTone: AvatarTone = AvatarTone.TEAL,
    val emergencyContactName: String = "",
    val emergencyContactPhone: String = "",
    val userId: String = "",
) {
    val displayName: String get() = name
    val isProfileComplete: Boolean get() = isSignedIn && displayName.isNotBlank()
}

interface SessionStorage {
    val state: StateFlow<SessionState>
    fun setOnboardingCompleted(completed: Boolean = true)
    fun setSignedIn(signedIn: Boolean)
    fun saveProfile(
        name: String,
        phone: String,
        preferredMode: TravelMode,
        avatarTone: AvatarTone,
        userId: String = "",
    )
    fun saveEmergencyContact(name: String, phone: String)
}

class InMemorySessionStorage(
    initial: SessionState = SessionState(),
) : SessionStorage {
    private val _state = MutableStateFlow(initial)
    override val state: StateFlow<SessionState> = _state.asStateFlow()

    override fun setOnboardingCompleted(completed: Boolean) {
        _state.update { it.copy(hasCompletedOnboarding = completed) }
    }

    override fun setSignedIn(signedIn: Boolean) {
        _state.update { it.copy(isSignedIn = signedIn) }
    }

    override fun saveProfile(
        name: String,
        phone: String,
        preferredMode: TravelMode,
        avatarTone: AvatarTone,
        userId: String,
    ) {
        _state.update {
            it.copy(
                userId = userId,
                name = name,
                phone = phone,
                preferredMode = preferredMode,
                avatarTone = avatarTone,
            )
        }
    }

    override fun saveEmergencyContact(name: String, phone: String) {
        _state.update {
            it.copy(
                emergencyContactName = name,
                emergencyContactPhone = phone,
            )
        }
    }
}

class SharedPreferencesSessionStorage(
    context: Context,
) : SessionStorage {
    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _state = MutableStateFlow(read())
    override val state: StateFlow<SessionState> = _state.asStateFlow()

    private fun read(): SessionState {
        val modeName = prefs.getString(KEY_MODE, TravelMode.MOTORCYCLE.name)
        val toneName = prefs.getString(KEY_AVATAR_TONE, AvatarTone.TEAL.name)
        return SessionState(
            hasCompletedOnboarding = prefs.getBoolean(KEY_ONBOARDING, false),
            isSignedIn = prefs.getBoolean(KEY_SIGNED_IN, false),
            userId = prefs.getString(KEY_USER_ID, "").orEmpty(),
            name = prefs.getString(KEY_NAME, "").orEmpty(),
            phone = prefs.getString(KEY_PHONE, "").orEmpty(),
            preferredMode = runCatching { TravelMode.valueOf(modeName.orEmpty()) }
                .getOrDefault(TravelMode.MOTORCYCLE),
            avatarTone = runCatching { AvatarTone.valueOf(toneName.orEmpty()) }
                .getOrDefault(AvatarTone.TEAL),
            emergencyContactName = prefs.getString(KEY_CONTACT_NAME, "").orEmpty(),
            emergencyContactPhone = prefs.getString(KEY_CONTACT_PHONE, "").orEmpty(),
        )
    }

    override fun setOnboardingCompleted(completed: Boolean) {
        prefs.edit().putBoolean(KEY_ONBOARDING, completed).apply()
        _state.update { it.copy(hasCompletedOnboarding = completed) }
    }

    override fun setSignedIn(signedIn: Boolean) {
        prefs.edit().putBoolean(KEY_SIGNED_IN, signedIn).apply()
        _state.update { it.copy(isSignedIn = signedIn) }
    }

    override fun saveProfile(
        name: String,
        phone: String,
        preferredMode: TravelMode,
        avatarTone: AvatarTone,
        userId: String,
    ) {
        prefs.edit()
            .putString(KEY_USER_ID, userId)
            .putString(KEY_NAME, name)
            .putString(KEY_PHONE, phone)
            .putString(KEY_MODE, preferredMode.name)
            .putString(KEY_AVATAR_TONE, avatarTone.name)
            .apply()
        _state.update {
            it.copy(
                userId = userId,
                name = name,
                phone = phone,
                preferredMode = preferredMode,
                avatarTone = avatarTone,
            )
        }
    }

    override fun saveEmergencyContact(name: String, phone: String) {
        prefs.edit()
            .putString(KEY_CONTACT_NAME, name)
            .putString(KEY_CONTACT_PHONE, phone)
            .apply()
        _state.update {
            it.copy(
                emergencyContactName = name,
                emergencyContactPhone = phone,
            )
        }
    }

    companion object {
        const val PREFS_NAME = "waysync_session"
        private const val KEY_ONBOARDING = "has_completed_onboarding"
        private const val KEY_SIGNED_IN = "is_signed_in"
        private const val KEY_USER_ID = "user_id"
        private const val KEY_NAME = "name"
        private const val KEY_PHONE = "phone"
        private const val KEY_MODE = "preferred_mode"
        private const val KEY_AVATAR_TONE = "avatar_tone"
        private const val KEY_CONTACT_NAME = "emergency_contact_name"
        private const val KEY_CONTACT_PHONE = "emergency_contact_phone"
    }
}
