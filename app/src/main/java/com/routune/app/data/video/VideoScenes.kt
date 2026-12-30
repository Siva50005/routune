package com.routune.app.data.video

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withSave
import com.routune.app.R
import com.routune.app.data.artwork.ArtworkStore
import com.routune.app.data.export.RouteFrame
import com.routune.app.data.export.SHARE_HEIGHT
import com.routune.app.data.export.SHARE_WIDTH
import com.routune.app.data.export.ShareOptions
import com.routune.app.data.export.SharePainter
import com.routune.app.data.export.shareNumbers
import com.routune.app.data.export.shareSubtitle
import com.routune.app.data.export.shownWhenShared
import com.routune.app.domain.model.JourneyDetails
import com.routune.app.domain.usecase.RouteReplay
import com.routune.app.domain.usecase.colourRoute
import com.routune.app.presentation.components.defaultTitle
import com.routune.app.presentation.components.formatDistance
import com.routune.app.presentation.components.formatTime
import com.routune.app.presentation.components.formatWeather
import com.routune.app.presentation.theme.DarkPalette
import kotlin.math.roundToInt

/**
 * The video, one moment at a time: the title, the route drawing itself with each song where it started, and the
 * numbers. Reels, Shorts and Status put their own buttons over the top, the bottom and the lower right, so nothing
 * that matters goes there.
 */
