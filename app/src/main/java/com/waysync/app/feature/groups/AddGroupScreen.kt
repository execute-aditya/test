package com.waysync.app.feature.groups

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.waysync.app.core.designsystem.*
import com.waysync.app.feature.auth.waySyncFieldColors
import java.time.Instant

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddGroupScreen(
    uiState: AddGroupUiState,
    onTabChange: (AddGroupTab) -> Unit,
    onNameChange: (String) -> Unit,
    onDescriptionChange: (String) -> Unit,
    onExpiresChange: (Boolean, Instant?) -> Unit,
    onInviteCodeChange: (String) -> Unit,
    onScanQr: () -> Unit,
    onCreate: () -> Unit,
    onJoin: () -> Unit,
    onBack: () -> Unit,
) {
    var showDatePicker by remember { mutableStateOf(false) }

    if (showDatePicker) {
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = (uiState.expiryInstant ?: Instant.now().plusSeconds(7 * 86400)).toEpochMilli(),
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    val millis = pickerState.selectedDateMillis
                    if (millis != null) {
                        onExpiresChange(true, Instant.ofEpochMilli(millis).plusSeconds(86399))
                    }
                    showDatePicker = false
                }) {
                    Text("Select", color = WaySyncColors.Primary)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text("Cancel", color = WaySyncColors.SecondaryText)
                }
            },
        ) {
            DatePicker(state = pickerState)
        }
    }

    Surface(color = WaySyncColors.Background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.navigationBars)
                .imePadding(),
        ) {
            WaySyncTopBar(title = "Add a group", onBack = onBack)

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = WaySyncLayout.PageMargin),
            ) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = WaySyncColors.Surface,
                    border = BorderStroke(1.dp, WaySyncColors.Border),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        SegmentedTab(
                            label = "Create",
                            selected = uiState.tab == AddGroupTab.CREATE,
                            onClick = { onTabChange(AddGroupTab.CREATE) },
                            modifier = Modifier.weight(1f),
                        )
                        SegmentedTab(
                            label = "Join",
                            selected = uiState.tab == AddGroupTab.JOIN,
                            onClick = { onTabChange(AddGroupTab.JOIN) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = WaySyncLayout.PageMargin, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                if (uiState.tab == AddGroupTab.CREATE) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Group name", style = MaterialTheme.typography.labelMedium, color = WaySyncColors.SecondaryText)
                        OutlinedTextField(
                            value = uiState.name,
                            onValueChange = onNameChange,
                            modifier = Modifier.fillMaxWidth(),
                            placeholder = { Text("Sunday Riders Panvel", color = WaySyncColors.Disabled) },
                            singleLine = true,
                            shape = MaterialTheme.shapes.small,
                            colors = waySyncFieldColors(),
                            textStyle = MaterialTheme.typography.titleMedium,
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Description (optional)", style = MaterialTheme.typography.labelMedium, color = WaySyncColors.SecondaryText)
                        OutlinedTextField(
                            value = uiState.description,
                            onValueChange = onDescriptionChange,
                            modifier = Modifier.fillMaxWidth(),
                            placeholder = { Text("Weekend rides around Panvel, Khopoli, and Lonavala.", color = WaySyncColors.Disabled) },
                            minLines = 3,
                            maxLines = 4,
                            shape = MaterialTheme.shapes.small,
                            colors = waySyncFieldColors(),
                            textStyle = MaterialTheme.typography.bodyMedium,
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("How long should this group last?", style = MaterialTheme.typography.titleMedium, color = WaySyncColors.Text)

                        DurationRadioCard(
                            title = "Keep it",
                            subtitle = "Permanent group for repeat trips",
                            selected = !uiState.expires,
                            onClick = { onExpiresChange(false, null) },
                        )

                        Surface(
                            modifier = Modifier.fillMaxWidth().clickable {
                                onExpiresChange(true, uiState.expiryInstant)
                            },
                            shape = MaterialTheme.shapes.medium,
                            color = WaySyncColors.Surface,
                            border = BorderStroke(if (uiState.expires) 2.dp else 1.dp, if (uiState.expires) WaySyncColors.Primary else WaySyncColors.Border),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(16.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text("Expires after a date", style = MaterialTheme.typography.titleMedium, color = WaySyncColors.Text)
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text("Ends on", style = MaterialTheme.typography.bodyMedium, color = WaySyncColors.SecondaryText)
                                        Surface(
                                            shape = CircleShape,
                                            color = WaySyncColors.Background,
                                            border = BorderStroke(1.dp, WaySyncColors.Border),
                                            onClick = {
                                                onExpiresChange(true, uiState.expiryInstant)
                                                showDatePicker = true
                                            },
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Icon(Icons.Rounded.CalendarToday, contentDescription = null, modifier = Modifier.size(14.dp), tint = WaySyncColors.SecondaryText)
                                                Text(
                                                    text = uiState.expiryInstant?.formatShortDate() ?: "Pick date",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = WaySyncColors.Text,
                                                )
                                            }
                                        }
                                    }
                                }
                                RadioIndicator(selected = uiState.expires)
                            }
                        }
                    }
                } else {
                    Text("Enter the group code", style = MaterialTheme.typography.titleMedium, color = WaySyncColors.Text)

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = WaySyncColors.PrimaryTint,
                        ) {
                            Text(
                                text = "WAY-",
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = WaySyncColors.Primary,
                            )
                        }
                        Text(
                            text = "Try PEDAL1 to test joining",
                            style = MaterialTheme.typography.labelMedium,
                            color = WaySyncColors.SecondaryText,
                        )
                    }

                    BasicTextField(
                        value = TextFieldValue(uiState.inviteCode, TextRange(uiState.inviteCode.length)),
                        onValueChange = { onInviteCodeChange(it.text) },
                        modifier = Modifier.fillMaxWidth(),
                        cursorBrush = SolidColor(Color.Transparent),
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Characters,
                            imeAction = ImeAction.Done,
                        ),
                        keyboardActions = KeyboardActions(onDone = { onJoin() }),
                        decorationBox = {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                val activeIndex = uiState.inviteCode.length.coerceAtMost(5)
                                repeat(6) { idx ->
                                    val ch = uiState.inviteCode.getOrNull(idx)?.toString().orEmpty()
                                    val active = idx == activeIndex
                                    Surface(
                                        modifier = Modifier.weight(1f).height(56.dp),
                                        shape = MaterialTheme.shapes.small,
                                        color = WaySyncColors.Surface,
                                        border = BorderStroke(
                                            width = if (active) 2.dp else 1.dp,
                                            color = if (active) WaySyncColors.Primary else WaySyncColors.Border,
                                        ),
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(
                                                text = ch,
                                                style = MaterialTheme.typography.titleLarge,
                                                color = WaySyncColors.Text,
                                            )
                                        }
                                    }
                                }
                            }
                        },
                    )

                    Text(
                        text = "Ask the group owner for the code or QR.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = WaySyncColors.SecondaryText,
                    )

                    WaySyncSecondaryButton(
                        text = "Scan QR code",
                        onClick = onScanQr,
                        icon = Icons.Rounded.QrCodeScanner,
                    )
                }

                if (uiState.error != null) {
                    Text(
                        text = uiState.error,
                        style = MaterialTheme.typography.labelMedium,
                        color = WaySyncColors.Alert,
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = WaySyncLayout.PageMargin)
                    .padding(top = 8.dp, bottom = 16.dp),
            ) {
                WaySyncPrimaryButton(
                    text = if (uiState.tab == AddGroupTab.CREATE) "Create group" else "Join group",
                    onClick = if (uiState.tab == AddGroupTab.CREATE) onCreate else onJoin,
                )
            }
        }
    }
}

@Composable
private fun SegmentedTab(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.heightIn(min = 44.dp),
        shape = MaterialTheme.shapes.small,
        color = if (selected) WaySyncColors.PrimaryTint else WaySyncColors.Surface,
        onClick = onClick,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = if (selected) WaySyncColors.Primary else WaySyncColors.SecondaryText,
            )
        }
    }
}

@Composable
private fun DurationRadioCard(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        shape = MaterialTheme.shapes.medium,
        color = WaySyncColors.Surface,
        border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) WaySyncColors.Primary else WaySyncColors.Border),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = WaySyncColors.Text)
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = WaySyncColors.SecondaryText)
            }
            RadioIndicator(selected = selected)
        }
    }
}

@Composable
private fun RadioIndicator(selected: Boolean) {
    Box(
        modifier = Modifier
            .size(24.dp)
            .border(2.dp, if (selected) WaySyncColors.Primary else WaySyncColors.Border, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            Box(Modifier.size(12.dp).background(WaySyncColors.Primary, CircleShape))
        }
    }
}
