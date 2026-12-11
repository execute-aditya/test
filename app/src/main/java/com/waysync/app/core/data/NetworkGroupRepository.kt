package com.waysync.app.core.data

import com.waysync.app.core.model.Group
import com.waysync.app.core.model.GroupRole
import com.waysync.app.core.model.User
import com.waysync.app.core.network.CreateGroupRequestDto
import com.waysync.app.core.network.TokenStorage
import com.waysync.app.core.network.UpdateMemberRoleRequestDto
import com.waysync.app.core.network.WaySyncApi
import com.waysync.app.core.network.toDomain
import java.io.IOException
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Network-backed [GroupRepository] for Phase 2 Slice 2A.
 * Falls back to [fallback] when unauthenticated (pre-backend dev session) or backend unreachable.
 */
class NetworkGroupRepository(
    private val api: WaySyncApi,
    private val tokenStorage: TokenStorage,
    private val fallback: FakeWaySyncRepository,
    scope: CoroutineScope? = null,
    userFlow: StateFlow<User?>? = null,
    private val localCache: WaySyncLocalCache = InMemoryLocalCache(),
) : GroupRepository {

    private val groupList = MutableStateFlow(
        if (!tokenStorage.accessToken().isNullOrBlank()) {
            localCache.loadGroups().map { it.toDomain() }
        } else {
            emptyList()
        },
    )
    override val groups: StateFlow<List<Group>> = groupList.asStateFlow()

    init {
        scope?.launch {
            refreshGroups()
        }
        if (scope != null && userFlow != null) {
            scope.launch {
                userFlow.collect { user ->
                    if (user != null) refreshGroups()
                    else {
                        localCache.clear()
                        groupList.value = emptyList()
                    }
                }
            }
        }
    }

    override suspend fun refreshGroups() {
        if (tokenStorage.accessToken().isNullOrBlank()) {
            groupList.value = emptyList()
            return
        }
        runCatching {
            val dtos = api.listGroups()
            localCache.saveGroups(dtos)
            groupList.value = dtos.map { it.toDomain() }
        }
    }

    override suspend fun createGroup(name: String, description: String, expiresAt: Instant?): Group {
        val tempId = "optimistic-${UUID.randomUUID()}"
        val optimistic = Group(
            id = tempId,
            name = name.trim(),
            description = description.trim(),
            members = emptyList(),
            inviteCode = "WAY-SYNC",
            createdAt = Instant.now(),
            expiresAt = expiresAt,
        )
        groupList.value = groupList.value + optimistic
        return try {
            val created = api.createGroup(
                CreateGroupRequestDto(
                    name = name.trim(),
                    description = description.trim(),
                    expiresAt = expiresAt?.toString(),
                ),
            ).toDomain()
            groupList.value = groupList.value.map { if (it.id == tempId) created else it }
            created
        } catch (t: Throwable) {
            groupList.value = groupList.value.filterNot { it.id == tempId }
            throw t
        }
    }

    override suspend fun joinGroup(inviteCode: String): Group {
        val clean = inviteCode.trim().uppercase()
        val joined = api.joinByCode(clean).toDomain()
        groupList.value = groupList.value.filterNot { it.id == joined.id } + joined
        return joined
    }

    override suspend fun leaveGroup(groupId: String) {
        val me = api.getMe()
        api.removeMember(groupId, me.id)
        groupList.value = groupList.value.filterNot { it.id == groupId }
    }

    override suspend fun changeRole(groupId: String, userId: String, role: GroupRole) {
        val updated = api.changeMemberRole(groupId, userId, UpdateMemberRoleRequestDto(role.name)).toDomain()
        groupList.value = groupList.value.map { if (it.id == groupId) updated else it }
    }
}
