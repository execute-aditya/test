package com.waysync.app.feature.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.GroupAdd
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.QrCodeScanner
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.waysync.app.R
import com.waysync.app.core.designsystem.*
import com.waysync.app.core.model.Group
import com.waysync.app.core.model.TravelMode
import com.waysync.app.core.model.Trip
import com.waysync.app.core.model.TripMember

@Composable
fun HomeScreen(
    uiState: HomeUiState,
    onOpenNotifications: () -> Unit,
    onOpenLiveMap: () -> Unit,
    onNewTrip: () -> Unit,
    onJoinGroup: () -> Unit,
    onScanQr: () -> Unit,
    onUpcomingTripClick: (Trip) -> Unit,
    onRecentTripClick: (Trip) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(WaySyncColors.Background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = WaySyncLayout.PageMargin)
            .padding(top = 12.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.greeting, uiState.userName),
                style = MaterialTheme.typography.titleLarge,
                color = WaySyncColors.Text,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Surface(
                modifier = Modifier.size(48.dp),
                shape = CircleShape,
                color = WaySyncColors.Surface,
                border = BorderStroke(1.dp, WaySyncColors.Border),
                onClick = onOpenNotifications,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Notifications,
                        contentDescription = "Notifications",
                        tint = WaySyncColors.Text,
                    )
                    if (uiState.unreadCount > 0) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(top = 10.dp, end = 10.dp)
                                .size(9.dp)
                                .background(WaySyncColors.Alert, CircleShape)
                                .border(1.5.dp, WaySyncColors.Surface, CircleShape),
                        )
                    }
                }
            }
        }

        if (uiState.activeTrip != null) {
            ActiveTripCard(
                trip = uiState.activeTrip,
                groupName = uiState.activeTripGroupName,
                sharingCount = uiState.sharingCount,
                totalMembers = uiState.totalMembers,
                nextSyncPointName = uiState.nextSyncPointName,
                myEtaMinutes = uiState.mySyncEtaMinutes,
                onOpenLiveMap = onOpenLiveMap,
            )
        } else {
            NoActiveTripCard(onNewTrip = onNewTrip)
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            QuickActionTile(
                icon = Icons.Rounded.AddCircle,
                label = "New trip",
                onClick = onNewTrip,
                modifier = Modifier.weight(1f),
            )
            QuickActionTile(
                icon = Icons.Rounded.GroupAdd,
                label = "Join group",
                onClick = onJoinGroup,
                modifier = Modifier.weight(1f),
            )
            QuickActionTile(
                icon = Icons.Rounded.QrCodeScanner,
                label = "Scan QR",
                onClick = onScanQr,
                modifier = Modifier.weight(1f),
            )
        }

        if (uiState.upcomingTrips.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Upcoming",
                    style = MaterialTheme.typography.titleMedium,
                    color = WaySyncColors.Text,
                )
                uiState.upcomingTrips.forEach { (trip, group) ->
                    UpcomingTripCard(
                        trip = trip,
                        group = group,
                        onClick = { onUpcomingTripClick(trip) },
                    )
                }
            }
        }

        if (uiState.recentTrip != null) {
            val recent = uiState.recentTrip
            val km = formatDistanceKm(recent.distanceMeters ?: 0)
            val date = (recent.endedAt ?: recent.scheduledAt).formatCompactDate()
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Recent",
                    style = MaterialTheme.typography.titleMedium,
                    color = WaySyncColors.Text,
                )
                Surface(
                    modifier = Modifier.fillMaxWidth().clickable { onRecentTripClick(recent) },
                    shape = MaterialTheme.shapes.medium,
                    color = WaySyncColors.Surface,
                    border = BorderStroke(1.dp, WaySyncColors.Border),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "${recent.name}, $date, $km",
                            style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                            color = WaySyncColors.Text,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = null,
                            tint = WaySyncColors.SecondaryText,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ActiveTripCard(
    trip: Trip,
    groupName: String,
    sharingCount: Int,
    totalMembers: Int,
    nextSyncPointName: String?,
    myEtaMinutes: Int?,
    onOpenLiveMap: () -> Unit,
) {
    WaySyncCard(highlighted = true) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(trip.name, style = MaterialTheme.typography.titleMedium, color = WaySyncColors.Text)
                    if (groupName.isNotBlank()) {
                        Text(groupName, style = MaterialTheme.typography.bodyMedium, color = WaySyncColors.SecondaryText)
                    }
                }
                StatusChip(ChipStatus.LIVE)
            }

            MiniMapStrip(trip.members)

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.sharing_count, sharingCount, totalMembers),
                    style = MaterialTheme.typography.labelMedium,
                    color = WaySyncColors.Text,
                )
                if (nextSyncPointName != null && myEtaMinutes != null) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Flag,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = WaySyncColors.Sync,
                        )
                        Text(
                            text = stringResource(R.string.next_stop, nextSyncPointName, myEtaMinutes),
                            style = MaterialTheme.typography.bodyMedium,
                            color = WaySyncColors.Text,
                        )
                    }
                }
            }

            WaySyncPrimaryButton(
                text = "Open live map",
                onClick = onOpenLiveMap,
            )
        }
    }
}

