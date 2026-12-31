package com.routune.app.music

import com.google.common.truth.Truth.assertThat
import com.routune.app.data.lyrics.LrcLib
import com.routune.app.data.lyrics.LyricsServices
import com.routune.app.data.lyrics.SongNames
import com.routune.app.data.lyrics.Unison
import com.routune.app.data.lyrics.readLrc
import com.routune.app.data.lyrics.readLyricsFile
import com.routune.app.data.lyrics.readTtml
import com.routune.app.data.net.HttpStatusException
import com.routune.app.data.net.HttpText
import com.routune.app.domain.model.MusicMode
import com.routune.app.domain.model.ProviderId
import com.routune.app.domain.model.UserSettings
import com.routune.app.testing.FakeMusicPermission
import com.routune.app.testing.FakePlayer
import com.routune.app.testing.FakeSettings
import com.routune.app.testing.FakeTime
import java.io.IOException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Test

/** The words here are made up. Real lyrics belong to their writers and don't go into this repository. */
class LyricsTest {
    private val lrc = "[ar:Someone]\n[00:10.50] A lamp by the river\n[00:14.00]\n[00:20.5] <00:20.50>We count <00:21.20>the boats\n[00:24.123][00:40.00] Again"
    private val withWords = """
        version: '1.0'
        metadata:
          title: Lamp
        lines:
        - text: 'A lamp: "lit"'
          start_ms: 1000
          end_ms: 3000
          words:
          - text: 'A '
            start_ms: 1000
          - text: 'lamp: '
            start_ms: 1400
          - text: '"lit"'
            start_ms: 2200
        - text: ''
          start_ms: 3000
          end_ms: 9000
        - text: Only a line
          start_ms: 9000
          end_ms: 12000
        plain: |
          A lamp: "lit"
    """.trimIndent()

    @Test
    fun `lrc lines get their times, and an empty line ends the one before it`() {
        val lines = checkNotNull(readLrc(lrc)).lines
        assertThat(lines.map { it.text }).containsExactly("A lamp by the river", "We count the boats", "Again", "Again").inOrder()
        assertThat(lines.map { it.startMs }).containsExactly(10_500L, 20_500L, 24_123L, 40_000L).inOrder()
        assertThat(lines[0].endMs).isEqualTo(14_000)
        assertThat(lines[2].endMs).isEqualTo(40_000)
    }

    @Test
    fun `text without times is not timed lyrics`() {
        assertThat(readLrc("A lamp by the river\nWe count the boats")).isNull()
        assertThat(readLyricsFile("version: '1.0'\nplain: |\n  A lamp")).isNull()
        assertThat(readLyricsFile("lines: [unclosed")).isNull()
        assertThat(readLyricsFile("lines:\n- text: no time")).isNull()
    }

    @Test
    fun `the times of words are read, with the end taken from the next word`() {
        val lines = checkNotNull(readLyricsFile(withWords)).lines
        assertThat(lines).hasSize(2)
        assertThat(lines[0].text).isEqualTo("A lamp: \"lit\"")
        assertThat(lines[0].words.map { it.endMs }).containsExactly(1_400L, 2_200L, 3_000L).inOrder()
        assertThat(lines[1].words).isEmpty()
    }

    @Test
    fun `words whose times run backwards leave only the line`() {
        val broken = withWords.replace("start_ms: 2200", "start_ms: 1100")
        assertThat(checkNotNull(readLyricsFile(broken)).lines[0].words).isEmpty()
    }

    @Test
    fun `colour flows with the words, and waits between them`() {
        val line = LyricLine("ab cd", 0, 4_000, listOf(LyricWord("ab ", 0, 1_000), LyricWord("cd", 2_000, 4_000)))
        assertThat(line.sungLetters(-50)).isEqualTo(0f)
        assertThat(line.sungLetters(500)).isEqualTo(1.5f)
        assertThat(line.sungLetters(1_500)).isEqualTo(3f)
        assertThat(line.sungLetters(3_000)).isEqualTo(4f)
        assertThat(line.sungLetters(9_000)).isEqualTo(5f)
    }

