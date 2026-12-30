package com.routune.app.domain.usecase

import com.routune.app.domain.model.GeoPoint
import com.routune.app.domain.model.PlaySource
import com.routune.app.domain.model.PlaybackEvent
import com.routune.app.domain.model.RouteColour
import com.routune.app.domain.model.RoutePoint

/** What a piece of the route stands for. The theme decides which colour that is. */
sealed interface RouteShade {
    /** From 0, the slowest, to [SPEED_STEPS] - 1. */
    data class Speed(val step: Int) : RouteShade

    /** One of [GROUP_COLOURS] colours for songs or artists. */
    data class Group(val colour: Int) : RouteShade

    /** An artist beyond the ones with a colour of their own. */
    data object Other : RouteShade

    /** No song was detected here. */
    data object Silent : RouteShade

    companion object {
        const val SPEED_STEPS = 5
        const val GROUP_COLOURS = 8
    }
}

/** An unbroken piece of the route in one colour. A null shade is the usual gradient. */
data class RouteRun(val points: List<GeoPoint>, val shade: RouteShade? = null)

/**
 * A route ready for drawing. [shades] holds one entry for each point: the colour of the stretch that begins there.
 */
class ColouredRoute(
    val points: List<RoutePoint>,
    val shades: List<RouteShade>?,
    /** Where the fastest colour begins to be full. Only for speed. */
    val topSpeedMps: Double? = null,
    val shadeByPlay: Map<String, RouteShade> = emptyMap(),
    /** Artists that have a colour of their own, the one heard longest first. */
    val artists: List<Pair<String, RouteShade>> = emptyList(),
) {
    val hasOthers: Boolean get() = shades?.contains(RouteShade.Other) == true
    val hasSilence: Boolean get() = shades?.contains(RouteShade.Silent) == true
}

/** Smooths and simplifies [points] for drawing, and works out the colours for [mode]. */
fun colourRoute(
    points: List<RoutePoint>,
    plays: List<PlaybackEvent>,
    mode: RouteColour,
    toleranceM: Double,
): ColouredRoute {
    val soft = smooth(points)
    // Songs added by hand have a beginning but no known end, so they can't colour a stretch.
    val heard = plays.filter { it.source != PlaySource.MANUAL && it.heardUntilMs > it.startedAtMs }
    if (soft.size < 2 || mode == RouteColour.PLAIN) return ColouredRoute(simplify(soft, toleranceM), null)
    if (mode == RouteColour.SPEED) {
        val (shades, top) = speedShades(soft)
        return simplified(soft, shades, toleranceM) { route, kept -> ColouredRoute(route, kept, topSpeedMps = top) }
    }
    val artists = heard.filter { it.track.artist != null }.groupBy { it.track.artist.orEmpty() }
        .entries.sortedByDescending { (_, theirs) -> theirs.sumOf { it.listenedMs } }
        .take(RouteShade.GROUP_COLOURS).mapIndexed { i, (name, _) -> name to RouteShade.Group(i) }
    val shadeByPlay: Map<String, RouteShade> = if (mode == RouteColour.ARTIST) {
        val byArtist = artists.toMap()
        heard.associate { it.id to (byArtist[it.track.artist] ?: RouteShade.Other) }
    } else {
        // The same song keeps its colour when it comes round again.
        val order = heard.map { it.track.id }.distinct()
        heard.associate { it.id to RouteShade.Group(order.indexOf(it.track.id) % RouteShade.GROUP_COLOURS) }
    }
    // The line changes colour exactly where the song did, not at the nearest reading.
    val exact = withPointsAt(soft, heard.flatMap { listOf(it.startedAtMs, it.heardUntilMs) })
    val shades = exact.map { point ->
        heard.lastOrNull { point.timeMs >= it.startedAtMs && point.timeMs < it.heardUntilMs }
            ?.let { shadeByPlay[it.id] } ?: RouteShade.Silent
    }
    return simplified(exact, shades, toleranceM) { route, kept ->
        ColouredRoute(
            route, kept, shadeByPlay = shadeByPlay, artists = if (mode == RouteColour.ARTIST) artists else emptyList(),
        )
    }
}

