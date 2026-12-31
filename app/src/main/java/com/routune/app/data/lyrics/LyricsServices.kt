package com.routune.app.data.lyrics

import com.routune.app.di.ApplicationScope
import com.routune.app.music.Lyrics
import com.routune.app.music.LyricsAnswer
import com.routune.app.music.LyricsQuery
import com.routune.app.music.LyricsSource
import javax.inject.Inject
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Asks LRCLIB, which knows by far the most songs, Indian ones included. Unison is asked only when LRCLIB doesn't know
 * the song, or doesn't know the time of each word.
 */
class LyricsServices(
    private val first: LyricsSource,
    private val second: LyricsSource,
    private val scope: CoroutineScope,
) : LyricsSource {
    @Inject constructor(lrcLib: LrcLib, unison: Unison, @ApplicationScope scope: CoroutineScope) :
        this(first = lrcLib, second = unison, scope = scope)

    override suspend fun find(query: LyricsQuery): LyricsAnswer {
        val known = first.find(query)
        val lyrics = (known as? LyricsAnswer.Found)?.lyrics
        if (lyrics != null && lyrics.hasWordTimes) return known
        val other = if (lyrics == null) {
            second.find(query)
        } else {
            // There is something to show already. It doesn't wait long for something better, even when a request hangs.
            withTimeoutOrNull(PATIENCE_MS) { scope.async { second.find(query) }.await() } ?: return known
        }
        return when (other) {
            is LyricsAnswer.Found -> if (lyrics == null || other.lyrics.hasWordTimes && other.lyrics.agreesWith(lyrics)) other else known
            LyricsAnswer.None -> known
            LyricsAnswer.Failed -> if (lyrics == null) LyricsAnswer.Failed else known
        }
    }

    /** Both services hold mistakes. When they start the song at different times, the bigger one is believed. */
    private fun Lyrics.agreesWith(other: Lyrics): Boolean = abs(lines.first().startMs - other.lines.first().startMs) <= SAME_START_MS

    private companion object {
        const val PATIENCE_MS = 4_000L
        const val SAME_START_MS = 1_500L
    }
}
