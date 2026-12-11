package com.waysync.app.core.designsystem

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.waysync.app.R
import com.waysync.app.core.model.TravelMode

@Composable
fun WaySyncPrimaryButton(
    text: String, onClick: () -> Unit, modifier: Modifier = Modifier,
    enabled: Boolean = true, icon: ImageVector? = null,
) = WaySyncButton(text, onClick, modifier, enabled, icon, primary = true)

@Composable
fun WaySyncSecondaryButton(
    text: String, onClick: () -> Unit, modifier: Modifier = Modifier,
    enabled: Boolean = true, icon: ImageVector? = null,
    leadingIcon: (@Composable () -> Unit)? = null,
) = WaySyncButton(text, onClick, modifier, enabled, icon, primary = false, leadingIcon = leadingIcon)

@Composable
private fun WaySyncButton(
    text: String, onClick: () -> Unit, modifier: Modifier, enabled: Boolean,
    icon: ImageVector?, primary: Boolean,
    leadingIcon: (@Composable () -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val accent = if (enabled) colors.primary else WaySyncColors.Disabled
    Button(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().height(WaySyncLayout.ButtonHeight),
        enabled = enabled,
        shape = MaterialTheme.shapes.small,
        border = if (primary) null else BorderStroke(1.5.dp, accent),
        colors = ButtonDefaults.buttonColors(
            containerColor = if (primary) colors.primary else colors.surface,
            contentColor = if (primary) colors.onPrimary else colors.primary,
            disabledContainerColor = if (primary) accent else colors.surface,
            disabledContentColor = if (primary) colors.onPrimary else accent,
        ),
    ) {
        if (leadingIcon != null) {
            leadingIcon()
            Spacer(Modifier.width(8.dp))
        } else if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
fun WaySyncCard(
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier,
        color = if (highlighted) colors.primaryContainer else colors.surface,
        contentColor = colors.onSurface,
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, colors.outline),
    ) {
        Column(Modifier.padding(contentPadding), content = content)
    }
}

@Composable
fun InitialsAvatar(
    initials: String,
    modifier: Modifier = Modifier,
    background: Color = WaySyncColors.Primary,
    mode: TravelMode? = null,
    size: Dp = 40.dp,
) {
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Box(
            Modifier.fillMaxSize().background(background, CircleShape)
                .then(if (mode != null) Modifier.border(3.dp, mode.color, CircleShape) else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            val style = if (size >= 96.dp) MaterialTheme.typography.displaySmall
                else MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold)
            Text(initials.take(2).uppercase(), color = Color.White, style = style)
        }
        if (mode != null) {
            Box(
                Modifier.align(Alignment.BottomEnd).offset(2.dp, 2.dp).size(16.dp)
                    .background(mode.color, CircleShape).border(1.5.dp, Color.White, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(mode.icon, null, Modifier.size(11.dp), tint = Color.White)
            }
        }
    }
}

@Composable
fun TravelModeChip(
    mode: TravelMode, modifier: Modifier = Modifier, selected: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    val touch = if (onClick == null) Modifier else Modifier
        .sizeIn(minWidth = WaySyncLayout.TouchTarget, minHeight = WaySyncLayout.TouchTarget)
        .selectable(selected, role = Role.RadioButton, onClick = onClick)
    Box(modifier.then(touch), contentAlignment = Alignment.Center) {
        Surface(
            shape = CircleShape,
            color = if (selected) mode.color.copy(alpha = 0.1f) else WaySyncColors.Surface,
            border = BorderStroke(1.dp, if (selected) mode.color else WaySyncColors.Border),
        ) {
            Row(Modifier.heightIn(min = 32.dp).padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Icon(mode.icon, null, Modifier.size(18.dp), tint = mode.color)
                Text(stringResource(mode.labelRes), style = MaterialTheme.typography.labelMedium,
                    color = WaySyncColors.Text)
            }
        }
    }
}

enum class ChipStatus(@StringRes val label: Int) {
    LIVE(R.string.live), ON_TIME(R.string.on_time), ARRIVED(R.string.arrived), RUNNING_LATE(R.string.running_late)
}

@Composable
fun StatusChip(status: ChipStatus, modifier: Modifier = Modifier, lateMinutes: Int? = null) {
    val live = status == ChipStatus.LIVE
    val late = status == ChipStatus.RUNNING_LATE
    val dot = if (late) WaySyncColors.Sync else WaySyncColors.Positive
    val label = if (late && lateMinutes != null) stringResource(R.string.late_minutes, lateMinutes)
        else stringResource(status.label)
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = if (live) WaySyncColors.Surface else dot.copy(alpha = 0.15f),
        border = if (live) BorderStroke(1.dp, WaySyncColors.Border) else null,
    ) {
        Row(Modifier.heightIn(min = 28.dp).padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(8.dp).background(dot, CircleShape))
            Text(label, style = MaterialTheme.typography.labelMedium, color = WaySyncColors.Text)
        }
    }
}