    @Test
    fun `a line without word times isn't stretched over a long pause`() {
        val line = LyricLine("0123456789", 0, 60_000)
        assertThat(line.sungLetters(650)).isEqualTo(5f)
        assertThat(line.sungLetters(1_300)).isEqualTo(10f)
    }

    @Test
    fun `nothing is shown before the first line or while only instruments play`() {
        val lyrics = checkNotNull(readLyricsFile(withWords))
        assertThat(lyrics.indexAt(0)).isNull()
        assertThat(lyrics.isWaiting(0)).isTrue()
        assertThat(lyrics.indexAt(1_500)).isEqualTo(0)
        assertThat(lyrics.indexAt(6_000)).isNull()
        assertThat(lyrics.indexAt(9_000)).isEqualTo(1)
        assertThat(lyrics.indexAt(60_000)).isNull()
        assertThat(lyrics.isWaiting(60_000)).isFalse()
    }

    // The service

    private val query = LyricsQuery("Lamp (From \"River\")", "Neon Orchard, Mira Vale", "River", 200_400)

    private fun record(title: String, artist: String, seconds: Int, text: String? = lrc, instrumental: Boolean = false, album: String = "") = buildJsonObject {
        put("trackName", title)
        put("artistName", artist)
        put("albumName", album)
        put("duration", seconds.toDouble())
        put("instrumental", instrumental)
        put("syncedLyrics", text)
        put("somethingNew", 1)
    }.toString()

    private suspend fun TestScope.ask(http: HttpText) = LrcLib(http, StandardTestDispatcher(testScheduler)).find(query)

    @Test
    fun `the address holds what names the song, and nothing else`() {
        assertThat(LrcLib.exactAddress(query)).isEqualTo(
            "https://lrclib.net/api/get?track_name=Lamp+%28From+%22River%22%29&artist_name=Neon+Orchard%2C+Mira+Vale" +
                "&album_name=River&duration=200",
        )
        assertThat(LrcLib.searchAddress(query)).isEqualTo("https://lrclib.net/api/search?track_name=Lamp&artist_name=Neon+Orchard")
    }

    @Test
    fun `what stores add to titles is left out, but not what makes it another recording`() {
        assertThat(SongNames.simpleTitle("Lamp (feat. Halden) [Official Video]")).isEqualTo("Lamp")
        assertThat(SongNames.simpleTitle("Lamp - From \"River\"")).isEqualTo("Lamp")
        assertThat(SongNames.simpleTitle("Lamp (Live)")).isEqualTo("Lamp (Live)")
        assertThat(SongNames.simpleTitle("(From Here)")).isEqualTo("(From Here)")
    }

    @Test
    fun `an unknown spelling is searched for, and only the same song is taken`() = runTest {
        val others = listOf(
            record("Lamp", "Mira Vale", 260), record("Lamps", "Mira Vale", 200),
            record("Lamp", "Somebody Else", 200), record("Lamp", "mira valé & Others", 201, "[00:01.00] Right one"),
        )
        val answer = ask { url -> if ("/get?" in url) throw HttpStatusException(404) else others.toString() }
        assertThat((answer as LyricsAnswer.Found).lyrics.lines.single().text).isEqualTo("Right one")
        assertThat(ask { if ("/get?" in it) throw HttpStatusException(404) else others.take(3).toString() }).isEqualTo(LyricsAnswer.None)
    }

    @Test
    fun `an entry with the words of another song is outvoted`() = runTest {
        val entries = listOf(
            record("Lamp", "Mira Vale", 200, "[00:19.30] Wrong song"),
            record("Lamp", "Mira Vale", 200, "[00:12.41] Right one"),
            record("Lamp", "Neon Orchard", 201, "[00:12.48] Right one"),
        )
        val answer = ask { if ("/get?" in it) throw HttpStatusException(404) else entries.toString() }
        assertThat((answer as LyricsAnswer.Found).lyrics.lines.single().text).isEqualTo("Right one")
    }

