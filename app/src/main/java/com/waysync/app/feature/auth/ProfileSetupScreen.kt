package com.waysync.app.feature.auth

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.waysync.app.R
import com.waysync.app.core.designsystem.*
import com.waysync.app.core.model.TravelMode

@Composable
fun ProfileSetupScreen(
    uiState: AuthUiState,
    onNameChanged: (String) -> Unit,
    onModeSelected: (TravelMode) -> Unit,
    onCycleAvatar: () -> Unit,
    onContactNameChanged: (String) -> Unit,
    onContactPhoneChanged: (String) -> Unit,
    onContinue: () -> Unit,
    onBack: () -> Unit,
) {
    Surface(color = WaySyncColors.Background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .imePadding()
                .padding(horizontal = WaySyncLayout.PageMargin),
        ) {
            Box(modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.offset(x = (-12).dp),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.back),
                        tint = WaySyncColors.Text,
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(
                    text = stringResource(R.string.setup_profile),
                    style = MaterialTheme.typography.titleLarge,
                    color = WaySyncColors.Text,
                )

                val changeAvatarLabel = stringResource(R.string.avatar_color)
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Box(Modifier.size(96.dp)) {
                        InitialsAvatar(
                            initials = uiState.name.trim().take(1),
                            background = uiState.avatarTone.color,
                            size = 96.dp,
                        )
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .size(32.dp)
                                .background(WaySyncColors.Primary, CircleShape)
                                .border(2.dp, WaySyncColors.Surface, CircleShape)
                                .clickable(onClick = onCycleAvatar)
                                .semantics { contentDescription = changeAvatarLabel },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PhotoCamera,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                                tint = Color.White,
                            )
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.your_name),
                        style = MaterialTheme.typography.labelMedium,
                        color = WaySyncColors.SecondaryText,
                    )
                    OutlinedTextField(
                        value = uiState.name,
                        onValueChange = onNameChanged,
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        isError = uiState.error == AuthError.NAME,
                        shape = MaterialTheme.shapes.small,
                        colors = waySyncFieldColors(),
                        textStyle = MaterialTheme.typography.titleMedium,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    )
                    if (uiState.error == AuthError.NAME) {
                        Text(
                            text = stringResource(R.string.invalid_name),
                            style = MaterialTheme.typography.labelMedium,
                            color = WaySyncColors.Alert,
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.choose_mode),
                        style = MaterialTheme.typography.titleMedium,
                        color = WaySyncColors.Text,
                    )
                    Column(
                        modifier = Modifier.fillMaxWidth().selectableGroup(),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        TravelMode.entries.chunked(2).forEach { rowModes ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                rowModes.forEach { mode ->
                                    val selected = mode == uiState.mode
                                    Surface(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(84.dp)
                                            .selectable(
                                                selected = selected,
                                                role = Role.RadioButton,
                                                onClick = { onModeSelected(mode) },
                                            ),
                                        shape = MaterialTheme.shapes.medium,
                                        color = if (selected) mode.color.copy(alpha = 0.1f) else WaySyncColors.Surface,
                                        border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) mode.color else WaySyncColors.Border),
                                    ) {
                                        Column(
                                            modifier = Modifier.fillMaxSize().padding(12.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
                                        ) {
                                            Icon(mode.icon, null, Modifier.size(24.dp), tint = mode.color)
                                            Text(
                                                text = stringResource(mode.labelRes),
                                                style = MaterialTheme.typography.labelMedium,
                                                color = WaySyncColors.Text,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Text(
                        text = stringResource(R.string.mode_hint),
                        style = MaterialTheme.typography.labelMedium,
                        color = WaySyncColors.SecondaryText,
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.optional_contact),
                        style = MaterialTheme.typography.titleMedium,
                        color = WaySyncColors.Text,
                    )
                    OutlinedTextField(
                        value = uiState.contactName,
                        onValueChange = onContactNameChanged,
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text(stringResource(R.string.contact_name), color = WaySyncColors.Disabled) },
                        singleLine = true,
                        isError = uiState.error == AuthError.CONTACT,
                        shape = MaterialTheme.shapes.small,
                        colors = waySyncFieldColors(),
                        textStyle = MaterialTheme.typography.bodyMedium,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    )
                    OutlinedTextField(
                        value = uiState.contactPhone,
                        onValueChange = onContactPhoneChanged,
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text(stringResource(R.string.contact_phone), color = WaySyncColors.Disabled) },
                        singleLine = true,
                        isError = uiState.error == AuthError.CONTACT,
                        shape = MaterialTheme.shapes.small,
                        colors = waySyncFieldColors(),
                        textStyle = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = ImeAction.Done),
                    )
                    if (uiState.error == AuthError.CONTACT) {
                        Text(
                            text = stringResource(R.string.invalid_contact),
                            style = MaterialTheme.typography.labelMedium,
                            color = WaySyncColors.Alert,
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
            }

            Column(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 16.dp)) {
                if (uiState.error == AuthError.SAVE) {
                    Text(
                        text = stringResource(R.string.profile_save_failed),
                        style = MaterialTheme.typography.labelMedium,
                        color = WaySyncColors.SecondaryText,
                    )
                }
                WaySyncPrimaryButton(
                    text = stringResource(R.string.continue_label),
                    onClick = onContinue,
                )
            }
        }
    }
}

@Composable
internal fun waySyncFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedContainerColor = WaySyncColors.Surface,
    unfocusedContainerColor = WaySyncColors.Surface,
    errorContainerColor = WaySyncColors.Surface,
    focusedBorderColor = WaySyncColors.Primary,
    unfocusedBorderColor = WaySyncColors.Border,
    errorBorderColor = WaySyncColors.Alert,
    focusedTextColor = WaySyncColors.Text,
    unfocusedTextColor = WaySyncColors.Text,
    cursorColor = WaySyncColors.Primary,
)