private val PlaybackEvent.heardUntilMs: Long get() = endedAtMs ?: (startedAtMs + listenedMs)

private fun <T> simplified(
    points: List<RoutePoint>,
    shades: List<RouteShade>,
    toleranceM: Double,
    build: (List<RoutePoint>, List<RouteShade>) -> T,
): T {
    val kept = simplifiedIndices(points, toleranceM) { i -> shades[i] != shades[i - 1] }
    return build(kept.map(points::get), kept.map(shades::get))
}

/** Adds a point where the line was at each of [timesMs], unless that falls in a gap. */
internal fun withPointsAt(points: List<RoutePoint>, timesMs: List<Long>): List<RoutePoint> {
    val times = timesMs.distinct().sorted()
    var next = 0
    return buildList {
        points.forEachIndexed { i, point ->
            val before = points.getOrNull(i - 1)
            while (next < times.size && times[next] <= point.timeMs) {
                val at = times[next++]
                if (before == null || before.segment != point.segment) continue
                if (at <= before.timeMs || at == point.timeMs) continue
                val t = (at - before.timeMs).toDouble() / (point.timeMs - before.timeMs)
                val place = lerp(before.position, point.position, t)
                add(point.copy(latitude = place.latitude, longitude = place.longitude, timeMs = at))
            }
            add(point)
        }
    }
}

private const val SPEED_WINDOW_MS = 20_000L
private const val SLOWEST_TOP_MPS = 1.5

/** Speed over about 40 seconds around each stretch, so a single shaky reading can't colour it. */
private fun speedShades(points: List<RoutePoint>): Pair<List<RouteShade>, Double> {
    val along = DoubleArray(points.size)
    for (i in 1 until points.size) {
        val joined = points[i].segment == points[i - 1].segment
        along[i] = along[i - 1] + if (joined) distanceM(points[i - 1].position, points[i].position) else 0.0
    }
    val speeds = DoubleArray(points.size)
    var from = 0
    var to = 0
    for (i in points.indices) {
        val after = points.getOrNull(i + 1)?.takeIf { it.segment == points[i].segment }
        val middle = if (after == null) points[i].timeMs else (points[i].timeMs + after.timeMs) / 2
        if (points[from].segment != points[i].segment) from = i
        while (from < i && points[from].timeMs < middle - SPEED_WINDOW_MS) from++
        to = maxOf(to, if (after == null) i else i + 1)
        while (to < points.lastIndex && points[to + 1].segment == points[i].segment &&
            points[to + 1].timeMs <= middle + SPEED_WINDOW_MS
        ) {
            to++
        }
        val ms = points[to].timeMs - points[from].timeMs
        speeds[i] = if (ms <= 0) 0.0 else (along[to] - along[from]) / (ms / 1000.0)
    }
    // The very fastest moments don't set the scale, or everything else would look slow.
    val top = speeds.sorted()[((speeds.size - 1) * 0.95).toInt()].coerceAtLeast(SLOWEST_TOP_MPS)
    val steps = IntArray(points.size) {
        (speeds[it] / top * RouteShade.SPEED_STEPS).toInt().coerceIn(0, RouteShade.SPEED_STEPS - 1)
    }
    mergeShortRuns(points, steps, along, minimumM = maxOf(30.0, along.last() / 150))
    return steps.map { RouteShade.Speed(it) } to top
}

/** Without this a speed near the edge between two colours would give a line of tiny dashes. */
private fun mergeShortRuns(points: List<RoutePoint>, steps: IntArray, along: DoubleArray, minimumM: Double) {
    var start = 0
    var previous: Int? = null
    for (i in 1..points.size) {
        val breaks = i == points.size || points[i].segment != points[start].segment
        if (!breaks && steps[i] == steps[start]) continue
        val length = along[minOf(i, points.lastIndex)] - along[start]
        val before = previous
        if (length < minimumM && before != null) steps.fill(before, start, i)
        previous = if (breaks) null else steps[start]
        start = i
    }
}
