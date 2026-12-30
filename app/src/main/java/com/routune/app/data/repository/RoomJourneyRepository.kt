package com.routune.app.data.repository

import com.routune.app.data.artwork.ArtworkStore
import com.routune.app.data.database.JourneyDao
import com.routune.app.data.database.MusicDao
import com.routune.app.data.database.decodePreview
import com.routune.app.data.database.encodePreview
import com.routune.app.data.database.toDomain
import com.routune.app.data.database.toEntity
import com.routune.app.domain.model.Journey
import com.routune.app.domain.model.JourneyDetails
import com.routune.app.domain.model.JourneyStatus
import com.routune.app.domain.model.JourneySummary
import com.routune.app.domain.model.PlayLocation
import com.routune.app.domain.model.PlaybackEvent
import com.routune.app.domain.model.RoutePoint
import com.routune.app.domain.model.Totals
import com.routune.app.domain.model.Track
import com.routune.app.domain.model.TravelType
import com.routune.app.domain.model.WeatherSample
import com.routune.app.domain.repository.JourneyRepository
import com.routune.app.domain.repository.RecordingRepository
import com.routune.app.domain.usecase.simplify
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

@Singleton
class RoomJourneyRepository @Inject constructor(
    private val journeys: JourneyDao,
    private val music: MusicDao,
    private val artwork: ArtworkStore,
) : JourneyRepository, RecordingRepository {

    override fun observeOpenJourney(): Flow<Journey?> =
        journeys.observeOpen().map { it?.toDomain() }.distinctUntilChanged()

    override fun observeSummaries(): Flow<List<JourneySummary>> = journeys.observeSummaries().map { rows ->
        rows.map { row ->
            // Journeys from before previews existed get theirs the first time they are listed.
            val encoded = row.journey.previewRoute ?: buildPreview(row.journey.id)
            JourneySummary(row.journey.toDomain(), row.songCount, row.listenedMs, decodePreview(encoded))
        }
    }.distinctUntilChanged()

    override fun observeDetails(journeyId: String): Flow<JourneyDetails?> =
        combine(
            journeys.observe(journeyId), observeRoute(journeyId), observePlays(journeyId),
            journeys.observeWeather(journeyId).distinctUntilChanged(),
        ) { journey, route, plays, weather ->
            journey?.let { JourneyDetails(it.toDomain(), route, plays, weather.map { sample -> sample.toDomain() }) }
        }.distinctUntilChanged()

    override fun observeRoute(journeyId: String): Flow<List<RoutePoint>> =
        journeys.observePoints(journeyId).distinctUntilChanged().map { points -> points.map { it.toDomain() } }

    override fun observePlays(journeyId: String): Flow<List<PlaybackEvent>> =
        music.observePlays(journeyId).distinctUntilChanged().map { plays -> plays.map { it.toDomain() } }

    override fun observeTotals(): Flow<Totals> =
        journeys.observeTotals().map { Totals(it.journeys, it.distanceM, it.listenedMs) }.distinctUntilChanged()

    override suspend fun details(journeyId: String): JourneyDetails? {
        val journey = journeys.get(journeyId) ?: return null
        return JourneyDetails(
            journey.toDomain(),
            points(journeyId),
            music.plays(journeyId).map { it.toDomain() },
            journeys.weather(journeyId).map { it.toDomain() },
        )
    }

    override suspend fun finishedIds(): List<String> = journeys.finishedIds()

    override suspend fun setTravelType(journeyId: String, type: TravelType?) =
        journeys.setTravelType(journeyId, type?.name)

    override suspend fun saveWeather(journeyId: String, samples: List<WeatherSample>) =
        journeys.replaceWeather(journeyId, samples.map { it.toEntity(journeyId) })

    // In groups, because SQLite limits how many values one query may hold.
    override suspend fun plays(journeyIds: List<String>): List<PlaybackEvent> =
        journeyIds.chunked(500).flatMap { music.playsOf(it) }.map { it.toDomain() }

    override suspend fun rename(journeyId: String, title: String?) =
        journeys.rename(journeyId, title?.trim()?.takeIf { it.isNotEmpty() })

    override suspend fun delete(journeyId: String) {
        journeys.delete(journeyId)
        removeOrphans()
    }

    override suspend fun deleteAll() {
        journeys.deleteAll()
        music.deleteProviders()
        removeOrphans()
    }

    override suspend fun openJourney(): Journey? = journeys.open()?.toDomain()

    override suspend fun create(nowMs: Long, zoneId: String, travelType: TravelType?): Journey {
        val journey = Journey(
            id = UUID.randomUUID().toString(),
            title = null,
            startedAtMs = nowMs,
            endedAtMs = null,
            zoneId = zoneId,
            distanceM = 0.0,
            status = JourneyStatus.RECORDING,
            pausedMs = 0,
            pausedAtMs = null,
            lastAliveMs = nowMs,
            segment = 0,
            isDemo = false,
            travelType = travelType,
        )
        return journeys.openOrInsert(journey.toEntity()).toDomain()
    }

    override suspend fun pause(journeyId: String, nowMs: Long) = journeys.pause(journeyId, nowMs)

    override suspend fun interrupt(journeyId: String) {
        music.closeOpenPlays(journeyId)
        journeys.interrupt(journeyId)
    }

    override suspend fun resume(journeyId: String, nowMs: Long) = journeys.resume(journeyId, nowMs)

    override suspend fun finish(journeyId: String, nowMs: Long) {
        buildPreview(journeyId)
        music.closeOpenPlays(journeyId)
        // Last, because FINISHED is what tells every reader that the rest is complete.
        journeys.finish(journeyId, nowMs)
    }

    override suspend fun touch(journeyId: String, nowMs: Long) = journeys.touch(journeyId, nowMs)

    override suspend fun raiseSegment(journeyId: String): Int = journeys.raiseSegment(journeyId)

    override suspend fun addPoint(journeyId: String, point: RoutePoint, addedDistanceM: Double) =
        journeys.recordPoint(point.toEntity(journeyId), addedDistanceM)

    override suspend fun recentPoints(journeyId: String, sinceMs: Long): List<RoutePoint> =
        journeys.pointsSince(journeyId, sinceMs).map { it.toDomain() }

    override suspend fun points(journeyId: String): List<RoutePoint> = journeys.points(journeyId).map { it.toDomain() }

    override suspend fun saveTrack(track: Track) = music.saveTrack(track.toEntity())

    override suspend fun setArtwork(trackId: String, fileName: String) = music.setArtwork(trackId, fileName)

    override suspend fun startPlay(play: PlaybackEvent) = music.insertPlay(play.toEntity())

    override suspend fun lastPlay(journeyId: String): PlaybackEvent? = music.lastDetectedPlay(journeyId)?.toDomain()

    override suspend fun reopenPlay(playId: String) = music.reopen(playId)

    override suspend fun updatePlay(playId: String, listenedMs: Long, isPlaying: Boolean) =
        music.update(playId, listenedMs, isPlaying)

    override suspend fun endPlay(playId: String, endedAtMs: Long, listenedMs: Long) =
        music.end(playId, endedAtMs, listenedMs)

    override suspend fun playsWithoutLocation(journeyId: String): List<PlaybackEvent> =
        music.playsWithoutLocation(journeyId).map { it.toDomain() }

    override suspend fun setPlayLocation(playId: String, location: PlayLocation) = music.setLocation(
        id = playId,
        latitude = location.point.latitude,
        longitude = location.point.longitude,
        accuracyM = location.accuracyM,
        isApproximate = location.isApproximate,
    )

    override suspend fun removePlay(playId: String) {
        music.deletePlay(playId)
        removeOrphans()
    }

    private suspend fun buildPreview(journeyId: String): String {
        val points = points(journeyId)
        var tolerance = 15.0
        var preview = simplify(points, tolerance)
        while (preview.size > MAX_PREVIEW_POINTS && tolerance < MAX_TOLERANCE_M) {
            tolerance *= 2
            preview = simplify(points, tolerance)
        }
        return preview.encodePreview().also { journeys.setPreview(journeyId, it) }
    }

    private suspend fun removeOrphans() {
        music.deleteUnusedTracks()
        artwork.deleteAllExcept(music.artworkFiles().toSet())
    }

    private companion object {
        const val MAX_PREVIEW_POINTS = 80
        const val MAX_TOLERANCE_M = 5_000.0
    }
}
