package com.waysync.app.feature.groups

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.waysync.app.core.designsystem.*
import com.waysync.app.core.model.Group
import com.waysync.app.core.model.GroupRole
import com.waysync.app.core.model.SharingState
import com.waysync.app.core.model.Trip
import com.waysync.app.core.model.TripStatus
import java.time.Instant
import kotlinx.coroutines.delay

@Composable
fun GroupDetailsScreen(
    group: Group?,
    trips: List<Trip>,
    currentUserId: String,
    onBack: () -> Unit,
    onInvite: (Group) -> Unit,
    onStartTrip: (String) -> Unit,
    onOpenLiveMap: () -> Unit,
    onOpenTripSummary: (String) -> Unit,
    onChangeRole: (String, String, GroupRole) -> Unit,
    onLeaveGroup: (String) -> Unit,
    onRefresh: () -> Unit = {},
) {
    LifecycleResumeEffect(Unit) {
        onRefresh()
        onPauseOrDispose { }
    }
    LaunchedEffect(Unit) {
        while (true) {
            delay(4_000L)
            onRefresh()
        }
    }
    if (group == null) {
        Surface(color = WaySyncColors.Background) {
            Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.navigationBars)) {
                WaySyncTopBar(title = "Group", onBack = onBack)
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("Group not found", style = MaterialTheme.typography.bodyMedium, color = WaySyncColors.SecondaryText)
                }
            }
        }
        return
    }

    var showInviteSheet by remember { mutableStateOf(false) }
    var showOverflow by remember { mutableStateOf(false) }
    val groupTrips = trips.filter { it.groupId == group.id }
    val activeTrip = groupTrips.firstOrNull { it.status == TripStatus.ACTIVE }
    val pastTrips = groupTrips.filter { it.status == TripStatus.COMPLETED }
    val isOwner = group.ownerId == currentUserId

    if (showInviteSheet) {
        InviteMembersSheet(
            group = group,
            onDismiss = { showInviteSheet = false },
        )
    }

    Surface(color = WaySyncColors.Background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.navigationBars),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .heightIn(min = 56.dp)
                    .padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Go back", tint = WaySyncColors.Text)
                }
                Box {
                    IconButton(onClick = { showOverflow = true }) {
                        Icon(Icons.Rounded.MoreVert, contentDescription = "More options", tint = WaySyncColors.Text)
                    }
                    DropdownMenu(expanded = showOverflow, onDismissRequest = { showOverflow = false }) {
                        if (!isOwner) {
                            DropdownMenuItem(
                                text = { Text("Leave group", color = WaySyncColors.Alert) },
                                onClick = {
                                    showOverflow = false
                                    onLeaveGroup(group.id)
                                },
                            )
                        } else {
                            DropdownMenuItem(
                                text = { Text("Invite members") },
                                onClick = {
                                    showOverflow = false
                                    showInviteSheet = true
                                    onInvite(group)
                                },
                            )
                        }
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = WaySyncLayout.PageMargin)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val groupInitials = group.name.split(" ").filter { it.isNotBlank() }.take(2)
                        .joinToString("") { it.first().uppercase() }.ifBlank { "GR" }
                    InitialsAvatar(
                        initials = groupInitials,
                        background = WaySyncColors.Primary,
                        size = 64.dp,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(group.name, style = MaterialTheme.typography.titleLarge, color = WaySyncColors.Text)
                    if (group.description.isNotBlank()) {
                        Text(group.description, style = MaterialTheme.typography.bodyMedium, color = WaySyncColors.SecondaryText)
                    }
                    Text(
                        text = "${group.members.size} members, created ${group.createdAt.formatCompactDate()}",
                        style = MaterialTheme.typography.labelMedium,
                        color = WaySyncColors.SecondaryText,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    WaySyncSecondaryButton(
                        text = "Invite",
                        onClick = {
                            showInviteSheet = true
                            onInvite(group)
                        },
                        icon = Icons.Rounded.PersonAdd,
                        modifier = Modifier.weight(1f),
                    )
                    WaySyncPrimaryButton(
                        text = "Start trip",
                        onClick = { onStartTrip(group.id) },
                        modifier = Modifier.weight(1f),
                    )
                }

                if (activeTrip != null) {
                    val sharing = activeTrip.members.count { it.sharing == SharingState.SHARING }
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Active trip", style = MaterialTheme.typography.titleMedium, color = WaySyncColors.Text)
                        Surface(
                            modifier = Modifier.fillMaxWidth().clickable(onClick = onOpenLiveMap),
                            shape = MaterialTheme.shapes.medium,
                            color = WaySyncColors.PrimaryTint,
                            border = BorderStroke(1.dp, WaySyncColors.Border),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(16.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(activeTrip.name, style = MaterialTheme.typography.titleMedium, color = WaySyncColors.Text)
                                    Text(
                                        text = "$sharing of ${activeTrip.members.size} sharing",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = WaySyncColors.SecondaryText,
                                    )
                                }
                                StatusChip(ChipStatus.LIVE)
                            }
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Members", style = MaterialTheme.typography.titleMedium, color = WaySyncColors.Text)
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = WaySyncColors.Surface,
                        border = BorderStroke(1.dp, WaySyncColors.Border),
                    ) {
                        Column {
                            val now = Instant.now()
                            group.members.forEachIndexed { idx, gm ->
                                val activeMember = activeTrip?.members?.find { it.user.id == gm.user.id }
                                val isOnline = activeMember?.sharing == SharingState.SHARING
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable(enabled = isOwner && gm.user.id != currentUserId) {
                                            val next = if (gm.role == GroupRole.ADMIN) GroupRole.MEMBER else GroupRole.ADMIN
                                            onChangeRole(group.id, gm.user.id, next)
                                        }
                                        .padding(horizontal = 16.dp, vertical = 12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Box(Modifier.size(40.dp)) {
                                            InitialsAvatar(
                                                initials = gm.user.initials,
                                                background = gm.user.avatarTone.color,
                                                size = 40.dp,
                                            )
                                            if (isOnline) {
                                                Box(
                                                    modifier = Modifier
                                                        .align(Alignment.BottomEnd)
                                                        .size(12.dp)
                                                        .background(WaySyncColors.Positive, CircleShape)
                                                        .border(2.dp, WaySyncColors.Surface, CircleShape),
                                                )
                                            }
                                        }
                                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Text(gm.user.name, style = MaterialTheme.typography.titleMedium, color = WaySyncColors.Text)
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Icon(
                                                    imageVector = gm.user.defaultMode.icon,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(16.dp),
                                                    tint = gm.user.defaultMode.color,
                                                )
                                                Text(
                                                    text = androidx.compose.ui.res.stringResource(gm.user.defaultMode.labelRes),
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = WaySyncColors.SecondaryText,
                                                )
                                            }
                                        }
                                    }

                                    when {
                                        gm.role == GroupRole.OWNER -> RolePill("Owner", highlighted = true)
                                        gm.role == GroupRole.ADMIN -> RolePill("Admin", highlighted = false)
                                        activeMember != null && activeMember.sharing != SharingState.SHARING && activeMember.updatedAt != null -> {
                                            Text(
                                                text = "Last seen ${formatRelativeTime(activeMember.updatedAt, now)}",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = WaySyncColors.SecondaryText,
                                            )
                                        }
                                    }
                                }
                                if (idx < group.members.lastIndex) {
                                    HorizontalDivider(color = WaySyncColors.Border)
                                }
                            }
                        }
                    }
                }

                if (pastTrips.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Past trips", style = MaterialTheme.typography.titleMedium, color = WaySyncColors.Text)
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = WaySyncColors.Surface,
                            border = BorderStroke(1.dp, WaySyncColors.Border),
                        ) {
                            Column {
                                pastTrips.forEachIndexed { idx, trip ->
                                    val date = (trip.endedAt ?: trip.scheduledAt).formatCompactDate()
                                    val km = formatDistanceKm(trip.distanceMeters ?: 0)
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { onOpenTripSummary(trip.id) }
                                            .padding(horizontal = 16.dp, vertical = 14.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = "${trip.name}, $date · $km",
                                            style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                                            color = WaySyncColors.Text,
                                            modifier = Modifier.weight(1f),
                                        )
                                        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = WaySyncColors.SecondaryText)
                                    }
                                    if (idx < pastTrips.lastIndex) {
                                        HorizontalDivider(color = WaySyncColors.Border)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RolePill(label: String, highlighted: Boolean) {
    Surface(
        shape = CircleShape,
        color = if (highlighted) WaySyncColors.PrimaryTint else WaySyncColors.Background,
        border = if (highlighted) null else BorderStroke(1.dp, WaySyncColors.Border),
    ) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelMedium,
            color = if (highlighted) WaySyncColors.Primary else WaySyncColors.SecondaryText,
        )
    }
}
