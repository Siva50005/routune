package com.routune.reference.location

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** One GPS fix. Pure Kotlin, so filtering is tested on the JVM without an Android device. */
data class Fix(
    val latitude: Double,
    val longitude: Double,
    val accuracyM: Float,
    val wallTimeMs: Long,
    /** Monotonic since boot. Use this, not [wallTimeMs], for ordering and intervals. */
    val elapsedRealtimeMs: Long,
)

data class FilterConfig(
    val maxAccuracyM: Float = 50f,
    val maxSpeedMps: Double = 90.0,
    val minMoveM: Double = 5.0,
)

enum class Rejection { INACCURATE, OUT_OF_ORDER, IMPLAUSIBLE_SPEED, JITTER }

sealed interface FilterResult {
    data class Accepted(val fix: Fix, val addedDistanceM: Double) : FilterResult
    data class Rejected(val reason: Rejection) : FilterResult
}

/** Stateful: use one instance per journey segment and call [reset] after a pause or a signal gap. */
class LocationFilter(private val config: FilterConfig = FilterConfig()) {
    private var last: Fix? = null

    fun reset() {
        last = null
    }

    fun offer(fix: Fix): FilterResult {
        if (fix.accuracyM > config.maxAccuracyM) return FilterResult.Rejected(Rejection.INACCURATE)
        val previous = last
        if (previous == null) {
            last = fix
            return FilterResult.Accepted(fix, 0.0)
        }
        val dtMs = fix.elapsedRealtimeMs - previous.elapsedRealtimeMs
        if (dtMs <= 0) return FilterResult.Rejected(Rejection.OUT_OF_ORDER)

        val distance = haversineM(previous, fix)
        // Only the movement that uncertainty can't explain counts as speed.
        val certain = max(0.0, distance - previous.accuracyM - fix.accuracyM)
        if (certain / (dtMs / 1000.0) > config.maxSpeedMps) {
            return FilterResult.Rejected(Rejection.IMPLAUSIBLE_SPEED)
        }
        // Standing still: GPS wander must not add distance.
        if (distance < max(config.minMoveM, fix.accuracyM / 2.0)) {
            return FilterResult.Rejected(Rejection.JITTER)
        }
        last = fix
        return FilterResult.Accepted(fix, distance)
    }
}

fun haversineM(a: Fix, b: Fix): Double {
    val dLat = Math.toRadians(b.latitude - a.latitude)
    val dLon = Math.toRadians(b.longitude - a.longitude)
    val h = sin(dLat / 2).pow(2) +
        cos(Math.toRadians(a.latitude)) * cos(Math.toRadians(b.latitude)) * sin(dLon / 2).pow(2)
    return 2 * EARTH_RADIUS_M * asin(min(1.0, sqrt(h)))
}

private const val EARTH_RADIUS_M = 6_371_008.8

/**
 * Where a song started: interpolates between the fixes either side of [atElapsedMs].
 * Returns null when the nearest fix is further away than [maxGapMs], so a song is stored
 * without a place instead of with a wrong one. [fixes] must be sorted by elapsed time.
 */
fun positionAt(fixes: List<Fix>, atElapsedMs: Long, maxGapMs: Long = 60_000): Pair<Double, Double>? {
    val next = fixes.firstOrNull { it.elapsedRealtimeMs >= atElapsedMs }
    val previous = fixes.lastOrNull { it.elapsedRealtimeMs <= atElapsedMs }
    if (previous != null && next != null) {
        val span = next.elapsedRealtimeMs - previous.elapsedRealtimeMs
        if (span in 1..maxGapMs) {
            val t = (atElapsedMs - previous.elapsedRealtimeMs).toDouble() / span
            return previous.latitude + (next.latitude - previous.latitude) * t to
                previous.longitude + (next.longitude - previous.longitude) * t
        }
    }
    val nearest = listOfNotNull(previous, next)
        .minByOrNull { kotlin.math.abs(it.elapsedRealtimeMs - atElapsedMs) } ?: return null
    if (kotlin.math.abs(nearest.elapsedRealtimeMs - atElapsedMs) > maxGapMs) return null
    return nearest.latitude to nearest.longitude
}
