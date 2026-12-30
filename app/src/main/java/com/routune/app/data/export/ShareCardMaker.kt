package com.routune.app.data.export

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.FileProvider
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withClip
import com.routune.app.R
import com.routune.app.data.artwork.ArtworkStore
import com.routune.app.di.IoDispatcher
import com.routune.app.domain.model.GeoPoint
import com.routune.app.domain.model.JourneyDetails
import com.routune.app.domain.model.PlaybackEvent
import com.routune.app.domain.model.RouteColour
import com.routune.app.domain.model.Track
import com.routune.app.domain.usecase.ColouredRoute
import com.routune.app.domain.usecase.JourneyDetailsForShare
import com.routune.app.domain.usecase.RouteReplay
import com.routune.app.domain.usecase.colourRoute
import com.routune.app.domain.usecase.hideEnds
import com.routune.app.domain.usecase.journeyStats
import com.routune.app.maps.LocalProjection
import com.routune.app.presentation.components.defaultTitle
import com.routune.app.presentation.components.formatDistance
import com.routune.app.presentation.components.formatDuration
import com.routune.app.presentation.components.formatLongDate
import com.routune.app.presentation.components.phrase
import com.routune.app.presentation.theme.DarkPalette
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import javax.inject.Inject
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

data class ShareOptions(val hideEnds: Boolean, val colour: RouteColour = RouteColour.PLAIN)

class ShareCard(val bitmap: Bitmap, val file: File)

/**
 * Draws the picture a user can share. It is made on the phone from Routune's own data, without any map tiles, so it
 * needs no connection and nothing leaves the phone until the user picks an app to share it with.
 */
class ShareCardMaker @Inject constructor(
    @ApplicationContext private val context: Context,
    private val artwork: ArtworkStore,
    @param:IoDispatcher private val io: CoroutineDispatcher,
) {
    /** Null when the phone has no room for the picture. */
    suspend fun create(details: JourneyDetails, options: ShareOptions): ShareCard? = withContext(io) {
        val bitmap = createBitmap(SHARE_WIDTH, SHARE_HEIGHT)
        draw(SharePainter(context, artwork), Canvas(bitmap), details, options)
        val file = File(sharedFolder(context).apply { mkdirs() }, "routune-journey.png")
        try {
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            ShareCard(bitmap, file)
        } catch (e: IOException) {
            null
        }
    }

    private fun draw(painter: SharePainter, canvas: Canvas, details: JourneyDetails, options: ShareOptions) {
        val journey = details.journey
        painter.background(canvas)
        painter.brand(canvas, MARGIN, 128f)
        if (journey.isDemo) {
            val label = painter.text(26f, 600, SharePainter.WARM)
            val demo = context.getString(R.string.demo_badge)
            canvas.drawText(demo, SHARE_WIDTH - MARGIN - label.measureText(demo), 128f, label)
        }

        val title = journey.title ?: defaultTitle(context, journey.startedAtMs, journey.zoneId)
        painter.line(canvas, title, MARGIN, 236f, ROOM, painter.text(76f, 700, tight = true))
        painter.line(canvas, shareSubtitle(context, details), MARGIN, 294f, ROOM, painter.text(34f, 400, SharePainter.MUTED))

        val shown = shownWhenShared(details, options.hideEnds)
        val route = colourRoute(shown.points, shown.plays, options.colour, 8.0)
        val panel = RectF(MARGIN, 350f, SHARE_WIDTH - MARGIN, 1190f)
        drawRoutePanel(painter, canvas, panel, shown, route, showEnds = !options.hideEnds, numbers = details.plays)

        val column = ROOM / 3
        shareNumbers(context, details).forEachIndexed { i, (value, label) ->
            val x = MARGIN + column * i
            painter.line(canvas, value, x, 1300f, column - 20f, painter.text(56f, 700, tight = true))
            canvas.drawText(label, x, 1346f, painter.text(28f, 500, SharePainter.MUTED))
        }

        // Songs heard for longest stand for the journey. Ones added by hand follow in order.
        val songs = details.plays.distinctBy { it.track.id }.sortedByDescending { it.listenedMs }.take(MAX_SONGS)
        songs.forEachIndexed { i, play -> drawSong(painter, canvas, play.track, 1412f + i * 126f) }

        val tagline = context.getString(R.string.tagline)
        canvas.drawText(tagline, MARGIN, SHARE_HEIGHT - 70f, painter.text(28f, 500, SharePainter.MUTED))
    }

    private fun drawRoutePanel(
        painter: SharePainter,
        canvas: Canvas,
        panel: RectF,
        shown: JourneyDetailsForShare,
        route: ColouredRoute,
        showEnds: Boolean,
        numbers: List<PlaybackEvent>,
    ) {
        val corner = 56f
        val outline = Path().apply { addRoundRect(panel, corner, corner, Path.Direction.CW) }
        canvas.withClip(outline) { painter.grid(this, panel) }
        canvas.drawPath(
            outline,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2f; color = 0x33FFFFFF },
        )
        if (route.points.size < 2) {
            val note = painter.text(32f, 500, SharePainter.MUTED)
            val message = context.getString(R.string.share_no_route)
            canvas.drawText(message, panel.centerX() - note.measureText(message) / 2, panel.centerY(), note)
            return
        }
        val place = RouteFrame(route.points.map { it.position }, RectF(panel).apply { inset(120f, 120f) })
        painter.route(canvas, RouteReplay(route.points, emptyList(), route.shades).drawnUpTo(1f), panel, blurs = true, place::at)
        if (showEnds) {
            listOf(route.points.first(), route.points.last()).forEachIndexed { i, point ->
                val (px, py) = place.at(point.position)
                painter.end(canvas, px, py, isStart = i == 0)
            }
        }
        shown.plays.forEach { play ->
            val (px, py) = place.at(play.location?.point ?: return@forEach)
            val color = route.shadeByPlay[play.id]?.let { DarkPalette.color(it).toArgb() }
            painter.marker(canvas, play.track, numbers.indexOfFirst { it.id == play.id } + 1, px, py, color)
        }
    }

    private fun drawSong(painter: SharePainter, canvas: Canvas, track: Track, top: Float) {
        painter.cover(canvas, track, RectF(MARGIN, top, MARGIN + 96f, top + 96f), 16f)
        val x = MARGIN + 124f
        val room = SHARE_WIDTH - MARGIN - x
        if (track.artist == null) {
            painter.line(canvas, track.title, x, top + 60f, room, painter.text(36f, 600))
        } else {
            painter.line(canvas, track.title, x, top + 42f, room, painter.text(36f, 600))
            painter.line(canvas, track.artist, x, top + 82f, room, painter.text(29f, 400, SharePainter.MUTED))
        }
    }

    companion object {
        private const val MARGIN = 72f
        private const val ROOM = SHARE_WIDTH - 2 * MARGIN
        private const val MAX_SONGS = 3

        /** Enough to hide a home or an office. Short journeys give up less, or there would be nothing left. */
        fun privateRadiusM(distanceM: Double): Double = min(400.0, distanceM * 0.2)

        fun sharedFolder(context: Context) = File(context.cacheDir, "shared")

        /** Opens Android's own list of apps to send [file] to. */
        fun shareIntent(context: Context, file: File, type: String): Intent {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.share", file)
            val send = Intent(Intent.ACTION_SEND)
                .setType(type)
                .putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            send.clipData = ClipData.newRawUri(null, uri)
            return Intent.createChooser(send, context.getString(R.string.share_journey))
        }
    }
}

