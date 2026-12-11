package com.waysync.app.feature.auth

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.waysync.app.R
import com.waysync.app.core.designsystem.WaySyncColors
import com.waysync.app.core.designsystem.WaySyncLayout
import com.waysync.app.core.designsystem.WaySyncPrimaryButton
import com.waysync.app.core.designsystem.WaySyncSecondaryButton

@Composable
fun SignInScreen(
    uiState: AuthUiState,
    onPhoneChanged: (String) -> Unit,
    onSendOtp: () -> Unit,
    onGoogleSignIn: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val phoneError = uiState.error == AuthError.PHONE
    val borderColor = when {
        phoneError -> WaySyncColors.Alert
        focused -> WaySyncColors.Primary
        else -> WaySyncColors.Border
    }

    Surface(color = WaySyncColors.Background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .imePadding()
                .padding(horizontal = WaySyncLayout.PageMargin),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.Center,
            ) {
                Surface(
                    modifier = Modifier.size(48.dp),
                    shape = MaterialTheme.shapes.medium,
                    color = WaySyncColors.Primary,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Image(
                            painter = painterResource(R.drawable.ic_waysync),
                            contentDescription = null,
                            modifier = Modifier.size(28.dp),
                            colorFilter = ColorFilter.tint(Color.White),
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
                Text(
                    text = stringResource(R.string.welcome),
                    style = MaterialTheme.typography.titleLarge,
                    color = WaySyncColors.Text,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.sign_in_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = WaySyncColors.SecondaryText,
                )
                Spacer(Modifier.height(24.dp))

                Surface(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                    shape = MaterialTheme.shapes.small,
                    color = WaySyncColors.Surface,
                    border = BorderStroke(if (focused || phoneError) 1.5.dp else 1.dp, borderColor),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = WaySyncColors.PrimaryTint,
                        ) {
                            Text(
                                text = stringResource(R.string.country_code),
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                                style = MaterialTheme.typography.labelMedium,
                                color = WaySyncColors.Primary,
                            )
                        }
                        val formatted = formatTenDigits(uiState.phone)
                        val hintText = stringResource(R.string.phone_hint)
                        val fieldLabel = stringResource(R.string.phone_number)
                        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                            if (uiState.phone.isEmpty()) {
                                Text(
                                    text = hintText,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = WaySyncColors.Disabled,
                                )
                            }
                            BasicTextField(
                                value = TextFieldValue(formatted, TextRange(formatted.length)),
                                onValueChange = { onPhoneChanged(it.text) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .onFocusChanged { focused = it.isFocused }
                                    .semantics { contentDescription = fieldLabel },
                                textStyle = MaterialTheme.typography.titleMedium.copy(
                                    color = WaySyncColors.Text,
                                    fontFeatureSettings = "tnum",
                                ),
                                singleLine = true,
                                cursorBrush = SolidColor(WaySyncColors.Primary),
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Phone,
                                    imeAction = ImeAction.Done,
                                ),
                                keyboardActions = KeyboardActions(onDone = { onSendOtp() }),
                            )
                        }
                    }
                }

                if (phoneError) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = stringResource(R.string.invalid_phone),
                        style = MaterialTheme.typography.labelMedium,
                        color = WaySyncColors.Alert,
                    )
                }

                Spacer(Modifier.height(16.dp))
                WaySyncPrimaryButton(
                    text = stringResource(R.string.send_otp),
                    onClick = onSendOtp,
                )

                Spacer(Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    HorizontalDivider(Modifier.weight(1f), color = WaySyncColors.Border)
                    Text(
                        text = stringResource(R.string.or_label),
                        style = MaterialTheme.typography.labelMedium,
                        color = WaySyncColors.SecondaryText,
                    )
                    HorizontalDivider(Modifier.weight(1f), color = WaySyncColors.Border)
                }

                Spacer(Modifier.height(16.dp))
                WaySyncSecondaryButton(
                    text = stringResource(R.string.google_sign_in),
                    onClick = onGoogleSignIn,
                    leadingIcon = { GoogleMark(Modifier.size(20.dp)) },
                )
            }

            Text(
                text = stringResource(R.string.terms),
                modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp, top = 8.dp),
                style = MaterialTheme.typography.labelMedium,
                color = WaySyncColors.SecondaryText,
                textAlign = TextAlign.Center,
            )
        }
    }
}

private fun formatTenDigits(digits: String): String =
    if (digits.length <= 5) digits else "${digits.take(5)} ${digits.drop(5)}"

@Composable
private fun GoogleMark(modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val stroke = size.minDimension * 0.19f
        val inset = stroke / 2f
        val arcSize = Size(size.width - stroke, size.height - stroke)
        val tl = Offset(inset, inset)
        drawArc(Color(0xFFEA4335), -145f, 105f, false, tl, arcSize, style = Stroke(stroke, cap = StrokeCap.Butt))
        drawArc(Color(0xFFFBBC05), 140f, 75f, false, tl, arcSize, style = Stroke(stroke, cap = StrokeCap.Butt))
        drawArc(Color(0xFF34A853), 40f, 100f, false, tl, arcSize, style = Stroke(stroke, cap = StrokeCap.Butt))
        drawArc(Color(0xFF4285F4), -5f, 45f, false, tl, arcSize, style = Stroke(stroke, cap = StrokeCap.Butt))
        drawLine(
            color = Color(0xFF4285F4),
            start = Offset(size.width * 0.52f, size.height * 0.50f),
            end = Offset(size.width - inset, size.height * 0.50f),
            strokeWidth = stroke,
            cap = StrokeCap.Butt,
        )
    }
}
