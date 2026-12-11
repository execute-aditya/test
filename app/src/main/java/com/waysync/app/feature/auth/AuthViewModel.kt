package com.waysync.app.feature.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.waysync.app.core.data.AuthRepository
import com.waysync.app.core.data.NetworkAuthRepository
import com.waysync.app.core.data.SessionStorage
import com.waysync.app.core.data.SettingsRepository
import com.waysync.app.core.network.TokenStorage
import com.waysync.app.core.model.AvatarTone
import com.waysync.app.core.model.EmergencyContact
import com.waysync.app.core.model.TravelMode
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class AuthStep { OTP, PROFILE, HOME }
enum class StartupDestination { ONBOARDING, SIGN_IN, PROFILE_SETUP, HOME }
enum class AuthError { PHONE, CODE, NAME, CONTACT, SAVE }

data class AuthUiState(
    val phone: String = "",
    val code: String = "",
    val secondsLeft: Int = 0,
    val name: String = "",
    val mode: TravelMode = TravelMode.MOTORCYCLE,
    val avatarTone: AvatarTone = AvatarTone.TEAL,
    val contactName: String = "",
    val contactPhone: String = "",
    val error: AuthError? = null,
) {
    val formattedPhone: String get() = "+91 ${phone.take(5)} ${phone.drop(5)}"
}

@HiltViewModel
class AuthViewModel @Inject constructor(
    private val auth: AuthRepository,
    private val settings: SettingsRepository,
    private val sessionStorage: SessionStorage,
    private val tokenStorage: TokenStorage,
) : ViewModel() {
    private val state = MutableStateFlow(AuthUiState())
    val uiState = state.asStateFlow()
    private val steps = Channel<AuthStep>(Channel.BUFFERED)
    val navigation = steps.receiveAsFlow()
    private var countdown: Job? = null

    init {
        val session = sessionStorage.state.value
        if (session.isSignedIn && !session.isProfileComplete) loadExistingProfile()
    }

    fun startupDestination(): StartupDestination {
        val session = sessionStorage.state.value
        if (session.isSignedIn && auth is NetworkAuthRepository && tokenStorage.accessToken().isNullOrBlank()) {
            sessionStorage.setSignedIn(false)
            return StartupDestination.SIGN_IN
        }
        return when {
            session.isProfileComplete -> StartupDestination.HOME
            session.isSignedIn -> StartupDestination.PROFILE_SETUP
            session.hasCompletedOnboarding -> StartupDestination.SIGN_IN
            else -> StartupDestination.ONBOARDING
        }
    }

    fun completeOnboarding() {
        sessionStorage.setOnboardingCompleted(true)
    }

    fun editPhone(value: String) {
        val digits = value.filter { it in '0'..'9' }
        val local = if (digits.length == 12 && digits.startsWith("91")) digits.drop(2) else digits
        state.update { it.copy(phone = local.take(10), error = null) }
    }

    fun sendOtp() {
        if (state.value.phone.length != 10) {
            state.update { it.copy(error = AuthError.PHONE) }
            return
        }
        requestCode(resend = false)
    }

    fun resendOtp() {
        if (state.value.secondsLeft == 0 && state.value.phone.length == 10) requestCode(resend = true)
    }

    private fun requestCode(resend: Boolean) {
        countdown?.cancel()
        countdown = viewModelScope.launch {
            runCatching { auth.requestOtp(state.value.formattedPhone) }
                .onFailure {
                    state.update { it.copy(error = AuthError.PHONE) }
                    return@launch
                }
            state.update { it.copy(code = "", secondsLeft = 24, error = null) }
            if (!resend) steps.send(AuthStep.OTP)
            repeat(24) {
                delay(1000)
                state.update { it.copy(secondsLeft = it.secondsLeft - 1) }
            }
        }
    }

    fun changePhone() {
        countdown?.cancel()
        state.update { it.copy(code = "", secondsLeft = 0, error = null) }
    }

    fun editCode(value: String) {
        state.update { it.copy(code = value.filter { c -> c in '0'..'9' }.take(6), error = null) }
    }

    fun verify() {
        val input = state.value
        viewModelScope.launch {
            if (input.code.length == 6 && auth.verifyOtp(input.formattedPhone, input.code)) {
                if (auth.currentUser.value?.name.isNullOrBlank()) {
                    openProfile()
                } else {
                    changePhone()
                    steps.send(AuthStep.HOME)
                }
            } else {
                state.update { it.copy(error = AuthError.CODE) }
            }
        }
    }

    fun googleSignIn() {
        viewModelScope.launch {
            auth.signInWithGoogle()
            openProfile()
        }
    }

    private suspend fun openProfile() {
        changePhone()
        loadExistingProfile()
        steps.send(AuthStep.PROFILE)
    }

    fun loadExistingProfile() {
        val account = auth.currentUser.value ?: return
        val contact = settings.settings.value.emergencyContacts.firstOrNull()
        state.update {
            it.copy(
                name = account.name.trim(),
                mode = account.defaultMode,
                avatarTone = account.avatarTone,
                contactName = contact?.name.orEmpty(),
                contactPhone = contact?.phone.orEmpty(),
                error = null,
            )
        }
    }

    fun editName(name: String) = state.update { it.copy(name = name, error = null) }
    fun chooseMode(mode: TravelMode) = state.update { it.copy(mode = mode) }
    fun changeAvatar() = state.update {
        it.copy(avatarTone = AvatarTone.entries[(it.avatarTone.ordinal + 1) % AvatarTone.entries.size])
    }

    fun editContactName(value: String) = state.update { it.copy(contactName = value, error = null) }
    fun editContactPhone(value: String) = state.update { it.copy(contactPhone = value, error = null) }

    fun completeProfile() {
        val draft = state.value
        val hasContact = draft.contactName.isNotBlank() || draft.contactPhone.isNotBlank()
        val error = when {
            draft.name.isBlank() -> AuthError.NAME
            hasContact && (draft.contactName.isBlank() || draft.contactPhone.count(Char::isDigit) !in 7..15 ||
                draft.contactPhone.any { !it.isDigit() && it !in "+ ()-" }) -> AuthError.CONTACT
            else -> null
        }
        state.update { it.copy(error = error) }
        if (error != null) return
        viewModelScope.launch {
            try {
                auth.updateProfile(draft.name.trim(), draft.mode, draft.avatarTone)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                state.update { it.copy(error = AuthError.SAVE) }
                return@launch
            }
            val current = settings.settings.value
            val contacts = if (hasContact) {
                listOf(EmergencyContact(draft.contactName.trim(), draft.contactPhone.trim()))
            } else emptyList()
            settings.updateSettings(current.copy(emergencyContacts = contacts + current.emergencyContacts.drop(1)))
            steps.send(AuthStep.HOME)
        }
    }
}
