package com.routune.app.testing

import com.routune.app.domain.model.GeoPoint
import com.routune.app.domain.model.Journey
import com.routune.app.domain.model.JourneyDetails
import com.routune.app.domain.model.JourneyStatus
import com.routune.app.domain.model.JourneySummary
import com.routune.app.domain.model.PlayLocation
import com.routune.app.domain.model.PlaySource
import com.routune.app.domain.model.PlaybackEvent
import com.routune.app.domain.model.ProviderId
import com.routune.app.domain.model.RoutePoint
import com.routune.app.domain.model.Track
import com.routune.app.domain.usecase.SongLocator
import com.routune.app.domain.usecase.distanceM
import com.routune.app.domain.usecase.lerp

const val MINUTE = 60_000L

fun point(timeMs: Long, metresNorth: Double, segment: Int = 0, accuracyM: Float = 5f): RoutePoint {
    val at = FakeDrive.north(metresNorth)
    return RoutePoint(segment, at.latitude, at.longitude, accuracyM, timeMs)
}

fun track(
    title: String,
    artist: String? = "Artist",
    provider: ProviderId = ProviderId.SPOTIFY,
    artworkFile: String? = null,
) = Track("$provider-$title-$artist", provider, title, artist, null, 200_000, null, artworkFile)

fun play(
    track: Track,
    startedAtMs: Long,
    listenedMs: Long = 3 * MINUTE,
    location: PlayLocation? = null,
    journeyId: String = "j1",
    id: String = "play-${track.title}-$startedAtMs",
) = PlaybackEvent(
    id = id, journeyId = journeyId, track = track, startedAtMs = startedAtMs, endedAtMs = startedAtMs + listenedMs,
    listenedMs = listenedMs, startPositionMs = 0, isPlaying = false, location = location, source = PlaySource.MEDIA_SESSION,
)

fun journey(
    id: String = "j1",
    status: JourneyStatus = JourneyStatus.FINISHED,
    distanceM: Double = 6_000.0,
    durationMs: Long = 20 * MINUTE,
    title: String? = null,
    pausedMs: Long = 0,
) = Journey(
    id = id, title = title, startedAtMs = T0, endedAtMs = (T0 + durationMs).takeIf { status == JourneyStatus.FINISHED },
    zoneId = "Asia/Kolkata", distanceM = distanceM, status = status, pausedMs = pausedMs,
    pausedAtMs = (T0 + durationMs).takeIf { status == JourneyStatus.PAUSED || status == JourneyStatus.INTERRUPTED },
    lastAliveMs = T0 + durationMs, segment = 0, isDemo = false,
)

/** A winding 20 minute route with five songs, for the screens. */
fun sampleDetails(): JourneyDetails {
    val turns = listOf(
        GeoPoint(12.9716, 77.5946), GeoPoint(12.9752, 77.5995), GeoPoint(12.9743, 77.6068), GeoPoint(12.9790, 77.6110),
        GeoPoint(12.9835, 77.6086), GeoPoint(12.9872, 77.6140), GeoPoint(12.9846, 77.6215), GeoPoint(12.9893, 77.6262),
    )
    val points = turns.zipWithNext().flatMapIndexed { leg, (a, b) ->
        List(20) { step ->
            val at = lerp(a, b, step / 20.0)
            RoutePoint(0, at.latitude, at.longitude, 5f, T0 + (leg * 20 + step) * 20 * MINUTE / 140)
        }
    }
    val songs = listOf(
        track("Glass Harbour", "Neon Orchard"), track("Paper Satellites", "Mira Vale", ProviderId.YOUTUBE_MUSIC),
        track("Slow Tram Home", "The Late Signals"), track("Ultramarine", "Neon Orchard"), track("Corner Window", null),
    )
    return JourneyDetails(
        journey(distanceM = points.zipWithNext { a, b -> distanceM(a.position, b.position) }.sum()),
        points,
        songs.mapIndexed { i, song ->
            val at = T0 + i * 4 * MINUTE
            play(song, at, 3 * MINUTE + i * 9_000L, SongLocator().locate(points, at))
        },
    )
}

fun JourneyDetails.toSummary() = JourneySummary(journey, plays.size, plays.sumOf { it.listenedMs }, points)