/** Fits a route into [area] and says where on the picture each place is. */
internal class RouteFrame(points: List<GeoPoint>, private val area: RectF) {
    private val projection = LocalProjection(points.first())
    private val bounds = requireNotNull(projection.bounds(points)) { "The route has points" }
    val scale = min(area.width() / max(bounds.width, MIN_SPAN_M), area.height() / max(bounds.height, MIN_SPAN_M))

    fun at(point: GeoPoint): Pair<Float, Float> {
        val flat = projection.project(point)
        return area.centerX() + (flat.x - bounds.center.x) * scale to area.centerY() + (flat.y - bounds.center.y) * scale
    }

    /** The place shown at a point of the picture. */
    fun under(x: Float, y: Float): GeoPoint = projection.unproject(
        androidx.compose.ui.geometry.Offset(
            bounds.center.x + (x - area.centerX()) / scale, bounds.center.y + (y - area.centerY()) / scale,
        ),
    )

    /** MapLibre's zoom for a map with [density] pixels to a point. */
    fun zoom(density: Float): Double = projection.zoom(scale.toDouble() / density)

    private companion object {
        const val MIN_SPAN_M = 200f
    }
}

internal fun shownWhenShared(details: JourneyDetails, hidesEnds: Boolean): JourneyDetailsForShare {
    val all = JourneyDetailsForShare(details.points, details.plays)
    return if (hidesEnds) hideEnds(all, ShareCardMaker.privateRadiusM(details.journey.distanceM)) else all
}

/** The date, and how the user travelled when they said so. */
internal fun shareSubtitle(context: Context, details: JourneyDetails): String = listOfNotNull(
    formatLongDate(details.journey.startedAtMs, details.journey.zoneId),
    details.journey.travelType?.let { context.getString(it.phrase) },
).joinToString(" · ")

internal fun shareNumbers(context: Context, details: JourneyDetails): List<Pair<String, String>> {
    val stats = journeyStats(details)
    return listOf(
        formatDistance(context, stats.distanceM) to context.getString(R.string.stat_distance),
        formatDuration(context, stats.durationMs) to context.getString(R.string.stat_duration),
        stats.songCount.toString() to context.resources.getQuantityString(R.plurals.songs_label, stats.songCount),
    )
}
