package com.routune.app.data.database

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import androidx.room3.Transaction
import androidx.room3.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface JourneyDao {
    @Insert
    suspend fun insert(journey: JourneyEntity)

    @Query("SELECT * FROM journeys WHERE status != 'FINISHED' ORDER BY started_at_ms DESC LIMIT 1")
    fun observeOpen(): Flow<JourneyEntity?>

    @Query("SELECT * FROM journeys WHERE status != 'FINISHED' ORDER BY started_at_ms DESC LIMIT 1")
    suspend fun open(): JourneyEntity?

    /** One transaction, so two quick taps on Start can't make two journeys. */
    @Transaction
    suspend fun openOrInsert(journey: JourneyEntity): JourneyEntity = open() ?: journey.also { insert(it) }

    @Query("SELECT * FROM journeys WHERE id = :id")
    fun observe(id: String): Flow<JourneyEntity?>

    @Query("SELECT * FROM journeys WHERE id = :id")
    suspend fun get(id: String): JourneyEntity?

    @Query(
        """
        SELECT j.*,
            (SELECT COUNT(*) FROM playback_events p WHERE p.journey_id = j.id) AS song_count,
            (SELECT COALESCE(SUM(p.listened_ms), 0) FROM playback_events p WHERE p.journey_id = j.id) AS listened_ms
        FROM journeys j WHERE j.status = 'FINISHED' ORDER BY j.started_at_ms DESC
        """,
    )
    fun observeSummaries(): Flow<List<SummaryRow>>

    @Query(
        """
        SELECT COUNT(*) AS journeys, COALESCE(SUM(distance_m), 0.0) AS distance_m,
            (SELECT COALESCE(SUM(p.listened_ms), 0) FROM playback_events p
                JOIN journeys k ON k.id = p.journey_id WHERE k.status = 'FINISHED' AND k.is_demo = 0) AS listened_ms
        FROM journeys WHERE status = 'FINISHED' AND is_demo = 0
        """,
    )
    fun observeTotals(): Flow<TotalsRow>

    @Query("SELECT id FROM journeys WHERE status = 'FINISHED' ORDER BY started_at_ms")
    suspend fun finishedIds(): List<String>

    @Query("UPDATE journeys SET travel_type = :type WHERE id = :id")
    suspend fun setTravelType(id: String, type: String?)

    @Query("SELECT * FROM weather_samples WHERE journey_id = :journeyId ORDER BY time_ms")
    fun observeWeather(journeyId: String): Flow<List<WeatherSampleEntity>>

    @Query("SELECT * FROM weather_samples WHERE journey_id = :journeyId ORDER BY time_ms")
    suspend fun weather(journeyId: String): List<WeatherSampleEntity>

    @Query("DELETE FROM weather_samples WHERE journey_id = :journeyId")
    suspend fun deleteWeather(journeyId: String)

    @Insert
    suspend fun insertWeather(samples: List<WeatherSampleEntity>)

    /** The journey may have been deleted while its weather was on the way. */
    @Transaction
    suspend fun replaceWeather(journeyId: String, samples: List<WeatherSampleEntity>) {
        if (get(journeyId) == null) return
        deleteWeather(journeyId)
        insertWeather(samples)
    }

    @Query("UPDATE journeys SET title = :title WHERE id = :id")
    suspend fun rename(id: String, title: String?)

    @Query("UPDATE journeys SET status = 'PAUSED', paused_at_ms = :nowMs, last_alive_ms = :nowMs WHERE id = :id AND status = 'RECORDING'")
    suspend fun pause(id: String, nowMs: Long)

    @Query("UPDATE journeys SET status = 'INTERRUPTED', paused_at_ms = last_alive_ms WHERE id = :id AND status = 'RECORDING'")
    suspend fun interrupt(id: String)

    @Query(
        """
        UPDATE journeys SET status = 'RECORDING', segment = segment + 1, last_alive_ms = :nowMs,
            paused_ms = paused_ms + MAX(0, :nowMs - COALESCE(paused_at_ms, :nowMs)), paused_at_ms = NULL
        WHERE id = :id AND status IN ('PAUSED', 'INTERRUPTED')
        """,
    )
    suspend fun resume(id: String, nowMs: Long)

    @Query(
        """
        UPDATE journeys SET status = 'FINISHED', ended_at_ms = :endMs, last_alive_ms = :endMs,
            paused_ms = paused_ms + MAX(0, :endMs - COALESCE(paused_at_ms, :endMs)), paused_at_ms = NULL
        WHERE id = :id AND status != 'FINISHED'
        """,
    )
    suspend fun finish(id: String, endMs: Long)

    @Query("UPDATE journeys SET preview_route = :preview WHERE id = :id")
    suspend fun setPreview(id: String, preview: String)

    @Query("UPDATE journeys SET segment = segment + 1 WHERE id = :id")
    suspend fun incrementSegment(id: String)

    @Transaction
    suspend fun raiseSegment(id: String): Int {
        incrementSegment(id)
        return get(id)?.segment ?: 0
    }

    @Query("UPDATE journeys SET last_alive_ms = :nowMs WHERE id = :id AND status = 'RECORDING'")
    suspend fun touch(id: String, nowMs: Long)

    @Query("UPDATE journeys SET distance_m = distance_m + :addedM, last_alive_ms = MAX(last_alive_ms, :timeMs) WHERE id = :id")
    suspend fun addDistance(id: String, addedM: Double, timeMs: Long)

    @Insert
    suspend fun insertPoint(point: LocationPointEntity)

    @Insert
    suspend fun insertPoints(points: List<LocationPointEntity>)

    /** The point and the running total change together or not at all. */
    @Transaction
    suspend fun recordPoint(point: LocationPointEntity, addedM: Double) {
        insertPoint(point)
        addDistance(point.journeyId, addedM, point.timeMs)
    }

    @Query("SELECT * FROM location_points WHERE journey_id = :journeyId ORDER BY time_ms, id")
    suspend fun points(journeyId: String): List<LocationPointEntity>

    @Query("SELECT * FROM location_points WHERE journey_id = :journeyId AND time_ms >= :sinceMs ORDER BY time_ms, id")
    suspend fun pointsSince(journeyId: String, sinceMs: Long): List<LocationPointEntity>

    @Query("SELECT * FROM location_points WHERE journey_id = :journeyId ORDER BY time_ms, id")
    fun observePoints(journeyId: String): Flow<List<LocationPointEntity>>

    @Query("DELETE FROM journeys WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM journeys")
    suspend fun deleteAll()
}

