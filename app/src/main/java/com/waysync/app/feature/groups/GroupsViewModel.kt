package com.waysync.app.feature.groups

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.waysync.app.core.data.AuthRepository
import com.waysync.app.core.data.GroupRepository
import com.waysync.app.core.data.TripRepository
import com.waysync.app.core.model.Group
import com.waysync.app.core.model.GroupRole
import com.waysync.app.core.model.Trip
import com.waysync.app.core.model.TripStatus
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Instant
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class GroupFilter { ALL, ACTIVE, EXPIRING }
enum class AddGroupTab { CREATE, JOIN }

data class GroupsUiState(
    val query: String = "",
    val filter: GroupFilter = GroupFilter.ALL,
    val groups: List<Group> = emptyList(),
    val activeTripGroupIds: Set<String> = emptySet(),
)

data class AddGroupUiState(
    val tab: AddGroupTab = AddGroupTab.CREATE,
    val name: String = "",
    val description: String = "",
    val expires: Boolean = false,
    val expiryInstant: Instant? = null,
    val inviteCode: String = "",
    val error: String? = null,
)

@HiltViewModel
class GroupsViewModel @Inject constructor(
    private val auth: AuthRepository,
    private val groupRepo: GroupRepository,
    private val tripRepo: TripRepository,
) : ViewModel() {

    private val query = MutableStateFlow("")
    private val filter = MutableStateFlow(GroupFilter.ALL)
    private val addDraft = MutableStateFlow(AddGroupUiState())
    val addState = addDraft.asStateFlow()

    private val events = Channel<String>(Channel.BUFFERED)
    val groupOpened = events.receiveAsFlow()

    val groupsState: StateFlow<GroupsUiState> = combine(
        query,
        filter,
        groupRepo.groups,
        tripRepo.trips,
    ) { q, f, groupList, tripList ->
        val activeIds = tripList.filter { it.status == TripStatus.ACTIVE }.map { it.groupId }.toSet()
        val filtered = groupList.filter { group ->
            val matchesQuery = q.isBlank() || group.name.contains(q.trim(), ignoreCase = true)
            val matchesFilter = when (f) {
                GroupFilter.ALL -> true
                GroupFilter.ACTIVE -> group.id in activeIds
                GroupFilter.EXPIRING -> group.expiresAt != null
            }
            matchesQuery && matchesFilter
        }
        GroupsUiState(
            query = q,
            filter = f,
            groups = filtered,
            activeTripGroupIds = activeIds,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), GroupsUiState())

    val allGroups: StateFlow<List<Group>> = groupRepo.groups
    val allTrips: StateFlow<List<Trip>> = tripRepo.trips
    val currentUserId: String get() = auth.currentUser.value?.id.orEmpty()

    fun setQuery(value: String) {
        query.value = value
    }

    fun setFilter(value: GroupFilter) {
        filter.value = value
    }

    fun initAddTab(tab: AddGroupTab) {
        addDraft.update { it.copy(tab = tab, error = null) }
    }

    fun setAddTab(tab: AddGroupTab) {
        addDraft.update { it.copy(tab = tab, error = null) }
    }

    fun setGroupName(name: String) {
        addDraft.update { it.copy(name = name, error = null) }
    }

    fun setGroupDescription(desc: String) {
        addDraft.update { it.copy(description = desc, error = null) }
    }

    fun setExpires(expires: Boolean, expiryInstant: Instant? = addDraft.value.expiryInstant) {
        addDraft.update { it.copy(expires = expires, expiryInstant = expiryInstant, error = null) }
    }

    fun setInviteCode(code: String) {
        val clean = code.uppercase().filter { it.isLetterOrDigit() }.take(6)
        addDraft.update { it.copy(inviteCode = clean, error = null) }
    }

    fun fillSampleQrCode() {
        addDraft.update { it.copy(tab = AddGroupTab.JOIN, inviteCode = "PEDAL1", error = null) }
    }

    fun createGroup() {
        val draft = addDraft.value
        if (draft.name.isBlank()) {
            addDraft.update { it.copy(error = "Enter a group name.") }
            return
        }
        val expiry = if (draft.expires) {
            draft.expiryInstant ?: Instant.now().plusSeconds(7 * 86400)
        } else null
        if (draft.expires && expiry != null && expiry <= Instant.now()) {
            addDraft.update { it.copy(error = "Choose a future expiry date.") }
            return
        }
        viewModelScope.launch {
            runCatching {
                groupRepo.createGroup(draft.name, draft.description, expiry)
            }.onSuccess { created ->
                addDraft.value = AddGroupUiState()
                events.send(created.id)
            }.onFailure { err ->
                addDraft.update { it.copy(error = err.message ?: "Unable to create group.") }
            }
        }
    }

    fun joinGroup() {
        val raw = addDraft.value.inviteCode.trim().uppercase()
        if (raw.length < 6) {
            addDraft.update { it.copy(error = "Enter the 6-character group code.") }
            return
        }
        val normalized = if (raw.startsWith("WAY-")) raw else "WAY-$raw"
        viewModelScope.launch {
            runCatching {
                groupRepo.joinGroup(normalized)
            }.onSuccess { joined ->
                addDraft.value = AddGroupUiState()
                events.send(joined.id)
            }.onFailure {
                addDraft.update { it.copy(error = "No group found for code $normalized. Try PEDAL1.") }
            }
        }
    }

    fun changeRole(groupId: String, userId: String, role: GroupRole) {
        viewModelScope.launch {
            runCatching { groupRepo.changeRole(groupId, userId, role) }
        }
    }

    private var refreshJob: Job? = null

    fun refreshGroups(groupId: String? = null) {
        if (refreshJob?.isActive == true) return
        refreshJob = viewModelScope.launch {
            launch { groupRepo.refreshGroups() }
            launch {
                runCatching {
                    if (groupId == null) tripRepo.refreshMyTrips() else tripRepo.refreshGroupTrips(groupId)
                }
            }
        }
    }

    fun leaveGroup(groupId: String, onLeft: () -> Unit) {
        viewModelScope.launch {
            runCatching { groupRepo.leaveGroup(groupId) }
                .onSuccess { onLeft() }
        }
    }
}
