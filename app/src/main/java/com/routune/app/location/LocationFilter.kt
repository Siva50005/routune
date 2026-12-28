package com.routune.app.location

import com.routune.app.domain.model.GeoPoint
import com.routune.app.domain.usecase.distanceM
import kotlin.math.max

/** One GPS reading, stamped with the since-boot clock because the wall clock can jump. */
data class Fix(
    val position: GeoPoint,
    val accuracyM: Float,
    val elapsedMs: Long,
)

data class FilterConfig(
    val maxAccuracyM: Float = 50f,
    val maxSpeedMps: Double = 90.0,
    val minMoveM: Double = 8.0,
)

sealed interface FilterResult {
    data class Moved(val fix: Fix, val addedDistanceM: Double) : FilterResult

    /** A good reading that shows no real movement. Proves where the phone still is, but adds no distance. */
    data class Still(val at: GeoPoint) : FilterResult

    data object Inaccurate : FilterResult
    data object OutOfOrder : FilterResult
    data object ImplausibleSpeed : FilterResult
}

/** Stateful: one per unbroken stretch of route. Call [reset] after a pause or a loss of signal. */
class LocationFilter(var config: FilterConfig = FilterConfig()) {
    private var last: Fix? = null

    fun reset() {
        last = null
    }

    fun offer(fix: Fix): FilterResult {
        if (fix.accuracyM > config.maxAccuracyM) return FilterResult.Inaccurate
        val previous = last
        if (previous == null) {
            last = fix
            return FilterResult.Moved(fix, 0.0)
        }
        val dtMs = fix.elapsedMs - previous.elapsedMs
        if (dtMs <= 0) return FilterResult.OutOfOrder

        val distance = distanceM(previous.position, fix.position)
        // Only movement that uncertainty can't explain counts as speed.
        val certain = max(0.0, distance - previous.accuracyM - fix.accuracyM)
        if (certain / (dtMs / 1000.0) > config.maxSpeedMps) return FilterResult.ImplausibleSpeed
        // GPS wanders while the phone lies still, and that must not add distance.
        if (distance < max(config.minMoveM, fix.accuracyM / 2.0)) return FilterResult.Still(previous.position)
        last = fix
        return FilterResult.Moved(fix, distance)
    }
}
