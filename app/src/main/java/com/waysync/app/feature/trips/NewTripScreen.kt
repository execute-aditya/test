package com.waysync.app.feature.trips

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.waysync.app.core.designsystem.*
import com.waysync.app.core.model.GeoPoint
import com.waysync.app.core.model.Group
import com.waysync.app.core.model.Place
import com.waysync.app.core.model.TravelMode
import com.waysync.app.feature.auth.waySyncFieldColors
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Locale

private val activities = listOf(
    "Motorcycle ride",
    "Car convoy",
    "Hiking",
    "Cycling",
    "Family trip",
    "Outing",
)

private enum class MapPickTarget { ORIGIN, DESTINATION }

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun NewTripScreen(
    uiState: NewTripUiState,
    groups: List<Group>,
    onGroupSelected: (String) -> Unit,
    onNameChange: (String) -> Unit,
    onOriginChange: (String, GeoPoint?) -> Unit = { _, _ -> },
    onSelectOriginSuggestion: (Place) -> Unit = {},
    onUseCurrentOrigin: () -> Unit = {},
    onDestinationChange: (String, GeoPoint?) -> Unit,
    onSelectSuggestion: (Place) -> Unit = {},
    onActivityChange: (String) -> Unit,
    onModeChange: (TravelMode) -> Unit,
    onCycleStartTime: () -> Unit = {},
    onSetStartTime: (Instant) -> Unit = {},
    onSeeRouteOptions: () -> Unit,
    onBack: () -> Unit,
) {
    var mapPickTarget by remember { mutableStateOf<MapPickTarget?>(null) }
    var showDatePicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }
    var pendingDate by remember { mutableStateOf(LocalDate.now()) }

    if (mapPickTarget != null) {
        val target = mapPickTarget!!
        val seedCenter = uiState.originLocation ?: uiState.destinationLocation ?: GeoPoint(0.0, 0.0)
        Dialog(
            onDismissRequest = { mapPickTarget = null },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Surface(modifier = Modifier.fillMaxSize(), color = WaySyncColors.Background) {
                Box(Modifier.fillMaxSize()) {
                    WaySyncStylizedMap(
                        routes = emptyList(),
                        members = emptyList(),
                        destination = Place(
                            if (target == MapPickTarget.ORIGIN) "Origin" else "Destination",
                            seedCenter,
                        ),
                        onMemberClick = {},
                        userLocation = uiState.originLocation,
                        onMapLongClick = { pt ->
                            val label = String.format(Locale.US, "Map pin (%.4f, %.4f)", pt.latitude, pt.longitude)
                            if (target == MapPickTarget.ORIGIN) {
                                onOriginChange(label, pt)
                            } else {
                                onDestinationChange(label, pt)
                            }
                            mapPickTarget = null
                        },
                    )
                    Surface(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .statusBarsPadding()
                            .padding(16.dp),
                        shape = CircleShape,
                        color = WaySyncColors.Surface,
                        shadowElevation = 4.dp,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Long-press map to set ${if (target == MapPickTarget.ORIGIN) "origin" else "destination"}",
                                style = MaterialTheme.typography.labelMedium,
                                color = WaySyncColors.Text,
                            )
                            TextButton(onClick = { mapPickTarget = null }) {
                                Text("Close")
                            }
                        }
                    }
                }
            }
        }
    }

    if (showDatePicker) {
        val zone = ZoneId.systemDefault()
        val initialMillis = LocalDate.now(zone).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val dateState = rememberDatePickerState(initialSelectedDateMillis = initialMillis)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        val millis = dateState.selectedDateMillis ?: initialMillis
                        pendingDate = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
                        showDatePicker = false
                        showTimePicker = true
                    },
                ) { Text("Next") }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text("Cancel") }
            },
        ) {
            DatePicker(state = dateState)
        }
    }

    if (showTimePicker) {
        val zone = ZoneId.systemDefault()
        val currentLocal = uiState.scheduledAt.atZone(zone).toLocalTime()
        val timeState = rememberTimePickerState(
            initialHour = currentLocal.hour,
            initialMinute = currentLocal.minute,
        )
        AlertDialog(
            onDismissRequest = { showTimePicker = false },
            title = { Text("Select start time") },
            text = { TimePicker(state = timeState) },
            confirmButton = {
                TextButton(
                    onClick = {
                        val chosen = pendingDate
                            .atTime(LocalTime.of(timeState.hour, timeState.minute))
                            .atZone(zone)
                            .toInstant()
                        onSetStartTime(chosen)
                        showTimePicker = false
                    },
                ) { Text("Confirm") }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(
                        onClick = {
                            onSetStartTime(Instant.now())
                            showTimePicker = false
                        },
                    ) { Text("Now") }
                    TextButton(onClick = { showTimePicker = false }) { Text("Cancel") }
                }
            },
        )
    }
    Surface(color = WaySyncColors.Background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.navigationBars)
                .imePadding(),
        ) {
            WaySyncTopBar(title = "New trip", onBack = onBack)

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = WaySyncLayout.PageMargin, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                if (groups.size > 1) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Group", style = MaterialTheme.typography.labelMedium, color = WaySyncColors.SecondaryText)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            groups.take(3).forEach { group ->
                                val selected = group.id == uiState.groupId
                                Surface(
                                    modifier = Modifier.heightIn(min = 36.dp),
                                    shape = CircleShape,
                                    color = if (selected) WaySyncColors.PrimaryTint else WaySyncColors.Surface,
                                    border = BorderStroke(1.dp, if (selected) WaySyncColors.Primary else WaySyncColors.Border),
                                    onClick = { onGroupSelected(group.id) },
                                ) {
                                    Text(
                                        text = group.name,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (selected) WaySyncColors.Primary else WaySyncColors.Text,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Trip name", style = MaterialTheme.typography.labelMedium, color = WaySyncColors.SecondaryText)
                    OutlinedTextField(
                        value = uiState.tripName,
                        onValueChange = onNameChange,
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        shape = MaterialTheme.shapes.small,
                        colors = waySyncFieldColors(),
                        textStyle = MaterialTheme.typography.titleMedium,
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Origin", style = MaterialTheme.typography.labelMedium, color = WaySyncColors.SecondaryText)
                        Row(
                            modifier = Modifier.clickable { mapPickTarget = MapPickTarget.ORIGIN },
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Rounded.Map, contentDescription = null, modifier = Modifier.size(14.dp), tint = WaySyncColors.Primary)
                            Text("Pick on map", style = MaterialTheme.typography.labelMedium, color = WaySyncColors.Primary)
                        }
                    }
                    OutlinedTextField(
                        value = if (uiState.isAcquiringGps && uiState.originName == "Current Location") {
                            "Acquiring GPS location..."
                        } else {
                            uiState.originName
                        },
                        onValueChange = { onOriginChange(it, null) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        placeholder = { Text("Search starting point or use GPS") },
                        leadingIcon = {
                            Icon(Icons.Rounded.MyLocation, contentDescription = null, tint = WaySyncColors.Primary)
                        },
                        trailingIcon = {
                            IconButton(onClick = onUseCurrentOrigin) {
                                Icon(Icons.Rounded.MyLocation, contentDescription = "Use Current Location", tint = WaySyncColors.Primary)
                            }
                        },
                        shape = MaterialTheme.shapes.small,
                        colors = waySyncFieldColors(),
                        textStyle = MaterialTheme.typography.bodyMedium,
                    )
                    val waitingForGps = uiState.originName == "Current Location" && uiState.originLocation == null
                    if (waitingForGps && !uiState.isAcquiringGps) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Turn on Location / grant permission or pick origin",
                                style = MaterialTheme.typography.labelMedium,
                                color = WaySyncColors.Alert,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = onUseCurrentOrigin) {
                                Text("Retry GPS")
                            }
                        }
                    }
                    if (uiState.originSuggestions.isNotEmpty()) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.small,
                            color = WaySyncColors.Surface,
                            border = BorderStroke(1.dp, WaySyncColors.Border),
                            shadowElevation = 2.dp,
                        ) {
                            Column {
                                uiState.originSuggestions.forEachIndexed { idx, place ->
                                    if (idx > 0) HorizontalDivider(color = WaySyncColors.Border)
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { onSelectOriginSuggestion(place) }
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(Icons.Rounded.LocationOn, contentDescription = null, tint = WaySyncColors.SecondaryText, modifier = Modifier.size(16.dp))
                                        Text(place.name, style = MaterialTheme.typography.bodyMedium, color = WaySyncColors.Text)
                                    }
                                }
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Destination", style = MaterialTheme.typography.labelMedium, color = WaySyncColors.SecondaryText)
                        Row(
                            modifier = Modifier.clickable { mapPickTarget = MapPickTarget.DESTINATION },
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Rounded.Map, contentDescription = null, modifier = Modifier.size(14.dp), tint = WaySyncColors.Primary)
                            Text("Pick on map", style = MaterialTheme.typography.labelMedium, color = WaySyncColors.Primary)
                        }
                    }
                    OutlinedTextField(
                        value = uiState.destinationName,
                        onValueChange = { onDestinationChange(it, null) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        placeholder = { Text("Search destination (e.g. Nashik)") },
                        leadingIcon = {
                            Icon(Icons.Rounded.LocationOn, contentDescription = null, tint = WaySyncColors.Primary)
                        },
                        shape = MaterialTheme.shapes.small,
                        colors = waySyncFieldColors(),
                        textStyle = MaterialTheme.typography.bodyMedium,
                    )
                    if (uiState.placeSuggestions.isNotEmpty()) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.small,
                            color = WaySyncColors.Surface,
                            border = BorderStroke(1.dp, WaySyncColors.Border),
                            shadowElevation = 2.dp,
                        ) {
                            Column {
                                uiState.placeSuggestions.forEachIndexed { idx, place ->
                                    if (idx > 0) HorizontalDivider(color = WaySyncColors.Border)
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { onSelectSuggestion(place) }
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(Icons.Rounded.LocationOn, contentDescription = null, tint = WaySyncColors.SecondaryText, modifier = Modifier.size(16.dp))
                                        Text(place.name, style = MaterialTheme.typography.bodyMedium, color = WaySyncColors.Text)
                                    }
                                }
                            }
                        }
                    }
                    if (uiState.destinationName.isNotBlank()) {
                        DestinationPreviewCard(uiState.destinationName)
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Activity", style = MaterialTheme.typography.titleMedium, color = WaySyncColors.Text)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        activities.forEach { label ->
                            val selected = uiState.activityLabel == label
                            Surface(
                                modifier = Modifier.heightIn(min = 36.dp),
                                shape = CircleShape,
                                color = if (selected) WaySyncColors.PrimaryTint else WaySyncColors.Surface,
                                border = BorderStroke(1.dp, if (selected) WaySyncColors.Primary else WaySyncColors.Border),
                                onClick = { onActivityChange(label) },
                            ) {
                                Box(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (selected) WaySyncColors.Primary else WaySyncColors.Text,
                                    )
                                }
                            }
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("How are you travelling?", style = MaterialTheme.typography.titleMedium, color = WaySyncColors.Text)
                    Column(
                        modifier = Modifier.fillMaxWidth().selectableGroup(),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        TravelMode.entries.chunked(2).forEach { pair ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                pair.forEach { mode ->
                                    val selected = mode == uiState.mode
                                    Surface(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(76.dp)
                                            .selectable(
                                                selected = selected,
                                                role = Role.RadioButton,
                                                onClick = { onModeChange(mode) },
                                            ),
                                        shape = MaterialTheme.shapes.medium,
                                        color = if (selected) mode.color.copy(alpha = 0.1f) else WaySyncColors.Surface,
                                        border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) mode.color else WaySyncColors.Border),
                                    ) {
                                        Column(
                                            modifier = Modifier.fillMaxSize().padding(12.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
                                        ) {
                                            Icon(mode.icon, null, Modifier.size(24.dp), tint = mode.color)
                                            Text(stringResource(mode.labelRes), style = MaterialTheme.typography.labelMedium, color = WaySyncColors.Text)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Surface(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable { showDatePicker = true },
                    shape = MaterialTheme.shapes.medium,
                    color = WaySyncColors.Surface,
                    border = BorderStroke(1.dp, WaySyncColors.Border),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Rounded.Schedule, contentDescription = null, tint = WaySyncColors.Primary)
                            Text("Start time", style = MaterialTheme.typography.titleMedium, color = WaySyncColors.Text)
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = uiState.scheduledAt.formatDateTime(),
                                style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                                color = WaySyncColors.SecondaryText,
                            )
                            Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = WaySyncColors.SecondaryText)
                        }
                    }
                }

                if (uiState.error != null) {
                    Text(uiState.error, style = MaterialTheme.typography.labelMedium, color = WaySyncColors.Alert)
                }
            }

            Surface(
                color = WaySyncColors.Background,
                border = BorderStroke(1.dp, WaySyncColors.Border),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = WaySyncLayout.PageMargin, vertical = 12.dp),
                ) {
                    val waitingForGps = uiState.originName == "Current Location" && uiState.originLocation == null
                    WaySyncPrimaryButton(
                        text = if (waitingForGps) "Acquiring live GPS..." else "See route options",
                        enabled = !waitingForGps,
                        onClick = onSeeRouteOptions,
                    )
                }
            }
        }
    }
}

