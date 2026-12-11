package com.waysync.app.feature.auth

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.waysync.app.R
import com.waysync.app.core.designsystem.WaySyncColors
import com.waysync.app.core.designsystem.WaySyncLayout
import com.waysync.app.core.designsystem.WaySyncPrimaryButton

@Composable
fun VerifyOtpScreen(
    uiState: AuthUiState,
    onCodeChanged: (String) -> Unit,
    onVerify: () -> Unit,
    onResend: () -> Unit,
    onBack: () -> Unit,
) {
    val codeError = uiState.error == AuthError.CODE
    val codeLabel = stringResource(R.string.code_label)

    Surface(color = WaySyncColors.Background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .imePadding()
                .padding(horizontal = WaySyncLayout.PageMargin),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.fillMaxWidth().weight(1f)) {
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

                Spacer(Modifier.height(12.dp))
                Text(
                    text = stringResource(R.string.enter_code),
                    style = MaterialTheme.typography.titleLarge,
                    color = WaySyncColors.Text,
                )
                Spacer(Modifier.height(4.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.sent_to, uiState.formattedPhone),
                        style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                        color = WaySyncColors.SecondaryText,
                    )
                    Text(
                        text = stringResource(R.string.change),
                        style = MaterialTheme.typography.labelLarge,
                        color = WaySyncColors.Primary,
                        modifier = Modifier
                            .heightIn(min = 32.dp)
                            .clickable(onClick = onBack)
                            .wrapContentHeight(Alignment.CenterVertically),
                    )
                }

                Spacer(Modifier.height(24.dp))

                BasicTextField(
                    value = TextFieldValue(uiState.code, TextRange(uiState.code.length)),
                    onValueChange = { onCodeChanged(it.text) },
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = codeLabel },
                    cursorBrush = SolidColor(Color.Transparent),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.NumberPassword,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(onDone = { onVerify() }),
                    decorationBox = {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            val activeIndex = uiState.code.length.coerceAtMost(5)
                            repeat(6) { index ->
                                val char = uiState.code.getOrNull(index)?.toString().orEmpty()
                                val isActive = index == activeIndex
                                val borderColor = when {
                                    codeError -> WaySyncColors.Alert
                                    isActive -> WaySyncColors.Primary
                                    else -> WaySyncColors.Border
                                }
                                Surface(
                                    modifier = Modifier.weight(1f).height(56.dp),
                                    shape = MaterialTheme.shapes.small,
                                    color = WaySyncColors.Surface,
                                    border = BorderStroke(if (isActive || codeError) 2.dp else 1.dp, borderColor),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = char,
                                            style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"),
                                            color = WaySyncColors.Text,
                                        )
                                    }
                                }
                            }
                        }
                    },
                )

                if (codeError) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.invalid_code),
                        style = MaterialTheme.typography.labelMedium,
                        color = WaySyncColors.Alert,
                    )
                }

                Spacer(Modifier.height(20.dp))
                if (uiState.secondsLeft > 0) {
                    Text(
                        text = stringResource(R.string.resend_timer, uiState.secondsLeft),
                        style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                        color = WaySyncColors.SecondaryText,
                    )
                } else {
                    Text(
                        text = stringResource(R.string.resend),
                        style = MaterialTheme.typography.labelLarge,
                        color = WaySyncColors.Primary,
                        modifier = Modifier
                            .heightIn(min = WaySyncLayout.TouchTarget)
                            .clickable(onClick = onResend)
                            .wrapContentHeight(Alignment.CenterVertically),
                    )
                }
            }

            Column(Modifier.fillMaxWidth().padding(bottom = 16.dp, top = 8.dp)) {
                WaySyncPrimaryButton(
                    text = stringResource(R.string.verify),
                    onClick = onVerify,
                )
            }
        }
    }
}
