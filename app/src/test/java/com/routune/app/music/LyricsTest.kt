package com.routune.app.music

import com.google.common.truth.Truth.assertThat
import com.routune.app.data.lyrics.LrcLib
import com.routune.app.data.lyrics.readLrc
import com.routune.app.data.lyrics.readLyricsFile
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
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

    private fun record(title: String, artist: String, seconds: Int, text: String? = lrc, instrumental: Boolean = false) = buildJsonObject {
        put("trackName", title)
        put("artistName", artist)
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
        assertThat(LrcLib.simpleTitle("Lamp (feat. Halden) [Official Video]")).isEqualTo("Lamp")
        assertThat(LrcLib.simpleTitle("Lamp - From \"River\"")).isEqualTo("Lamp")
        assertThat(LrcLib.simpleTitle("Lamp (Live)")).isEqualTo("Lamp (Live)")
        assertThat(LrcLib.simpleTitle("(From Here)")).isEqualTo("(From Here)")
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

    // Following the player

    private val found = LyricsAnswer.Found(Lyrics(listOf(LyricLine("Line", 0, 1_000))))

    private inner class Stage(private val scope: TestScope, settings: UserSettings = UserSettings(lyricsEnabled = true)) {
        val time = FakeTime(scope.testScheduler)
        val player = FakePlayer(ProviderId.SPOTIFY, time)
        val settings = FakeSettings(settings)
        val access = FakeMusicPermission()
        val asked = mutableListOf<LyricsQuery>()
        var answer: LyricsAnswer = found
        var now: NowLyrics? = null
        private val live = LiveLyrics(
            MusicSessionManager(setOf(player), time), { asked += it; answer }, this.settings, access,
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
