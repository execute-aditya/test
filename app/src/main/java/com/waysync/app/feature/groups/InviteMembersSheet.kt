package com.waysync.app.feature.groups

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.waysync.app.core.designsystem.*
import com.waysync.app.core.model.Group

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InviteMembersSheet(
    group: Group,
    onDismiss: () -> Unit,
) {
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    var copiedCode by remember { mutableStateOf(false) }
    var copiedLink by remember { mutableStateOf(false) }
    val inviteUrl = "https://waysync.app/join/${group.inviteCode}"

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        shape = WaySyncLayout.SheetShape,
        containerColor = WaySyncColors.Surface,
        dragHandle = {
            Box(
                modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Surface(
                    modifier = Modifier.size(36.dp, 4.dp),
                    shape = MaterialTheme.shapes.small,
                    color = WaySyncColors.Border,
                ) {}
            }
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = WaySyncLayout.PageMargin)
                .padding(bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text("Invite members", style = MaterialTheme.typography.titleLarge, color = WaySyncColors.Text)

            Surface(
                modifier = Modifier.size(180.dp),
                shape = MaterialTheme.shapes.medium,
                color = WaySyncColors.Surface,
                border = BorderStroke(1.dp, WaySyncColors.Border),
            ) {
                QrMatrixGraphic(
                    seed = group.inviteCode,
                    modifier = Modifier.fillMaxSize().padding(16.dp),
                )
            }

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.small,
                color = WaySyncColors.Background,
                border = BorderStroke(1.dp, WaySyncColors.Border),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = group.inviteCode,
                        style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Monospace),
                        color = WaySyncColors.Text,
                    )
                    IconButton(onClick = {
                        clipboard.setText(AnnotatedString(group.inviteCode))
                        copiedCode = true
                    }) {
                        Icon(
                            imageVector = if (copiedCode) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                            contentDescription = "Copy group code",
                            tint = if (copiedCode) WaySyncColors.Positive else WaySyncColors.Primary,
                        )
                    }
                }
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                WaySyncSecondaryButton(
                    text = if (copiedLink) "Invite link copied" else "Copy invite link",
                    onClick = {
                        clipboard.setText(AnnotatedString(inviteUrl))
                        copiedLink = true
                    },
                )
                WaySyncPrimaryButton(
                    text = "Share",
                    onClick = {
                        val sendIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(
                                Intent.EXTRA_TEXT,
                                "Join \"${group.name}\" on WaySync with code ${group.inviteCode}: $inviteUrl",
                            )
                        }
                        context.startActivity(Intent.createChooser(sendIntent, "Share invite"))
                    },
                )
            }
        }
    }
}

@Composable
private fun QrMatrixGraphic(seed: String, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val unit = size.minDimension / 14f
        val dark = WaySyncColors.Text
        val teal = WaySyncColors.Primary

        fun finder(x: Float, y: Float) {
            drawRoundRect(
                color = dark,
                topLeft = Offset(x * unit, y * unit),
                size = Size(3.6f * unit, 3.6f * unit),
                cornerRadius = CornerRadius(0.6f * unit),
                style = Stroke(width = 0.6f * unit),
            )
            drawRoundRect(
                color = dark,
                topLeft = Offset((x + 1.1f) * unit, (y + 1.1f) * unit),
                size = Size(1.4f * unit, 1.4f * unit),
                cornerRadius = CornerRadius(0.2f * unit),
            )
        }
        finder(0.4f, 0.4f)
        finder(10.0f, 0.4f)
        finder(0.4f, 10.0f)

        drawRoundRect(
            color = teal,
            topLeft = Offset(5.8f * unit, 5.2f * unit),
            size = Size(2.4f * unit, 2.4f * unit),
            cornerRadius = CornerRadius(0.4f * unit),
        )

        val hash = seed.hashCode()
        for (row in 0 until 14) {
            for (col in 0 until 14) {
                val inTopLeft = row < 5 && col < 5
                val inTopRight = row < 5 && col >= 9
                val inBottomLeft = row >= 9 && col < 5
                val inCenter = row in 5..7 && col in 5..8
                if (inTopLeft || inTopRight || inBottomLeft || inCenter) continue
                val bit = ((row * 31 + col * 17 + hash) and 1) == 0
                if (bit) {
                    drawRoundRect(
                        color = dark,
                        topLeft = Offset(col * unit + 0.1f * unit, row * unit + 0.1f * unit),
                        size = Size(0.8f * unit, 0.8f * unit),
                        cornerRadius = CornerRadius(0.15f * unit),
                    )
                }
            }
        }
    }
}
