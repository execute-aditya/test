package com.waysync.app.feature.trips

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.waysync.app.core.designsystem.*
import com.waysync.app.core.model.TravelMode
import java.time.Instant

@Composable
fun TripSummaryScreen(
    state: SummaryState,
    onRetry: () -> Unit,
    onBack: () -> Unit,
    onDone: () -> Unit,
) {
    if (state !is SummaryState.Ready) {
        Surface(color = WaySyncColors.Background) {
            Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.navigationBars)) {
                WaySyncTopBar("Trip summary", onBack = onBack)
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    if (state == SummaryState.Loading) CircularProgressIndicator()
                    else Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Could not load trip summary.", color = WaySyncColors.SecondaryText)
                        TextButton(onClick = onRetry) { Text("Retry") }
                    }
                }
            }
        }
        return
    }

    val context = LocalContext.current
    val trip = state.data
    val start = trip.startedAt?.let { runCatching { Instant.parse(it) }.getOrNull() }
    val end = trip.endedAt?.let { runCatching { Instant.parse(it) }.getOrNull() }
    val duration = if (trip.durationSeconds < 60) "${trip.durationSeconds} s"
        else formatDurationMinutes(trip.durationSeconds / 60)
    val totalKm = summaryDistance(trip.distanceM)

    Surface(color = WaySyncColors.Background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.navigationBars),
        ) {
            WaySyncTopBar(title = "Trip summary", onBack = onBack)

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = WaySyncLayout.PageMargin, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                SummaryRouteCard(
                    originName = state.local?.origin?.name ?: "Start",
                    destinationName = trip.destinationName.ifBlank { state.local?.destination?.name ?: trip.name },
                )

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(trip.name, style = MaterialTheme.typography.headlineSmall, color = WaySyncColors.Text)
                    Text(
                        text = if (start != null && end != null) "${start.formatShortDate()}, ${start.formatTime()} to ${end.formatTime()}" else trip.status,
                        style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                        color = WaySyncColors.SecondaryText,
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        SummaryStatTile("Distance", totalKm, Modifier.weight(1f))
                        SummaryStatTile("Duration", duration, Modifier.weight(1f))
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        SummaryStatTile("Members", "${trip.memberCount}", Modifier.weight(1f))
                        SummaryStatTile("Sync points", "${trip.syncPoints.size}", Modifier.weight(1f))
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Members", style = MaterialTheme.typography.titleMedium, color = WaySyncColors.Text)
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = WaySyncColors.Surface,
                        border = BorderStroke(1.dp, WaySyncColors.Border),
                    ) {
                        Column {
                            trip.members.forEachIndexed { idx, member ->
                                val mode = TravelMode.entries.find { it.name == member.travelMode }
                                val memberKm = summaryDistance(member.distanceM)
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        InitialsAvatar(
                                            initials = member.name,
                                            background = mode?.color ?: WaySyncColors.Primary,
                                            size = 40.dp,
                                        )
                                        Column {
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Text(member.name, style = MaterialTheme.typography.titleMedium, color = WaySyncColors.Text)
                                                if (mode != null) Icon(mode.icon, null, Modifier.size(16.dp), tint = mode.color)
                                            }
                                            Text(memberKm, style = MaterialTheme.typography.labelMedium, color = WaySyncColors.SecondaryText)
                                        }
                                    }
                                    Text(
                                        text = "${member.arrivedCount} stops",
                                        style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                                        color = WaySyncColors.SecondaryText,
                                    )
                                }
                                if (idx < trip.members.lastIndex) {
                                    HorizontalDivider(color = WaySyncColors.Border)
                                }
                            }
                        }
                    }
                }
                if (trip.syncPoints.isNotEmpty()) {
                    Text("Sync points", style = MaterialTheme.typography.titleMedium)
                    trip.syncPoints.forEach { point ->
                        Text("${point.name} · ${point.arrivals.size} arrived", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = WaySyncLayout.PageMargin, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                WaySyncSecondaryButton(
                    text = "Share summary",
                    icon = Icons.Rounded.Share,
                    onClick = {
                        val sendIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(
                                Intent.EXTRA_TEXT,
                                "${trip.name} completed on WaySync: $totalKm in ${duration} with ${trip.memberCount} members.",
                            )
                        }
                        context.startActivity(Intent.createChooser(sendIntent, "Share trip summary"))
                    },
                )
                WaySyncPrimaryButton(text = "Done", onClick = onDone)
            }
        }
    }
}