    @Test
    fun `no connection is different from no lyrics`() = runTest {
        assertThat(ask { throw IOException("offline") }).isEqualTo(LyricsAnswer.Failed)
        assertThat(ask { throw HttpStatusException(503) }).isEqualTo(LyricsAnswer.Failed)
        assertThat(ask { "<html>" }).isEqualTo(LyricsAnswer.Failed)
        assertThat(ask { record("Lamp", "Mira Vale", 200, null, instrumental = true) }).isEqualTo(LyricsAnswer.None)
    }

    @Test
    fun `an artist spelled another way, or only the same film, is still the same song`() = runTest {
        assertThat(SongNames.shareArtist("S.P. Balasubrahmanyam", "S.P. Bala & Sujatha")).isTrue()
        assertThat(SongNames.shareArtist("Gowri Lekshmi", "Gowry Lekshmi")).isTrue()
        assertThat(SongNames.shareArtist("K. S. Harisankar", "Harisankar KS & Shreya Ghoshal")).isTrue()
        assertThat(SongNames.shareArtist("Dhanush", "Dhee")).isFalse()
        assertThat(SongNames.shareArtist("King", "Kinga")).isFalse()
        assertThat(SongNames.shareAlbum("Lamp (From \"River\")", null, "Lamp", "River (Original Motion Picture Soundtrack)")).isTrue()
        assertThat(SongNames.shareAlbum("Lamp", "Lamp", "Lamp", "Lamp")).isFalse()

        // LRCLIB finds nothing for this artist, but knows the title from the same film with its composer.
        val answer = ask { url ->
            when {
                "/get?" in url -> throw HttpStatusException(404)
                "artist_name" in url -> "[]"
                else -> listOf(record("Lamp", "Composer", 200, album = "Other"), record("Lamp", "Composer", 201, "[00:01.00] Right one", album = "River")).toString()
            }
        }
        assertThat((answer as LyricsAnswer.Found).lyrics.lines.single().text).isEqualTo("Right one")
    }

    // The second service

    private val ttml = """
        <tt xmlns="http://www.w3.org/ns/ttml" xmlns:ttm="http://www.w3.org/ns/ttml#metadata"><head><metadata><ttm:title>Lamp</ttm:title></metadata></head>
        <body dur="3:20.000"><div>
          <p begin="0:10.500" end="0:12.000"><span begin="0:10.500" end="0:10.900">A</span> <span begin="0:10.900" end="0:11.300">lan</span><span begin="0:11.300" end="0:12.000">tern</span><span ttm:role="x-bg"><span begin="0:11.500" end="0:12.000">(ooh)</span></span></p>
          <p begin="00:20.000" end="1:02.5">Rain &amp; boats</p>
          <p>No time</p>
        </div></body></tt>
    """.trimIndent()

    private fun entry(title: String = "Lamp", format: String = "ttml", lyrics: String = ttml, video: String = "abc_-1") = buildJsonObject {
        put("success", true)
        put("data", buildJsonObject {
            put("videoId", video)
            put("song", title)
            put("artist", "Mira Vale, Neon Orchard")
            put("lyrics", lyrics)
            put("format", format)
            put("submitter", buildJsonObject { put("keyId", "a1b2"); put("displayName", "Halden") })
        })
    }.toString()

    private suspend fun TestScope.askUnison(http: HttpText) = Unison(http, StandardTestDispatcher(testScheduler)).find(query)

    @Test
    fun `ttml gives the main voice, with its words`() {
        val lines = checkNotNull(readTtml(ttml)).lines
        assertThat(lines.map { it.text }).containsExactly("A lantern", "Rain & boats").inOrder()
        assertThat(lines[0].words.map { it.text }).containsExactly("A ", "lan", "tern").inOrder()
        assertThat(lines[0].words.map { it.startMs }).containsExactly(10_500L, 10_900L, 11_300L).inOrder()
        assertThat(lines[1].endMs).isEqualTo(62_500)
        assertThat(lines[1].words).isEmpty()
        assertThat(readTtml("<tt><body>")).isNull()
        assertThat(readTtml("<!DOCTYPE tt [<!ENTITY a \"b\">]>$ttml")).isNull()
    }