@Composable
private fun DestinationPreviewCard(destinationName: String) {
    Surface(
        modifier = Modifier.fillMaxWidth().height(140.dp),
        shape = MaterialTheme.shapes.medium,
        color = WaySyncColors.Land,
        border = BorderStroke(1.dp, WaySyncColors.Border),
    ) {
        Box(Modifier.fillMaxSize().clip(MaterialTheme.shapes.medium)) {
            Canvas(Modifier.fillMaxSize()) {
                val sx = size.width / 350f
                val sy = size.height / 140f
                scale(sx, sy, pivot = Offset.Zero) {
                    drawPath(Path().apply { moveTo(0f, 0f); lineTo(110f, 0f); lineTo(86f, 72f); lineTo(0f, 58f); close() }, WaySyncColors.Park)
                    drawPath(Path().apply { moveTo(245f, 78f); lineTo(350f, 78f); lineTo(350f, 140f); lineTo(210f, 140f); cubicTo(220f, 110f, 232f, 92f, 245f, 78f); close() }, WaySyncColors.Water)
                    val r1 = Path().apply { moveTo(-10f, 108f); cubicTo(75f, 95f, 135f, 74f, 175f, 68f); cubicTo(225f, 60f, 285f, 45f, 360f, 32f) }
                    val r2 = Path().apply { moveTo(135f, -10f); cubicTo(150f, 38f, 165f, 60f, 198f, 148f) }
                    drawPath(r1, WaySyncColors.RoadCasing, style = Stroke(12f, cap = StrokeCap.Round))
                    drawPath(r1, Color.White, style = Stroke(7f, cap = StrokeCap.Round))
                    drawPath(r2, WaySyncColors.RoadCasing, style = Stroke(10f, cap = StrokeCap.Round))
                    drawPath(r2, Color.White, style = Stroke(6f, cap = StrokeCap.Round))
                }
            }
            Box(Modifier.align(Alignment.Center).size(40.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    drawCircle(WaySyncColors.Text.copy(alpha = 0.12f), 18.dp.toPx(), center = Offset(size.width / 2f, size.height / 2f + 4.dp.toPx()))
                    val pin = Path().apply {
                        moveTo(size.width / 2f, 2f)
                        cubicTo(size.width * 0.25f, 2f, size.width * 0.12f, size.height * 0.25f, size.width * 0.12f, size.height * 0.48f)
                        cubicTo(size.width * 0.12f, size.height * 0.72f, size.width / 2f, size.height * 0.94f, size.width / 2f, size.height * 0.94f)
                        cubicTo(size.width / 2f, size.height * 0.94f, size.width * 0.88f, size.height * 0.72f, size.width * 0.88f, size.height * 0.48f)
                        cubicTo(size.width * 0.88f, size.height * 0.25f, size.width * 0.75f, 2f, size.width / 2f, 2f)
                        close()
                    }
                    drawPath(pin, WaySyncColors.Text)
                    drawPath(pin, Color.White, style = Stroke(2.dp.toPx()))
                }
                Icon(Icons.Rounded.Flag, contentDescription = destinationName, modifier = Modifier.offset(y = (-4).dp).size(16.dp), tint = Color.White)
            }
        }
    }
}
