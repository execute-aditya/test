package com.waysync.app.feature.safety

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.waysync.app.core.designsystem.WaySyncColors
import com.waysync.app.core.designsystem.WaySyncLayout
import com.waysync.app.core.designsystem.WaySyncPrimaryButton
import com.waysync.app.core.designsystem.WaySyncSecondaryButton
import com.waysync.app.core.model.EmergencyContact
import com.waysync.app.core.model.SosEvent
import com.waysync.app.core.model.Trip

@Composable
fun SosSentScreen(
    event: SosEvent?,
    trip: Trip?,
    contacts: List<EmergencyContact>,
    onResolve: () -> Unit,
) {
    var resentNote by remember { mutableStateOf(false) }

    val responderNames = remember(event) {
        if (event == null) emptySet()
        else (event.responders + listOfNotNull(event.responderName))
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toSet()
    }
    val deliveredNames = remember(event, trip, responderNames) {
        if (event == null || trip == null) emptyList()
        else trip.members
            .filter { it.user.id != event.userId && (it.user.id in event.deliveredTo || event.id.isNotBlank()) }
            .map { it.user.name }
            .filter { it !in responderNames }
    }
    val pendingNames = remember(event, trip, responderNames) {
        if (event == null || trip == null || event.id.isNotBlank()) emptyList()
        else trip.members
            .filter { it.user.id != event.userId && it.user.id !in event.deliveredTo }
            .map { it.user.name }
            .filter { it !in responderNames }
    }

    Surface(color = WaySyncColors.Surface) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = WaySyncLayout.PageMargin),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(top = 48.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier.size(64.dp).background(WaySyncColors.AlertTint, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        modifier = Modifier.size(36.dp),
                        tint = WaySyncColors.Alert,
                    )
                }
                Spacer(Modifier.height(16.dp))
                Text("SOS sent", style = MaterialTheme.typography.headlineSmall, color = WaySyncColors.Text)
                Spacer(Modifier.height(6.dp))
                Text(
                    text = if (resentNote) "Updated live location sent to your group." else "Your live location is being shared with your group.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = WaySyncColors.SecondaryText,
                    textAlign = TextAlign.Center,
                )

                Spacer(Modifier.height(24.dp))

                val responderBanner = com.waysync.app.core.model.formatSosRespondersBanner(
                    event?.responders?.takeIf { it.isNotEmpty() }
                        ?: listOfNotNull(event?.responderName),
                )
                if (responderBanner != null) {
                    Surface(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                        shape = MaterialTheme.shapes.medium,
                        color = WaySyncColors.PrimaryTint,
                        border = BorderStroke(1.dp, WaySyncColors.Primary.copy(alpha = 0.4f)),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(Modifier.size(8.dp).background(WaySyncColors.Positive, CircleShape))
                            Text(
                                text = responderBanner,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                                color = WaySyncColors.Primary,
                            )
                        }
                    }
                }

                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    color = WaySyncColors.Background,
                    border = BorderStroke(1.dp, WaySyncColors.Border),
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        if (responderNames.isNotEmpty()) {
                            DeliveryCheckRow("${responderNames.joinToString(", ")} — On the way")
                        }
                        if (deliveredNames.isNotEmpty()) {
                            if (responderNames.isNotEmpty()) HorizontalDivider(color = WaySyncColors.Border)
                            DeliveryCheckRow("Delivered to ${deliveredNames.joinToString(", ")}")
                        }
                        if (pendingNames.isNotEmpty()) {
                            HorizontalDivider(color = WaySyncColors.Border)
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp,
                                    color = WaySyncColors.Primary,
                                )
                                Text(
                                    text = "${pendingNames.joinToString(", ")}, sending...",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = WaySyncColors.SecondaryText,
                                )
                            }
                        }
                        val firstContact = contacts.firstOrNull()
                        if (firstContact != null) {
                            HorizontalDivider(color = WaySyncColors.Border)
                            DeliveryCheckRow("Emergency contact ${firstContact.name}, SMS sent")
                        }
                    }
                }
            }

            Column(
                modifier = Modifier.fillMaxWidth().padding(bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                WaySyncSecondaryButton(
                    text = "Share location again",
                    onClick = { resentNote = true },
                )
                WaySyncPrimaryButton(
                    text = "I'm safe now",
                    onClick = onResolve,
                )
            }
        }
    }
}

@Composable
private fun DeliveryCheckRow(label: String) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.size(24.dp).background(WaySyncColors.Positive, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp), tint = Color.White)
        }
        Text(label, style = MaterialTheme.typography.bodyMedium, color = WaySyncColors.Text)
    }
}
