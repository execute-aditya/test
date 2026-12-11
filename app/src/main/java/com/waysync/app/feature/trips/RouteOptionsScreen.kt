package com.waysync.app.feature.trips

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.waysync.app.core.designsystem.*
import com.waysync.app.core.model.RouteOption
import com.waysync.app.core.model.TravelMode
import com.waysync.app.core.model.Trip
import java.time.Instant

@Composable
fun RouteOptionsScreen(
    trip: Trip?,
    currentUserId: String,
    onSwitchMode: (TravelMode) -> Unit,
    onToggleAvoidTolls: (TravelMode, Boolean) -> Unit = { _, _ -> },
    onUseRoute: (String) -> Unit,
    onBack: () -> Unit,
) {
    if (trip == null) {
        Surface(color = WaySyncColors.Background) {
            Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.navigationBars)) {
                WaySyncTopBar("Route options", onBack = onBack)
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("Trip not found", style = MaterialTheme.typography.bodyMedium, color = WaySyncColors.SecondaryText)
                }
            }
        }
        return
    }

    val me = trip.members.firstOrNull { it.user.id == currentUserId } ?: trip.members.firstOrNull()
    val currentMode = me?.mode ?: TravelMode.MOTORCYCLE
    var avoidTolls by remember { mutableStateOf(false) }

    val availableRoutes = remember(trip.routes, currentUserId, currentMode, avoidTolls) {
        val mine = trip.routes.filter { it.userId == (me?.user?.id ?: currentUserId) && it.mode == currentMode }
        if (avoidTolls) mine.filterNot { it.hasTolls } else mine
    }

    var selectedRouteId by remember(trip.id, currentMode, availableRoutes) {
        mutableStateOf(
            me?.selectedRouteId?.takeIf { id -> availableRoutes.any { it.id == id } }
                ?: availableRoutes.firstOrNull()?.id.orEmpty(),
        )
    }

    val previewRoutes = remember(availableRoutes, selectedRouteId) {
        val chosen = availableRoutes.firstOrNull { it.id == selectedRouteId }
        if (chosen != null) listOf(chosen) else availableRoutes
    }

    Surface(color = WaySyncColors.Background) {
        Column(
            modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.navigationBars),
        ) {
            Box(modifier = Modifier.fillMaxWidth().height(300.dp)) {
                WaySyncStylizedMap(
                    routes = previewRoutes,
                    members = me?.let { listOf(it) } ?: emptyList(),
                    destination = trip.destination,
                    onMemberClick = {},
                    syncPoint = trip.activeSyncPoint,
                )
                Surface(
                    modifier = Modifier
                        .statusBarsPadding()
                        .padding(start = WaySyncLayout.PageMargin, top = 12.dp)
                        .size(48.dp),
                    shape = CircleShape,
                    color = WaySyncColors.Surface,
                    border = BorderStroke(1.dp, WaySyncColors.Border),
                    shadowElevation = 2.dp,
                    onClick = onBack,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Go back", tint = WaySyncColors.Text)
                    }
                }
            }

            Surface(
                modifier = Modifier.fillMaxWidth().weight(1f).offset(y = (-16).dp),
                shape = WaySyncLayout.SheetShape,
                color = WaySyncColors.Surface,
                shadowElevation = 2.dp,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = WaySyncLayout.PageMargin)
                        .padding(top = 12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .size(36.dp, 4.dp)
                            .background(WaySyncColors.Border, CircleShape),
                    )
                    Spacer(Modifier.height(14.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        TravelMode.entries.forEach { mode ->
                            val selected = mode == currentMode
                            Surface(
                                modifier = Modifier.weight(1f).height(48.dp),
                                shape = MaterialTheme.shapes.small,
                                color = if (selected) mode.color.copy(alpha = 0.1f) else WaySyncColors.Background,
                                border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) mode.color else WaySyncColors.Border),
                                onClick = { onSwitchMode(mode) },
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = mode.icon,
                                        contentDescription = stringResource(mode.labelRes),
                                        tint = if (selected) mode.color else WaySyncColors.SecondaryText,
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(12.dp))

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        val fastestId = availableRoutes.filterNot { it.isEstimate }.minByOrNull { it.durationSeconds }?.id
                        if (availableRoutes.isEmpty()) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp,
                                    color = WaySyncColors.Primary,
                                )
                                Text(
                                    "Finding best routes...",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = WaySyncColors.SecondaryText,
                                )
                            }
                        }
                        availableRoutes.forEach { route ->
                            RouteOptionCard(
                                route = route,
                                selected = route.id == selectedRouteId,
                                isFastest = route.id == fastestId,
                                departureTime = trip.scheduledAt.coerceAtLeast(Instant.now()),
                                onClick = { selectedRouteId = route.id },
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("Avoid tolls", style = MaterialTheme.typography.titleMedium, color = WaySyncColors.Text)
                            Switch(
                                checked = avoidTolls,
                                onCheckedChange = { checked ->
                                    avoidTolls = checked
                                    onToggleAvoidTolls(currentMode, checked)
                                },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = WaySyncColors.Surface,
                                    checkedTrackColor = WaySyncColors.Primary,
                                ),
                            )
                        }
                    }

                    Spacer(Modifier.height(8.dp))
                    WaySyncPrimaryButton(
                        text = "Use this route",
                        enabled = availableRoutes.any { it.id == selectedRouteId && !it.isEstimate },
                        onClick = { onUseRoute(selectedRouteId) },
                    )
                }
            }
        }
    }
}

@Composable
private fun RouteOptionCard(
    route: RouteOption,
    selected: Boolean,
    isFastest: Boolean,
    departureTime: Instant,
    onClick: () -> Unit,
) {
    val mins = (route.durationSeconds / 60).coerceAtLeast(1)
    val arrival = departureTime.plusSeconds(route.durationSeconds.toLong()).formatTime()
    val subtitle = "${formatDistanceKm(route.distanceMeters)}, ${formatDurationMinutes(mins)}, arrive $arrival"

    Surface(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        shape = MaterialTheme.shapes.medium,
        color = if (selected) WaySyncColors.PrimaryTint.copy(alpha = 0.45f) else WaySyncColors.Surface,
        border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) WaySyncColors.Primary else WaySyncColors.Border),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top,
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(route.name, style = MaterialTheme.typography.titleMedium, color = WaySyncColors.Text)
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                    color = WaySyncColors.SecondaryText,
                )
            }

            when {
                isFastest -> {
                    Surface(
                        shape = CircleShape,
                        color = WaySyncColors.Surface,
                        border = BorderStroke(1.dp, WaySyncColors.Border),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(Modifier.size(8.dp).background(WaySyncColors.Positive, CircleShape))
                            Text("Fastest", style = MaterialTheme.typography.labelMedium, color = WaySyncColors.Text)
                        }
                    }
                }
                route.hasTolls -> RouteTag("Toll road")
                else -> RouteTag("No toll")
            }
        }
    }
}

@Composable
private fun RouteTag(text: String) {
    Surface(
        shape = CircleShape,
        color = WaySyncColors.Background,
        border = BorderStroke(1.dp, WaySyncColors.Border),
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelMedium,
            color = WaySyncColors.SecondaryText,
        )
    }
}
