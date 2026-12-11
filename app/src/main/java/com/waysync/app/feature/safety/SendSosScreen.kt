package com.waysync.app.feature.safety

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.waysync.app.core.designsystem.WaySyncColors
import com.waysync.app.core.designsystem.WaySyncLayout
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun SendSosScreen(
    onConfirmHold: () -> Unit,
    onCancel: () -> Unit,
) {
    var holding by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(holding) {
        if (!holding) {
            progress = 0f
            return@LaunchedEffect
        }
        val totalMs = 3000L
        val stepMs = 30L
        var elapsed = 0L
        while (holding && elapsed < totalMs) {
            delay(stepMs)
            elapsed += stepMs
            progress = (elapsed.toFloat() / totalMs).coerceIn(0f, 1f)
        }
        if (holding && progress >= 1f) {
            holding = false
            onConfirmHold()
        }
    }

    val secondsRemaining = ((1f - progress) * 3f).toInt().coerceAtLeast(1)

    Surface(color = WaySyncColors.AlertTint) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = WaySyncLayout.PageMargin),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                    IconButton(onClick = onCancel, modifier = Modifier.offset(x = (-12).dp)) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close", tint = WaySyncColors.Text)
                    }
                }
                Spacer(Modifier.height(16.dp))
                Text(
                    text = "Send an SOS?",
                    style = MaterialTheme.typography.headlineSmall,
                    color = WaySyncColors.Text,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "Your live location goes to your group and emergency contact.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = WaySyncColors.SecondaryText,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.widthIn(max = 300.dp),
                )
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                Box(
                    modifier = Modifier.size(204.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Canvas(Modifier.fillMaxSize()) {
                        val stroke = 6.dp.toPx()
                        drawArc(
                            color = Color(0xFFF5C6C7),
                            startAngle = -90f,
                            sweepAngle = 360f,
                            useCenter = false,
                            style = Stroke(stroke, cap = StrokeCap.Round),
                        )
                        drawArc(
                            color = Color(0xFFC93237),
                            startAngle = -90f,
                            sweepAngle = 360f * progress,
                            useCenter = false,
                            style = Stroke(stroke, cap = StrokeCap.Round),
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(180.dp)
                            .clip(CircleShape)
                            .background(WaySyncColors.Alert)
                            .pointerInput(Unit) {
                                awaitEachGesture {
                                    awaitFirstDown(requireUnconsumed = false)
                                    holding = true
                                    waitForUpOrCancellation()
                                    holding = false
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = if (holding) "${secondsRemaining} s" else "Hold 3 s",
                            style = MaterialTheme.typography.headlineSmall,
                            color = Color.White,
                        )
                    }
                }

                TextButton(
                    onClick = onCancel,
                    modifier = Modifier.heightIn(min = WaySyncLayout.TouchTarget),
                ) {
                    Text(
                        text = "Cancel",
                        style = MaterialTheme.typography.labelLarge,
                        color = WaySyncColors.Text,
                    )
                }
            }

            Text(
                text = "Alerts are best effort and depend on network.",
                style = MaterialTheme.typography.labelMedium,
                color = WaySyncColors.SecondaryText,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(bottom = 20.dp),
            )
        }
    }
}