    @Test
    fun `unison gets what names the song, and its people get their credit`() = runTest {
        var address = ""
        val found = askUnison { address = it; entry() } as LyricsAnswer.Found
        assertThat(address).isEqualTo("https://unison.betterlyrics.org/lyrics?song=Lamp&artist=Neon+Orchard&duration=200")
        assertThat(found.lyrics.credit).isEqualTo(
            LyricsCredit("https://unison.betterlyrics.org/song/abc_-1", "Halden", "https://unison.betterlyrics.org/curator/a1b2"),
        )
        assertThat((askUnison { entry(video = "../x?y") } as LyricsAnswer.Found).lyrics.credit?.songUrl).isEqualTo("https://unison.betterlyrics.org")
        assertThat(askUnison { entry(title = "Tide") }).isEqualTo(LyricsAnswer.None)
        assertThat(askUnison { entry(format = "plain", lyrics = "A lantern") }).isEqualTo(LyricsAnswer.None)
        assertThat(askUnison { throw HttpStatusException(404) }).isEqualTo(LyricsAnswer.None)
        assertThat(askUnison { throw HttpStatusException(503) }).isEqualTo(LyricsAnswer.Failed)
    }

    @Test
    fun `the second service is asked only when it can add something`() = runTest {
        fun lines(startMs: Long, words: Boolean) = LyricsAnswer.Found(
            Lyrics(listOf(LyricLine("Line", startMs, startMs + 900, if (words) listOf(LyricWord("Line", startMs, startMs + 900)) else emptyList()))),
        )
        suspend fun both(first: LyricsAnswer, second: LyricsAnswer?) =
            LyricsServices({ first }, { second ?: error("not needed") }, backgroundScope).find(query)
        val plain = lines(5_000, words = false)
        assertThat(both(lines(5_000, words = true), null)).isEqualTo(lines(5_000, words = true))
        assertThat(both(plain, lines(5_400, words = true))).isEqualTo(lines(5_400, words = true))
        // Another recording, or the wrong words.
        assertThat(both(plain, lines(9_000, words = true))).isEqualTo(plain)
        assertThat(both(plain, LyricsAnswer.Failed)).isEqualTo(plain)
        assertThat(both(LyricsAnswer.None, plain)).isEqualTo(plain)
        assertThat(both(LyricsAnswer.Failed, LyricsAnswer.None)).isEqualTo(LyricsAnswer.Failed)
        assertThat(both(LyricsAnswer.None, LyricsAnswer.Failed)).isEqualTo(LyricsAnswer.Failed)
        val hangs = LyricsServices({ plain }, { awaitCancellation() }, backgroundScope)
        assertThat(hangs.find(query)).isEqualTo(plain)
    }

    // Following the player

    private val found = LyricsAnswer.Found(Lyrics(listOf(LyricLine("Line", 0, 1_000))))

    private inner class Stage(private val scope: TestScope, settings: UserSettings = UserSettings(lyricsEnabled = true)) {
        val time = FakeTime(scope.testScheduler)
        val player = FakePlayer(ProviderId.SPOTIFY, time)
        val settings = FakeSettings(settings)
        val access = FakeMusicPermission()
        val asked = mutableListOf<LyricsQuery>()
        var answer: LyricsAnswer = found
        var breaks = false
        var now: NowLyrics? = null
        val live = LiveLyrics(
            MusicSessionManager(setOf(player), time), { asked += it; if (breaks) error("odd answer") else answer }, this.settings, access,
        )

        fun watch() = scope.backgroundScope.launch { live.follow().collect { now = it } }.also { scope.runCurrent() }

        fun pass(ms: Long) {
            scope.advanceTimeBy(ms)
            scope.runCurrent()
        }
    }

    @Test
    fun `nothing is asked while lyrics are off, music is by hand or access is missing`() = runTest {
        assertThat(UserSettings().lyricsEnabled).isFalse()
        listOf(UserSettings(), UserSettings(lyricsEnabled = true, musicMode = MusicMode.MANUAL_ONLY)).forEach { settings ->
            val stage = Stage(this, settings)
            stage.watch()
            stage.player.play("Lamp", positionMs = 0)
            stage.pass(10_000)
            assertThat(stage.asked).isEmpty()
        }
        val stage = Stage(this)
        stage.access.granted.value = false
        stage.watch()
        stage.player.play("Lamp", positionMs = 0)
        stage.pass(10_000)
        assertThat(stage.asked).isEmpty()

        stage.access.granted.value = true
        stage.pass(10_000)
        assertThat(stage.asked).hasSize(1)
        stage.settings.update { it.copy(lyricsEnabled = false) }
        stage.pass(1)
        assertThat(stage.now).isNull()
    }

