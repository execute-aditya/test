package com.waysync.app.feature.map

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.AltRoute
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.waysync.app.core.designsystem.*
import com.waysync.app.core.model.ArrivalStatus
import com.waysync.app.core.model.GeoPoint
import com.waysync.app.core.model.SyncPoint
import com.waysync.app.core.model.TripMember
import java.time.Duration
import java.time.Instant
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MemberBottomSheet(
    member: TripMember,
    selfLocation: GeoPoint?,
    syncPoint: SyncPoint?,
    onDismiss: () -> Unit,
    onShowRoute: () -> Unit,
) {
    val context = LocalContext.current
    val now = Instant.now()
    val updatedText = member.updatedAt?.let { "Updated ${formatRelativeTime(it, now)}" } ?: "Location paused"
    val distText = if (selfLocation != null && member.position != null) {
        val km = selfLocation.distanceKmTo(member.position)
        String.format(Locale.US, "%.1f km", km)
    } else "—"
    val arrival = syncPoint?.arrivals?.get(member.user.id)
    val chipStatus = when (syncPoint?.let { arrival?.status(it.meetAt) }) {
        ArrivalStatus.ARRIVED -> ChipStatus.ARRIVED
        ArrivalStatus.RUNNING_LATE -> ChipStatus.RUNNING_LATE
        else -> ChipStatus.ON_TIME
    }
    val lateMinutes = if (syncPoint != null && arrival != null && chipStatus == ChipStatus.RUNNING_LATE) {
        Duration.between(syncPoint.meetAt, arrival.eta).toMinutes().toInt().coerceAtLeast(1)
    } else null

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        shape = WaySyncLayout.SheetShape,
        containerColor = WaySyncColors.Surface,
        dragHandle = {
            Box(Modifier.padding(top = 12.dp, bottom = 4.dp)) {
                Surface(Modifier.size(36.dp, 4.dp), shape = CircleShape, color = WaySyncColors.Border) {}
            }
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = WaySyncLayout.PageMargin)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                InitialsAvatar(
                    initials = member.user.initials,
                    background = member.user.avatarTone.color,
                    mode = member.mode,
                    size = 56.dp,
                )
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(member.user.name, style = MaterialTheme.typography.titleLarge, color = WaySyncColors.Text)
                        TravelModeChip(mode = member.mode)
                    }
                    Text(updatedText, style = MaterialTheme.typography.labelMedium, color = WaySyncColors.SecondaryText)
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MemberStatBox("Speed", "${member.speedKmh ?: 0} km/h", Modifier.weight(1f))
                    MemberStatBox("From you", distText, Modifier.weight(1f))
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MemberStatBox("Battery", "${member.batteryPercent ?: 80}%", Modifier.weight(1f))
                    Surface(
                        modifier = Modifier.weight(1f),
                        shape = MaterialTheme.shapes.medium,
                        color = WaySyncColors.Background,
                        border = BorderStroke(1.dp, WaySyncColors.Border),
                    ) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("ETA to sync point", style = MaterialTheme.typography.labelMedium, color = WaySyncColors.SecondaryText)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = arrival?.eta?.formatTime() ?: "11:42 AM",
                                    style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                                    color = WaySyncColors.Text,
                                )
                                StatusChip(status = chipStatus, lateMinutes = lateMinutes)
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                WaySyncPrimaryButton(
                    text = "Call ${member.user.name}",
                    icon = Icons.Rounded.Call,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        val dial = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${member.user.phone}"))
                        runCatching { context.startActivity(dial) }
                    },
                )
                WaySyncSecondaryButton(
                    text = "Show route",
                    icon = Icons.AutoMirrored.Rounded.AltRoute,
                    modifier = Modifier.weight(1f),
                    onClick = onShowRoute,
                )
            }
        }
    }
}

@Composable
private fun MemberStatBox(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        color = WaySyncColors.Background,
        border = BorderStroke(1.dp, WaySyncColors.Border),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = WaySyncColors.SecondaryText)
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                color = WaySyncColors.Text,
            )
        }
    }
}
