package com.routune.app.domain.usecase

import com.routune.app.domain.model.Journey
import com.routune.app.domain.model.JourneyDetails
import com.routune.app.domain.model.PlaybackEvent

/** Every nullable value is null when the journey doesn't hold enough to work it out. */
data class JourneyStats(
    val distanceM: Double,
    val durationMs: Long,
    val pausedMs: Long,
    val listenedMs: Long,
    val songCount: Int,
    val uniqueTracks: Int,
    val mostFrequentArtist: ArtistCount?,
    val mostPlayedArtist: ArtistTime?,
    val averageSpeedMps: Double?,
    val longestPlay: PlaybackEvent?,
)

data class ArtistCount(val artist: String, val plays: Int)
data class ArtistTime(val artist: String, val listenedMs: Long)

private const val MIN_SPEED_DISTANCE_M = 200.0
private const val MIN_SPEED_DURATION_MS = 60_000L

fun journeyStats(details: JourneyDetails, nowMs: Long = details.journey.endedAtMs ?: 0): JourneyStats {
    val journey: Journey = details.journey
    val plays = details.plays
    val durationMs = journey.activeDurationMs(nowMs)
    val byArtist = plays.filter { it.track.artist != null }.groupBy { it.track.artist.orEmpty() }
    return JourneyStats(
        distanceM = journey.distanceM,
        durationMs = durationMs,
        pausedMs = ((journey.endedAtMs ?: nowMs) - journey.startedAtMs - durationMs).coerceAtLeast(0),
        listenedMs = plays.sumOf { it.listenedMs },
        songCount = plays.size,
        uniqueTracks = plays.distinctBy { it.track.id }.size,
        // Songs added by hand count here, but have no observed time, so they can't lead the next one.
        mostFrequentArtist = byArtist.maxByOrNull { it.value.size }?.let { ArtistCount(it.key, it.value.size) },
        mostPlayedArtist = byArtist
            .map { (artist, theirs) -> ArtistTime(artist, theirs.sumOf { it.listenedMs }) }
            .maxByOrNull { it.listenedMs }
            ?.takeIf { it.listenedMs > 0 },
        averageSpeedMps = (journey.distanceM / (durationMs / 1000.0))
            .takeIf { journey.distanceM >= MIN_SPEED_DISTANCE_M && durationMs >= MIN_SPEED_DURATION_MS },
        longestPlay = plays.maxByOrNull { it.listenedMs }?.takeIf { it.listenedMs > 0 },
    )
}
