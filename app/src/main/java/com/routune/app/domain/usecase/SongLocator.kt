package com.routune.app.domain.usecase

import com.routune.app.domain.model.PlayLocation
import com.routune.app.domain.model.RoutePoint
import kotlin.math.abs
import kotlin.math.max

/**
 * Finds where the phone was when a song started.
 *
 * Between two points close in time the place is interpolated. Across a gap it is the nearest known point and is
 * marked approximate. With nothing within [maxNearestMs] there is no answer, because a guess would be a wrong pin.
 */
class SongLocator(
    private val maxInterpolationGapMs: Long = 60_000,
    private val maxNearestMs: Long = 10 * 60_000,
) {
    /** [points] must be in time order. */
    fun locate(points: List<RoutePoint>, timeMs: Long): PlayLocation? {
        if (points.isEmpty()) return null
        val found = points.binarySearch { it.timeMs.compareTo(timeMs) }
        if (found >= 0) return points[found].let { PlayLocation(it.position, it.accuracyM, isApproximate = false) }

        val nextIndex = -found - 1
        val previous = points.getOrNull(nextIndex - 1)
        val next = points.getOrNull(nextIndex)
        if (previous != null && next != null && previous.segment == next.segment) {
            val gap = next.timeMs - previous.timeMs
            if (gap <= maxInterpolationGapMs) {
                val t = (timeMs - previous.timeMs).toDouble() / gap
                return PlayLocation(
                    point = lerp(previous.position, next.position, t),
                    accuracyM = max(previous.accuracyM, next.accuracyM),
                    isApproximate = false,
                )
            }
        }
        val nearest = listOfNotNull(previous, next).minBy { abs(it.timeMs - timeMs) }
        if (abs(nearest.timeMs - timeMs) > maxNearestMs) return null
        return PlayLocation(nearest.position, nearest.accuracyM, isApproximate = true)
    }
}
