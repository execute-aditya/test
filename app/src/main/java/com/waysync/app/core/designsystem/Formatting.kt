package com.waysync.app.core.designsystem

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.waysync.app.core.model.TravelMode
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val time12h = DateTimeFormatter.ofPattern("h:mm a", Locale.US)
private val dateAndTime = DateTimeFormatter.ofPattern("EEE, d MMM, h:mm a", Locale.US)
private val shortDate = DateTimeFormatter.ofPattern("EEE, d MMM", Locale.US)
private val compactDate = DateTimeFormatter.ofPattern("d MMM", Locale.US)
private val monthYear = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.US)

fun Instant.formatTime(zone: ZoneId = ZoneId.systemDefault()): String =
    atZone(zone).format(time12h)

fun Instant.formatDateTime(zone: ZoneId = ZoneId.systemDefault()): String =
    atZone(zone).format(dateAndTime)

fun Instant.formatShortDate(zone: ZoneId = ZoneId.systemDefault()): String =
    atZone(zone).format(shortDate)

fun Instant.formatCompactDate(zone: ZoneId = ZoneId.systemDefault()): String =
    atZone(zone).format(compactDate)

fun Instant.formatMonthYear(zone: ZoneId = ZoneId.systemDefault()): String =
    atZone(zone).format(monthYear)

fun formatDurationMinutes(totalMinutes: Int): String {
    val hours = totalMinutes / 60
    val mins = totalMinutes % 60
    return when {
        hours <= 0 -> "$mins min"
        mins == 0 -> "$hours h"
        else -> "$hours h %02d min".format(mins)
    }
}

fun formatDistanceKm(meters: Int): String = "${(meters / 1000.0).toInt()} km"

fun formatRelativeTime(from: Instant, now: Instant): String {
    val seconds = Duration.between(from, now).seconds.coerceAtLeast(0)
    return when {
        seconds < 60 -> "$seconds s ago"
        seconds < 3600 -> "${seconds / 60} min ago"
        seconds < 86400 -> "${seconds / 3600} hr ago"
        seconds < 172800 -> "Yesterday, ${from.formatTime()}"
        else -> from.formatCompactDate()
    }
}

fun launchExternalNavigation(
    context: Context,
    latitude: Double,
    longitude: Double,
    mode: TravelMode,
) {
    val navMode = when (mode) {
        TravelMode.MOTORCYCLE, TravelMode.CAR -> "driving"
        TravelMode.BICYCLE -> "bicycling"
        TravelMode.WALKING -> "walking"
    }
    val uri = Uri.parse(
        "https://www.google.com/maps/dir/?api=1&destination=$latitude,$longitude&travelmode=$navMode",
    )
    val intent = Intent(Intent.ACTION_VIEW, uri).apply {
        setPackage("com.google.android.apps.maps")
    }
    runCatching { context.startActivity(intent) }
        .onFailure {
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
        }
}
