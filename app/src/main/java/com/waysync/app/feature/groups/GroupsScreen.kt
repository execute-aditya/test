package com.waysync.app.feature.groups

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.waysync.app.core.designsystem.*
import com.waysync.app.core.model.Group
import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.delay

@Composable
fun GroupsScreen(
    uiState: GroupsUiState,
    onQueryChange: (String) -> Unit,
    onFilterChange: (GroupFilter) -> Unit,
    onGroupClick: (Group) -> Unit,
    onNewGroupClick: () -> Unit,
    modifier: Modifier = Modifier,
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
    val now = Instant.now()
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(WaySyncColors.Background),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = WaySyncLayout.PageMargin),
        ) {
            Text(
                text = "Groups",
                style = MaterialTheme.typography.titleLarge,
                color = WaySyncColors.Text,
                modifier = Modifier.padding(top = 14.dp, bottom = 14.dp),
            )

            Surface(
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                shape = MaterialTheme.shapes.small,
                color = WaySyncColors.Surface,
                border = BorderStroke(1.dp, WaySyncColors.Border),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Rounded.Search, contentDescription = null, tint = WaySyncColors.SecondaryText)
                    Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                        if (uiState.query.isEmpty()) {
                            Text(
                                text = "Search groups",
                                style = MaterialTheme.typography.bodyMedium,
                                color = WaySyncColors.Disabled,
                            )
                        }
                        BasicTextField(
                            value = uiState.query,
                            onValueChange = onQueryChange,
                            modifier = Modifier.fillMaxWidth(),
                            textStyle = MaterialTheme.typography.bodyMedium.copy(color = WaySyncColors.Text),
                            singleLine = true,
                            cursorBrush = SolidColor(WaySyncColors.Primary),
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterPill("All", uiState.filter == GroupFilter.ALL) { onFilterChange(GroupFilter.ALL) }
                FilterPill("Active", uiState.filter == GroupFilter.ACTIVE) { onFilterChange(GroupFilter.ACTIVE) }
                FilterPill("Expiring", uiState.filter == GroupFilter.EXPIRING) { onFilterChange(GroupFilter.EXPIRING) }
            }

            Spacer(Modifier.height(16.dp))

            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(bottom = 88.dp),
            ) {
                items(uiState.groups, key = { it.id }) { group ->
                    GroupCard(
                        group = group,
                        hasLiveTrip = group.id in uiState.activeTripGroupIds,
                        now = now,
                        onClick = { onGroupClick(group) },
                    )
                }
            }
        }

        ExtendedFloatingActionButton(
            onClick = onNewGroupClick,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = WaySyncLayout.PageMargin, bottom = 16.dp)
                .height(52.dp),
            shape = MaterialTheme.shapes.small,
            containerColor = WaySyncColors.Primary,
            contentColor = Color.White,
            elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 2.dp),
        ) {
            Icon(Icons.Rounded.Add, contentDescription = null)
            Spacer(Modifier.width(6.dp))
            Text("New group", style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun FilterPill(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        modifier = Modifier.heightIn(min = 36.dp),
        shape = CircleShape,
        color = if (selected) WaySyncColors.PrimaryTint else WaySyncColors.Surface,
        border = BorderStroke(1.dp, if (selected) WaySyncColors.Primary else WaySyncColors.Border),
        onClick = onClick,
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = if (selected) WaySyncColors.Primary else WaySyncColors.Text,
            )
        }
    }
}

@Composable
private fun GroupCard(
    group: Group,
    hasLiveTrip: Boolean,
    now: Instant,
    onClick: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        shape = MaterialTheme.shapes.medium,
        color = WaySyncColors.Surface,
        border = BorderStroke(1.dp, WaySyncColors.Border),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(group.name, style = MaterialTheme.typography.titleMedium, color = WaySyncColors.Text)
                    Text(
                        text = "${group.members.size} members",
                        style = MaterialTheme.typography.bodyMedium,
                        color = WaySyncColors.SecondaryText,
                    )
                }

                when {
                    hasLiveTrip -> {
                        Surface(
                            shape = CircleShape,
                            color = WaySyncColors.Surface,
                            border = BorderStroke(1.dp, WaySyncColors.Border),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(Modifier.size(8.dp).background(WaySyncColors.Positive, CircleShape))
                                Text("Trip live", style = MaterialTheme.typography.labelMedium, color = WaySyncColors.Text)
                            }
                        }
                    }
                    group.expiresAt != null -> {
                        val days = Duration.between(now, group.expiresAt).toDays().coerceAtLeast(1)
                        Surface(
                            shape = CircleShape,
                            color = WaySyncColors.Background,
                            border = BorderStroke(1.dp, WaySyncColors.Border),
                        ) {
                            Text(
                                text = "Expires in $days days",
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                                style = MaterialTheme.typography.labelMedium,
                                color = WaySyncColors.SecondaryText,
                            )
                        }
                    }
                    else -> {
                        Surface(
                            shape = CircleShape,
                            color = WaySyncColors.Background,
                            border = BorderStroke(1.dp, WaySyncColors.Border),
                        ) {
                            Text(
                                text = "Permanent",
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                                style = MaterialTheme.typography.labelMedium,
                                color = WaySyncColors.SecondaryText,
                            )
                        }
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy((-8).dp)) {
                group.members.take(5).forEach { member ->
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .background(member.user.avatarTone.color, CircleShape)
                            .border(2.dp, WaySyncColors.Surface, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = member.user.initials,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                        )
                    }
                }
            }
        }
    }
}
