package com.waysync.app.core.designsystem

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.DirectionsWalk
import androidx.compose.material.icons.rounded.PedalBike
import androidx.compose.material.icons.rounded.TwoWheeler
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.waysync.app.R
import com.waysync.app.core.model.AvatarTone
import com.waysync.app.core.model.TravelMode

object WaySyncColors {
    val Background = Color(0xFFF6F8FA)
    val Surface = Color.White
    val Border = Color(0xFFE3E8EE)
    val Primary = Color(0xFF0E7C86)
    val PrimaryTint = Color(0xFFE3F3F4)
    val Sync = Color(0xFFF59E0B)
    val Alert = Color(0xFFE5484D)
    val AlertTint = Color(0xFFFDECEC)
    val Positive = Color(0xFF2FA36B)
    val Text = Color(0xFF0F172A)
    val SecondaryText = Color(0xFF5B6776)
    val Disabled = Color(0xFFA3ADBA)
    val Land = Color(0xFFEEF1F4)
    val Water = Color(0xFFCFE6F5)
    val Park = Color(0xFFDCEFD9)
    val RoadCasing = Color(0xFFD5DCE4)
}

object WaySyncLayout {
    val PageMargin = 20.dp
    val TouchTarget = 48.dp
    val ButtonHeight = 52.dp
    val SheetShape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
}

val AvatarTone.color get() = when (this) {
    AvatarTone.TEAL -> WaySyncColors.Primary
    AvatarTone.NAVY -> WaySyncColors.Text
    AvatarTone.SLATE -> WaySyncColors.SecondaryText
}

val TravelMode.color get() = when (this) {
    TravelMode.MOTORCYCLE -> Color(0xFFF97316)
    TravelMode.CAR -> Color(0xFF3B82F6)
    TravelMode.BICYCLE -> Color(0xFF22C55E)
    TravelMode.WALKING -> Color(0xFF8B5CF6)
}

val TravelMode.icon get() = when (this) {
    TravelMode.MOTORCYCLE -> Icons.Rounded.TwoWheeler
    TravelMode.CAR -> Icons.Rounded.DirectionsCar
    TravelMode.BICYCLE -> Icons.Rounded.PedalBike
    TravelMode.WALKING -> Icons.Rounded.DirectionsWalk
}

val TravelMode.labelRes get() = when (this) {
    TravelMode.MOTORCYCLE -> R.string.motorcycle
    TravelMode.CAR -> R.string.car
    TravelMode.BICYCLE -> R.string.bicycle
    TravelMode.WALKING -> R.string.walking
}
