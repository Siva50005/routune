package com.routune.app.music

/** One line of a song. [words] is empty when only the time of the line is known. */
data class LyricLine(val text: String, val startMs: Long, val endMs: Long, val words: List<LyricWord> = emptyList()) {
    /** How many letters of [text] have been sung, with a fraction for the letter being sung now. */
    fun sungLetters(positionMs: Long): Float {
        if (words.isEmpty()) {
            // Without word times the flow is a guess. A short line before a long pause isn't stretched over the pause.
            val length = minOf(endMs - startMs, GUESS_BASE_MS + GUESS_PER_LETTER_MS * text.length).coerceAtLeast(1)
            return text.length * ((positionMs - startMs) / length.toFloat()).coerceIn(0f, 1f)
        }
        var before = 0
        words.forEach { word ->
            if (positionMs < word.endMs) {
                val length = (word.endMs - word.startMs).coerceAtLeast(1)
                return before + word.text.length * ((positionMs - word.startMs) / length.toFloat()).coerceIn(0f, 1f)
            }
            before += word.text.length
        }
        return text.length.toFloat()
    }

    private companion object {
        const val GUESS_BASE_MS = 500L
        const val GUESS_PER_LETTER_MS = 80L
    }
}

/** The spaces between words belong to the words, so that all words together are the line. */
data class LyricWord(val text: String, val startMs: Long, val endMs: Long)

/** The timed words of a song, in order. Kept in memory only: they are not Routune's to store or pass on. */
data class Lyrics(val lines: List<LyricLine>, val credit: LyricsCredit? = null) {
    /** Whether colour can follow the voice. Without word times its speed is a guess. */
    val hasWordTimes: Boolean get() = lines.any { it.words.isNotEmpty() }

    /** Before the first line and after the last one. */
    fun isOutside(positionMs: Long): Boolean =
        indexAt(positionMs) == null && (positionMs < lines.first().startMs || positionMs > lines.last().startMs)

    /** The line to show, or null before the first one and while only instruments play. */
    fun indexAt(positionMs: Long): Int? {
        val index = lines.indexOfLast { it.startMs <= positionMs + EARLY_MS }
        return index.takeIf { it >= 0 && positionMs < lines[it].endMs + LINGER_MS }
    }

    /** Whether more is to come. */
    fun isWaiting(positionMs: Long): Boolean = indexAt(positionMs) == null && positionMs < lines.last().startMs

    private companion object {
        /** A line has to be there before its first word, or the eye is always late. */
        const val EARLY_MS = 200L
        const val LINGER_MS = 2_000L
    }
}

/** Whom to thank for the lyrics, for a service that asks for it. */
data class LyricsCredit(val songUrl: String, val person: String?, val personUrl: String?)

/** All that is ever sent to find lyrics. Never a place or a time. */
data class LyricsQuery(val title: String, val artist: String, val album: String?, val durationMs: Long)

sealed interface LyricsAnswer {
    data class Found(val lyrics: Lyrics) : LyricsAnswer

    /** There are no timed lyrics for this song. Asking again won't help. */
    data object None : LyricsAnswer

    /** No connection, or a service that didn't answer. */
    data object Failed : LyricsAnswer
}

fun interface LyricsSource {
    suspend fun find(query: LyricsQuery): LyricsAnswer
}
