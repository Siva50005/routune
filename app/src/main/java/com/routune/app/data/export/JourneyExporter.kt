package com.routune.app.data.export

import android.content.Context
import android.net.Uri
import com.routune.app.BuildConfig
import com.routune.app.data.artwork.ArtworkStore
import com.routune.app.data.database.RoutuneDatabase
import com.routune.app.di.IoDispatcher
import com.routune.app.domain.TimeSource
import com.routune.app.domain.model.JourneyDetails
import com.routune.app.domain.repository.JourneyRepository
import com.routune.app.maps.StreetMapEngine
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.time.Instant
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class ExportManifest(val formatVersion: Int, val app: String, val appVersion: String, val createdAt: String, val journeys: Int)

@Serializable
data class ExportJourney(
    val id: String,
    val title: String?,
    val startedAt: String,
    val endedAt: String?,
    val timeZone: String,
    val distanceM: Double,
    val pausedMs: Long,
    val isDemo: Boolean,
    /** CAR, BIKE, WALK or TRAIN, or null when the user didn't say. */
    val travelType: String?,
    val weather: List<ExportWeather>,
    val points: List<ExportPoint>,
    val songs: List<ExportSong>,
)

@Serializable
data class ExportPoint(val time: String, val latitude: Double, val longitude: Double, val accuracyM: Float, val segment: Int)

@Serializable
data class ExportWeather(
    val time: String,
    val temperatureC: Double,
    val condition: String?,
    val isDay: Boolean,
    val precipitationMm: Double?,
    val windKmh: Double?,
)

@Serializable
data class ExportSong(
    val title: String,
    val artist: String?,
    val album: String?,
    val player: String,
    val source: String,
    val startedAt: String,
    val endedAt: String?,
    /** Observed listening time, not the length of the track. */
    val listenedMs: Long,
    val trackLengthMs: Long?,
    val latitude: Double?,
    val longitude: Double?,
    val isLocationApproximate: Boolean,
    val artwork: String?,
)

/** Writes one ZIP: every journey as JSON, its route as GPX for other apps, and the covers. */
class JourneyExporter @Inject constructor(
    @ApplicationContext private val context: Context,
    private val journeys: JourneyRepository,
    private val artwork: ArtworkStore,
    private val time: TimeSource,
    @param:IoDispatcher private val io: CoroutineDispatcher,
) {
    enum class Result { Done, Empty, Failed }

    /** [target] is the place the user picked in Android's own file dialog, so no storage permission is needed. */
    suspend fun export(target: Uri): Result = withContext(io) {
        try {
            val stream = context.contentResolver.openOutputStream(target, "wt") ?: return@withContext Result.Failed
            stream.use { write(it) }
        } catch (e: IOException) {
            Result.Failed
        } catch (e: SecurityException) {
            Result.Failed
        }
    }

    /** One journey at a time, so a large collection never has to fit in memory. */
    suspend fun write(output: OutputStream): Result {
        val ids = journeys.finishedIds()
        if (ids.isEmpty()) return Result.Empty
        val covers = mutableSetOf<String>()
        ZipOutputStream(output.buffered()).use { zip ->
            val manifest = ExportManifest(FORMAT, "Routune", BuildConfig.VERSION_NAME, iso(time.wallMs()), ids.size)
            zip.entry("manifest.json", json.encodeToString(manifest))
            ids.forEach { id ->
                val details = journeys.details(id) ?: return@forEach
                zip.entry("journeys/$id.json", json.encodeToString(details.toExport()))
                zip.entry("routes/$id.gpx", gpx(details))
                covers += details.plays.mapNotNull { it.track.artworkFile }
            }
            covers.forEach { name ->
                val file = artwork.file(name)
                if (file.exists()) {
                    zip.putNextEntry(ZipEntry("artwork/$name"))
                    file.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                }
            }
        }
        return Result.Done
    }

    private fun ZipOutputStream.entry(name: String, text: String) {
        putNextEntry(ZipEntry(name))
        write(text.toByteArray())
        closeEntry()
    }

    private fun JourneyDetails.toExport() = ExportJourney(
        id = journey.id,
        title = journey.title,
        startedAt = iso(journey.startedAtMs),
        endedAt = journey.endedAtMs?.let(::iso),
        timeZone = journey.zoneId,
        distanceM = journey.distanceM,
        pausedMs = journey.pausedMs,
        isDemo = journey.isDemo,
        travelType = journey.travelType?.name,
        weather = weather.map {
            ExportWeather(iso(it.timeMs), it.temperatureC, it.condition?.name, it.isDay, it.precipitationMm, it.windKmh)
        },
        points = points.map { ExportPoint(iso(it.timeMs), it.latitude, it.longitude, it.accuracyM, it.segment) },
        songs = plays.map { play ->
            ExportSong(
                title = play.track.title,
                artist = play.track.artist,
                album = play.track.album,
                player = play.track.provider.name,
                source = play.source.name,
                startedAt = iso(play.startedAtMs),
                endedAt = play.endedAtMs?.let(::iso),
                listenedMs = play.listenedMs,
                trackLengthMs = play.track.durationMs,
                latitude = play.location?.point?.latitude,
                longitude = play.location?.point?.longitude,
                isLocationApproximate = play.location?.isApproximate ?: false,
                artwork = play.track.artworkFile,
            )
        },
    )

    private companion object {
        const val FORMAT = 1
        val json = Json { prettyPrint = true }
    }
}

private fun iso(ms: Long) = Instant.ofEpochMilli(ms).toString()

/** GPX 1.1. Each unbroken piece of the route is its own track segment, and each song is a waypoint. */
fun gpx(details: JourneyDetails): String = buildString {
    appendLine("""<?xml version="1.0" encoding="UTF-8"?>""")
    appendLine("""<gpx version="1.1" creator="Routune" xmlns="http://www.topografix.com/GPX/1/1">""")
    details.plays.forEach { play ->
        val at = play.location?.point ?: return@forEach
        appendLine("""  <wpt lat="${at.latitude}" lon="${at.longitude}">""")
        appendLine("    <time>${iso(play.startedAtMs)}</time>")
        appendLine("    <name>${escape(listOfNotNull(play.track.title, play.track.artist).joinToString(" - "))}</name>")
        appendLine("  </wpt>")
    }
    appendLine("  <trk>")
    details.journey.title?.let { appendLine("    <name>${escape(it)}</name>") }
    details.points.groupBy { it.segment }.toSortedMap().values.forEach { segment ->
        appendLine("    <trkseg>")
        segment.forEach {
            appendLine("""      <trkpt lat="${it.latitude}" lon="${it.longitude}"><time>${iso(it.timeMs)}</time></trkpt>""")
        }
        appendLine("    </trkseg>")
    }
    appendLine("  </trk>")
    appendLine("</gpx>")
}

private fun escape(text: String) =
    text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").filter { it >= ' ' || it == '\n' || it == '\t' }

class StorageUsage @Inject constructor(
    @ApplicationContext private val context: Context,
    private val artwork: ArtworkStore,
    @param:IoDispatcher private val io: CoroutineDispatcher,
) {
    suspend fun bytes(): Long = withContext(io) {
        val database = context.getDatabasePath(RoutuneDatabase.FILE_NAME)
        val files = listOf("", "-wal", "-shm").map { File(database.path + it) }
        files.sumOf { it.length() } + artwork.sizeBytes()
    }

    suspend fun clearShared() {
        withContext(io) { ShareCardMaker.sharedFolder(context).deleteRecursively() }
    }

    /** The saved map tiles show where the user has been. */
    suspend fun clearMapTiles() = StreetMapEngine.clearCache(context)
}
