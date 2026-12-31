package com.routune.app.data.lyrics

import com.routune.app.data.net.HttpStatusException
import com.routune.app.data.net.HttpText
import com.routune.app.di.IoDispatcher
import com.routune.app.music.Lyrics
import com.routune.app.music.LyricsAnswer
import com.routune.app.music.LyricsQuery
import com.routune.app.music.LyricsSource
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URLEncoder
import java.text.Normalizer
import java.util.Locale
import javax.inject.Inject
import kotlin.math.abs
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/**
 * Timed lyrics from LRCLIB.net, a free and open service that people fill together. It needs no key or account.
 *
 * It asks for the exact song first. Players and LRCLIB often write artists and film songs differently, so it then
 * searches, and takes only a result with the same title, a shared artist and the same length. No lyrics are better
 * than those of another song.
 *
 * Some entries hold the words of a different song. When there are several, the one most others agree with wins.
 */
class LrcLib @Inject constructor(
    private val http: HttpText,
    @param:IoDispatcher private val io: CoroutineDispatcher,
) : LyricsSource {
    override suspend fun find(query: LyricsQuery): LyricsAnswer = withContext(io) {
        try {
            val exact = getOrNull(exactAddress(query))?.let { json.decodeFromString<Record>(it) }
            if (exact?.instrumental == true) return@withContext LyricsAnswer.None
            val lyrics = exact?.lyrics() ?: getOrNull(searchAddress(query))
                ?.let { json.decodeFromString<List<Record>>(it) }.orEmpty()
                .filter { it.fits(query) }.let(::best)?.lyrics()
            if (lyrics == null) LyricsAnswer.None else LyricsAnswer.Found(lyrics)
        } catch (e: IOException) {
            LyricsAnswer.Failed
        } catch (e: SerializationException) {
            LyricsAnswer.Failed
        }
    }

    private fun getOrNull(address: String): String? = try {
        http.get(address)
    } catch (e: HttpStatusException) {
        if (e.code == HttpURLConnection.HTTP_NOT_FOUND) null else throw e
    }

    @Serializable
    internal class Record(
        val trackName: String? = null,
        val artistName: String? = null,
        val duration: Double? = null,
        val instrumental: Boolean = false,
        val hasWordSync: Boolean = false,
        val syncedLyrics: String? = null,
        val lyricsfile: String? = null,
    ) {
        val lengthMs: Long get() = ((duration ?: 0.0) * 1_000).toLong()

        fun lyrics(): Lyrics? = lyricsfile?.let(::readLyricsFile) ?: syncedLyrics?.let(::readLrc)

        fun fits(query: LyricsQuery): Boolean =
            abs(lengthMs - query.durationMs) <= SAME_LENGTH_MS &&
                plain(simpleTitle(trackName.orEmpty())) == plain(simpleTitle(query.title)) &&
                artists(artistName.orEmpty()).any { it in artists(query.artist) }
    }

    internal companion object {
        private const val BASE = "https://lrclib.net/api"

        /** LRCLIB's own limit for the same recording. */
        private const val SAME_LENGTH_MS = 2_000L
        private const val SAME_START_MS = 1_500L
        private val json = Json { ignoreUnknownKeys = true }

        /** What stores add to a title. "Live" or "Remix" stay: those are other recordings, with other times. */
        private val additions = Regex(
            """\s*[(\[](?:from|feat\.?|ft\.?|featuring|with|official|lyric|lyrical|audio|video|full song)\b[^)\]]*[)\]]|\s+-\s+from\s.*$""",
            RegexOption.IGNORE_CASE,
        )
        private val between = Regex("""\s*(?:[,;/&•·|]|\bfeat\.?|\bft\.?|\bfeaturing\b|\band\b|\bx\b)\s*""", RegexOption.IGNORE_CASE)

        private fun best(records: List<Record>): Record? {
            val starts = records.mapNotNull { record -> record.syncedLyrics?.let(::readLrc)?.let { record to it.lines.first().startMs } }
            return starts.minWithOrNull(
                compareBy(
                    { (_, start) -> -starts.count { abs(it.second - start) <= SAME_START_MS } },
                    { (record, _) -> !record.hasWordSync },
                ),
            )?.first
        }

        fun exactAddress(query: LyricsQuery): String =
            "$BASE/get?track_name=${encoded(query.title)}&artist_name=${encoded(query.artist)}" +
                query.album?.let { "&album_name=${encoded(it)}" }.orEmpty() +
                "&duration=${(query.durationMs + 500) / 1_000}"

        fun searchAddress(query: LyricsQuery): String =
            "$BASE/search?track_name=${encoded(simpleTitle(query.title))}" +
                "&artist_name=${encoded(query.artist.split(between).first { it.isNotBlank() }.removeSuffix(TOPIC))}"

        fun simpleTitle(title: String): String = title.replace(additions, "").trim().ifEmpty { title.trim() }

        private fun artists(names: String): Set<String> =
            names.split(between).map { plain(it.removeSuffix(TOPIC)) }.filter { it.isNotEmpty() }.toSet()

        /** Only letters, vowel signs and digits, without accents on Latin letters. */
        private fun plain(text: String): String =
            Normalizer.normalize(text, Normalizer.Form.NFKD).lowercase(Locale.ROOT)
                .replace(Regex("""[\u0300-\u036f]|[^\p{L}\p{M}\p{N}]"""), "")

        private fun encoded(text: String): String = URLEncoder.encode(text, "UTF-8")

        /** YouTube's name for channels it makes itself. */
        private const val TOPIC = " - Topic"
    }
}
