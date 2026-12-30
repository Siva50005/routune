package com.routune.app.demo

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import androidx.core.graphics.createBitmap
import com.routune.app.data.artwork.ArtworkStore
import com.routune.app.data.database.JourneyDao
import com.routune.app.data.database.MusicDao
import com.routune.app.data.database.toEntity
import com.routune.app.domain.TimeSource
import com.routune.app.domain.model.GeoPoint
import com.routune.app.domain.model.Journey
import com.routune.app.domain.model.JourneyStatus
import com.routune.app.domain.model.PlaySource
import com.routune.app.domain.model.PlaybackEvent
import com.routune.app.domain.model.ProviderId
import com.routune.app.domain.model.RoutePoint
import com.routune.app.domain.model.Track
import com.routune.app.domain.model.TravelType
import com.routune.app.domain.repository.RecordingRepository
import com.routune.app.domain.usecase.SongLocator
import com.routune.app.domain.usecase.distanceM
import com.routune.app.domain.usecase.lerp
import com.routune.app.presentation.settings.DemoJourneys
import java.util.UUID
import javax.inject.Inject
import kotlin.math.cos
import kotlin.math.sin

/**
 * One made-up commute with invented songs and artists. It is saved with isDemo set, so it carries a badge
 * everywhere, its songs carry the DEMO source, and it never counts towards the totals.
 */
