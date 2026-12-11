package com.waysync.app.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.waysync.app.core.data.AuthRepository
import com.waysync.app.core.data.GroupRepository
import com.waysync.app.core.data.SettingsRepository
import com.waysync.app.core.data.TripRepository
import com.waysync.app.core.model.AppNotification
import com.waysync.app.core.model.Group
import com.waysync.app.core.model.SharingState
import com.waysync.app.core.model.Trip
import com.waysync.app.core.model.TripStatus
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Duration
import java.time.Instant
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class HomeUiState(
    val userName: String = "Aditya",
    val unreadCount: Int = 0,
    val activeTrip: Trip? = null,
    val activeTripGroupName: String = "",
    val sharingCount: Int = 0,
    val totalMembers: Int = 0,
    val nextSyncPointName: String? = null,
    val mySyncEtaMinutes: Int? = null,
    val upcomingTrips: List<Pair<Trip, Group?>> = emptyList(),
    val recentTrip: Trip? = null,
)

@HiltViewModel
class HomeViewModel @Inject constructor(
    auth: AuthRepository,
    groups: GroupRepository,
    trips: TripRepository,
    private val settings: SettingsRepository,
) : ViewModel() {

    val homeState: StateFlow<HomeUiState> = combine(
        auth.currentUser,
        groups.groups,
        trips.trips,
        settings.notifications,
    ) { user, groupList, tripList, notifications ->
        val now = Instant.now()
        val groupById = groupList.associateBy { it.id }
        val active = tripList.firstOrNull { it.status == TripStatus.ACTIVE }
        val syncPoint = active?.activeSyncPoint
        val myEta = syncPoint?.arrivals?.get(user?.id)?.eta?.let {
            Duration.between(now, it).toMinutes().toInt().coerceAtLeast(1)
        }
        val upcoming = tripList
            .filter { it.status == TripStatus.PLANNED }
            .sortedBy { it.scheduledAt }
            .map { it to groupById[it.groupId] }
        val recent = tripList
            .filter { it.status == TripStatus.COMPLETED }
            .maxByOrNull { it.endedAt ?: it.scheduledAt }

        HomeUiState(
            userName = user?.name ?: "Aditya",
            unreadCount = notifications.count { !it.isRead },
            activeTrip = active,
            activeTripGroupName = active?.let { groupById[it.groupId]?.name }.orEmpty(),
            sharingCount = active?.members?.count { it.sharing == SharingState.SHARING } ?: 0,
            totalMembers = active?.members?.size ?: 0,
            nextSyncPointName = syncPoint?.place?.name,
            mySyncEtaMinutes = myEta,
            upcomingTrips = upcoming,
            recentTrip = recent,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState())

    val notifications: StateFlow<List<AppNotification>> = settings.notifications

    fun markRead(id: String) {
        viewModelScope.launch { settings.markRead(id) }
    }

    fun markAllRead() {
        viewModelScope.launch { settings.markAllRead() }
    }
}