    /** The recording screen waits for this first answer. Without it, 1.3.0 stayed blank until a song played. */
    @Test
    fun `it answers at once when no music plays yet`() = runTest {
        val silent = Stage(this)
        assertThat(withTimeoutOrNull(1_000) { silent.live.follow().map { "answer: $it" }.first() }).isEqualTo("answer: null")
        val paused = Stage(this)
        paused.player.play("Lamp", positionMs = 0)
        paused.player.pause(positionMs = 5_000)
        assertThat(withTimeoutOrNull(1_000) { paused.live.follow().map { "answer: $it" }.first() }).isEqualTo("answer: null")
    }

    @Test
    fun `an answer that breaks the reader only means no lyrics`() = runTest {
        val stage = Stage(this)
        stage.watch()
        stage.breaks = true
        stage.player.play("Lamp", positionMs = 0)
        stage.pass(5_000)
        assertThat(stage.now).isNull()
        stage.breaks = false
        stage.player.play("Tide", positionMs = 0)
        stage.pass(5_000)
        assertThat(stage.now).isNotNull()
    }

    @Test
    fun `it follows playing, seeking and pausing`() = runTest {
        val stage = Stage(this)
        stage.watch()
        stage.player.play("Lamp", positionMs = 5_000)
        stage.pass(3_000)
        assertThat(stage.now?.positionAt(stage.time.elapsedMs())).isEqualTo(8_000)
        stage.player.play("Lamp", positionMs = 60_000)
        stage.pass(1_000)
        assertThat(stage.now?.positionAt(stage.time.elapsedMs())).isEqualTo(61_000)
        stage.player.pause(positionMs = 61_000)
        stage.pass(30_000)
        assertThat(stage.now?.positionAt(stage.time.elapsedMs())).isEqualTo(61_000)
        assertThat(stage.asked).hasSize(1)
    }

    @Test
    fun `skipped songs aren't asked for, and a song is asked for once`() = runTest {
        val stage = Stage(this)
        stage.watch()
        listOf("One", "Two", "Three").forEach {
            stage.player.play(it, positionMs = 0)
            stage.pass(500)
            assertThat(stage.now).isNull()
        }
        stage.pass(3_000)
        assertThat(stage.asked.map { it.title }).containsExactly("Three")
        stage.player.play("Four", positionMs = 0)
        stage.pass(3_000)
        stage.player.play("Three", positionMs = 0)
        stage.pass(3_000)
        assertThat(stage.now?.trackId).isEqualTo(trackId(TrackKey(ProviderId.SPOTIFY, "Three", "Artist")))
        assertThat(stage.asked.map { it.title }).containsExactly("Three", "Four").inOrder()
    }

    @Test
    fun `without a connection it tries three times, and songs without lyrics once`() = runTest {
        val stage = Stage(this)
        stage.watch()
        stage.answer = LyricsAnswer.Failed
        stage.player.play("Lamp", positionMs = 0)
        stage.pass(300_000)
        assertThat(stage.asked).hasSize(3)
        assertThat(stage.now).isNull()
        stage.answer = LyricsAnswer.None
        stage.player.play("Tide", positionMs = 0)
        stage.pass(300_000)
        assertThat(stage.asked).hasSize(4)
    }

    @Test
    fun `a song without a length isn't asked for until the length is known`() = runTest {
        val stage = Stage(this)
        stage.watch()
        stage.player.play("Lamp", positionMs = 0, durationMs = null)
        stage.pass(5_000)
        assertThat(stage.asked).isEmpty()
        stage.player.play("Lamp", positionMs = 5_000)
        stage.pass(5_000)
        assertThat(stage.asked.single().durationMs).isEqualTo(200_000)
        assertThat(stage.now).isNotNull()
    }
}
