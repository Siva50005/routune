package com.routune.app.data

import android.graphics.Bitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.routune.app.data.export.JourneyExporter
import com.routune.app.data.export.ShareCardMaker
import com.routune.app.data.export.ShareCardOptions
import com.routune.app.data.export.gpx
import com.routune.app.domain.model.PlayLocation
import com.routune.app.testing.FakeDrive.Companion.north
import com.routune.app.testing.MINUTE
import com.routune.app.testing.Recorder
import com.routune.app.testing.T0
import com.routune.app.testing.play
import com.routune.app.testing.point
import com.routune.app.testing.sampleDetails
import com.routune.app.testing.track
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RoomJourneyRepositoryTest {
    private fun repositoryTest(block: suspend Recorder.() -> Unit) = runTest {
        val recorder = Recorder(this)
        recorder.block()
        recorder.database.close()
    }

    /** A finished journey of [minutes] with one song per title. */
    private suspend fun Recorder.save(startMs: Long, minutes: Int, vararg titles: String): String {
        val id = repository.create(startMs, "UTC").id
        repeat(minutes + 1) { repository.addPoint(id, point(startMs + it * MINUTE, it * 500.0), if (it == 0) 0.0 else 500.0) }
        titles.forEachIndexed { i, title ->
            val song = track(title)
            repository.saveTrack(song)
            repository.startPlay(play(song, startMs + i * MINUTE, MINUTE, journeyId = id, id = "$id-$i"))
        }
        repository.finish(id, startMs + minutes * MINUTE)
        return id
    }

    @Test
    fun `totals and summaries are counted from finished journeys only`() = repositoryTest {
        val first = save(T0, 4, "One", "Two")
        val second = save(T0 + 60 * MINUTE, 2, "One")
        repository.create(T0 + 120 * MINUTE, "UTC")

        val totals = repository.observeTotals().first()
        assertThat(totals.journeys).isEqualTo(2)
        assertThat(totals.distanceM).isEqualTo(3_000.0)
        assertThat(totals.listenedMs).isEqualTo(3 * MINUTE)
        val summaries = repository.observeSummaries().first()
        assertThat(summaries.map { it.journey.id }).containsExactly(second, first).inOrder()
        assertThat(summaries.last().songCount).isEqualTo(2)
        assertThat(summaries.last().preview).isNotEmpty()
    }

    @Test
    fun `there is never more than one open journey`() = repositoryTest {
        val one = repository.create(T0, "UTC")
        assertThat(repository.create(T0 + 1, "UTC")).isEqualTo(one)
    }

    @Test
    fun `observers see changes as they are saved`() = repositoryTest {
        val id = save(T0, 2, "One")
        repository.observeDetails(id).test {
            assertThat(awaitItem()?.journey?.title).isNull()
            repository.rename(id, "  To work ")
            assertThat(awaitItem()?.journey?.title).isEqualTo("To work")
            repository.rename(id, "   ")
            assertThat(awaitItem()?.journey?.title).isNull()
            repository.delete(id)
            assertThat(awaitItem()).isNull()
        }
    }

    @Test
    fun `deleting a journey keeps songs and covers that another journey needs`() = repositoryTest {
        val cover = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
        val shared = artwork.save(cover)!!
        cover.eraseColor(0xFF336699.toInt())
        val own = artwork.save(cover)!!
        assertThat(own).isNotEqualTo(shared)
        val first = save(T0, 2, "Shared", "Only here")
        val second = save(T0 + 60 * MINUTE, 2, "Shared")
        repository.setArtwork(track("Shared").id, shared)
        repository.setArtwork(track("Only here").id, own)

        repository.delete(first)
        assertThat(repository.points(first)).isEmpty()
        assertThat(repository.details(second)!!.plays.single().track.artworkFile).isEqualTo(shared)
        assertThat(artwork.file(shared).exists()).isTrue()
        assertThat(artwork.file(own).exists()).isFalse()

        repository.deleteAll()
        assertThat(repository.observeSummaries().first()).isEmpty()
        assertThat(database.musicDao().artworkFiles()).isEmpty()
        assertThat(artwork.sizeBytes()).isEqualTo(0)
    }

    @Test
    fun `seeing a song again never erases what was known about it`() = repositoryTest {
        val id = save(T0, 2, "One")
        repository.setArtwork(track("One").id, "cover.png")
        repository.saveTrack(track("One").copy(durationMs = null))
        val saved = repository.details(id)!!.plays.single().track
        assertThat(saved.durationMs).isEqualTo(200_000)
        assertThat(saved.artworkFile).isEqualTo("cover.png")
    }

    @Test
    fun `a removed song leaves the journey and its statistics`() = repositoryTest {
        val id = save(T0, 2, "One", "Two")
        repository.removePlay("$id-0")
        assertThat(repository.details(id)!!.plays.map { it.track.title }).containsExactly("Two")
        assertThat(repository.observeTotals().first().listenedMs).isEqualTo(MINUTE)
    }

    @Test
    fun `the export holds every finished journey as JSON and GPX`() = repositoryTest {
        val exporter = JourneyExporter(RuntimeEnvironment.getApplication(), repository, artwork, time, coroutines)
        assertThat(exporter.write(ByteArrayOutputStream())).isEqualTo(JourneyExporter.Result.Empty)

        val id = save(T0, 3, "Rock & <Roll>")
        repository.setPlayLocation("$id-0", PlayLocation(north(0.0), 5f, isApproximate = false))
        val bytes = ByteArrayOutputStream().also { assertThat(exporter.write(it)).isEqualTo(JourneyExporter.Result.Done) }
        val files = mutableMapOf<String, String>()
        ZipInputStream(ByteArrayInputStream(bytes.toByteArray())).use { zip ->
            while (true) files[(zip.nextEntry ?: break).name] = zip.readBytes().decodeToString()
        }
        assertThat(files.keys).containsExactly("manifest.json", "journeys/$id.json", "routes/$id.gpx")
        val json = Json.parseToJsonElement(files.getValue("journeys/$id.json")).jsonObject
        assertThat(json.values.filterIsInstance<JsonArray>().map { it.size })
            .containsExactly(4, 1)
        assertThat(json.getValue("startedAt").jsonPrimitive.content).isEqualTo("2026-01-10T08:00:00Z")
        assertThat(files.getValue("routes/$id.gpx")).contains("Rock &amp; &lt;Roll&gt;")
    }

    @Test
    fun `GPX splits the route where it was paused`() {
        val details = sampleDetails()
        val paused = details.copy(points = details.points.mapIndexed { i, p -> if (i > 50) p.copy(segment = 1) else p })
        assertThat(Regex("<trkseg>").findAll(gpx(paused)).count()).isEqualTo(2)
    }

    @Test
    fun `the share picture is drawn on the phone, with and without the ends`() = repositoryTest {
        val maker = ShareCardMaker(RuntimeEnvironment.getApplication(), artwork, coroutines)
        val full = maker.create(sampleDetails(), ShareCardOptions(hideEnds = false))!!
        assertThat(full.file.length()).isGreaterThan(20_000)
        val hidden = maker.create(sampleDetails(), ShareCardOptions(hideEnds = true))!!
        assertThat(hidden.bitmap.sameAs(full.bitmap)).isFalse()
        // Too short to hide anything: no route may appear, and it must not fail.
        val short = sampleDetails().let { it.copy(points = it.points.take(3)) }
        assertThat(maker.create(short, ShareCardOptions(hideEnds = true))).isNotNull()
    }
}
