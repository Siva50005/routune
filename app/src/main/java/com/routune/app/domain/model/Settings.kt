package com.routune.app.domain.model

enum class ThemeMode { SYSTEM, DARK, LIGHT }

/** Fewer position checks. AUTO begins once a journey has been recorded for an hour. */
enum class BatterySaver { OFF, AUTO, ON }

/** What the colours along the route stand for. */
enum class RouteColour { PLAIN, SPEED, SONG, ARTIST }

enum class MusicMode { AUTOMATIC, MANUAL_ONLY }

data class UserSettings(
    val onboardingDone: Boolean = false,
    val displayName: String = "",
    val theme: ThemeMode = ThemeMode.DARK,
    val samplingIntervalS: Int = DEFAULT_INTERVAL_S,
    val minMoveM: Int = DEFAULT_MIN_MOVE_M,
    val batterySaver: BatterySaver = BatterySaver.OFF,
    /** The last choice, offered again for the next journey. */
    val travelType: TravelType? = null,
    val routeColour: RouteColour = RouteColour.PLAIN,
    /** Off until the user turns it on, because it sends a rough position to a weather service. */
    val weatherEnabled: Boolean = false,
    /** Off until the user turns it on, because it sends the title, artist, album and length of songs to LRCLIB. */
    val lyricsEnabled: Boolean = false,
    val musicMode: MusicMode = MusicMode.AUTOMATIC,
    /** Wins when two players are playing at once. */
    val preferredProvider: ProviderId? = null,
    /** The user connected Spotify's live controls and hasn't disconnected them. */
    val spotifyLiveEnabled: Boolean = false,
    /** Remembered so that a refused permission isn't asked for again and again. */
    val locationAsked: Boolean = false,
    val notificationsAsked: Boolean = false,
) {
    companion object {
        const val DEFAULT_INTERVAL_S = 5
        const val DEFAULT_MIN_MOVE_M = 8
        val INTERVAL_RANGE_S = 2..15
        val MIN_MOVE_RANGE_M = 5..30
    }
}
