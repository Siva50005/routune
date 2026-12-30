package com.routune.app.domain.usecase

import com.routune.app.domain.model.GeoPoint
import com.routune.app.domain.model.PlaybackEvent
import com.routune.app.domain.model.RoutePoint

/**
 * One number from 0 to 1 drives the whole replay. Progress follows distance, so the line grows at a steady pace,
 * and each song is given the progress at which the line reaches the place where it started.
 */
class RouteReplay(
    points: List<RoutePoint>,
    plays: List<PlaybackEvent>,
    /** The colour of the stretch after each point, or null for the usual gradient. */
    private val shades: List<RouteShade>? = null,
) {
    data class Stop(val play: PlaybackEvent, val index: Int, val point: GeoPoint, val progress: Float)

    private val route = points
    private val cumulativeM = DoubleArray(points.size).also { total ->
        for (i in 1 until points.size) {
            val joined = points[i].segment == points[i - 1].segment
            total[i] = total[i - 1] + if (joined) distanceM(points[i - 1].position, points[i].position) else 0.0
        }
    }
    private val totalM = cumulativeM.lastOrNull() ?: 0.0

    val start: GeoPoint? = points.firstOrNull()?.position
    val end: GeoPoint? = points.lastOrNull()?.position

    /** Songs that have a place, numbered as they are in the timeline. */
    val stops: List<Stop> = plays.mapIndexedNotNull { index, play ->
        play.location?.let { Stop(play, index + 1, it.point, progressAt(play.startedAtMs)) }
    }

    fun progressAt(timeMs: Long): Float {
        if (route.size < 2 || totalM == 0.0) return 0f
        val found = route.binarySearch { it.timeMs.compareTo(timeMs) }
        if (found >= 0) return (cumulativeM[found] / totalM).toFloat()
        val next = -found - 1
        if (next == 0) return 0f
        if (next == route.size) return 1f
        val span = route[next].timeMs - route[next - 1].timeMs
        val t = (timeMs - route[next - 1].timeMs).toDouble() / span
        val at = cumulativeM[next - 1] + (cumulativeM[next] - cumulativeM[next - 1]) * t
        return (at / totalM).toFloat()
    }

    fun headAt(progress: Float): GeoPoint? {
        if (route.isEmpty()) return null
        val (index, t) = locate(progress)
        if (index >= route.lastIndex) return end
        return lerp(route[index].position, route[index + 1].position, t)
    }

    /** The part already drawn, split where the recording was paused and where the colour changes. */
    fun drawnUpTo(progress: Float): List<RouteRun> {
        if (route.isEmpty()) return emptyList()
        val (index, t) = locate(progress)
        val runs = mutableListOf<RouteRun>()
        var line = mutableListOf(route[0].position)
        for (i in 1..index.coerceAtMost(route.lastIndex)) {
            val breaks = route[i].segment != route[i - 1].segment
            if (!breaks) line += route[i].position
            if (breaks || shades != null && shades[i] != shades[i - 1]) {
                runs += RouteRun(line, shades?.get(i - 1))
                line = mutableListOf(route[i].position)
            }
        }
        if (index < route.lastIndex && t > 0 && route[index].segment == route[index + 1].segment) {
            line += lerp(route[index].position, route[index + 1].position, t)
        }
        runs += RouteRun(line, shades?.get(index.coerceAtMost(route.lastIndex)))
        return runs
    }

    /** Index of the last point reached and how far the line is towards the next. */
    private fun locate(progress: Float): Pair<Int, Double> {
        if (progress >= 1f || route.size < 2 || totalM == 0.0) return route.lastIndex to 0.0
        val target = progress.coerceAtLeast(0f) * totalM
        val found = cumulativeM.binarySearch(target)
        if (found >= 0) return found to 0.0
        val next = (-found - 1).coerceIn(1, route.lastIndex)
        val step = cumulativeM[next] - cumulativeM[next - 1]
        return (next - 1) to if (step == 0.0) 0.0 else (target - cumulativeM[next - 1]) / step
    }
}

/** Splits a route where recording was paused or lost, so no line is drawn over ground that wasn't recorded. */
fun List<RoutePoint>.toLines(): List<List<GeoPoint>> {
    val lines = mutableListOf<MutableList<GeoPoint>>()
    forEachIndexed { i, point ->
        if (i == 0 || point.segment != this[i - 1].segment) lines += mutableListOf<GeoPoint>()
        lines.last() += point.position
    }
    return lines
}

