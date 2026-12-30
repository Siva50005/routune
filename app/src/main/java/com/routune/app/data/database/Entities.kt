package com.routune.app.data.database

import androidx.room3.ColumnInfo
import androidx.room3.Embedded
import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.Index
import androidx.room3.PrimaryKey
import androidx.room3.Relation

/** Enums are stored as text, times as UTC milliseconds, and anything unknown as NULL. */
@Entity(tableName = "journeys", indices = [Index("status"), Index("started_at_ms")])
data class JourneyEntity(
    @PrimaryKey val id: String,
    val title: String?,
    @ColumnInfo(name = "started_at_ms") val startedAtMs: Long,
    @ColumnInfo(name = "ended_at_ms") val endedAtMs: Long?,
    @ColumnInfo(name = "zone_id") val zoneId: String,
    /** Running total, changed in the same transaction as the point that adds to it. */
    @ColumnInfo(name = "distance_m") val distanceM: Double,
    val status: String,
    @ColumnInfo(name = "paused_ms") val pausedMs: Long,
    @ColumnInfo(name = "paused_at_ms") val pausedAtMs: Long?,
    @ColumnInfo(name = "last_alive_ms") val lastAliveMs: Long,
    val segment: Int,
    @ColumnInfo(name = "is_demo") val isDemo: Boolean,
    /** A few dozen encoded points for the thumbnail, so a list never loads whole routes. Written on finish. */
    @ColumnInfo(name = "preview_route") val previewRoute: String? = null,
    @ColumnInfo(name = "travel_type") val travelType: String? = null,
)

/** The weather at a few moments of a journey. */
@Entity(
    tableName = "weather_samples",
    primaryKeys = ["journey_id", "time_ms"],
    foreignKeys = [
        ForeignKey(
            entity = JourneyEntity::class,
            parentColumns = ["id"],
            childColumns = ["journey_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class WeatherSampleEntity(
    @ColumnInfo(name = "journey_id") val journeyId: String,
    @ColumnInfo(name = "time_ms") val timeMs: Long,
    @ColumnInfo(name = "temperature_c") val temperatureC: Double,
    val condition: String?,
    @ColumnInfo(name = "is_day") val isDay: Boolean,
    @ColumnInfo(name = "precipitation_mm") val precipitationMm: Double?,
    @ColumnInfo(name = "wind_kmh") val windKmh: Double?,
)

@Entity(
    tableName = "location_points",
    foreignKeys = [
        ForeignKey(
            entity = JourneyEntity::class,
            parentColumns = ["id"],
            childColumns = ["journey_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("journey_id", "time_ms")],
)
data class LocationPointEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "journey_id") val journeyId: String,
    val segment: Int,
    val latitude: Double,
    val longitude: Double,
    @ColumnInfo(name = "accuracy_m") val accuracyM: Float,
    @ColumnInfo(name = "time_ms") val timeMs: Long,
)

@Entity(tableName = "tracks")
data class TrackEntity(
    /** Derived from player, title and artist, so the same song is one row however often it plays. */
    @PrimaryKey val id: String,
    val provider: String,
    val title: String,
    val artist: String?,
    val album: String?,
    @ColumnInfo(name = "duration_ms") val durationMs: Long?,
    @ColumnInfo(name = "external_id") val externalId: String?,
    @ColumnInfo(name = "artwork_file") val artworkFile: String?,
)

@Entity(
    tableName = "playback_events",
    foreignKeys = [
        ForeignKey(
            entity = JourneyEntity::class,
            parentColumns = ["id"],
            childColumns = ["journey_id"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = TrackEntity::class,
            parentColumns = ["id"],
            childColumns = ["track_id"],
            onDelete = ForeignKey.RESTRICT,
        ),
    ],
    indices = [Index("journey_id", "started_at_ms"), Index("track_id")],
)
data class PlaybackEventEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "journey_id") val journeyId: String,
    @ColumnInfo(name = "track_id") val trackId: String,
    @ColumnInfo(name = "started_at_ms") val startedAtMs: Long,
    @ColumnInfo(name = "ended_at_ms") val endedAtMs: Long?,
    @ColumnInfo(name = "listened_ms") val listenedMs: Long,
    @ColumnInfo(name = "start_position_ms") val startPositionMs: Long?,
    @ColumnInfo(name = "is_playing") val isPlaying: Boolean,
    val latitude: Double?,
    val longitude: Double?,
    @ColumnInfo(name = "location_accuracy_m") val locationAccuracyM: Float?,
    @ColumnInfo(name = "is_location_approximate") val isLocationApproximate: Boolean,
    val source: String,
)

/** What each player has shown it can report. Drives the warnings on the connections screen. */
@Entity(tableName = "music_providers")
data class MusicProviderEntity(
    @PrimaryKey val provider: String,
    @ColumnInfo(name = "last_seen_ms") val lastSeenMs: Long,
    @ColumnInfo(name = "reports_title") val reportsTitle: Boolean,
    @ColumnInfo(name = "reports_artist") val reportsArtist: Boolean,
    @ColumnInfo(name = "reports_artwork") val reportsArtwork: Boolean,
    @ColumnInfo(name = "reports_duration") val reportsDuration: Boolean,
)

data class PlayWithTrack(
    @Embedded val play: PlaybackEventEntity,
    @Relation(parentColumns = ["track_id"], entityColumns = ["id"]) val track: TrackEntity,
)

data class SummaryRow(
    @Embedded val journey: JourneyEntity,
    @ColumnInfo(name = "song_count") val songCount: Int,
    @ColumnInfo(name = "listened_ms") val listenedMs: Long,
)

data class TotalsRow(
    val journeys: Int,
    @ColumnInfo(name = "distance_m") val distanceM: Double,
    @ColumnInfo(name = "listened_ms") val listenedMs: Long,
)
