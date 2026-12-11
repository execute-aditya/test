package com.waysync.app.feature.map

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.AltRoute
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.waysync.app.core.designsystem.*
import com.waysync.app.core.model.GeoPoint
import com.waysync.app.core.model.Place
import com.waysync.app.core.model.SharingState
import com.waysync.app.core.model.SyncPoint
import com.waysync.app.core.model.TravelMode
import com.waysync.app.core.model.TripMember
import com.waysync.app.core.navigation.NavigationMath
import java.time.Duration
import java.time.Instant
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MemberBottomSheet(
    member: TripMember,
    selfLocation: GeoPoint?,
    destination: Place,
    syncPoint: SyncPoint?,
    hasActiveSos: Boolean = false,
    onDismiss: () -> Unit,
    onShowRoute: () -> Unit,
    onCenterOnMember: (GeoPoint) -> Unit = {},
    onPinSyncPointAtMember: (GeoPoint) -> Unit = {},
) {
    val context = LocalContext.current
    val now = Instant.now()
    val ageSeconds = member.updatedAt?.let { Duration.between(it, now).seconds.coerceAtLeast(0) }
    val freshnessText = when {
        member.sharing != SharingState.SHARING || ageSeconds == null -> "Offline"
        ageSeconds < 60 -> "Live · ${ageSeconds}s ago"
        else -> "Last seen ${ageSeconds / 60}m ago"
    }
    val speedKmh = member.speedKmh ?: 0
    val movementStatus = when {
        hasActiveSos -> "SOS"
        member.sharing != SharingState.SHARING -> "Offline"
        speedKmh < 2 -> "Stopped"
        else -> "Moving"
    }
    val speedText = if (speedKmh < 2) {
        "Stationary · 0 km/h"
    } else {
        val dir = compassLabel(member.bearingDeg)
        if (dir != null) "$speedKmh km/h · $dir" else "$speedKmh km/h"
    }
    val distText = if (selfLocation != null && member.position != null) {
        formatShortDistance(NavigationMath.distanceMeters(selfLocation, member.position).toInt())
    } else "—"
    val batteryText = member.batteryPercent?.let { pct ->
        if (member.isCharging) "$pct% · Charging" else "$pct%"
    } ?: "Unavailable"

    val modeSpeedMps = when (member.mode) {
        TravelMode.CAR -> 14.5
        TravelMode.MOTORCYCLE -> 13.5
        TravelMode.BICYCLE -> 5.2
        TravelMode.WALKING -> 1.4
    }
    val effectiveMps = (speedKmh / 3.6).takeIf { it >= 2.0 } ?: modeSpeedMps

    val syncDistM = if (syncPoint != null && member.position != null) {
        NavigationMath.distanceMeters(member.position, syncPoint.place.location).toInt()
    } else null
    val syncArrival = syncPoint?.arrivals?.get(member.user.id)
    val syncValueText = when {
        syncPoint == null -> null
        syncArrival?.arrivedAt != null || (syncDistM != null && syncDistM <= 100) -> "Arrived"
        syncDistM != null -> {
            val etaSec = (syncDistM / effectiveMps).toLong().coerceAtLeast(60L)
            "${formatShortDistance(syncDistM)} · ${etaSec / 60}m"
        }
        else -> "—"
    }

    val destDistM = member.position?.let { NavigationMath.distanceMeters(it, destination.location).toInt() }
    val destText = if (destDistM != null) {
        val etaSec = (destDistM / effectiveMps).toLong().coerceAtLeast(60L)
        val etaInstant = now.plusSeconds(etaSec)
        val mins = (etaSec / 60).toInt()
        val dur = if (mins >= 60) "${mins / 60}h ${mins % 60}m" else "${mins}m"
        "${formatShortDistance(destDistM)} · $dur (${etaInstant.formatTime()})"
    } else "—"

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
            verticalArrangement = Arrangement.spacedBy(14.dp),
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
                    Text(
                        text = "$movementStatus · $freshnessText",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (hasActiveSos) WaySyncColors.Alert else WaySyncColors.SecondaryText,
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MemberStatBox("Speed & heading", speedText, Modifier.weight(1f))
                    MemberStatBox("From you", distText, Modifier.weight(1f))
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MemberStatBox("Battery", batteryText, Modifier.weight(1f))
                    if (syncValueText != null) {
                        MemberStatBox("Sync point", syncValueText, Modifier.weight(1f))
                    } else {
                        MemberStatBox("Destination ETA", destText, Modifier.weight(1f))
                    }
                }
                if (syncValueText != null) {
                    MemberStatBox("Destination ETA", destText, Modifier.fillMaxWidth())
                }
            }

            if (member.position != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    WaySyncSecondaryButton(
                        text = "Center on ${member.user.name}",
                        icon = Icons.Rounded.MyLocation,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            onCenterOnMember(member.position)
                            onDismiss()
                        },
                    )
                    WaySyncSecondaryButton(
                        text = "Pin Sync Point",
                        icon = Icons.Rounded.Flag,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            onPinSyncPointAtMember(member.position)
                            onDismiss()
                        },
                    )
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

private fun formatShortDistance(meters: Int): String = if (meters >= 1000) {
    String.format(Locale.US, "%.1f km", meters / 1000.0)
} else {
    "${meters.coerceAtLeast(0)} m"
}

private fun compassLabel(bearingDeg: Float?): String? {
    val deg = bearingDeg ?: return null
    val dirs = listOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")
    val idx = (((deg % 360f) + 360f) % 360f / 45f).let { kotlin.math.round(it).toInt() % 8 }
    return "${dirs[idx]} (${deg.toInt()}°)"
}