@Composable
private fun NoActiveTripCard(onNewTrip: () -> Unit) {
    WaySyncCard(highlighted = true) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("No active trip right now", style = MaterialTheme.typography.titleMedium, color = WaySyncColors.Text)
            Text(
                text = "Start a trip from one of your groups to share live locations and sync points.",
                style = MaterialTheme.typography.bodyMedium,
                color = WaySyncColors.SecondaryText,
            )
            WaySyncPrimaryButton(text = "Start a trip", onClick = onNewTrip)
        }
    }
}

@Composable
private fun MiniMapStrip(members: List<TripMember>) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(72.dp)
            .clip(MaterialTheme.shapes.small)
            .background(WaySyncColors.Land)
            .border(1.dp, WaySyncColors.Border, MaterialTheme.shapes.small),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val sx = size.width / 318f
            val sy = size.height / 72f
            scale(sx, sy, pivot = Offset.Zero) {
                drawPath(Path().apply { moveTo(0f, 0f); lineTo(95f, 0f); lineTo(78f, 40f); lineTo(0f, 32f); close() }, WaySyncColors.Park)
                drawPath(Path().apply { moveTo(240f, 0f); lineTo(318f, 0f); lineTo(318f, 72f); lineTo(256f, 72f); cubicTo(248f, 48f, 265f, 24f, 240f, 0f); close() }, WaySyncColors.Water)
                val mainRoad = Path().apply { moveTo(-10f, 56f); cubicTo(70f, 50f, 130f, 22f, 220f, 26f); cubicTo(265f, 28f, 295f, 44f, 330f, 48f) }
                drawPath(mainRoad, WaySyncColors.RoadCasing, style = Stroke(10f, cap = StrokeCap.Round))
                drawPath(mainRoad, Color.White, style = Stroke(6f, cap = StrokeCap.Round))
                val route = Path().apply { moveTo(24f, 54f); cubicTo(90f, 46f, 140f, 24f, 220f, 26f); cubicTo(250f, 27f, 274f, 34f, 294f, 40f) }
                drawPath(route, Color.White, style = Stroke(9f, cap = StrokeCap.Round))
                drawPath(route, TravelMode.MOTORCYCLE.color, style = Stroke(5f, cap = StrokeCap.Round))

                val dots = listOf(
                    Offset(88f, 43f) to TravelMode.MOTORCYCLE.color,
                    Offset(145f, 28f) to TravelMode.CAR.color,
                    Offset(196f, 25f) to TravelMode.BICYCLE.color,
                    Offset(248f, 29f) to TravelMode.WALKING.color,
                )
                dots.take(members.size.coerceAtLeast(1)).forEach { (pt, color) ->
                    drawCircle(Color.White, 8f, pt)
                    drawCircle(color, 6f, pt)
                }
            }
        }
    }
}

@Composable
private fun QuickActionTile(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.heightIn(min = 76.dp),
        shape = MaterialTheme.shapes.medium,
        color = WaySyncColors.Surface,
        border = BorderStroke(1.dp, WaySyncColors.Border),
        onClick = onClick,
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(24.dp), tint = WaySyncColors.Primary)
            Text(label, style = MaterialTheme.typography.labelMedium, color = WaySyncColors.Text, maxLines = 1)
        }
    }
}

@Composable
private fun UpcomingTripCard(
    trip: Trip,
    group: Group?,
    onClick: () -> Unit,
) {
    val leadMode = trip.members.firstOrNull()?.mode ?: TravelMode.MOTORCYCLE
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
                    Text(trip.name, style = MaterialTheme.typography.titleMedium, color = WaySyncColors.Text)
                    Text(
                        text = trip.scheduledAt.formatDateTime(),
                        style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                        color = WaySyncColors.SecondaryText,
                    )
                }
                TravelModeChip(mode = leadMode)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = group?.name.orEmpty(),
                    style = MaterialTheme.typography.labelMedium,
                    color = WaySyncColors.SecondaryText,
                )
                val avatars = group?.members?.take(3)?.map { it.user } ?: trip.members.take(3).map { it.user }
                Row(horizontalArrangement = Arrangement.spacedBy((-8).dp)) {
                    avatars.forEach { user ->
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .background(user.avatarTone.color, CircleShape)
                                .border(2.dp, WaySyncColors.Surface, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = user.initials,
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
}
