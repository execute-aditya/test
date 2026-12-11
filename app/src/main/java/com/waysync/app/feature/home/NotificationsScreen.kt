package com.waysync.app.feature.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.waysync.app.core.designsystem.*
import com.waysync.app.core.model.AppNotification
import com.waysync.app.core.model.NotificationType
import java.time.Duration
import java.time.Instant

@Composable
fun NotificationsScreen(
    notifications: List<AppNotification>,
    onBack: () -> Unit,
    onMarkAllRead: () -> Unit,
    onNotificationClick: (AppNotification) -> Unit,
) {
    val now = Instant.now()
    val today = notifications.filter { Duration.between(it.createdAt, now).toHours() < 20 }
    val earlier = notifications.filterNot { it in today }

    Surface(color = WaySyncColors.Background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.navigationBars),
        ) {
            WaySyncTopBar(
                title = "Notifications",
                onBack = onBack,
                actions = {
                    TextButton(onClick = onMarkAllRead) {
                        Text(
                            text = "Mark all read",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = WaySyncColors.Primary,
                        )
                    }
                },
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = WaySyncLayout.PageMargin, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                if (today.isNotEmpty()) {
                    NotificationSection(
                        title = "Today",
                        items = today,
                        now = now,
                        onItemClick = onNotificationClick,
                    )
                }
                if (earlier.isNotEmpty()) {
                    NotificationSection(
                        title = "Earlier",
                        items = earlier,
                        now = now,
                        onItemClick = onNotificationClick,
                    )
                }
                if (notifications.isEmpty()) {
                    WaySyncCard {
                        Text(
                            text = "You're all caught up.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = WaySyncColors.SecondaryText,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NotificationSection(
    title: String,
    items: List<AppNotification>,
    now: Instant,
    onItemClick: (AppNotification) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = WaySyncColors.SecondaryText,
        )
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = WaySyncColors.Surface,
            border = BorderStroke(1.dp, WaySyncColors.Border),
        ) {
            Column {
                items.forEachIndexed { index, item ->
                    NotificationRow(
                        notification = item,
                        now = now,
                        onClick = { onItemClick(item) },
                    )
                    if (index < items.lastIndex) {
                        HorizontalDivider(color = WaySyncColors.Border)
                    }
                }
            }
        }
    }
}

@Composable
private fun NotificationRow(
    notification: AppNotification,
    now: Instant,
    onClick: () -> Unit,
) {
    val (bg, tint, icon) = when (notification.type) {
        NotificationType.INVITE -> Triple(WaySyncColors.PrimaryTint, WaySyncColors.Primary, Icons.Rounded.Person)
        NotificationType.SEPARATION, NotificationType.SOS -> Triple(WaySyncColors.AlertTint, WaySyncColors.Alert, Icons.Rounded.Warning)
        NotificationType.ARRIVAL, NotificationType.TRIP_STARTED -> Triple(WaySyncColors.Positive.copy(alpha = 0.15f), WaySyncColors.Positive, Icons.Rounded.Flag)
        NotificationType.MEMBER_JOINED -> Triple(WaySyncColors.Background, WaySyncColors.SecondaryText, Icons.Rounded.Group)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier.size(40.dp).background(bg, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp), tint = tint)
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = notification.message,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = WaySyncColors.Text,
            )
            Text(
                text = formatRelativeTime(notification.createdAt, now),
                style = MaterialTheme.typography.labelMedium,
                color = WaySyncColors.SecondaryText,
            )
        }
        if (!notification.isRead) {
            Box(
                modifier = Modifier
                    .padding(top = 8.dp)
                    .size(8.dp)
                    .background(WaySyncColors.Primary, CircleShape),
            )
        }
    }
}
