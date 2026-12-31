package com.routune.app.data.lyrics

import com.routune.app.data.net.HttpStatusException
import com.routune.app.data.net.HttpText
import com.routune.app.di.IoDispatcher
import com.routune.app.music.LyricsAnswer
import com.routune.app.music.LyricsCredit
import com.routune.app.music.LyricsQuery
import com.routune.app.music.LyricsSource
import java.io.IOException
import java.net.HttpURLConnection
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/**
 * Timed lyrics from Unison, which people fill together too. It has the time of each word for many English songs.
 *
 * It is free for projects that aren't sold. In return, its terms ask for a link to the song and to the person who
 * sent the lyrics in, next to them. That is [LyricsCredit].
 */
class Unison @Inject constructor(
    private val http: HttpText,
    @param:IoDispatcher private val io: CoroutineDispatcher,
) : LyricsSource {
    override suspend fun find(query: LyricsQuery): LyricsAnswer = withContext(io) {
        try {
            val entry = json.decodeFromString<Answer>(http.get(address(query))).data ?: return@withContext LyricsAnswer.None
            val isSame = SongNames.isSameTitle(entry.song.orEmpty(), query.title) && SongNames.shareArtist(entry.artist.orEmpty(), query.artist)
            val lyrics = if (!isSame) null else when (entry.format) {
                "ttml" -> readTtml(entry.lyrics.orEmpty())
                "lrc" -> readLrc(entry.lyrics.orEmpty())
                else -> null
            }
            if (lyrics == null) LyricsAnswer.None else LyricsAnswer.Found(lyrics.copy(credit = entry.credit()))
        } catch (e: HttpStatusException) {
            if (e.code == HttpURLConnection.HTTP_NOT_FOUND) LyricsAnswer.None else LyricsAnswer.Failed
        } catch (e: IOException) {
            LyricsAnswer.Failed
        } catch (e: SerializationException) {
            LyricsAnswer.Failed
        }
    }

    @Serializable
    private class Answer(val data: Entry? = null)

    @Serializable
    private class Entry(
        val videoId: String? = null,
        val song: String? = null,
        val artist: String? = null,
        val lyrics: String? = null,
        val format: String? = null,
        val submitter: Submitter? = null,
    ) {
        fun credit() = LyricsCredit(
            songUrl = videoId?.takeIf(id::matches)?.let { "$BASE/song/$it" } ?: BASE,
            person = submitter?.displayName?.takeIf { it.isNotBlank() },
            personUrl = submitter?.keyId?.takeIf(id::matches)?.let { "$BASE/curator/$it" },
        )
    }

    @Serializable
    private class Submitter(val keyId: String? = null, val displayName: String? = null)

    internal companion object {
        private const val BASE = "https://unison.betterlyrics.org"
        private val json = Json { ignoreUnknownKeys = true }

        /** What may become part of a link. */
        private val id = Regex("""[A-Za-z0-9_-]{1,100}""")

        /** With the length, Unison leaves out other recordings of the song. */
        fun address(query: LyricsQuery): String =
            "$BASE/lyrics?song=${SongNames.encoded(SongNames.simpleTitle(query.title))}" +
                "&artist=${SongNames.encoded(SongNames.firstArtist(query.artist))}&duration=${(query.durationMs + 500) / 1_000}"
    }
}
