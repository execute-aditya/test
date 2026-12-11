package com.waysync.app.feature.map

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.core.content.ContextCompat
import com.waysync.app.core.location.LocationTrackingService
import com.waysync.app.core.model.TravelMode
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material.icons.rounded.Sos
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.waysync.app.core.designsystem.*
import com.waysync.app.core.model.SharingState
import com.waysync.app.core.model.SyncStatus
import com.waysync.app.core.model.Trip
import com.waysync.app.core.model.TripMember
import com.waysync.app.core.model.TripStatus
import java.time.Duration
import java.time.Instant

@Composable
fun LiveMapScreen(
    uiState: LiveMapUiState,
    onBack: () -> Unit,
    onOpenRouteOptions: (String) -> Unit,
    onOpenAddSyncPoint: (String) -> Unit,
    onOpenSyncPointStatus: (String) -> Unit,
    onOpenSendSos: (String) -> Unit,
    onOpenReceivedSos: (String) -> Unit,
    onPauseOrResume: (Trip) -> Unit,
    onEndTrip: (String) -> Unit,
    onDismissAlert: () -> Unit,
    onFocusMemberRoute: (String?) -> Unit,
    onToggleLayers: () -> Unit,
    onRecenter: () -> Unit,
    onStartNewTrip: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val trip = uiState.activeTrip
    if (trip == null) {
        Box(
            modifier = modifier.fillMaxSize().background(WaySyncColors.Background).padding(WaySyncLayout.PageMargin),
            contentAlignment = Alignment.Center,
        ) {
            WaySyncCard {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("No active trip", style = MaterialTheme.typography.titleLarge, color = WaySyncColors.Text)
                    Text(
                        text = "Start a trip from Home or Groups to view your group on the live map.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = WaySyncColors.SecondaryText,
                    )
                    WaySyncPrimaryButton(text = "New trip", onClick = onStartNewTrip)
                }
            }
        }
        return
    }

    val context = LocalContext.current
    var selectedMember by remember { mutableStateOf<TripMember?>(null) }
    var showMenu by remember { mutableStateOf(false) }
    var hasLocationPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { grants ->
        val granted = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        hasLocationPermission = granted
        if (granted && trip.status == TripStatus.ACTIVE) {
            val mode = trip.members.firstOrNull { it.user.id == uiState.currentUserId }?.mode ?: TravelMode.MOTORCYCLE
            runCatching { LocationTrackingService.start(context, trip.id, trip.name, mode) }
        }
    }

    val now = Instant.now()
    val me = trip.members.firstOrNull { it.user.id == uiState.currentUserId }
    val syncPoint = trip.activeSyncPoint
    val visibleRoutes = remember(trip.selectedRoutes, uiState.focusedMemberId, uiState.showOnlyMyRoute, uiState.currentUserId) {
        when {
            uiState.focusedMemberId != null -> trip.selectedRoutes.filter { it.userId == uiState.focusedMemberId }
            uiState.showOnlyMyRoute -> trip.selectedRoutes.filter { it.userId == uiState.currentUserId }
            else -> trip.selectedRoutes
        }
    }

    val laggingMember = remember(trip.members) {
        trip.members.firstOrNull { it.sharing == SharingState.PAUSED }
    }

    selectedMember?.let { member ->
        val freshMember = trip.members.firstOrNull { it.user.id == member.user.id } ?: member
        MemberBottomSheet(
            member = freshMember,
            selfLocation = me?.position,
            syncPoint = syncPoint,
            onDismiss = { selectedMember = null },
            onShowRoute = {
                onFocusMemberRoute(freshMember.user.id)
                selectedMember = null
            },
        )
    }

    Box(modifier = modifier.fillMaxSize().background(WaySyncColors.Land)) {
        WaySyncStylizedMap(
            routes = visibleRoutes,
            members = trip.members,
            destination = trip.destination,
            onMemberClick = { selectedMember = it },
            syncPoint = syncPoint,
            onSyncPointClick = { onOpenSyncPointStatus(trip.id) },
            onDestinationClick = { onOpenRouteOptions(trip.id) },
        )

        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = WaySyncLayout.PageMargin, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = CircleShape,
                color = WaySyncColors.Surface,
                border = BorderStroke(1.dp, WaySyncColors.Border),
                shadowElevation = 2.dp,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Go back", tint = WaySyncColors.Text)
                    }
                    Row(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = trip.name,
                            style = MaterialTheme.typography.titleMedium,
                            color = WaySyncColors.Text,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .background(
                                    if (trip.status == TripStatus.ACTIVE) WaySyncColors.Positive else WaySyncColors.Sync,
                                    CircleShape,
                                ),
                        )
                    }
                    Box {
                        IconButton(onClick = { showMenu = true }) {
                            Icon(Icons.Rounded.MoreVert, contentDescription = "Trip options", tint = WaySyncColors.Text)
                        }
                        DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                            DropdownMenuItem(
                                text = { Text("Add sync point") },
                                onClick = {
                                    showMenu = false
                                    onOpenAddSyncPoint(trip.id)
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Route options") },
                                onClick = {
                                    showMenu = false
                                    onOpenRouteOptions(trip.id)
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(if (trip.status == TripStatus.ACTIVE) "Pause trip" else "Resume trip") },
                                onClick = {
                                    showMenu = false
                                    onPauseOrResume(trip)
                                },
                            )
                            if (!hasLocationPermission) {
                Surface(
                    modifier = Modifier.fillMaxWidth().clickable {
                        val perms = buildList {
                            add(Manifest.permission.ACCESS_FINE_LOCATION)
                            add(Manifest.permission.ACCESS_COARSE_LOCATION)
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                add(Manifest.permission.POST_NOTIFICATIONS)
                            }
                        }.toTypedArray()
                        permissionLauncher.launch(perms)
                    },
                    shape = MaterialTheme.shapes.medium,
                    color = WaySyncColors.PrimaryTint,
                    border = BorderStroke(1.dp, WaySyncColors.Primary.copy(alpha = 0.4f)),
                    shadowElevation = 2.dp,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Allow location access to share live GPS",
                            style = MaterialTheme.typography.labelMedium,
                            color = WaySyncColors.Text,
                        )
                        Text(
                            text = "Allow",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = WaySyncColors.Primary,
                        )
                    }
                }
            }

            if (uiState.incomingSos != null) {
                                DropdownMenuItem(
                                    text = { Text("View incoming SOS", color = WaySyncColors.Alert) },
                                    onClick = {
                                        showMenu = false
                                        onOpenReceivedSos(uiState.incomingSos.id)
                                    },
                                )
                            }
                            DropdownMenuItem(
                                text = { Text("End trip", color = WaySyncColors.Alert) },
                                onClick = {
                                    showMenu = false
                                    onEndTrip(trip.id)
                                },
                            )
                        }
                    }
                }
            }

            if (!hasLocationPermission) {
                Surface(
                    modifier = Modifier.fillMaxWidth().clickable {
                        val perms = buildList {
                            add(Manifest.permission.ACCESS_FINE_LOCATION)
                            add(Manifest.permission.ACCESS_COARSE_LOCATION)
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                add(Manifest.permission.POST_NOTIFICATIONS)
                            }
                        }.toTypedArray()
                        permissionLauncher.launch(perms)
                    },
                    shape = MaterialTheme.shapes.medium,
                    color = WaySyncColors.PrimaryTint,
                    border = BorderStroke(1.dp, WaySyncColors.Primary.copy(alpha = 0.4f)),
                    shadowElevation = 2.dp,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Allow location access to share live GPS",
                            style = MaterialTheme.typography.labelMedium,
                            color = WaySyncColors.Text,
                        )
                        Text(
                            text = "Allow",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = WaySyncColors.Primary,
                        )
                    }
                }
            }

            if (uiState.incomingSos != null) {
                val sosSender = trip.members.firstOrNull { it.user.id == uiState.incomingSos.userId }?.user?.name ?: "Member"
                Surface(
                    modifier = Modifier.fillMaxWidth().clickable { onOpenReceivedSos(uiState.incomingSos.id) },
                    shape = MaterialTheme.shapes.medium,
                    color = WaySyncColors.AlertTint,
                    border = BorderStroke(1.dp, WaySyncColors.Alert.copy(alpha = 0.5f)),
                    shadowElevation = 2.dp,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(8.dp).background(WaySyncColors.Alert, CircleShape))
                        Text(
                            text = "SOS from $sosSender — tap to view",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = WaySyncColors.Alert,
                        )
                    }
                }
            } else if (!uiState.alertDismissed && laggingMember != null) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    color = WaySyncColors.Surface,
                    border = BorderStroke(1.dp, WaySyncColors.Alert.copy(alpha = 0.4f)),
                    shadowElevation = 2.dp,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(Modifier.size(8.dp).background(WaySyncColors.Alert, CircleShape))
                            Text(
                                text = "${laggingMember.user.name} is 6 km behind the group",
                                style = MaterialTheme.typography.labelMedium,
                                color = WaySyncColors.Text,
                            )
                        }
                        IconButton(onClick = onDismissAlert) {
                            Icon(Icons.Rounded.Close, contentDescription = "Dismiss alert", modifier = Modifier.size(18.dp), tint = WaySyncColors.SecondaryText)
                        }
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = WaySyncLayout.PageMargin),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Surface(
                modifier = Modifier.size(48.dp),
                shape = CircleShape,
                color = WaySyncColors.Surface,
                border = BorderStroke(1.dp, WaySyncColors.Border),
                shadowElevation = 2.dp,
                onClick = onRecenter,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.MyLocation, contentDescription = "Recenter map", tint = WaySyncColors.Text)
                }
            }
            Surface(
                modifier = Modifier.size(48.dp),
                shape = CircleShape,
                color = if (uiState.showOnlyMyRoute) WaySyncColors.PrimaryTint else WaySyncColors.Surface,
                border = BorderStroke(1.dp, if (uiState.showOnlyMyRoute) WaySyncColors.Primary else WaySyncColors.Border),
                shadowElevation = 2.dp,
                onClick = onToggleLayers,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.Rounded.Layers,
                        contentDescription = "Map layers",
                        tint = if (uiState.showOnlyMyRoute) WaySyncColors.Primary else WaySyncColors.Text,
                    )
                }
            }
        }

        Surface(
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
            shape = WaySyncLayout.SheetShape,
            color = WaySyncColors.Surface,
            border = BorderStroke(1.dp, WaySyncColors.Border),
            shadowElevation = 4.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = WaySyncLayout.PageMargin, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .size(36.dp, 4.dp)
                        .background(WaySyncColors.Border, CircleShape),
                )

                if (syncPoint != null) {
                    val myEtaMins = syncPoint.arrivals[uiState.currentUserId]?.eta?.let {
                        Duration.between(now, it).toMinutes().toInt().coerceAtLeast(1)
                    } ?: 12
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { onOpenSyncPointStatus(trip.id) },
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Rounded.Flag, contentDescription = null, modifier = Modifier.size(20.dp), tint = WaySyncColors.Sync)
                            Text(
                                text = "Next: ${syncPoint.place.name}",
                                style = MaterialTheme.typography.titleMedium,
                                color = WaySyncColors.Text,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Surface(
                            shape = CircleShape,
                            color = WaySyncColors.PrimaryTint,
                        ) {
                            Text(
                                text = "Your ETA $myEtaMins min",
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                color = WaySyncColors.Primary,
                            )
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { onOpenAddSyncPoint(trip.id) },
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("No sync point set", style = MaterialTheme.typography.titleMedium, color = WaySyncColors.Text)
                        Surface(shape = CircleShape, color = WaySyncColors.PrimaryTint) {
                            Text(
                                text = "+ Add sync point",
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                                style = MaterialTheme.typography.labelMedium,
                                color = WaySyncColors.Primary,
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    trip.members.forEach { member ->
                        val arrival = syncPoint?.arrivals?.get(member.user.id)
                        val mins = arrival?.eta?.let { Duration.between(now, it).toMinutes().toInt().coerceAtLeast(1) }
                        val isLate = syncPoint != null && arrival != null && arrival.status(syncPoint.meetAt) == com.waysync.app.core.model.ArrivalStatus.RUNNING_LATE
                        val etaText = when {
                            arrival?.arrivedAt != null -> "Arrived"
                            mins != null -> "$mins min"
                            else -> "Live"
                        }
                        Surface(
                            shape = CircleShape,
                            color = WaySyncColors.Background,
                            border = BorderStroke(1.dp, WaySyncColors.Border),
                            onClick = { selectedMember = member },
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                InitialsAvatar(
                                    initials = member.user.initials,
                                    background = member.user.avatarTone.color,
                                    size = 24.dp,
                                )
                                Text(member.user.name, style = MaterialTheme.typography.labelMedium, color = WaySyncColors.Text)
                                Text(
                                    text = etaText,
                                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                    color = WaySyncColors.SecondaryText,
                                )
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .background(if (isLate) WaySyncColors.Sync else WaySyncColors.Positive, CircleShape),
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    WaySyncPrimaryButton(
                        text = "Navigate",
                        icon = Icons.Rounded.Navigation,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            val dest = trip.destination.location
                            val uri = Uri.parse("google.navigation:q=${dest.latitude},${dest.longitude}")
                            val mapIntent = Intent(Intent.ACTION_VIEW, uri).apply {
                                setPackage("com.google.android.apps.maps")
                            }
                            runCatching { context.startActivity(mapIntent) }
                                .onFailure {
                                    val fallback = Intent(
                                        Intent.ACTION_VIEW,
                                        Uri.parse("geo:${dest.latitude},${dest.longitude}?q=${Uri.encode(trip.destination.name)}"),
                                    )
                                    runCatching { context.startActivity(fallback) }
                                }
                        },
                    )
                    Surface(
                        modifier = Modifier.size(48.dp),
                        shape = CircleShape,
                        color = WaySyncColors.Alert,
                        onClick = { onOpenSendSos(trip.id) },
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.Sos, contentDescription = "Send SOS alert", tint = Color.White)
                        }
                    }
                }
            }
        }
    }
}
