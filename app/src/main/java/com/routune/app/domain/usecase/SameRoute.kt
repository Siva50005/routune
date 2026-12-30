package com.routune.app.domain.usecase

import com.routune.app.di.DefaultDispatcher
import com.routune.app.domain.model.GeoPoint
import com.routune.app.domain.model.JourneySummary
import com.routune.app.domain.model.PlaybackEvent
import com.routune.app.domain.model.RoutePoint
import com.routune.app.domain.model.Track
import com.routune.app.domain.repository.JourneyRepository
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

private const val MIN_ROUTE_M = 300.0
private const val MIN_LENGTH_RATIO = 0.7
private const val MIN_SHARED = 0.8
private const val CHECKS = 60

/**
 * True when both journeys went the same way, in either direction. A detour round a closed street is fine: four fifths
 * of each has to run beside the other.
 */
fun isSameRoute(a: List<RoutePoint>, aDistanceM: Double, b: List<RoutePoint>, bDistanceM: Double): Boolean {
    val longer = maxOf(aDistanceM, bDistanceM)
    val shorter = minOf(aDistanceM, bDistanceM)
    if (shorter < MIN_ROUTE_M || shorter / longer < MIN_LENGTH_RATIO || a.size < 2 || b.size < 2) return false
    // Previews are simplified, more so on long routes, so the allowance grows with the length.
    val near = (longer * 0.02).coerceIn(150.0, 450.0).coerceAtMost(shorter * 0.15)
    return shared(a, b, near) >= MIN_SHARED && shared(b, a, near) >= MIN_SHARED
}

/** How much of [route] runs within [nearM] of [other], from 0 to 1. */
private fun shared(route: List<RoutePoint>, other: List<RoutePoint>, nearM: Double): Double {
    val checks = evenlyAlong(route, CHECKS)
    return checks.count { place ->
        (1 until other.size).any {
            other[it].segment == other[it - 1].segment &&
                offsetFromLineM(place, other[it - 1].position, other[it].position) <= nearM
        }
    } / checks.size.toDouble()
}

private fun evenlyAlong(route: List<RoutePoint>, count: Int): List<GeoPoint> {
    val replay = RouteReplay(route, emptyList())
    return List(count) { replay.headAt(it / (count - 1f)) ?: route.first().position }
}

data class RouteSong(
    val track: Track,
    val plays: Int,
    /** On how many different trips it was heard. */
    val trips: Int,
    val listenedMs: Long,
    val lastPlay: PlaybackEvent,
)

/** A route travelled more than once, and what was heard along it. */
data class RouteHistory(
    /** Newest first. */
    val trips: List<JourneySummary>,
    /** The ones heard most often first. */
    val songs: List<RouteSong>,
    val topArtist: String?,
    /** The middle one, so a single trip with a long stop doesn't shift it. */
    val usualDurationMs: Long,
)

class SongsOfRoute @Inject constructor(
    private val journeys: JourneyRepository,
    @param:DefaultDispatcher private val dispatcher: CoroutineDispatcher,
) {
    /** Every finished journey along the same way as this one, itself included. Demo journeys only match each other. */
    fun observeTrips(journeyId: String): Flow<List<JourneySummary>> = journeys.observeSummaries().map { all ->
        val one = all.firstOrNull { it.journey.id == journeyId } ?: return@map emptyList()
        all.filter {
            it.journey.id == journeyId || it.journey.isDemo == one.journey.isDemo &&
                isSameRoute(one.preview, one.journey.distanceM, it.preview, it.journey.distanceM)
        }.sortedByDescending { it.journey.startedAtMs }
    }.distinctUntilChanged().flowOn(dispatcher)

    fun observe(journeyId: String): Flow<RouteHistory?> = observeTrips(journeyId).map { trips ->
        if (trips.isEmpty()) null else routeHistory(trips, journeys.plays(trips.map { it.journey.id }))
    }.flowOn(dispatcher)
}

fun routeHistory(trips: List<JourneySummary>, plays: List<PlaybackEvent>): RouteHistory {
    val songs = plays.groupBy { it.track.id }.values.map { same ->
        val last = same.maxBy { it.startedAtMs }
        RouteSong(last.track, same.size, same.distinctBy { it.journeyId }.size, same.sumOf { it.listenedMs }, last)
    }.sortedWith(
        compareByDescending<RouteSong> { it.trips }.thenByDescending { it.plays }.thenByDescending { it.listenedMs },
    )
    val artists = plays.filter { it.track.artist != null }.groupingBy { it.track.artist.orEmpty() }.eachCount()
    val durations = trips.map { it.journey.activeDurationMs(it.journey.endedAtMs ?: 0) }.sorted()
    return RouteHistory(
        trips = trips,
        songs = songs,
        topArtist = artists.maxByOrNull { it.value }?.key,
        usualDurationMs = durations[durations.size / 2],
    )
}
