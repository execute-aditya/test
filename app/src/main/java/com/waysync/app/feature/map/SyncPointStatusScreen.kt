package com.waysync.app.feature.map

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.waysync.app.core.designsystem.*
import com.waysync.app.core.model.ArrivalStatus
import com.waysync.app.core.model.Trip
import java.time.Duration

@Composable
fun SyncPointStatusScreen(
    trip: Trip?,
    onBack: () -> Unit,
    onMarkArrived: (String, String) -> Unit,
    onAddNextSyncPoint: (String) -> Unit,
) {
    val syncPoint = trip?.activeSyncPoint ?: trip?.syncPoints?.lastOrNull()
    if (trip == null || syncPoint == null) {
        Surface(color = WaySyncColors.Background) {
            Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.navigationBars)) {
                WaySyncTopBar("Sync point", onBack = onBack)
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("No sync point active", style = MaterialTheme.typography.bodyMedium, color = WaySyncColors.SecondaryText)
                }
            }
        }
        return
    }

    val arrivedCount = syncPoint.arrivals.values.count { it.arrivedAt != null }
    val onTheWay = (trip.members.size - arrivedCount).coerceAtLeast(0)

    Surface(color = WaySyncColors.Background) {
        Column(
            modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.navigationBars),
        ) {
            WaySyncTopBar(title = syncPoint.place.name, onBack = onBack)

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = WaySyncLayout.PageMargin, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = WaySyncColors.Sync.copy(alpha = 0.1f),
                    border = BorderStroke(1.dp, WaySyncColors.Sync.copy(alpha = 0.4f)),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier.size(44.dp).background(WaySyncColors.Sync, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Rounded.Flag, contentDescription = null, tint = Color.White)
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "Arrive by ${syncPoint.meetAt.formatTime()}",
                                style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                                color = WaySyncColors.Text,
                            )
                            Text(
                                text = if (onTheWay == 0) "Everyone has arrived" else "$onTheWay of ${trip.members.size} on the way",
                                style = MaterialTheme.typography.bodyMedium,
                                color = WaySyncColors.SecondaryText,
                            )
                        }
                    }
                }

                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = WaySyncColors.Surface,
                    border = BorderStroke(1.dp, WaySyncColors.Border),
                ) {
                    Column {
                        trip.members.forEachIndexed { idx, member ->
                            val arrival = syncPoint.arrivals[member.user.id]
                            val status = arrival?.status(syncPoint.meetAt) ?: ArrivalStatus.ON_TIME
                            val chipStatus = when (status) {
                                ArrivalStatus.ARRIVED -> ChipStatus.ARRIVED
                                ArrivalStatus.ON_TIME -> ChipStatus.ON_TIME
                                ArrivalStatus.RUNNING_LATE -> ChipStatus.RUNNING_LATE
                            }
                            val lateMins = if (status == ArrivalStatus.RUNNING_LATE && arrival != null) {
                                Duration.between(syncPoint.meetAt, arrival.eta).toMinutes().toInt().coerceAtLeast(1)
                            } else null

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = status != ArrivalStatus.ARRIVED) {
                                        onMarkArrived(syncPoint.id, member.user.id)
                                    }
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    InitialsAvatar(
                                        initials = member.user.initials,
                                        background = member.user.avatarTone.color,
                                        size = 40.dp,
                                    )
                                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(member.user.name, style = MaterialTheme.typography.titleMedium, color = WaySyncColors.Text)
                                            Icon(member.mode.icon, null, Modifier.size(16.dp), tint = member.mode.color)
                                        }
                                        Text(
                                            text = (arrival?.arrivedAt ?: arrival?.eta ?: syncPoint.meetAt).formatTime(),
                                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                            color = WaySyncColors.SecondaryText,
                                        )
                                    }
                                }
                                StatusChip(status = chipStatus, lateMinutes = lateMins)
                            }
                            if (idx < trip.members.lastIndex) {
                                HorizontalDivider(color = WaySyncColors.Border)
                            }
                        }
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = WaySyncLayout.PageMargin, vertical = 12.dp),
            ) {
                WaySyncSecondaryButton(
                    text = "Add next sync point",
                    onClick = { onAddNextSyncPoint(trip.id) },
                )
            }
        }
    }
}
