package com.waysync.app.feature.trips

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.waysync.app.core.designsystem.*
import com.waysync.app.core.model.Group
import com.waysync.app.core.model.TravelMode
import com.waysync.app.core.model.Trip
import com.waysync.app.core.model.TripStatus
import java.time.Duration
import java.time.Instant
import java.time.ZoneId

@Composable
fun TripHistoryScreen(
    trips: List<Trip>,
    groups: List<Group>,
    onBack: () -> Unit,
    onTripClick: (String) -> Unit,
) {
    var filter by remember { mutableStateOf(HistoryFilter.ALL) }
    var selectedGroupIndex by remember { mutableIntStateOf(0) }
    val groupById = remember(groups) { groups.associateBy { it.id } }
    val now = Instant.now()

    val completedTrips = remember(trips, filter, selectedGroupIndex, groups) {
        val base = trips.filter { it.status == TripStatus.COMPLETED }
            .sortedByDescending { it.endedAt ?: it.scheduledAt }
        when (filter) {
            HistoryFilter.ALL -> base
            HistoryFilter.THIS_MONTH -> {
                val nowMonth = now.atZone(ZoneId.systemDefault()).month
                val nowYear = now.atZone(ZoneId.systemDefault()).year
                base.filter {
                    val z = (it.endedAt ?: it.scheduledAt).atZone(ZoneId.systemDefault())
                    z.month == nowMonth && z.year == nowYear
                }
            }
            HistoryFilter.GROUP -> {
                val targetGroup = groups.getOrNull(selectedGroupIndex)
                if (targetGroup == null) base else base.filter { it.groupId == targetGroup.id }
            }
        }
    }

    val groupedByMonth = remember(completedTrips) {
        completedTrips.groupBy { (it.endedAt ?: it.scheduledAt).formatMonthYear() }
    }

    Surface(color = WaySyncColors.Background) {
        Column(
            modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.navigationBars),
        ) {
            WaySyncTopBar(title = "Trip history", onBack = onBack)

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = WaySyncLayout.PageMargin, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                HistoryFilterPill("All", filter == HistoryFilter.ALL) {
                    filter = HistoryFilter.ALL
                }
                HistoryFilterPill("This month", filter == HistoryFilter.THIS_MONTH) {
                    filter = HistoryFilter.THIS_MONTH
                }
                val groupLabel = if (filter == HistoryFilter.GROUP && groups.isNotEmpty()) {
                    groups[selectedGroupIndex % groups.size].name.substringBefore(" ")
                } else "Group"
                HistoryFilterPill(groupLabel, filter == HistoryFilter.GROUP) {
                    if (filter == HistoryFilter.GROUP && groups.isNotEmpty()) {
                        selectedGroupIndex = (selectedGroupIndex + 1) % groups.size
                    } else {
                        filter = HistoryFilter.GROUP
                    }
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentPadding = PaddingValues(horizontal = WaySyncLayout.PageMargin, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (groupedByMonth.isEmpty()) {
                    item {
                        WaySyncCard {
                            Text(
                                text = "No completed trips in this filter yet.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = WaySyncColors.SecondaryText,
                            )
                        }
                    }
                } else {
                    groupedByMonth.forEach { (month, items) ->
                        item(key = "header-$month") {
                            Text(
                                text = month,
                                style = MaterialTheme.typography.titleMedium,
                                color = WaySyncColors.SecondaryText,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                        items(items, key = { it.id }) { trip ->
                            HistoryTripCard(
                                trip = trip,
                                groupName = groupById[trip.groupId]?.name.orEmpty(),
                                onClick = { onTripClick(trip.id) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryFilterPill(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        modifier = Modifier.heightIn(min = 36.dp),
        shape = CircleShape,
        color = if (selected) WaySyncColors.PrimaryTint else WaySyncColors.Surface,
        border = BorderStroke(1.dp, if (selected) WaySyncColors.Primary else WaySyncColors.Border),
        onClick = onClick,
    ) {
        Box(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (selected) WaySyncColors.Primary else WaySyncColors.Text,
            )
        }
    }
}

@Composable
private fun HistoryTripCard(
    trip: Trip,
    groupName: String,
    onClick: () -> Unit,
) {
    val start = trip.startedAt ?: trip.scheduledAt
    val end = trip.endedAt ?: start.plusSeconds(3600)
    val mins = Duration.between(start, end).toMinutes().toInt().coerceAtLeast(1)
    val mode = trip.members.firstOrNull()?.mode ?: TravelMode.MOTORCYCLE
    val km = formatDistanceKm(trip.distanceMeters ?: 32000)

    Surface(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        shape = MaterialTheme.shapes.medium,
        color = WaySyncColors.Surface,
        border = BorderStroke(1.dp, WaySyncColors.Border),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(trip.name, style = MaterialTheme.typography.titleMedium, color = WaySyncColors.Text)
                    if (groupName.isNotBlank()) {
                        Text(groupName, style = MaterialTheme.typography.bodyMedium, color = WaySyncColors.SecondaryText)
                    }
                }
                Text(
                    text = start.formatShortDate(),
                    style = MaterialTheme.typography.labelMedium,
                    color = WaySyncColors.SecondaryText,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    shape = CircleShape,
                    color = WaySyncColors.Background,
                    border = BorderStroke(1.dp, WaySyncColors.Border),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(mode.icon, null, Modifier.size(16.dp), tint = mode.color)
                        Text(stringResource(mode.labelRes), style = MaterialTheme.typography.labelMedium, color = WaySyncColors.Text)
                    }
                }
                Text(
                    text = "$km, ${formatDurationMinutes(mins)}",
                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                    color = WaySyncColors.SecondaryText,
                )
            }
        }
    }
}
