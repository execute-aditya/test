package com.waysync.app.core.data

import com.waysync.app.core.model.Group
import com.waysync.app.core.model.GroupRole
import com.waysync.app.core.network.CreateGroupRequestDto
import com.waysync.app.core.network.TokenStorage
import com.waysync.app.core.network.UpdateMemberRoleRequestDto
import com.waysync.app.core.network.WaySyncApi
import com.waysync.app.core.network.toDomain
import java.io.IOException
import java.time.Instant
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
) : GroupRepository {

    private val groupList = MutableStateFlow(fallback.groups.value)
    override val groups: StateFlow<List<Group>> = groupList.asStateFlow()

    init {
        scope?.launch {
            refreshGroups()
        }
    }

    suspend fun refreshGroups() {
        if (tokenStorage.accessToken() == null) {
            groupList.value = fallback.groups.value
            return
        }
        try {
            groupList.value = api.listGroups().map { it.toDomain() }
        } catch (_: IOException) {
            groupList.value = fallback.groups.value
        }
    }

    override suspend fun createGroup(name: String, description: String, expiresAt: Instant?): Group {
        if (tokenStorage.accessToken() != null) {
            try {
                val created = api.createGroup(
                    CreateGroupRequestDto(
                        name = name.trim(),
                        description = description.trim(),
                        expiresAt = expiresAt?.toString(),
                    ),
                ).toDomain()
                groupList.value = groupList.value + created
                return created
            } catch (_: IOException) {
                // Fall back when dev server is offline.
            }
        }
        return fallback.createGroup(name, description, expiresAt).also {
            groupList.value = fallback.groups.value
        }
    }

    override suspend fun joinGroup(inviteCode: String): Group {
        val clean = inviteCode.trim().uppercase()
        if (tokenStorage.accessToken() != null) {
            try {
                val joined = api.joinByCode(clean).toDomain()
                groupList.value = groupList.value.filterNot { it.id == joined.id } + joined
                return joined
            } catch (_: IOException) {
                // Fall back when dev server is offline.
            }
        }
        return fallback.joinGroup(clean).also {
            groupList.value = fallback.groups.value
        }
    }

    override suspend fun leaveGroup(groupId: String) {
        if (tokenStorage.accessToken() != null) {
            try {
                val me = api.getMe()
                api.removeMember(groupId, me.id)
                groupList.value = groupList.value.filterNot { it.id == groupId }
                return
            } catch (_: IOException) {
                // Fall back when dev server is offline.
            }
        }
        fallback.leaveGroup(groupId)
        groupList.value = fallback.groups.value
    }

    override suspend fun changeRole(groupId: String, userId: String, role: GroupRole) {
        if (tokenStorage.accessToken() != null) {
            try {
                val updated = api.changeMemberRole(groupId, userId, UpdateMemberRoleRequestDto(role.name)).toDomain()
                groupList.value = groupList.value.map { if (it.id == groupId) updated else it }
                return
            } catch (_: IOException) {
                // Fall back when dev server is offline.
            }
        }
        fallback.changeRole(groupId, userId, role)
        groupList.value = fallback.groups.value
    }
}
