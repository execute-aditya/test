package com.waysync.app.feature.profile

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.waysync.app.core.designsystem.WaySyncColors
import com.waysync.app.core.designsystem.WaySyncLayout
import com.waysync.app.core.designsystem.WaySyncTopBar
import com.waysync.app.core.model.BatteryMode
import com.waysync.app.core.model.UserSettings

private val retentionChoices = listOf(30, 90, 365)

@Composable
fun PrivacyLocationScreen(
    settings: UserSettings,
    onUpdateSettings: ((UserSettings) -> UserSettings) -> Unit,
    onDeleteHistory: () -> Unit,
    onBack: () -> Unit,
) {
    var showRetentionMenu by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            containerColor = WaySyncColors.Surface,
            title = { Text("Delete location history?", style = MaterialTheme.typography.titleLarge) },
            text = {
                Text(
                    text = "This clears saved location samples for your past trips on this device.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = WaySyncColors.SecondaryText,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onDeleteHistory()
                    showDeleteConfirm = false
                }) {
                    Text("Delete", color = WaySyncColors.Alert)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text("Cancel", color = WaySyncColors.SecondaryText)
                }
            },
        )
    }

    Surface(color = WaySyncColors.Background) {
        Column(
            modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.navigationBars),
        ) {
            WaySyncTopBar(title = "Privacy and location", onBack = onBack)

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = WaySyncLayout.PageMargin, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = WaySyncColors.PrimaryTint,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Box(
                            modifier = Modifier.size(36.dp).background(WaySyncColors.Surface, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(20.dp), tint = WaySyncColors.Primary)
                        }
                        Text(
                            text = "Your location is shared only during an active trip, and stops when it ends.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = WaySyncColors.Text,
                        )
                    }
                }

                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = WaySyncColors.Surface,
                    border = BorderStroke(1.dp, WaySyncColors.Border),
                ) {
                    Column {
                        ToggleRow(
                            label = "Pause sharing",
                            checked = settings.sharingPaused,
                            onCheckedChange = { checked -> onUpdateSettings { it.copy(sharingPaused = checked) } },
                        )
                        HorizontalDivider(color = WaySyncColors.Border)
                        ToggleRow(
                            label = "Show my speed to the group",
                            checked = settings.showSpeed,
                            onCheckedChange = { checked -> onUpdateSettings { it.copy(showSpeed = checked) } },
                        )
                        HorizontalDivider(color = WaySyncColors.Border)

                        Column(
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text("Battery mode", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = WaySyncColors.Text)
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = WaySyncColors.Background,
                                border = BorderStroke(1.dp, WaySyncColors.Border),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    BatteryMode.entries.forEach { mode ->
                                        val selected = settings.batteryMode == mode
                                        val label = when (mode) {
                                            BatteryMode.SAVER -> "Saver"
                                            BatteryMode.BALANCED -> "Balanced"
                                            BatteryMode.PRECISE -> "Precise"
                                        }
                                        Surface(
                                            modifier = Modifier.weight(1f).height(36.dp),
                                            shape = MaterialTheme.shapes.small,
                                            color = if (selected) WaySyncColors.PrimaryTint else WaySyncColors.Background,
                                            onClick = { onUpdateSettings { it.copy(batteryMode = mode) } },
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Text(
                                                    text = label,
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                                    color = if (selected) WaySyncColors.Primary else WaySyncColors.SecondaryText,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        HorizontalDivider(color = WaySyncColors.Border)

                        Column(
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text("Separation alert distance", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = WaySyncColors.Text)
                                Text(
                                    text = "${settings.separationMeters} m",
                                    style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                                    color = WaySyncColors.Primary,
                                )
                            }
                            Slider(
                                value = settings.separationMeters.toFloat(),
                                onValueChange = { value ->
                                    val snapped = ((value / 50f).toInt() * 50).coerceIn(100, 1000)
                                    onUpdateSettings { it.copy(separationMeters = snapped) }
                                },
                                valueRange = 100f..1000f,
                                colors = SliderDefaults.colors(
                                    thumbColor = WaySyncColors.Primary,
                                    activeTrackColor = WaySyncColors.Primary,
                                ),
                            )
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Notify me about", style = MaterialTheme.typography.titleMedium, color = WaySyncColors.Text)
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = WaySyncColors.Surface,
                        border = BorderStroke(1.dp, WaySyncColors.Border),
                    ) {
                        Column {
                            ToggleRow(
                                label = "Sync points",
                                checked = settings.notifySyncPoints,
                                onCheckedChange = { checked -> onUpdateSettings { it.copy(notifySyncPoints = checked) } },
                            )
                            HorizontalDivider(color = WaySyncColors.Border)
                            ToggleRow(
                                label = "Separation",
                                checked = settings.notifySeparation,
                                onCheckedChange = { checked -> onUpdateSettings { it.copy(notifySeparation = checked) } },
                            )
                            HorizontalDivider(color = WaySyncColors.Border)
                            ToggleRow(
                                label = "Group invites",
                                checked = settings.notifyInvites,
                                onCheckedChange = { checked -> onUpdateSettings { it.copy(notifyInvites = checked) } },
                            )
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Your data", style = MaterialTheme.typography.titleMedium, color = WaySyncColors.Text)
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = WaySyncColors.Surface,
                        border = BorderStroke(1.dp, WaySyncColors.Border),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("Keep trip history for", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = WaySyncColors.Text)
                            Box {
                                Surface(
                                    shape = MaterialTheme.shapes.small,
                                    color = WaySyncColors.Background,
                                    border = BorderStroke(1.dp, WaySyncColors.Border),
                                    onClick = { showRetentionMenu = true },
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = if (settings.historyDays == 0) "Deleted" else "${settings.historyDays} days",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = WaySyncColors.Text,
                                        )
                                        Icon(Icons.Rounded.ExpandMore, contentDescription = null, modifier = Modifier.size(18.dp), tint = WaySyncColors.SecondaryText)
                                    }
                                }
                                DropdownMenu(expanded = showRetentionMenu, onDismissRequest = { showRetentionMenu = false }) {
                                    retentionChoices.forEach { days ->
                                        DropdownMenuItem(
                                            text = { Text("$days days") },
                                            onClick = {
                                                onUpdateSettings { it.copy(historyDays = days) }
                                                showRetentionMenu = false
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }

                    OutlinedButton(
                        onClick = { showDeleteConfirm = true },
                        modifier = Modifier.fillMaxWidth().height(WaySyncLayout.ButtonHeight),
                        shape = MaterialTheme.shapes.small,
                        border = BorderStroke(1.dp, WaySyncColors.Alert),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = WaySyncColors.Surface,
                            contentColor = WaySyncColors.Alert,
                        ),
                    ) {
                        Text("Delete my location history", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
    }
}

@Composable
private fun ToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = WaySyncColors.Text)
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = WaySyncColors.Surface,
                checkedTrackColor = WaySyncColors.Primary,
            ),
        )
    }
}
