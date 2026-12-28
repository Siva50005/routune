package com.routune.app.domain.model

enum class ThemeMode { SYSTEM, DARK, LIGHT }

enum class MusicMode { AUTOMATIC, MANUAL_ONLY }

data class UserSettings(
    val onboardingDone: Boolean = false,
    val displayName: String = "",
    val theme: ThemeMode = ThemeMode.DARK,
    val samplingIntervalS: Int = DEFAULT_INTERVAL_S,
    val minMoveM: Int = DEFAULT_MIN_MOVE_M,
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