private fun summaryDistance(meters: Int) = if (meters < 1000) "$meters m"
    else String.format(java.util.Locale.getDefault(), "%.1f km", meters / 1000.0)

@Composable
private fun SummaryStatTile(label: String, value: String, modifier: Modifier = Modifier) {
    WaySyncCard(modifier = modifier) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = WaySyncColors.SecondaryText)
        Spacer(Modifier.height(4.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"),
            color = WaySyncColors.Text,
        )
    }
}

@Composable
private fun SummaryRouteCard(originName: String, destinationName: String) {
    Surface(
        modifier = Modifier.fillMaxWidth().height(180.dp),
        shape = MaterialTheme.shapes.medium,
        color = WaySyncColors.Land,
        border = BorderStroke(1.dp, WaySyncColors.Border),
    ) {
        Box(Modifier.fillMaxSize().clip(MaterialTheme.shapes.medium)) {
            Canvas(Modifier.fillMaxSize()) {
                val sx = size.width / 350f
                val sy = size.height / 180f
                scale(sx, sy, pivot = Offset.Zero) {
                    drawPath(Path().apply { moveTo(0f, 120f); quadraticTo(60f, 95f, 120f, 135f); lineTo(120f, 180f); lineTo(0f, 180f); close() }, WaySyncColors.Park)
                    drawPath(Path().apply { moveTo(225f, 0f); lineTo(350f, 0f); lineTo(350f, 100f); quadraticTo(275f, 85f, 225f, 45f); close() }, WaySyncColors.Park)
                    drawPath(Path().apply { moveTo(0f, 45f); quadraticTo(85f, 75f, 155f, 40f); lineTo(350f, 55f); lineTo(350f, 70f); lineTo(155f, 55f); lineTo(0f, 60f); close() }, WaySyncColors.Water)
                    drawPath(Path().apply { moveTo(-10f, 150f); lineTo(95f, 115f); lineTo(205f, 90f); lineTo(360f, 40f) }, Color.White, style = Stroke(8f, cap = StrokeCap.Round))
                    drawPath(Path().apply { moveTo(95f, -10f); lineTo(95f, 115f); lineTo(125f, 190f) }, Color.White, style = Stroke(6f, cap = StrokeCap.Round))
                    drawPath(Path().apply { moveTo(235f, -10f); lineTo(205f, 90f); lineTo(240f, 190f) }, Color.White, style = Stroke(6f, cap = StrokeCap.Round))
                    drawPath(
                        Path().apply {
                            moveTo(52f, 132f)
                            cubicTo(98f, 118f, 128f, 112f, 165f, 96f)
                            cubicTo(202f, 80f, 240f, 76f, 292f, 64f)
                        },
                        WaySyncColors.Primary,
                        style = Stroke(4.5f, cap = StrokeCap.Round),
                    )
                }
            }
            Column(
                modifier = Modifier.align(Alignment.BottomStart).padding(start = 24.dp, bottom = 22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Box(Modifier.size(16.dp).background(WaySyncColors.Primary, CircleShape).border(2.dp, Color.White, CircleShape))
                Surface(shape = MaterialTheme.shapes.small, color = WaySyncColors.Surface.copy(alpha = 0.95f)) {
                    Text(originName, Modifier.padding(horizontal = 8.dp, vertical = 2.dp), style = MaterialTheme.typography.labelMedium, color = WaySyncColors.Text)
                }
            }
            Column(
                modifier = Modifier.align(Alignment.TopEnd).padding(top = 20.dp, end = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Surface(shape = MaterialTheme.shapes.small, color = WaySyncColors.Surface.copy(alpha = 0.95f)) {
                    Text(destinationName, Modifier.padding(horizontal = 8.dp, vertical = 2.dp), style = MaterialTheme.typography.labelMedium, color = WaySyncColors.Text)
                }
                Box(
                    modifier = Modifier.size(28.dp).background(WaySyncColors.Text, CircleShape).border(2.dp, Color.White, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.Flag, contentDescription = null, modifier = Modifier.size(16.dp), tint = Color.White)
                }
            }
        }
    }
}
