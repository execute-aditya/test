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
import com.waysync.app.BuildConfig
import com.waysync.app.core.model.TravelMode
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.AltRoute
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material.icons.rounded.RoundaboutRight
import androidx.compose.material.icons.rounded.Sos
import androidx.compose.material.icons.rounded.Straight
import androidx.compose.material.icons.rounded.Traffic
import androidx.compose.material.icons.rounded.TurnLeft
import androidx.compose.material.icons.rounded.TurnRight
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
import com.waysync.app.core.navigation.NavigationUiState
import java.time.Duration
import java.time.Instant
import java.util.Locale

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
    navState: NavigationUiState = NavigationUiState(),
    onStartNavigation: (Trip) -> Unit = {},
    onStopNavigation: () -> Unit = {},
    onToggleNavMute: () -> Unit = {},
    onToggleSimulation: (Trip) -> Unit = {},
    onLocationGranted: () -> Unit = {},
    onDropSyncPoint: (String, com.waysync.app.core.model.GeoPoint) -> Unit = { _, _ -> },
    onClearSosNavigation: (Trip) -> Unit = {},
    onPinSyncPointAhead: (Trip) -> Unit = {},
    onDismissSeparation6km: () -> Unit = {},
    onDismissSyncBanner: () -> Unit = {},
    onResumeFromSyncPoint: (Trip, String) -> Unit = { _, _ -> },
    onToggleTraffic: () -> Unit = {},
    onOpenMidTripRoutes: (Trip) -> Unit = {},
    onSwitchRoute: (Trip, com.waysync.app.core.model.RouteOption) -> Unit = { _, _ -> },
    onCenterOnPoint: (com.waysync.app.core.model.GeoPoint?) -> Unit = {},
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
    var showRoutesSheet by remember { mutableStateOf(false) }
    var followUser by remember { mutableStateOf(true) }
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
            onLocationGranted()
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
            selfLocation = navState.userLocation ?: me?.position,
            destination = trip.destination,
            syncPoint = syncPoint,
            hasActiveSos = uiState.incomingSos?.userId == freshMember.user.id,
            onDismiss = { selectedMember = null },
            onShowRoute = {
                onFocusMemberRoute(freshMember.user.id)
                selectedMember = null
            },
            onCenterOnMember = { pt ->
                followUser = false
                onCenterOnPoint(pt)
            },
            onPinSyncPointAtMember = { pt ->
                onDropSyncPoint(trip.id, pt)
            },
        )
    }

    if (showRoutesSheet) {
        @OptIn(ExperimentalMaterial3Api::class)
        ModalBottomSheet(
            onDismissRequest = { showRoutesSheet = false },
            shape = WaySyncLayout.SheetShape,
            containerColor = WaySyncColors.Surface,
        ) {
            val options = uiState.availableRoutes.ifEmpty { trip.routes }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = WaySyncLayout.PageMargin)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Switch route", style = MaterialTheme.typography.titleLarge, color = WaySyncColors.Text)
                if (uiState.isLoadingRoutes && options.isEmpty()) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = WaySyncColors.Primary)
                }
                options.forEach { route ->
                    val mins = (route.durationSeconds / 60).coerceAtLeast(1)
                    val km = String.format(Locale.US, "%.1f km", route.distanceMeters / 1000.0)
                    val isCurrent = navState.activeRoute?.id == route.id || me?.selectedRouteId == route.id
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium,
                        color = if (isCurrent) WaySyncColors.PrimaryTint else WaySyncColors.Background,
                        border = BorderStroke(1.dp, if (isCurrent) WaySyncColors.Primary else WaySyncColors.Border),
                        onClick = {
                            followUser = true
                            onSwitchRoute(trip, route)
                            showRoutesSheet = false
                        },
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(route.name, style = MaterialTheme.typography.titleMedium, color = WaySyncColors.Text)
                                Text(
                                    text = "$km · ${route.trafficSummary ?: "Clear traffic"}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (route.trafficDelaySeconds >= 60) WaySyncColors.Sync else WaySyncColors.SecondaryText,
                                )
                            }
                            Text(
                                text = "$mins min",
                                style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                                fontWeight = FontWeight.Bold,
                                color = WaySyncColors.Primary,
                            )
                        }
                    }
                }
            }
        }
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
            isNavigating = navState.isNavigating,
            userLocation = navState.userLocation ?: me?.position,
            userBearingDeg = navState.userBearingDeg,
            followUser = followUser,
            onUserMapDrag = {
                followUser = false
                onCenterOnPoint(null)
            },
            onMapLongClick = { point -> onDropSyncPoint(trip.id, point) },
            showTrafficOverlay = uiState.showTrafficOverlay,
            focusPoint = uiState.focusPoint,
        )

        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = WaySyncLayout.PageMargin, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (navState.sosNavigationTargetName != null) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    color = WaySyncColors.AlertTint,
                    border = BorderStroke(1.dp, WaySyncColors.Alert.copy(alpha = 0.5f)),
                    shadowElevation = 2.dp,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Navigating to ${navState.sosNavigationTargetName}'s SOS",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = WaySyncColors.Alert,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { onClearSosNavigation(trip) }) {
                            Text("Clear SOS & Resume Trip", style = MaterialTheme.typography.labelMedium, color = WaySyncColors.Primary)
                        }
                    }
                }
            }
            val ackBanner = com.waysync.app.core.model.formatSosRespondersBanner(uiState.acknowledgedResponders)
            if (ackBanner != null) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    color = WaySyncColors.PrimaryTint,
                    border = BorderStroke(1.dp, WaySyncColors.Primary.copy(alpha = 0.4f)),
                    shadowElevation = 2.dp,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(8.dp).background(WaySyncColors.Positive, CircleShape))
                        Text(
                            text = ackBanner,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = WaySyncColors.Primary,
                        )
                    }
                }
            }
            val syncBanner = uiState.arrivedNotification ?: uiState.routeUpdateBanner ?: uiState.syncPointBanner
            if (syncBanner != null) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    color = WaySyncColors.Surface,
                    border = BorderStroke(1.dp, WaySyncColors.Sync.copy(alpha = 0.5f)),
                    shadowElevation = 2.dp,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Rounded.Flag, contentDescription = null, modifier = Modifier.size(16.dp), tint = WaySyncColors.Sync)
                            Text(
                                text = syncBanner,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = WaySyncColors.Text,
                            )
                        }
                        IconButton(onClick = onDismissSyncBanner) {
                            Icon(Icons.Rounded.Close, contentDescription = "Dismiss", modifier = Modifier.size(18.dp), tint = WaySyncColors.SecondaryText)
                        }
                    }
                }
            }
            if (uiState.regroupedSyncPoint != null) {
                val sp = uiState.regroupedSyncPoint
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    color = WaySyncColors.PrimaryTint,
                    border = BorderStroke(1.dp, WaySyncColors.Positive.copy(alpha = 0.6f)),
                    shadowElevation = 2.dp,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Everyone has regrouped!",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = WaySyncColors.Primary,
                        )
                        TextButton(onClick = { onResumeFromSyncPoint(trip, sp.id) }) {
                            Text("Resume Trip", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = WaySyncColors.Primary)
                        }
                    }
                }
            }
            if (uiState.showSeparationPrompt6km) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    color = WaySyncColors.Surface,
                    border = BorderStroke(1.dp, WaySyncColors.Sync.copy(alpha = 0.6f)),
                    shadowElevation = 2.dp,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Group is more than 6 km apart — Pin a Sync Point ahead?",
                            style = MaterialTheme.typography.labelMedium,
                            color = WaySyncColors.Text,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { onPinSyncPointAhead(trip) }) {
                            Text("Pin Ahead", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = WaySyncColors.Primary)
                        }
                        IconButton(onClick = onDismissSeparation6km) {
                            Icon(Icons.Rounded.Close, contentDescription = "Dismiss", modifier = Modifier.size(18.dp), tint = WaySyncColors.SecondaryText)
                        }
                    }
                }
            }
            if (navState.isNavigating) {
                ActiveManeuverBanner(
                    navState = navState,
                    onToggleMute = onToggleNavMute,
                )
            } else {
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
                color = if (followUser) WaySyncColors.PrimaryTint else WaySyncColors.Surface,
                border = BorderStroke(1.dp, if (followUser) WaySyncColors.Primary else WaySyncColors.Border),
                shadowElevation = 2.dp,
                onClick = {
                    followUser = true
                    onRecenter()
                },
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.Rounded.MyLocation,
                        contentDescription = "Recenter map",
                        tint = if (followUser) WaySyncColors.Primary else WaySyncColors.Text,
                    )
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
            Surface(
                modifier = Modifier.size(48.dp),
                shape = CircleShape,
                color = if (uiState.showTrafficOverlay) WaySyncColors.PrimaryTint else WaySyncColors.Surface,
                border = BorderStroke(1.dp, if (uiState.showTrafficOverlay) WaySyncColors.Primary else WaySyncColors.Border),
                shadowElevation = 2.dp,
                onClick = onToggleTraffic,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.Rounded.Traffic,
                        contentDescription = "Toggle traffic overlay",
                        tint = if (uiState.showTrafficOverlay) WaySyncColors.Primary else WaySyncColors.Text,
                    )
                }
            }
            Surface(
                modifier = Modifier.size(48.dp),
                shape = CircleShape,
                color = WaySyncColors.Surface,
                border = BorderStroke(1.dp, WaySyncColors.Border),
                shadowElevation = 2.dp,
                onClick = {
                    onOpenMidTripRoutes(trip)
                    showRoutesSheet = true
                },
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.AutoMirrored.Rounded.AltRoute,
                        contentDescription = "Switch route",
                        tint = WaySyncColors.Primary,
                    )
                }
            }
        }

        if (navState.isNavigating) {
            ActiveNavigationBottomHud(
                modifier = Modifier.align(Alignment.BottomCenter),
                navState = navState,
                syncPoint = syncPoint,
                currentUserId = uiState.currentUserId,
                now = now,
                onOpenSyncPointStatus = { onOpenSyncPointStatus(trip.id) },
                onOpenSendSos = { onOpenSendSos(trip.id) },
                onExit = onStopNavigation,
            )
        } else {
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
                    if (uiState.memberSyncDistances.isNotEmpty()) {
                        Text(
                            text = uiState.memberSyncDistances.joinToString(" · ") { (name, meters) ->
                                when {
                                    meters <= 100 -> "$name: Arrived"
                                    meters < 1_000 -> "$name: ${meters}m"
                                    else -> String.format(Locale.US, "%s: %.1f km", name, meters / 1000.0)
                                }
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = WaySyncColors.SecondaryText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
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
                            followUser = true
                            onStartNavigation(trip)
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
}

@Composable
private fun ActiveManeuverBanner(
    navState: NavigationUiState,
    onToggleMute: () -> Unit,
) {
    val step = navState.currentStep
    val nextStep = navState.nextStep
    val icon = when (step?.maneuver?.uppercase()) {
        "TURN_LEFT", "TURN_SHARP_LEFT", "KEEP_LEFT" -> Icons.Rounded.TurnLeft
        "TURN_RIGHT", "TURN_SHARP_RIGHT", "KEEP_RIGHT" -> Icons.Rounded.TurnRight
        "ROUNDABOUT" -> Icons.Rounded.RoundaboutRight
        "ARRIVE" -> Icons.Rounded.Flag
        "DEPART" -> Icons.Rounded.Navigation
        else -> Icons.Rounded.Straight
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = if (nextStep != null) {
                androidx.compose.foundation.shape.RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)
            } else {
                MaterialTheme.shapes.large
            },
            color = WaySyncColors.Primary,
            shadowElevation = 4.dp,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier.size(42.dp).background(Color.White.copy(alpha = 0.18f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(26.dp))
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = formatNavDistance(navState.distanceToNextTurnMeters),
                        style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                    )
                    Text(
                        text = if (navState.isOffRoute) "Recalculating route…" else (step?.instruction ?: "Follow route"),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.95f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = onToggleMute) {
                    Icon(
                        imageVector = if (navState.isVoiceMuted) {
                            Icons.AutoMirrored.Rounded.VolumeOff
                        } else {
                            Icons.AutoMirrored.Rounded.VolumeUp
                        },
                        contentDescription = if (navState.isVoiceMuted) "Unmute voice" else "Mute voice",
                        tint = Color.White,
                    )
                }
            }
        }
        if (nextStep != null) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = androidx.compose.foundation.shape.RoundedCornerShape(bottomStart = 16.dp, bottomEnd = 16.dp),
                color = Color(0xFF0A5E66),
                shadowElevation = 3.dp,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 7.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Then: ${nextStep.instruction}",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White.copy(alpha = 0.9f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (navState.isSimulating) {
                        Text(
                            text = "SIM",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = WaySyncColors.Sync,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ActiveNavigationBottomHud(
    modifier: Modifier = Modifier,
    navState: NavigationUiState,
    syncPoint: com.waysync.app.core.model.SyncPoint?,
    currentUserId: String,
    now: Instant,
    onOpenSyncPointStatus: () -> Unit,
    onOpenSendSos: () -> Unit,
    onExit: () -> Unit,
) {
    val mins = (navState.remainingDurationSeconds / 60).coerceAtLeast(1)
    val etaText = if (mins >= 60) "${mins / 60} hr ${mins % 60} min" else "$mins min"
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = WaySyncLayout.SheetShape,
        color = WaySyncColors.Surface,
        border = BorderStroke(1.dp, WaySyncColors.Border),
        shadowElevation = 6.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = WaySyncLayout.PageMargin, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = etaText,
                        style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.Bold,
                        color = WaySyncColors.Primary,
                    )
                    val trafficTag = navState.activeRoute?.trafficSummary?.takeIf(String::isNotBlank)?.let { " • $it" }.orEmpty()
                    Text(
                        text = "${formatNavDistance(navState.remainingDistanceMeters)} • Arrive ${navState.estimatedArrivalText}$trafficTag",
                        style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                        color = WaySyncColors.SecondaryText,
                    )
                }
                if (syncPoint != null) {
                    val syncMins = syncPoint.arrivals[currentUserId]?.eta?.let {
                        Duration.between(now, it).toMinutes().toInt().coerceAtLeast(1)
                    } ?: 12
                    Surface(
                        shape = CircleShape,
                        color = WaySyncColors.Sync.copy(alpha = 0.14f),
                        onClick = onOpenSyncPointStatus,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Rounded.Flag, contentDescription = null, modifier = Modifier.size(14.dp), tint = WaySyncColors.Sync)
                            Text(
                                text = "$syncMins min",
                                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                color = WaySyncColors.Text,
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
                WaySyncSecondaryButton(
                    text = "Exit",
                    modifier = Modifier.weight(1f),
                    onClick = onExit,
                )
                Surface(
                    modifier = Modifier.size(48.dp),
                    shape = CircleShape,
                    color = WaySyncColors.Alert,
                    onClick = onOpenSendSos,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Sos, contentDescription = "Send SOS alert", tint = Color.White)
                    }
                }
            }
        }
    }
}

private fun formatNavDistance(meters: Int): String = if (meters >= 1000) {
    String.format(Locale.US, "%.1f km", meters / 1000.0)
} else {
    "${meters.coerceAtLeast(10)} m"
}
