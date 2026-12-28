package com.routune.app.presentation.components

import android.content.Context
import com.routune.app.R
import java.text.NumberFormat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlin.math.roundToInt

fun formatDistance(context: Context, metres: Double): String =
    if (metres < 1_000) {
        context.getString(R.string.distance_m, metres.roundToInt())
    } else {
        context.getString(R.string.distance_km, formatKilometres(metres))
    }

/** Kilometres without the unit, for places that show the unit separately. */
fun formatKilometres(metres: Double): String {
    val km = metres / 1_000
    return NumberFormat.getNumberInstance().apply {
        maximumFractionDigits = if (km < 100) 1 else 0
        minimumFractionDigits = if (km < 100) 1 else 0
    }.format(km)
}

/** For example "1 h 12 min", "42 min" or "38 s". */
fun formatDuration(context: Context, ms: Long): String {
    val seconds = ms / 1_000
    val minutes = seconds / 60
    val hours = minutes / 60
    return when {
        hours > 0 && minutes % 60 == 0L -> context.getString(R.string.duration_h, hours)
        hours > 0 -> context.getString(R.string.duration_h_min, hours, minutes % 60)
        minutes > 0 -> context.getString(R.string.duration_min, minutes)
        else -> context.getString(R.string.duration_s, seconds)
    }
}

/** A running clock: 4:07 or 1:04:07. */
fun formatClock(ms: Long): String {
    val seconds = ms / 1_000
    val h = seconds / 3_600
    val m = seconds / 60 % 60
    val s = seconds % 60
    return if (h > 0) String.format(Locale.ROOT, "%d:%02d:%02d", h, m, s) else String.format(Locale.ROOT, "%d:%02d", m, s)
}

/** In the zone the journey was recorded in. */
fun formatTime(ms: Long, zoneId: String): String = format(ms, zoneId, DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))

fun formatDate(ms: Long, zoneId: String): String =
    format(ms, zoneId, DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))

fun formatLongDate(ms: Long, zoneId: String): String = format(ms, zoneId, DateTimeFormatter.ofPattern("EEEE, d MMMM"))

fun formatSpeed(context: Context, metresPerSecond: Double): String =
    context.getString(R.string.speed_kmh, (metresPerSecond * 3.6).roundToInt())

fun formatBytes(context: Context, bytes: Long): String = android.text.format.Formatter.formatShortFileSize(context, bytes)

/** "Morning journey" and so on, for journeys the user hasn't named. */
fun defaultTitle(context: Context, startedAtMs: Long, zoneId: String): String {
    val hour = Instant.ofEpochMilli(startedAtMs).atZone(zone(zoneId)).hour
    val title = when (hour) {
        in 5..11 -> R.string.journey_morning
        in 12..16 -> R.string.journey_afternoon
        in 17..21 -> R.string.journey_evening
        else -> R.string.journey_night
    }
    return context.getString(title)
}

private fun format(ms: Long, zoneId: String, formatter: DateTimeFormatter): String =
    formatter.withLocale(Locale.getDefault()).withZone(zone(zoneId)).format(Instant.ofEpochMilli(ms))

private fun zone(id: String): ZoneId = try {
    ZoneId.of(id)
} catch (e: java.time.DateTimeException) {
    // A zone that a later Android version renamed or dropped.
    ZoneId.systemDefault()
}
