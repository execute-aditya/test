package com.waysync.app.feature.map

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.waysync.app.core.designsystem.*
import com.waysync.app.core.model.GeoPoint
import com.waysync.app.core.model.Place
import com.waysync.app.core.model.Trip
import com.waysync.app.feature.auth.waySyncFieldColors
import java.time.Instant

@Composable
fun AddSyncPointScreen(
    trip: Trip?,
    onAddSyncPoint: (String, GeoPoint) -> Unit,
    onBack: () -> Unit,
    currentLocation: GeoPoint? = null,
    suggestions: List<Place> = emptyList(),
    onSearchQuery: (String) -> Unit = {},
    onClearSuggestions: () -> Unit = {},
) {
    if (trip == null) {
        Surface(color = WaySyncColors.Background) {
            Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.navigationBars)) {
                WaySyncTopBar("Add a sync point", onBack = onBack)
            }
        }
        return
    }

    var searchQuery by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var location by remember { mutableStateOf(currentLocation ?: trip.destination.location) }
    var radiusMeters by remember { mutableFloatStateOf(75f) }

    Box(modifier = Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize()) {
            WaySyncStylizedMap(
                routes = trip.selectedRoutes,
                members = trip.members,
                destination = trip.destination,
                onMemberClick = {},
                syncPoint = trip.activeSyncPoint,
                userLocation = currentLocation,
                onMapLongClick = { pt ->
                    location = pt
                    if (name.isBlank()) name = "Pinned Stop"
                },
            )
            Box(Modifier.fillMaxSize().background(WaySyncColors.Text.copy(alpha = 0.25f)))
        }

        Surface(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars)
                .imePadding(),
            shape = WaySyncLayout.SheetShape,
            color = WaySyncColors.Surface,
            shadowElevation = 4.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = WaySyncLayout.PageMargin, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .size(36.dp, 4.dp)
                        .background(WaySyncColors.Border, CircleShape),
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Add a sync point", style = MaterialTheme.typography.titleLarge, color = WaySyncColors.Text)
                    TextButton(onClick = onBack) {
                        Text("Cancel", color = WaySyncColors.SecondaryText)
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = {
                            searchQuery = it
                            onSearchQuery(it)
                            if (it.isNotBlank() && name.isBlank()) name = it
                        },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("Search any real place", color = WaySyncColors.Disabled) },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = WaySyncColors.SecondaryText) },
                        singleLine = true,
                        shape = MaterialTheme.shapes.small,
                        colors = waySyncFieldColors(),
                    )
                    if (suggestions.isNotEmpty()) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.small,
                            color = WaySyncColors.Surface,
                            border = BorderStroke(1.dp, WaySyncColors.Border),
                        ) {
                            Column {
                                suggestions.forEachIndexed { idx, place ->
                                    if (idx > 0) HorizontalDivider(color = WaySyncColors.Border)
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                name = place.name
                                                location = place.location
                                                searchQuery = place.name
                                                onClearSuggestions()
                                            }
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(Icons.Rounded.LocationOn, contentDescription = null, modifier = Modifier.size(16.dp), tint = WaySyncColors.Primary)
                                        Text(place.name, style = MaterialTheme.typography.bodyMedium, color = WaySyncColors.Text)
                                    }
                                }
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (currentLocation != null) {
                            Surface(
                                shape = CircleShape,
                                color = WaySyncColors.PrimaryTint,
                                border = BorderStroke(1.dp, WaySyncColors.Primary.copy(alpha = 0.4f)),
                                onClick = {
                                    location = currentLocation
                                    if (name.isBlank()) name = "Current Stop"
                                    onClearSuggestions()
                                },
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(Icons.Rounded.MyLocation, contentDescription = null, modifier = Modifier.size(15.dp), tint = WaySyncColors.Primary)
                                    Text("Use My Current Location", style = MaterialTheme.typography.labelMedium, color = WaySyncColors.Primary)
                                }
                            }
                        }
                        Text(
                            text = "or long-press map",
                            style = MaterialTheme.typography.labelMedium,
                            color = WaySyncColors.SecondaryText,
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Name", style = MaterialTheme.typography.labelMedium, color = WaySyncColors.SecondaryText)
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        shape = MaterialTheme.shapes.small,
                        colors = waySyncFieldColors(),
                        textStyle = MaterialTheme.typography.titleMedium,
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("Arrival radius", style = MaterialTheme.typography.labelMedium, color = WaySyncColors.SecondaryText)
                        Text(
                            text = "${radiusMeters.toInt()} m",
                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                            color = WaySyncColors.Primary,
                        )
                    }
                    Slider(
                        value = radiusMeters,
                        onValueChange = { radiusMeters = it },
                        valueRange = 25f..200f,
                        colors = SliderDefaults.colors(
                            thumbColor = WaySyncColors.Primary,
                            activeTrackColor = WaySyncColors.Primary,
                        ),
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Estimated arrival", style = MaterialTheme.typography.titleMedium, color = WaySyncColors.Text)
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = WaySyncColors.Background,
                        border = BorderStroke(1.dp, WaySyncColors.Border),
                    ) {
                        Column {
                            val now = Instant.now()
                            trip.members.take(3).forEachIndexed { idx, member ->
                                val offsetMin = when (member.mode) {
                                    com.waysync.app.core.model.TravelMode.MOTORCYCLE -> 12L
                                    com.waysync.app.core.model.TravelMode.CAR -> 15L
                                    com.waysync.app.core.model.TravelMode.BICYCLE -> 24L
                                    com.waysync.app.core.model.TravelMode.WALKING -> 39L
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        InitialsAvatar(member.user.initials, background = member.user.avatarTone.color, size = 28.dp)
                                        Text(member.user.name, style = MaterialTheme.typography.bodyMedium, color = WaySyncColors.Text)
                                    }
                                    Text(
                                        text = now.plusSeconds(offsetMin * 60).formatTime(),
                                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                        color = WaySyncColors.SecondaryText,
                                    )
                                }
                                if (idx < 2 && idx < trip.members.lastIndex) {
                                    HorizontalDivider(color = WaySyncColors.Border)
                                }
                            }
                        }
                    }
                }

                WaySyncPrimaryButton(
                    text = "Add sync point",
                    enabled = name.isNotBlank(),
                    onClick = { onAddSyncPoint(name, location) },
                )
            }
        }
    }
}
