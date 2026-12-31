package com.routune.app.data.lyrics

import java.net.URLEncoder
import java.text.Normalizer
import java.util.Locale

/**
 * Tells whether two names mean the same song, artist or film. Players and lyrics services often write them
 * differently, above all for Indian songs: one names the composer and the other the singer, or spells a Tamil name
 * its own way.
 */
internal object SongNames {
    /** What stores add to a title. "Live" or "Remix" stay: those are other recordings, with other times. */
    private val additions = Regex(
        """\s*[(\[](?:from|feat\.?|ft\.?|featuring|with|official|lyric|lyrical|audio|video|full song)\b[^)\]]*[)\]]|\s+-\s+from\s.*$""",
        RegexOption.IGNORE_CASE,
    )
    private val film = Regex("""(?:[(\[]|\s-\s)from\s+["“']?([^"”)\]]+)""", RegexOption.IGNORE_CASE)
    private val brackets = Regex("""\s*[(\[][^)\]]*[)\]]""")
    private val between = Regex("""\s*(?:[,;/&•·|]|\bfeat\.?|\bft\.?|\bfeaturing\b|\band\b|\bx\b)\s*""", RegexOption.IGNORE_CASE)

    /** YouTube's name for channels it makes itself. */
    private const val TOPIC = " - Topic"
    private const val SHORTEST_BEGINNING = 5
    private const val LONG_NAME = 10

    fun simpleTitle(title: String): String = title.replace(additions, "").trim().ifEmpty { title.trim() }

    fun firstArtist(names: String): String = names.split(between).first { it.isNotBlank() }.removeSuffix(TOPIC)

    fun isSameTitle(a: String, b: String): Boolean = plain(simpleTitle(a)) == plain(simpleTitle(b))

    /** One shared artist is enough. "S.P. Bala" is S.P. Balasubrahmanyam, and "Gowry Lekshmi" is Gowri Lekshmi. */
    fun shareArtist(a: String, b: String): Boolean = artists(a).any { one -> artists(b).any { isSameArtist(one, it) } }

    /** Whether both come from the same film or album. A single, named after its only song, says nothing. */
    fun shareAlbum(title: String, album: String?, otherTitle: String, otherAlbum: String?): Boolean {
        val song = plain(simpleTitle(title))
        val mine = albums(title, album) - song
        return albums(otherTitle, otherAlbum).any { it in mine }
    }

    fun encoded(text: String): String = URLEncoder.encode(text, "UTF-8")

    private fun albums(title: String, album: String?): Set<String> =
        setOfNotNull(album?.replace(brackets, ""), film.find(title)?.groupValues?.get(1)).map(::plain).filter { it.isNotEmpty() }.toSet()

    private fun artists(names: String): Set<String> =
        names.split(between).map { plain(it.removeSuffix(TOPIC)) }.filter { it.isNotEmpty() }.toSet()

    private fun isSameArtist(a: String, b: String): Boolean {
        val (short, long) = if (a.length <= b.length) a to b else b to a
        if (short.length < SHORTEST_BEGINNING) return a == b
        // The same letters in another order: "K.S. Harisankar" and "Harisankar KS".
        if (short.length >= LONG_NAME && short.toList().sorted() == long.toList().sorted()) return true
        return long.startsWith(short) || changes(short, long) <= if (short.length >= LONG_NAME) 2 else 1
    }

    /** How many letters have to be added, removed or replaced to get from one to the other. */
    private fun changes(a: String, b: String): Int {
        var row = IntArray(b.length + 1) { it }
        a.forEachIndexed { i, letter ->
            val next = IntArray(b.length + 1)
            next[0] = i + 1
            for (j in b.indices) next[j + 1] = minOf(next[j] + 1, row[j + 1] + 1, row[j] + if (letter == b[j]) 0 else 1)
            row = next
        }
        return row.last()
    }

    /** Only letters, vowel signs and digits, without accents on Latin letters. */
    private fun plain(text: String): String =
        Normalizer.normalize(text, Normalizer.Form.NFKD).lowercase(Locale.ROOT)
            .replace(Regex("""[\u0300-\u036f]|[^\p{L}\p{M}\p{N}]"""), "")
}