@Dao
interface MusicDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertTrack(track: TrackEntity)

    /** Fills gaps with what was learned later, and never replaces a known value with nothing. */
    @Query(
        """
        UPDATE tracks SET album = COALESCE(:album, album), duration_ms = COALESCE(:durationMs, duration_ms),
            external_id = COALESCE(:externalId, external_id), artwork_file = COALESCE(:artworkFile, artwork_file)
        WHERE id = :id
        """,
    )
    suspend fun fillTrack(id: String, album: String?, durationMs: Long?, externalId: String?, artworkFile: String?)

    @Transaction
    suspend fun saveTrack(track: TrackEntity) {
        insertTrack(track)
        fillTrack(track.id, track.album, track.durationMs, track.externalId, track.artworkFile)
    }

    @Query("UPDATE tracks SET artwork_file = :fileName WHERE id = :trackId")
    suspend fun setArtwork(trackId: String, fileName: String)

    @Insert
    suspend fun insertPlay(play: PlaybackEventEntity)

    @Transaction
    @Query("SELECT * FROM playback_events WHERE journey_id = :journeyId ORDER BY started_at_ms, id")
    fun observePlays(journeyId: String): Flow<List<PlayWithTrack>>

    @Transaction
    @Query("SELECT * FROM playback_events WHERE journey_id = :journeyId ORDER BY started_at_ms, id")
    suspend fun plays(journeyId: String): List<PlayWithTrack>

    @Transaction
    @Query("SELECT * FROM playback_events WHERE journey_id IN (:journeyIds) ORDER BY started_at_ms, id")
    suspend fun playsOf(journeyIds: List<String>): List<PlayWithTrack>

    @Transaction
    @Query(
        "SELECT * FROM playback_events WHERE journey_id = :journeyId AND source = 'MEDIA_SESSION' " +
            "ORDER BY started_at_ms DESC LIMIT 1",
    )
    suspend fun lastDetectedPlay(journeyId: String): PlayWithTrack?

    @Transaction
    @Query("SELECT * FROM playback_events WHERE journey_id = :journeyId AND latitude IS NULL ORDER BY started_at_ms")
    suspend fun playsWithoutLocation(journeyId: String): List<PlayWithTrack>

    @Query("UPDATE playback_events SET ended_at_ms = NULL, is_playing = 1 WHERE id = :id")
    suspend fun reopen(id: String)

    @Query("UPDATE playback_events SET listened_ms = :listenedMs, is_playing = :isPlaying WHERE id = :id")
    suspend fun update(id: String, listenedMs: Long, isPlaying: Boolean)

    @Query("UPDATE playback_events SET ended_at_ms = :endedAtMs, listened_ms = :listenedMs, is_playing = 0 WHERE id = :id")
    suspend fun end(id: String, endedAtMs: Long, listenedMs: Long)

    /** Closes a play left open by a crash, at the last moment recording is known to have worked. */
    @Query(
        """
        UPDATE playback_events SET is_playing = 0, ended_at_ms = MAX(started_at_ms,
            (SELECT last_alive_ms FROM journeys WHERE id = :journeyId))
        WHERE journey_id = :journeyId AND ended_at_ms IS NULL
        """,
    )
    suspend fun closeOpenPlays(journeyId: String)

    @Query(
        """
        UPDATE playback_events SET latitude = :latitude, longitude = :longitude,
            location_accuracy_m = :accuracyM, is_location_approximate = :isApproximate WHERE id = :id
        """,
    )
    suspend fun setLocation(id: String, latitude: Double, longitude: Double, accuracyM: Float?, isApproximate: Boolean)

    @Query("DELETE FROM playback_events WHERE id = :id")
    suspend fun deletePlay(id: String)

    @Query("DELETE FROM tracks WHERE id NOT IN (SELECT track_id FROM playback_events)")
    suspend fun deleteUnusedTracks()

    @Query("SELECT artwork_file FROM tracks WHERE artwork_file IS NOT NULL")
    suspend fun artworkFiles(): List<String>

    @Upsert
    suspend fun saveProvider(provider: MusicProviderEntity)

    @Query("SELECT * FROM music_providers")
    fun observeProviders(): Flow<List<MusicProviderEntity>>

    @Query("SELECT * FROM music_providers WHERE provider = :provider")
    suspend fun provider(provider: String): MusicProviderEntity?

    @Query("DELETE FROM music_providers")
    suspend fun deleteProviders()
}
