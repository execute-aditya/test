package com.waysync.app.feature.profile

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Help
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ContactEmergency
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.waysync.app.core.designsystem.*
import com.waysync.app.feature.auth.waySyncFieldColors

@Composable
fun ProfileScreen(
    uiState: ProfileUiState,
    onEditProfile: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenPrivacy: () -> Unit,
    onOpenNotifications: () -> Unit,
    onSaveEmergencyContact: (String, String) -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showContactsDialog by remember { mutableStateOf(false) }
    var showHelpDialog by remember { mutableStateOf(false) }

    if (showContactsDialog) {
        val current = uiState.emergencyContacts.firstOrNull()
        var name by remember(current) { mutableStateOf(current?.name.orEmpty()) }
        var phone by remember(current) { mutableStateOf(current?.phone.orEmpty()) }
        AlertDialog(
            onDismissRequest = { showContactsDialog = false },
            containerColor = WaySyncColors.Surface,
            title = { Text("Emergency contact", style = MaterialTheme.typography.titleLarge) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Notified automatically when you send an SOS.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = WaySyncColors.SecondaryText,
                    )
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Name") },
                        singleLine = true,
                        colors = waySyncFieldColors(),
                    )
                    OutlinedTextField(
                        value = phone,
                        onValueChange = { phone = it },
                        label = { Text("Phone") },
                        singleLine = true,
                        colors = waySyncFieldColors(),
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onSaveEmergencyContact(name, phone)
                    showContactsDialog = false
                }) {
                    Text("Save", color = WaySyncColors.Primary)
                }
            },
            dismissButton = {
                TextButton(onClick = { showContactsDialog = false }) {
                    Text("Cancel", color = WaySyncColors.SecondaryText)
                }
            },
        )
    }

    if (showHelpDialog) {
        AlertDialog(
            onDismissRequest = { showHelpDialog = false },
            containerColor = WaySyncColors.Surface,
            title = { Text("Help and feedback", style = MaterialTheme.typography.titleLarge) },
            text = {
                Text(
                    text = "WaySync Phase 1 demo runs locally with sample riders, routes, sync points, and SOS previews.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = WaySyncColors.SecondaryText,
                )
            },
            confirmButton = {
                TextButton(onClick = { showHelpDialog = false }) {
                    Text("OK", color = WaySyncColors.Primary)
                }
            },
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(WaySyncColors.Background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = WaySyncLayout.PageMargin)
            .padding(top = 24.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier.size(80.dp).background(WaySyncColors.PrimaryTint, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = uiState.initials.take(1),
                    style = MaterialTheme.typography.headlineSmall,
                    color = WaySyncColors.Primary,
                )
            }
            Spacer(Modifier.height(12.dp))
            Text(uiState.name, style = MaterialTheme.typography.headlineSmall, color = WaySyncColors.Text)
            Spacer(Modifier.height(2.dp))
            Text(
                text = uiState.phone,
                style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                color = WaySyncColors.SecondaryText,
            )
            Spacer(Modifier.height(12.dp))
            Surface(
                modifier = Modifier.heightIn(min = 40.dp),
                shape = MaterialTheme.shapes.small,
                color = WaySyncColors.Surface,
                border = BorderStroke(1.dp, WaySyncColors.Border),
                onClick = onEditProfile,
            ) {
                Box(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "Edit profile",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = WaySyncColors.Text,
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            ProfileStatTile("${uiState.tripCount}", "trips", Modifier.weight(1f))
            ProfileStatTile("${uiState.totalDistanceKm} km", "distance", Modifier.weight(1f))
            ProfileStatTile("${uiState.groupCount}", "groups", Modifier.weight(1f))
        }

        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = WaySyncColors.Surface,
                border = BorderStroke(1.dp, WaySyncColors.Border),
            ) {
                Column {
                    ProfileMenuRow(Icons.Rounded.ContactEmergency, "Emergency contacts") {
                        showContactsDialog = true
                    }
                    HorizontalDivider(color = WaySyncColors.Border)
                    ProfileMenuRow(Icons.Rounded.History, "Trip history", onClick = onOpenHistory)
                    HorizontalDivider(color = WaySyncColors.Border)
                    ProfileMenuRow(Icons.Rounded.Shield, "Privacy and location", onClick = onOpenPrivacy)
                    HorizontalDivider(color = WaySyncColors.Border)
                    ProfileMenuRow(Icons.Rounded.Notifications, "Notifications", onClick = onOpenNotifications)
                    HorizontalDivider(color = WaySyncColors.Border)
                    ProfileMenuRow(Icons.AutoMirrored.Rounded.Help, "Help and feedback") {
                        showHelpDialog = true
                    }
                }
            }

            Surface(
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(onClick = onSignOut),
                shape = MaterialTheme.shapes.medium,
                color = WaySyncColors.Surface,
                border = BorderStroke(1.dp, WaySyncColors.Border),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null, tint = WaySyncColors.Alert)
                    Text(
                        text = "Log out",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = WaySyncColors.Alert,
                    )
                }
            }
        }
    }
}

@Composable
private fun ProfileStatTile(value: String, label: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        color = WaySyncColors.Surface,
        border = BorderStroke(1.dp, WaySyncColors.Border),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                color = WaySyncColors.Text,
            )
            Text(label, style = MaterialTheme.typography.labelMedium, color = WaySyncColors.SecondaryText)
        }
    }
}

@Composable
private fun ProfileMenuRow(icon: ImageVector, label: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, contentDescription = null, tint = WaySyncColors.SecondaryText)
            Text(label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = WaySyncColors.Text)
        }
        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = WaySyncColors.SecondaryText)
    }
}
