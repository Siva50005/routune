package com.routune.app.domain.repository

import com.routune.app.domain.model.Journey
import com.routune.app.domain.model.JourneyDetails
import com.routune.app.domain.model.JourneySummary
import com.routune.app.domain.model.PlayLocation
import com.routune.app.domain.model.PlaybackEvent
import com.routune.app.domain.model.ProviderCapability
import com.routune.app.domain.model.RoutePoint
import com.routune.app.domain.model.Totals
import com.routune.app.domain.model.Track
import com.routune.app.domain.model.TravelType
import com.routune.app.domain.model.UserSettings
import com.routune.app.domain.model.WeatherSample
import kotlinx.coroutines.flow.Flow

/** Reading and managing journeys. A synchronised implementation could replace this without touching the UI. */
interface JourneyRepository {
    /** The one journey that isn't finished, if any. */
    fun observeOpenJourney(): Flow<Journey?>
    fun observeSummaries(): Flow<List<JourneySummary>>
    fun observeDetails(journeyId: String): Flow<JourneyDetails?>
    fun observeRoute(journeyId: String): Flow<List<RoutePoint>>
    fun observePlays(journeyId: String): Flow<List<PlaybackEvent>>

    /** Finished, real journeys only. Demo journeys never count. */
    fun observeTotals(): Flow<Totals>
    suspend fun details(journeyId: String): JourneyDetails?
    suspend fun finishedIds(): List<String>
    suspend fun setTravelType(journeyId: String, type: TravelType?)

    /** Replaces whatever weather the journey had. */
    suspend fun saveWeather(journeyId: String, samples: List<WeatherSample>)
    suspend fun plays(journeyIds: List<String>): List<PlaybackEvent>
    suspend fun rename(journeyId: String, title: String?)
    suspend fun removePlay(playId: String)
    suspend fun delete(journeyId: String)
    suspend fun deleteAll()
}

/** Writing a journey while it is being recorded. Every call is safe to be the last one before the process dies. */
interface RecordingRepository {
    suspend fun openJourney(): Journey?

    /** Returns the journey that is already open instead of creating a second one. */
    suspend fun create(nowMs: Long, zoneId: String, travelType: TravelType? = null): Journey
    suspend fun pause(journeyId: String, nowMs: Long)

    /** Marks a journey whose recording stopped without being asked to, as of when it was last alive. */
    suspend fun interrupt(journeyId: String)
    suspend fun resume(journeyId: String, nowMs: Long)
    suspend fun finish(journeyId: String, nowMs: Long)
    suspend fun touch(journeyId: String, nowMs: Long)

    /** Starts a new piece of the route after a gap, and returns its number. */
    suspend fun raiseSegment(journeyId: String): Int
    suspend fun addPoint(journeyId: String, point: RoutePoint, addedDistanceM: Double)
    suspend fun recentPoints(journeyId: String, sinceMs: Long): List<RoutePoint>
    suspend fun points(journeyId: String): List<RoutePoint>

    suspend fun saveTrack(track: Track)
    suspend fun setArtwork(trackId: String, fileName: String)
    suspend fun startPlay(play: PlaybackEvent)
    suspend fun lastPlay(journeyId: String): PlaybackEvent?
    suspend fun reopenPlay(playId: String)
    suspend fun updatePlay(playId: String, listenedMs: Long, isPlaying: Boolean)
    suspend fun endPlay(playId: String, endedAtMs: Long, listenedMs: Long)
    suspend fun playsWithoutLocation(journeyId: String): List<PlaybackEvent>
    suspend fun setPlayLocation(playId: String, location: PlayLocation)
}

interface ProviderRepository {
    fun observeCapabilities(): Flow<List<ProviderCapability>>
    suspend fun recordSighting(capability: ProviderCapability)
}

interface SettingsRepository {
    val settings: Flow<UserSettings>
    suspend fun update(change: (UserSettings) -> UserSettings)
    suspend fun clear()
}
