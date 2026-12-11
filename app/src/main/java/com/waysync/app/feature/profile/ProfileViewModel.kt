package com.waysync.app.feature.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.waysync.app.core.data.AuthRepository
import com.waysync.app.core.data.GroupRepository
import com.waysync.app.core.data.SettingsRepository
import com.waysync.app.core.data.TripRepository
import com.waysync.app.core.model.BatteryMode
import com.waysync.app.core.model.EmergencyContact
import com.waysync.app.core.model.UserSettings
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ProfileUiState(
    val name: String = "Aditya",
    val initials: String = "AD",
    val phone: String = "+91 98765 43210",
    val tripCount: Int = 0,
    val totalDistanceKm: Int = 0,
    val groupCount: Int = 0,
    val emergencyContacts: List<EmergencyContact> = emptyList(),
)

@HiltViewModel
class ProfileViewModel @Inject constructor(
    private val auth: AuthRepository,
    groups: GroupRepository,
    trips: TripRepository,
    private val settingsRepo: SettingsRepository,
) : ViewModel() {

    val settings: StateFlow<UserSettings> = settingsRepo.settings

    val profileState: StateFlow<ProfileUiState> = combine(
        auth.currentUser,
        groups.groups,
        trips.trips,
        settingsRepo.settings,
    ) { user, groupList, tripList, userSettings ->
        val totalMeters = tripList.sumOf { it.distanceMeters ?: 0 }
        ProfileUiState(
            name = user?.name ?: "Aditya",
            initials = user?.initials ?: "AD",
            phone = user?.phone ?: "+91 98765 43210",
            tripCount = tripList.size,
            totalDistanceKm = (totalMeters / 1000).coerceAtLeast(0),
            groupCount = groupList.size,
            emergencyContacts = userSettings.emergencyContacts,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ProfileUiState())

    fun updateSettings(transform: (UserSettings) -> UserSettings) {
        viewModelScope.launch {
            settingsRepo.updateSettings(transform(settingsRepo.settings.value))
        }
    }

    fun setBatteryMode(mode: BatteryMode) = updateSettings { it.copy(batteryMode = mode) }

    fun saveEmergencyContact(name: String, phone: String) {
        val cleanName = name.trim()
        val cleanPhone = phone.trim()
        updateSettings { current ->
            val list = if (cleanName.isNotBlank() && cleanPhone.isNotBlank()) {
                listOf(EmergencyContact(cleanName, cleanPhone))
            } else emptyList()
            current.copy(emergencyContacts = list)
        }
    }

    fun clearHistoryRetention() = updateSettings { it.copy(historyDays = 0) }

    fun signOut(onSignedOut: () -> Unit) {
        viewModelScope.launch {
            auth.signOut()
            onSignedOut()
        }
    }
}
