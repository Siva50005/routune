package com.routune.app.domain.model

data class GeoPoint(val latitude: Double, val longitude: Double)

enum class JourneyStatus {
    RECORDING,
    PAUSED,

    /** Android stopped the recording. Waits for the user to resume or finish it. */
    INTERRUPTED,
    FINISHED,
    ;

    val isOpen get() = this != FINISHED
}

enum class TravelType { CAR, BIKE, WALK, TRAIN }

data class Journey(
    val id: String,
    /** Null until the user names it. */
    val title: String?,
    val startedAtMs: Long,
    val endedAtMs: Long?,
    /** Zone the journey was recorded in, so its times read the same after travelling. */
    val zoneId: String,
    val distanceM: Double,
    val status: JourneyStatus,
    /** Total of completed pauses and interruptions. Finishing closes an open one first. */
    val pausedMs: Long,
    /** When the current pause or interruption began. Null while recording. */
    val pausedAtMs: Long?,
    /** The last moment the recording is known to have been running. */
    val lastAliveMs: Long,
    /** Raised after each pause or gap. Points in different segments are never joined. */
    val segment: Int,
    val isDemo: Boolean,
    /** Null until the user says how they travelled. Never guessed. */
    val travelType: TravelType? = null,
) {
    /** Time spent recording, without pauses. */
    fun activeDurationMs(nowMs: Long): Long {
        val end = endedAtMs ?: pausedAtMs ?: nowMs
        return (end - startedAtMs - pausedMs).coerceAtLeast(0)
    }
}

data class RoutePoint(
    val segment: Int,
    val latitude: Double,
    val longitude: Double,
    val accuracyM: Float,
    val timeMs: Long,
) {
    val position get() = GeoPoint(latitude, longitude)
}

enum class ProviderId(val packageName: String?) {
    SPOTIFY("com.spotify.music"),
    YOUTUBE_MUSIC("com.google.android.apps.youtube.music"),

    /** Added by hand. */
    MANUAL(null),
    ;

    companion object {
        /** The players Routune can detect. */
        val detectable = listOf(SPOTIFY, YOUTUBE_MUSIC)

        fun ofPackage(packageName: String): ProviderId? = entries.firstOrNull { it.packageName == packageName }
    }
}

/** How Routune learned about a song. Decides what may be kept, so it is stored with every play. */
enum class PlaySource { MEDIA_SESSION, MANUAL, DEMO }

data class Track(
    val id: String,
    val provider: ProviderId,
    val title: String,
    /** Null when the player didn't say. Never guessed. */
    val artist: String?,
    val album: String?,
    val durationMs: Long?,
    val externalId: String?,
    /** File name inside the artwork folder. */
    val artworkFile: String?,
)

data class PlaybackEvent(
    val id: String,
    val journeyId: String,
    val track: Track,
    val startedAtMs: Long,
    /** Null while the song is still the current one. */
    val endedAtMs: Long?,
    /** Time actually observed playing. Not the length of the track. */
    val listenedMs: Long,
    /** Position inside the track when it was first seen. */
    val startPositionMs: Long?,
    val isPlaying: Boolean,
    val location: PlayLocation?,
    val source: PlaySource,
)

data class PlayLocation(
    val point: GeoPoint,
    val accuracyM: Float?,
    /** True when it is the nearest known point and not interpolated between two. */
    val isApproximate: Boolean,
)

data class JourneySummary(
    val journey: Journey,
    val songCount: Int,
    val listenedMs: Long,
    /** A few dozen points, enough for a thumbnail. */
    val preview: List<RoutePoint>,
)

data class JourneyDetails(
    val journey: Journey,
    val points: List<RoutePoint>,
    val plays: List<PlaybackEvent>,
    val weather: List<WeatherSample> = emptyList(),
)

/** The weather around the phone at one moment of a journey, as a weather service reported it for that area. */
data class WeatherSample(
    val timeMs: Long,
    val temperatureC: Double,
    /** Null when the service sent a code Routune doesn't know. */
    val condition: WeatherCondition?,
    val isDay: Boolean,
    val precipitationMm: Double?,
    val windKmh: Double?,
)

enum class WeatherCondition {
    CLEAR, PARTLY_CLOUDY, CLOUDY, FOG, RAIN, SNOW, THUNDERSTORM;

    companion object {
        /** From the WMO's code for present weather. */
        fun ofCode(code: Int): WeatherCondition? = when (code) {
            0, 1 -> CLEAR
            2 -> PARTLY_CLOUDY
            3 -> CLOUDY
            45, 48 -> FOG
            in 51..67, in 80..82 -> RAIN
            in 71..77, 85, 86 -> SNOW
            in 95..99 -> THUNDERSTORM
            else -> null
        }
    }
}

data class Totals(val journeys: Int, val distanceM: Double, val listenedMs: Long)

/** What one player has shown it can report, learned from real sessions. */
data class ProviderCapability(
    val provider: ProviderId,
    val lastSeenMs: Long,
    val reportsTitle: Boolean,
    val reportsArtist: Boolean,
    val reportsArtwork: Boolean,
    val reportsDuration: Boolean,
)