class SampleDemoJourneys @Inject constructor(
    private val journeys: JourneyDao,
    private val music: MusicDao,
    private val recording: RecordingRepository,
    private val artwork: ArtworkStore,
    private val time: TimeSource,
) : DemoJourneys {
    override val isAvailable = true

    override suspend fun add() {
        val end = time.wallMs() - 20 * 60_000L
        val start = end - DURATION_MS
        val points = route(start)
        val distance = points.zipWithNext { a, b -> distanceM(a.position, b.position) }.sum()
        val journey = Journey(
            id = UUID.randomUUID().toString(),
            title = null,
            startedAtMs = start,
            endedAtMs = null,
            zoneId = time.zoneId(),
            distanceM = distance,
            status = JourneyStatus.PAUSED,
            pausedMs = 0,
            pausedAtMs = null,
            lastAliveMs = end,
            segment = 0,
            isDemo = true,
            travelType = TravelType.CAR,
        )
        // Written as finished in one go, so the demo can never be mistaken for a journey in progress.
        journeys.insert(journey.toEntity().copy(status = JourneyStatus.FINISHED.name, endedAtMs = end))
        journeys.insertPoints(points.map { it.toEntity(journey.id) })

        val locator = SongLocator()
        var at = start
        SONGS.forEachIndexed { i, song ->
            val track = Track(
                id = UUID.nameUUIDFromBytes("DEMO${song.title}".toByteArray()).toString(),
                provider = if (i % 3 == 2) ProviderId.YOUTUBE_MUSIC else ProviderId.SPOTIFY,
                title = song.title,
                artist = song.artist,
                album = null,
                durationMs = song.lengthS * 1000L,
                externalId = null,
                artworkFile = artwork.save(cover(i, song)),
            )
            recording.saveTrack(track)
            val listened = minOf(song.heardS * 1000L, end - at)
            val play = PlaybackEvent(
                id = UUID.randomUUID().toString(),
                journeyId = journey.id,
                track = track,
                startedAtMs = at,
                endedAtMs = at + listened,
                listenedMs = listened,
                startPositionMs = 0,
                isPlaying = false,
                location = locator.locate(points, at),
                source = PlaySource.DEMO,
            )
            music.insertPlay(play.toEntity())
            at += listened + 2_000
        }
    }

    /** Follows real streets loosely across San Francisco, slowing at the corners. */
    private fun route(startMs: Long): List<RoutePoint> {
        val legs = WAYPOINTS.zipWithNext()
        val lengths = legs.map { (a, b) -> distanceM(a, b) }
        val total = lengths.sum()
        var elapsed = 0.0
        return buildList {
            legs.forEachIndexed { leg, (a, b) ->
                val legMs = lengths[leg] / total * DURATION_MS
                val steps = (legMs / 6_000).toInt().coerceAtLeast(1)
                repeat(steps) { step ->
                    val t = step.toDouble() / steps
                    val eased = t * t * (3 - 2 * t) * 0.35 + t * 0.65
                    val at = lerp(a, b, eased)
                    // A few metres of wobble, as GPS has.
                    val wobble = 0.00003 * sin(size * 1.7)
                    add(RoutePoint(0, at.latitude + wobble, at.longitude + wobble * cos(size * 0.9), 6f, startMs + elapsed.toLong() + (legMs * t).toLong()))
                }
                elapsed += legMs
            }
            add(RoutePoint(0, WAYPOINTS.last().latitude, WAYPOINTS.last().longitude, 6f, startMs + DURATION_MS))
        }
    }

    private class Song(val title: String, val artist: String, val lengthS: Int, val heardS: Int)

    private fun cover(index: Int, song: Song): Bitmap {
        val size = 400
        val bitmap = createBitmap(size, size)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val hue = (index * 53f + 215f) % 360
        val dark = Color.HSVToColor(floatArrayOf((hue + 35) % 360, 0.65f, 0.35f))
        val light = Color.HSVToColor(floatArrayOf(hue, 0.55f, 0.92f))
        paint.shader = LinearGradient(0f, 0f, 400f, 400f, light, dark, Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, 400f, 400f, paint)
        paint.shader = null
        paint.color = 0x55FFFFFF
        when (song.title.length % 3) {
            0 -> repeat(4) { canvas.drawCircle(200f, 400f, 330f - it * 75f, paint.apply { alpha = 40 + it * 30 }) }
            1 -> repeat(6) { canvas.drawRect(0f, 60f + it * 58f, 400f, 78f + it * 58f + it * 3, paint) }
            else -> {
                canvas.drawCircle(270f, 140f, 80f, paint)
                paint.color = 0x55000000
                canvas.drawRect(0f, 250f, 400f, 400f, paint)
            }
        }
        return bitmap
    }

    private companion object {
        const val DURATION_MS = 34 * 60_000L
        val SONGS = listOf(
            Song("Glass Harbour", "Neon Orchard", 232, 232),
            Song("Paper Satellites", "Mira Vale", 251, 251),
            Song("Slow Tram Home", "The Late Signals", 204, 118),
            Song("Ultramarine", "Neon Orchard", 268, 268),
            Song("Corner Window", "Ada & the Tides", 219, 219),
            Song("Second Sunrise", "Mira Vale", 243, 243),
            Song("Kites Over Concrete", "Halden", 227, 227),
            Song("Long Way Round", "Neon Orchard", 285, 285),
        )
        val WAYPOINTS = listOf(
            GeoPoint(37.7694, -122.5095), GeoPoint(37.7704, -122.4960), GeoPoint(37.7699, -122.4835),
            GeoPoint(37.7716, -122.4770), GeoPoint(37.7709, -122.4672), GeoPoint(37.7735, -122.4660),
            GeoPoint(37.7746, -122.4570), GeoPoint(37.7728, -122.4530), GeoPoint(37.7745, -122.4390),
            GeoPoint(37.7702, -122.4378), GeoPoint(37.7692, -122.4290), GeoPoint(37.7726, -122.4236),
            GeoPoint(37.7752, -122.4193), GeoPoint(37.7790, -122.4146), GeoPoint(37.7826, -122.4101),
            GeoPoint(37.7868, -122.4048), GeoPoint(37.7898, -122.4010), GeoPoint(37.7925, -122.3975),
            GeoPoint(37.7951, -122.3938), GeoPoint(37.7990, -122.3975), GeoPoint(37.8035, -122.4015),
        )
    }
}
