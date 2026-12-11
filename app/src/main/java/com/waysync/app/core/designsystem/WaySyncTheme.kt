package com.waysync.app.core.designsystem

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.waysync.app.R

private val plusJakartaSans = FontFamily(
    Font(R.font.plus_jakarta_sans_regular, FontWeight.Normal),
    Font(R.font.plus_jakarta_sans_medium, FontWeight.Medium),
    Font(R.font.plus_jakarta_sans_semibold, FontWeight.SemiBold),
    Font(R.font.plus_jakarta_sans_bold, FontWeight.Bold),
)

private fun textStyle(size: Int, height: Int, weight: FontWeight, spacing: Float = 0f) =
    TextStyle(
        fontFamily = plusJakartaSans,
        fontSize = size.sp,
        lineHeight = height.sp,
        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
        fontWeight = weight,
        letterSpacing = spacing.sp,
    )

private val typography = Typography(
    displaySmall = textStyle(32, 40, FontWeight.Bold, -0.5f),
    headlineSmall = textStyle(24, 32, FontWeight.SemiBold, -0.25f),
    titleLarge = textStyle(22, 28, FontWeight.SemiBold, -0.2f),
    titleMedium = textStyle(16, 24, FontWeight.SemiBold),
    bodyMedium = textStyle(14, 20, FontWeight.Normal),
    labelLarge = textStyle(16, 24, FontWeight.SemiBold),
    labelMedium = textStyle(12, 16, FontWeight.Medium, 0.1f),
)

private val shapes = Shapes(
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
)

@Composable
fun WaySyncTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = WaySyncColors.Primary,
            onPrimary = WaySyncColors.Surface,
            primaryContainer = WaySyncColors.PrimaryTint,
            onPrimaryContainer = WaySyncColors.Primary,
            background = WaySyncColors.Background,
            onBackground = WaySyncColors.Text,
            surface = WaySyncColors.Surface,
            onSurface = WaySyncColors.Text,
            onSurfaceVariant = WaySyncColors.SecondaryText,
            outline = WaySyncColors.Border,
            outlineVariant = WaySyncColors.Border,
            error = WaySyncColors.Alert,
            errorContainer = WaySyncColors.AlertTint,
        ),
        typography = typography,
        shapes = shapes,
        content = content,
    )
}
