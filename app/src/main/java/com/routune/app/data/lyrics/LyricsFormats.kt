package com.routune.app.data.lyrics

import com.routune.app.music.LyricLine
import com.routune.app.music.LyricWord
import com.routune.app.music.Lyrics
import java.io.StringReader
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.math.roundToLong
import org.snakeyaml.engine.v2.api.Load
import org.snakeyaml.engine.v2.api.LoadSettings
import org.snakeyaml.engine.v2.exceptions.YamlEngineException
import org.w3c.dom.Element
import org.xml.sax.InputSource
import org.xml.sax.SAXException

private class RawLine(val text: String, val startMs: Long, val endMs: Long?, val words: List<LyricWord>)

/** LRCLIB's own format: YAML, with the time of each word for some songs. Null when it holds no timed lines. */
internal fun readLyricsFile(text: String): Lyrics? {
    val root = try {
        Load(LoadSettings.builder().build()).loadFromString(text)
    } catch (e: YamlEngineException) {
        return null
    }
    val lines = (root as? Map<*, *>)?.get("lines") as? List<*> ?: return null
    return tidy(
        lines.mapNotNull { item ->
            val line = item as? Map<*, *> ?: return@mapNotNull null
            val start = line.ms("start_ms") ?: return@mapNotNull null
            val end = line.ms("end_ms")
            val words = words(line["words"] as? List<*> ?: emptyList<Any>(), start, end)
            val whole = words.joinToString("") { it.text }.ifEmpty { line["text"]?.toString().orEmpty() }
            RawLine(whole, start, end, words)
        },
    )
}

private fun words(items: List<*>, lineStart: Long, lineEnd: Long?): List<LyricWord> {
    val raw = items.map { it as? Map<*, *> ?: return emptyList() }
    val words = raw.mapIndexed { i, word ->
        val start = word.ms("start_ms") ?: return emptyList()
        val next = raw.getOrNull(i + 1)?.ms("start_ms")
        val end = word.ms("end_ms") ?: next ?: lineEnd ?: (start + LAST_WORD_MS)
        LyricWord(word["text"]?.toString().orEmpty(), start, maxOf(start, end))
    }
    // Times that run backwards can't be followed. The line on its own still can.
    val isInOrder = words.zipWithNext().all { (a, b) -> a.startMs <= b.startMs } && words.firstOrNull()?.let { it.startMs >= lineStart } ?: true
    return if (isInOrder) words else emptyList()
}

private fun Map<*, *>.ms(key: String): Long? = (this[key] as? Number)?.toLong()?.takeIf { it >= 0 }

/**
 * TTML, an XML format with the time of each word. Null when it holds no timed lines. Only the main voice is read: a
 * second one, a translation or a transcription at the same time would not fit in one line.
 */
internal fun readTtml(text: String): Lyrics? {
    // Lyrics never need one, and it can make a small file fill the memory.
    if ("<!DOCTYPE" in text) return null
    val document = try {
        DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }.newDocumentBuilder()
            .apply { setErrorHandler(null) }.parse(InputSource(StringReader(text)))
    } catch (e: SAXException) {
        return null
    }
    val body = document.getElementsByTagNameNS("*", "body").item(0) as? Element ?: return null
    val lines = body.getElementsByTagNameNS("*", "p")
    return tidy(
        (0 until lines.length).mapNotNull { i ->
            val line = lines.item(i) as Element
            val start = line.time("begin") ?: return@mapNotNull null
            val end = line.time("end")
            val words = mutableListOf<LyricWord>()
            var whole = ""
            var isTimed = true
            line.children().forEach { part ->
                val from = (part as? Element)?.time("begin")
                when {
                    part is Element && part.role().startsWith("x-") -> Unit
                    from != null -> {
                        val word = part.textContent.replace(spaces, " ")
                        words += LyricWord(word, from, maxOf(from, part.time("end") ?: (from + LAST_WORD_MS)))
                        whole += word
                    }
                    else -> {
                        val rest = part.textContent.replace(spaces, " ")
                        val last = words.lastOrNull()
                        if (last != null) {
                            words[words.lastIndex] = last.copy(text = last.text + rest)
                            whole += rest
                        } else if (rest.isNotBlank()) {
                            isTimed = false
                            whole += rest
                        }
                    }
                }
            }
            val isInOrder = words.zipWithNext().all { (a, b) -> a.startMs <= b.startMs }
            RawLine(whole, start, end, if (isTimed && isInOrder) words else emptyList())
        },
    )
}

private fun Element.children() = (0 until childNodes.length).map(childNodes::item)

private fun Element.role(): String = getAttributeNS("http://www.w3.org/ns/ttml#metadata", "role")

/** "3:21.573", "1:02:03.5", "8.835" or "8.835s". */
private fun Element.time(name: String): Long? {
    val parts = getAttribute(name).removeSuffix("s").split(":").map { it.toDoubleOrNull()?.takeIf { part -> part >= 0 } ?: return null }
    return (parts.fold(0.0) { sum, part -> sum * 60 + part } * 1_000).roundToLong()
}

private val spaces = Regex("""\s+""")
private val stamp = Regex("""\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?]""")
private val wordStamp = Regex("""<\d{1,3}:\d{1,2}(?:[.:]\d{1,3})?>""")

/** The common LRC format: "[01:23.45] text", sometimes with several times for a line that repeats. */
internal fun readLrc(text: String): Lyrics? = tidy(
    text.lines().flatMap { line ->
        val times = stamp.findAll(line).toList()
        val words = line.replace(stamp, "").replace(wordStamp, "")
        times.map {
            val (minutes, seconds, fraction) = it.destructured
            RawLine(words, minutes.toLong() * 60_000 + seconds.toLong() * 1_000 + fraction.padEnd(3, '0').toLong(), null, emptyList())
        }
    },
)

/** Puts lines in order, and lets each end where the next begins. An empty line only ends the one before it. */
private fun tidy(raw: List<RawLine>): Lyrics? {
    val inOrder = raw.sortedBy { it.startMs }
    val lines = inOrder.mapIndexedNotNull { i, line ->
        val text = line.text.trim()
        if (text.none { it.isLetterOrDigit() }) return@mapIndexedNotNull null
        val next = inOrder.getOrNull(i + 1)?.startMs ?: Long.MAX_VALUE
        val end = minOf(line.endMs ?: Long.MAX_VALUE, next).takeIf { it != Long.MAX_VALUE } ?: (line.startMs + LAST_LINE_MS)
        // Letters are counted from the start of the line, so spaces there would shift every word.
        val words = if (line.text.first().isWhitespace()) emptyList() else line.words
        LyricLine(text, line.startMs, maxOf(end, line.startMs + 1), words)
    }
    return if (lines.isEmpty()) null else Lyrics(lines)
}

private const val LAST_WORD_MS = 800L
private const val LAST_LINE_MS = 6_000L
