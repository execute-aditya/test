package com.waysync.app.feature.safety

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material.icons.rounded.Sos
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.waysync.app.core.designsystem.*
import com.waysync.app.core.model.SosEvent
import com.waysync.app.core.model.Trip
import com.waysync.app.feature.map.distanceKmTo
import java.time.Instant
import java.util.Locale

@Composable
fun ReceivedSosScreen(
    event: SosEvent?,
    trip: Trip?,
    currentUserId: String,
    onAcknowledge: () -> Unit,
) {
    val context = LocalContext.current
    val sender = trip?.members?.firstOrNull { it.user.id == event?.userId }?.user
    val senderName = sender?.name ?: "Sneha"
    val senderInitials = sender?.initials?.take(1) ?: "S"
    val senderPos = event?.location ?: trip?.members?.firstOrNull { it.user.id == event?.userId }?.position
    val selfPos = trip?.members?.firstOrNull { it.user.id == currentUserId }?.position
    val kmText = if (senderPos != null && selfPos != null) {
        String.format(Locale.US, "%.1f km from you", selfPos.distanceKmTo(senderPos))
    } else "2.4 km from you"
    val updatedText = event?.createdAt?.let { formatRelativeTime(it, Instant.now()) } ?: "6 s ago"

    Surface(color = WaySyncColors.Surface) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.navigationBars),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(Modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFFC93237))
                        .statusBarsPadding()
                        .padding(horizontal = WaySyncLayout.PageMargin, vertical = 18.dp),
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier.size(40.dp).background(Color.White.copy(alpha = 0.2f), CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Rounded.Sos, contentDescription = null, tint = Color.White)
                        }
                        Text(
                            text = "$senderName needs help",
                            style = MaterialTheme.typography.titleLarge,
                            color = Color.White,
                        )
                    }
                }

                Box(Modifier.padding(horizontal = WaySyncLayout.PageMargin, vertical = 20.dp)) {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = WaySyncColors.Surface,
                        border = BorderStroke(1.dp, WaySyncColors.Border),
                    ) {
                        Column {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(260.dp)
                                    .clip(MaterialTheme.shapes.medium)
                                    .background(WaySyncColors.Land),
                            ) {
                                Canvas(Modifier.fillMaxSize()) {
                                    val sx = size.width / 350f
                                    val sy = size.height / 260f
                                    scale(sx, sy, pivot = Offset.Zero) {
                                        drawPath(Path().apply { moveTo(0f, 170f); quadraticTo(70f, 150f, 110f, 210f); lineTo(110f, 260f); lineTo(0f, 260f); close() }, WaySyncColors.Park)
                                        drawPath(Path().apply { moveTo(250f, 0f); lineTo(350f, 0f); lineTo(350f, 95f); quadraticTo(290f, 80f, 250f, 40f); close() }, WaySyncColors.Park)
                                        drawPath(Path().apply { moveTo(0f, 65f); quadraticTo(95f, 95f, 160f, 55f); lineTo(350f, 75f); lineTo(350f, 95f); lineTo(160f, 75f); lineTo(0f, 85f); close() }, WaySyncColors.Water)
                                        drawPath(Path().apply { moveTo(-10f, 210f); lineTo(130f, 155f); lineTo(230f, 120f); lineTo(360f, 70f) }, Color.White, style = Stroke(10f, cap = StrokeCap.Round))
                                        drawPath(Path().apply { moveTo(85f, -10f); lineTo(130f, 155f); lineTo(175f, 270f) }, Color.White, style = Stroke(7f, cap = StrokeCap.Round))
                                        drawPath(Path().apply { moveTo(210f, -10f); lineTo(230f, 120f); lineTo(275f, 270f) }, Color.White, style = Stroke(6f, cap = StrokeCap.Round))
                                        drawPath(
                                            Path().apply { moveTo(90f, 225f); quadraticTo(135f, 170f, 185f, 130f) },
                                            WaySyncColors.Primary,
                                            style = Stroke(3.5f, cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f))),
                                        )
                                    }
                                }

                                Box(
                                    modifier = Modifier.align(Alignment.Center).size(88.dp).background(WaySyncColors.Alert.copy(alpha = 0.15f), CircleShape),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Box(
                                        modifier = Modifier.size(56.dp).background(WaySyncColors.Alert.copy(alpha = 0.3f), CircleShape),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Box(
                                            modifier = Modifier.size(40.dp).background(Color(0xFFC93237), CircleShape).border(2.dp, Color.White, CircleShape),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text(senderInitials, style = MaterialTheme.typography.titleMedium, color = Color.White)
                                        }
                                    }
                                }

                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .padding(start = 72.dp, bottom = 28.dp)
                                        .size(16.dp)
                                        .background(WaySyncColors.Primary, CircleShape)
                                        .border(2.dp, Color.White, CircleShape),
                                )
                            }

                            HorizontalDivider(color = WaySyncColors.Border)
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(Icons.Rounded.LocationOn, contentDescription = null, modifier = Modifier.size(20.dp), tint = Color(0xFFC93237))
                                Text(
                                    text = "$kmText, updated $updatedText",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = WaySyncColors.Text,
                                )
                            }
                        }
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = WaySyncLayout.PageMargin, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                WaySyncPrimaryButton(
                    text = "Navigate to $senderName",
                    icon = Icons.Rounded.Navigation,
                    onClick = {
                        val lat = senderPos?.latitude ?: 18.738
                        val lng = senderPos?.longitude ?: 73.298
                        val uri = Uri.parse("google.navigation:q=$lat,$lng")
                        val mapIntent = Intent(Intent.ACTION_VIEW, uri).apply {
                            setPackage("com.google.android.apps.maps")
                        }
                        runCatching { context.startActivity(mapIntent) }
                            .onFailure {
                                runCatching {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:$lat,$lng")))
                                }
                            }
                    },
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    WaySyncSecondaryButton(
                        text = "Call $senderName",
                        icon = Icons.Rounded.Call,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            val phone = sender?.phone ?: "+91 98765 43212"
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$phone")))
                            }
                        },
                    )
                    WaySyncSecondaryButton(
                        text = "I'm on my way",
                        modifier = Modifier.weight(1f),
                        onClick = onAcknowledge,
                    )
                }
            }
        }
    }
}