/** Keeps the shape and drops points that add less than [toleranceM] of detail (Ramer-Douglas-Peucker). */
fun simplify(points: List<RoutePoint>, toleranceM: Double): List<RoutePoint> =
    if (points.size < 3) points else simplifiedIndices(points, toleranceM) { false }.map(points::get)

/** The points [simplify] keeps. Those for which [mustKeep] is true always stay. */
internal fun simplifiedIndices(points: List<RoutePoint>, toleranceM: Double, mustKeep: (Int) -> Boolean): List<Int> {
    val keep = BooleanArray(points.size)
    var from = 0
    for (i in points.indices) {
        val endsSegment = i == points.lastIndex || points[i + 1].segment != points[i].segment
        if (endsSegment || i > from && mustKeep(i)) {
            simplifyRange(points, from, i, toleranceM, keep)
            from = if (endsSegment) i + 1 else i
        }
    }
    return points.indices.filter { keep[it] }
}

private fun simplifyRange(points: List<RoutePoint>, first: Int, last: Int, toleranceM: Double, keep: BooleanArray) {
    keep[first] = true
    keep[last] = true
    // A stack, not recursion: a long straight motorway would otherwise go very deep.
    val pending = ArrayDeque(listOf(first to last))
    while (pending.isNotEmpty()) {
        val (a, b) = pending.removeLast()
        var farthest = -1
        var farthestM = toleranceM
        for (i in a + 1 until b) {
            val d = offsetFromLineM(points[i].position, points[a].position, points[b].position)
            if (d > farthestM) {
                farthest = i
                farthestM = d
            }
        }
        if (farthest > 0) {
            keep[farthest] = true
            pending += a to farthest
            pending += farthest to b
        }
    }
}

private const val METRES_PER_DEGREE = 111_195.0

/** How far [p] is from the straight line between [a] and [b]. */
internal fun offsetFromLineM(p: GeoPoint, a: GeoPoint, b: GeoPoint): Double {
    val scale = kotlin.math.cos(Math.toRadians(a.latitude))
    val bx = (b.longitude - a.longitude) * scale * METRES_PER_DEGREE
    val by = (b.latitude - a.latitude) * METRES_PER_DEGREE
    val px = (p.longitude - a.longitude) * scale * METRES_PER_DEGREE
    val py = (p.latitude - a.latitude) * METRES_PER_DEGREE
    val lengthSquared = bx * bx + by * by
    val t = if (lengthSquared == 0.0) 0.0 else ((px * bx + py * by) / lengthSquared).coerceIn(0.0, 1.0)
    return kotlin.math.hypot(px - t * bx, py - t * by)
}

/** Removes the first and last [trimM] of a route, and the songs that started there, before it is shared. */
fun hideEnds(details: JourneyDetailsForShare, trimM: Double): JourneyDetailsForShare {
    val points = details.points
    if (points.size < 2) return JourneyDetailsForShare(emptyList(), emptyList())
    val start = points.first().position
    val end = points.last().position
    // By distance from the ends, not along the line: a loop must not pass the front door again.
    fun isPrivate(p: GeoPoint) = distanceM(p, start) < trimM || distanceM(p, end) < trimM
    val kept = mutableListOf<RoutePoint>()
    var segment = 0
    var gap = false
    points.forEachIndexed { i, point ->
        if (i > 0 && point.segment != points[i - 1].segment) gap = true
        if (isPrivate(point.position)) {
            gap = true
        } else {
            if (gap && kept.isNotEmpty()) segment++
            gap = false
            kept += point.copy(segment = segment)
        }
    }
    return JourneyDetailsForShare(
        points = kept,
        plays = details.plays.filter { play -> play.location?.let { !isPrivate(it.point) } ?: false },
    )
}

data class JourneyDetailsForShare(val points: List<RoutePoint>, val plays: List<PlaybackEvent>)

/**
 * Softens GPS wobble for drawing. Only the picture is smoothed: the database keeps every reading as it came, and
 * distance is never measured from this.
 */
fun smooth(points: List<RoutePoint>): List<RoutePoint> = points.mapIndexed { i, point ->
    val before = points.getOrNull(i - 1)?.takeIf { it.segment == point.segment }
    val after = points.getOrNull(i + 1)?.takeIf { it.segment == point.segment }
    if (before == null || after == null) return@mapIndexed point
    val between = lerp(before.position, after.position, 0.5)
    val soft = lerp(point.position, between, 0.5)
    point.copy(latitude = soft.latitude, longitude = soft.longitude)
}