internal class VideoScenes(
    private val context: Context,
    artwork: ArtworkStore,
    private val details: JourneyDetails,
    options: ShareOptions,
) {
    private val painter = SharePainter(context, artwork)
    private val shown = shownWhenShared(details, options.hideEnds)
    private val showsEnds = !options.hideEnds
    private val route = colourRoute(
        shown.points, shown.plays, options.colour, (details.journey.distanceM / 2_500).coerceIn(4.0, 80.0),
    )
    private val replay = RouteReplay(route.points, shown.plays, route.shades)
    private val numberOf = details.plays.withIndex().associate { (i, play) -> play.id to i + 1 }

    val hasRoute = route.points.size > 1
    val frame: RouteFrame? = if (hasRoute) RouteFrame(route.points.map { it.position }, MAP_AREA) else null

    private val rideMs = (replay.stops.size * MS_PER_SONG).coerceIn(SHORTEST_RIDE_MS, LONGEST_RIDE_MS)
    val lengthMs: Int = INTRO_MS + rideMs + OUTRO_MS

    /** A moment that shows what the video is about, for the preview. */
    val posterMs: Int = INTRO_MS + rideMs * 7 / 10

    private val title = details.journey.title
        ?: defaultTitle(context, details.journey.startedAtMs, details.journey.zoneId)
    private val subtitle = shareSubtitle(context, details)
    private val weather = formatWeather(context, details.weather)
    private val shade = Paint().apply {
        shader = LinearGradient(
            0f, 0f, 0f, SHARE_HEIGHT.toFloat(),
            intArrayOf(0xE60B0D18.toInt(), 0x660B0D18, 0x000B0D18, 0x000B0D18, 0xE60B0D18.toInt(), 0xF20B0D18.toInt()),
            floatArrayOf(0f, 0.17f, 0.25f, 0.6f, 0.72f, 1f), Shader.TileMode.CLAMP,
        )
    }

    /** Covers the map behind the title and the numbers, with the app's own evening colours. */
    private val veil = Paint(Paint.DITHER_FLAG).apply {
        shader = LinearGradient(
            0f, 0f, SHARE_WIDTH.toFloat(), SHARE_HEIGHT.toFloat(),
            intArrayOf(0xEB3B3290.toInt(), 0xE6171A35.toInt(), 0xEB0B0D18.toInt()), floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP,
        )
    }

    /** Everything that never changes, painted once, because painting is most of the work of making a video. */
    fun ground(streets: Bitmap?): Bitmap = createBitmap(SHARE_WIDTH, SHARE_HEIGHT).also { bitmap ->
        val canvas = Canvas(bitmap)
        if (streets != null) canvas.drawBitmap(streets, 0f, 0f, null) else painter.grid(canvas, WHOLE)
        canvas.drawRect(WHOLE, shade)
        if (streets != null) {
            val credit = context.getString(R.string.map_credit)
            canvas.drawText(credit, MARGIN, CREDIT_Y, painter.text(20f, 500, 0xCCB4B7CE.toInt()))
        }
    }

    /** Paints the picture for [timeMs] over the [ground]. */
    fun draw(canvas: Canvas, timeMs: Int, ground: Bitmap) {
        val intro = 1f - ease((timeMs - (INTRO_MS - FADE_MS)) / FADE_MS.toFloat())
        val outro = ease((timeMs - INTRO_MS - rideMs) / FADE_MS.toFloat())
        val ride = gentle((timeMs - INTRO_MS) / (rideMs - ARRIVED_MS).toFloat())

        canvas.drawBitmap(ground, 0f, 0f, null)
        if (timeMs >= INTRO_MS - FADE_MS) drawRide(canvas, timeMs, ride, visible = (1f - intro) * (1f - outro))
        if (intro > 0f) drawIntro(canvas, timeMs, intro)
        if (outro > 0f) drawOutro(canvas, timeMs - INTRO_MS - rideMs, outro)
    }

    private fun drawIntro(canvas: Canvas, timeMs: Int, visible: Float) = with(canvas) {
        drawVeil(visible)
        rising(timeMs, 0, 640f, visible) { painter.brand(this, MARGIN, 640f) }
        rising(timeMs, 1, 780f, visible) {
            val size = largestThatFits(title, 104f, 60f, ROOM)
            painter.line(this, title, MARGIN, 780f, ROOM, painter.text(size, 700, tight = true))
        }
        rising(timeMs, 2, 856f, visible) { painter.line(this, subtitle, MARGIN, 856f, ROOM, painter.text(38f, 400, SharePainter.MUTED)) }
        rising(timeMs, 3, 918f, visible) {
            weather?.let { painter.line(this, it, MARGIN, 918f, ROOM, painter.text(38f, 400, SharePainter.MUTED)) }
        }
        if (details.journey.isDemo) {
            rising(timeMs, 4, 980f, visible) {
                drawText(context.getString(R.string.demo_badge), MARGIN, 980f, painter.text(30f, 600, SharePainter.WARM))
            }
        }
    }

    private fun Canvas.drawVeil(visible: Float) {
        veil.alpha = (visible * 255).roundToInt()
        drawRect(WHOLE, veil)
    }

    private fun drawRide(canvas: Canvas, timeMs: Int, progress: Float, visible: Float) {
        val frame = frame
        if (frame != null) {
            painter.route(canvas, replay.drawnUpTo(progress), MAP_AREA, blurs = false, frame::at)
            if (showsEnds) {
                val (x, y) = frame.at(route.points.first().position)
                painter.end(canvas, x, y, isStart = true)
            }
            replay.stops.forEach { stop ->
                val age = timeMs - INTRO_MS - timeOf(stop.progress)
                if (age < 0) return@forEach
                val (x, y) = frame.at(stop.point)
                val size = pop(age / POP_MS)
                canvas.withSave {
                    scale(size, size, x, y)
                    val color = route.shadeByPlay[stop.play.id]?.let { DarkPalette.color(it).toArgb() }
                    painter.marker(this, stop.play.track, numberOf[stop.play.id] ?: stop.index, x, y, color)
                }
            }
            if (progress > 0f && progress < 1f) {
                replay.headAt(progress)?.let(frame::at)?.let { (x, y) ->
                    canvas.drawCircle(x, y, 40f, painter.fill(0x4055A2FF))
                    canvas.drawCircle(x, y, 20f, painter.fill(SharePainter.WHITE))
                    canvas.drawCircle(x, y, 12f, painter.fill(0xFF55A2FF.toInt()))
                }
            } else if (progress >= 1f && showsEnds) {
                val (x, y) = frame.at(route.points.last().position)
                painter.end(canvas, x, y, isStart = false)
            }
        }
        canvas.faded(visible) {
            painter.brand(this, MARGIN, 262f)
            painter.line(this, title, MARGIN, 322f, ROOM, painter.text(44f, 700, tight = true))
            drawSongCard(this, timeMs)
            val done = formatDistance(context, details.journey.distanceM * progress)
            val all = formatDistance(context, details.journey.distanceM)
            drawText(
                context.getString(R.string.reveal_distance, done, all), MARGIN, 1_508f,
                painter.text(30f, 600, SharePainter.MUTED),
            )
            val track = RectF(MARGIN, 1_532f, SHARE_WIDTH - RIGHT_ROOM, 1_540f)
            drawRoundRect(track, 4f, 4f, painter.fill(0x33FFFFFF))
            track.right = track.left + track.width() * progress
            drawRoundRect(track, 4f, 4f, painter.fill(0xFF8F9BFF.toInt()))
        }
    }

    /** The song playing at this point of the line. A new one slides in from below. */
    private fun drawSongCard(canvas: Canvas, timeMs: Int) {
        val at = timeMs - INTRO_MS
        val index = replay.stops.indexOfLast { timeOf(it.progress) <= at }
        if (index < 0) return
        val play = replay.stops[index].play
        val arrived = ease((at - timeOf(replay.stops[index].progress)) / 320f)
        canvas.faded(arrived, RectF(0f, 1_300f, SHARE_WIDTH.toFloat(), 1_490f)) {
            translate(0f, (1f - arrived) * 36f)
            val top = 1_310f
            painter.cover(this, play.track, RectF(MARGIN, top, MARGIN + 136f, top + 136f), 24f)
            val x = MARGIN + 166f
            val room = SHARE_WIDTH - RIGHT_ROOM - x
            painter.line(this, play.track.title, x, top + 60f, room, painter.text(46f, 700, tight = true))
            val under = listOfNotNull(play.track.artist, formatTime(play.startedAtMs, details.journey.zoneId))
            painter.line(this, under.joinToString(" · "), x, top + 108f, room, painter.text(32f, 400, SharePainter.MUTED))
        }
    }

    private fun drawOutro(canvas: Canvas, sinceMs: Int, visible: Float) = with(canvas) {
        drawVeil(visible)
        shareNumbers(context, details).forEachIndexed { i, (value, label) ->
            val y = 640f + i * 230f
            rising(sinceMs, i, y, visible) {
                drawText(value, MARGIN, y, painter.text(118f, 700, tight = true))
                drawText(label, MARGIN, y + 54f, painter.text(36f, 500, SharePainter.MUTED))
            }
        }
        rising(sinceMs, 4, 1_390f, visible) {
            painter.brand(this, MARGIN, 1_390f)
            drawText(context.getString(R.string.tagline), MARGIN, 1_442f, painter.text(32f, 400, SharePainter.MUTED))
        }
    }

    /** When the head of the line reaches [progress], counted from the start of the ride. */
    private fun timeOf(progress: Float): Int {
        // The easing has no simple inverse, and a few halvings are exact enough for a thirtieth of a second.
        var low = 0f
        var high = 1f
        repeat(12) {
            val middle = (low + high) / 2
            if (gentle(middle) < progress) low = middle else high = middle
        }
        return (high * (rideMs - ARRIVED_MS)).roundToInt()
    }

    private fun largestThatFits(value: String, largest: Float, smallest: Float, room: Float): Float {
        val width = painter.text(largest, 700, tight = true).measureText(value)
        return (largest * room / width).coerceIn(smallest, largest)
    }

    /** Fades and lifts in the text whose first line stands at [y]. */
    private fun Canvas.rising(timeMs: Int, order: Int, y: Float, visible: Float, content: Canvas.() -> Unit) {
        val shown = ease((timeMs - 120 - order * 160) / 520f)
        faded(shown * visible, RectF(0f, y - 130f, SHARE_WIDTH.toFloat(), y + 130f)) {
            translate(0f, (1f - shown) * 44f)
            content()
        }
    }

    private inline fun Canvas.faded(visible: Float, area: RectF? = null, content: Canvas.() -> Unit) {
        if (visible <= 0f) return
        val saved = if (visible >= 1f) save() else saveLayerAlpha(area, (visible * 255).roundToInt())
        content()
        restoreToCount(saved)
    }

    private companion object {
        const val INTRO_MS = 2_600
        const val OUTRO_MS = 3_400
        const val FADE_MS = 500
        /** The finished route stays for a moment before the numbers. */
        const val ARRIVED_MS = 900
        const val MS_PER_SONG = 1_700
        const val SHORTEST_RIDE_MS = 8_000
        const val LONGEST_RIDE_MS = 22_000
        const val POP_MS = 380f
        const val MARGIN = 84f
        /** Where other apps show their like and share buttons. */
        const val RIGHT_ROOM = 170f
        const val ROOM = SHARE_WIDTH - 2 * MARGIN
        const val CREDIT_Y = 1_586f
        val WHOLE = RectF(0f, 0f, SHARE_WIDTH.toFloat(), SHARE_HEIGHT.toFloat())
        val MAP_AREA = RectF(150f, 470f, 930f, 1_200f)

        fun ease(t: Float): Float = t.coerceIn(0f, 1f).let { 1f - (1f - it) * (1f - it) * (1f - it) }

        /** Slow at both ends, even in between. */
        fun gentle(t: Float): Float = t.coerceIn(0f, 1f).let { 0.35f * it * it * (3 - 2 * it) + 0.65f * it }

        /** Grows a little too far and settles. */
        fun pop(t: Float): Float {
            val x = t.coerceIn(0f, 1f) - 1f
            return 1f + 2.2f * x * x * x + 1.2f * x * x
        }
    }
}
