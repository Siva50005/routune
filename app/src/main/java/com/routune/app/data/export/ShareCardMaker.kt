package com.routune.app.data.export

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.content.FileProvider
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withClip
import com.routune.app.R
import com.routune.app.data.artwork.ArtworkStore
import com.routune.app.di.IoDispatcher
import com.routune.app.domain.model.GeoPoint
import com.routune.app.domain.model.JourneyDetails
import com.routune.app.domain.model.PlaybackEvent
import com.routune.app.domain.model.Track
import com.routune.app.domain.usecase.JourneyDetailsForShare
import com.routune.app.domain.usecase.hideEnds
import com.routune.app.domain.usecase.journeyStats
import com.routune.app.domain.usecase.simplify
import com.routune.app.domain.usecase.smooth
import com.routune.app.domain.usecase.toLines
import com.routune.app.maps.LocalProjection
import com.routune.app.presentation.components.defaultTitle
import com.routune.app.presentation.components.formatDistance
import com.routune.app.presentation.components.formatDuration
import com.routune.app.presentation.components.formatLongDate
import com.routune.app.presentation.components.placeholderColors
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import javax.inject.Inject
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

data class ShareCardOptions(val hideEnds: Boolean)

class ShareCard(val bitmap: Bitmap, val file: File)

/**
 * Draws the picture a user can share. It is made on the phone from Routune's own data, without Google's map
 * tiles, so it needs no connection and nothing leaves the phone until the user picks an app to share it with.
 */
class ShareCardMaker @Inject constructor(
    @ApplicationContext private val context: Context,
    private val artwork: ArtworkStore,
    @param:IoDispatcher private val io: CoroutineDispatcher,
) {
    /** Null when the phone has no room for the picture. */
    suspend fun create(details: JourneyDetails, options: ShareCardOptions): ShareCard? = withContext(io) {
        val bitmap = createBitmap(WIDTH, HEIGHT)
        draw(Canvas(bitmap), details, options)
        val file = File(sharedFolder(context).apply { mkdirs() }, "routune-journey.png")
        try {
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            ShareCard(bitmap, file)
        } catch (e: IOException) {
            null
        }
    }

    fun shareIntent(card: ShareCard): Intent {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.share", card.file)
        val send = Intent(Intent.ACTION_SEND)
            .setType("image/png")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = ClipData.newRawUri(null, uri)
        return Intent.createChooser(send, context.getString(R.string.share_journey))
    }

    private val inter: Typeface? by lazy { ResourcesCompat.getFont(context, R.font.inter) }

    private fun text(size: Float, weight: Int, color: Int = WHITE, tight: Boolean = false) =
        TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = inter
            fontVariationSettings = "'wght' $weight, 'opsz' ${if (size > 40) 32 else 14}"
            textSize = size
            this.color = color
            if (tight) letterSpacing = -0.02f
        }

    private fun draw(canvas: Canvas, details: JourneyDetails, options: ShareCardOptions) {
        val journey = details.journey
        val stats = journeyStats(details)
        drawBackground(canvas)

        val brand = text(30f, 700).apply { letterSpacing = 0.22f }
        canvas.drawText(context.getString(R.string.app_name).uppercase(), MARGIN, 128f, brand)
        if (journey.isDemo) {
            val label = text(26f, 600, WARM)
            val demo = context.getString(R.string.demo_badge)
            canvas.drawText(demo, WIDTH - MARGIN - label.measureText(demo), 128f, label)
        }

        val title = journey.title ?: defaultTitle(context, journey.startedAtMs, journey.zoneId)
        canvas.drawLine(title, MARGIN, 236f, WIDTH - 2 * MARGIN, text(76f, 700, tight = true))
        canvas.drawText(formatLongDate(journey.startedAtMs, journey.zoneId), MARGIN, 294f, text(34f, 400, MUTED))

        val shown = JourneyDetailsForShare(details.points, details.plays)
            .let { if (options.hideEnds) hideEnds(it, privateRadiusM(journey.distanceM)) else it }
        val panel = RectF(MARGIN, 350f, WIDTH - MARGIN, 1190f)
        drawRoutePanel(canvas, panel, shown, showEnds = !options.hideEnds, numbers = details.plays)

        val column = (WIDTH - 2 * MARGIN) / 3
        listOf(
            formatDistance(context, stats.distanceM) to context.getString(R.string.stat_distance),
            formatDuration(context, stats.durationMs) to context.getString(R.string.stat_duration),
            stats.songCount.toString() to context.resources.getQuantityString(R.plurals.songs_label, stats.songCount),
        ).forEachIndexed { i, (value, label) ->
            val x = MARGIN + column * i
            canvas.drawLine(value, x, 1300f, column - 20f, text(56f, 700, tight = true))
            canvas.drawText(label, x, 1346f, text(28f, 500, MUTED))
        }

        // Songs heard for longest stand for the journey. Ones added by hand follow in order.
        val songs = details.plays.distinctBy { it.track.id }.sortedByDescending { it.listenedMs }.take(MAX_SONGS)
        songs.forEachIndexed { i, play -> drawSong(canvas, play.track, 1412f + i * 126f) }

        val tagline = context.getString(R.string.tagline)
        canvas.drawText(tagline, MARGIN, HEIGHT - 70f, text(28f, 500, MUTED))
    }

    private fun drawBackground(canvas: Canvas) {
        val w = WIDTH.toFloat()
        val h = HEIGHT.toFloat()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
        paint.shader = LinearGradient(0f, 0f, 0f, h, 0xFF171A35.toInt(), 0xFF090B14.toInt(), Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, w, h, paint)
        fun glow(x: Float, y: Float, radius: Float, color: Int) {
            paint.shader = RadialGradient(x, y, radius, color, color and 0x00FFFFFF, Shader.TileMode.CLAMP)
            // Only where the glow reaches: gradients are the slow part of the picture.
            canvas.drawRect(max(0f, x - radius), max(0f, y - radius), min(w, x + radius), min(h, y + radius), paint)
        }
        glow(80f, 60f, 1000f, 0x70635AD6)
        glow(w, 900f, 900f, 0x503A74E0)
        glow(100f, h, 800f, 0x30FFA46B)
    }

    private fun drawRoutePanel(
        canvas: Canvas,
        panel: RectF,
        shown: JourneyDetailsForShare,
        showEnds: Boolean,
        numbers: List<PlaybackEvent>,
    ) {
        val corner = 56f
        val outline = Path().apply { addRoundRect(panel, corner, corner, Path.Direction.CW) }
        canvas.withClip(outline) {
            drawColor(0xFF0E1122.toInt())
            val grid = Paint().apply { color = 0xFF1B2039.toInt(); strokeWidth = 2f }
            var x = panel.left
            while (x < panel.right) {
                drawLine(x, panel.top, x, panel.bottom, grid)
                x += 74f
            }
            var y = panel.top
            while (y < panel.bottom) {
                drawLine(panel.left, y, panel.right, y, grid)
                y += 74f
            }
        }
        canvas.drawPath(
            outline,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2f; color = 0x33FFFFFF },
        )

        val lines = simplify(smooth(shown.points), 8.0).toLines()
        val all = lines.flatten()
        if (all.size < 2) {
            val note = text(32f, 500, MUTED)
            val message = context.getString(R.string.share_no_route)
            canvas.drawText(message, panel.centerX() - note.measureText(message) / 2, panel.centerY(), note)
            return
        }
        val projection = LocalProjection(all.first())
        val bounds = requireNotNull(projection.bounds(all)) { "Checked above that there are points" }
        val inset = 120f
        val scale = min(
            (panel.width() - 2 * inset) / max(bounds.width, MIN_SPAN_M),
            (panel.height() - 2 * inset) / max(bounds.height, MIN_SPAN_M),
        )
        fun place(point: GeoPoint): Pair<Float, Float> {
            val at = projection.project(point)
            return panel.centerX() + (at.x - bounds.center.x) * scale to
                panel.centerY() + (at.y - bounds.center.y) * scale
        }

        val path = Path()
        lines.filter { it.size > 1 }.forEach { line ->
            line.map(::place).forEachIndexed { i, (px, py) -> if (i == 0) path.moveTo(px, py) else path.lineTo(px, py) }
        }
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            shader = LinearGradient(
                panel.left, panel.top, panel.right, panel.bottom, ROUTE_START, ROUTE_END, Shader.TileMode.CLAMP,
            )
        }
        stroke.strokeWidth = 34f
        stroke.alpha = 110
        stroke.maskFilter = BlurMaskFilter(26f, BlurMaskFilter.Blur.NORMAL)
        canvas.drawPath(path, stroke)
        stroke.maskFilter = null
        stroke.alpha = 255
        stroke.strokeWidth = 13f
        canvas.drawPath(path, stroke)

        if (showEnds) {
            listOf(all.first() to ROUTE_START, all.last() to ROUTE_END).forEach { (point, color) ->
                val (px, py) = place(point)
                canvas.drawCircle(px, py, 22f, fill(WHITE))
                canvas.drawCircle(px, py, 14f, fill(color))
            }
        }
        shown.plays.forEach { play ->
            val (px, py) = place(play.location?.point ?: return@forEach)
            val half = 40f
            val frame = RectF(px - half, py - half, px + half, py + half)
            canvas.drawRoundRect(frame, 22f, 22f, fill(WHITE))
            frame.inset(5f, 5f)
            drawCover(canvas, play.track, frame, 17f)
            val number = (numbers.indexOfFirst { it.id == play.id } + 1).toString()
            val label = text(22f, 700)
            canvas.drawCircle(px + half - 4, py + half - 4, 19f, fill(0xFF6B5AE8.toInt()))
            canvas.drawText(number, px + half - 4 - label.measureText(number) / 2, py + half + 4, label)
        }
    }

    private fun drawSong(canvas: Canvas, track: Track, top: Float) {
        drawCover(canvas, track, RectF(MARGIN, top, MARGIN + 96f, top + 96f), 16f)
        val x = MARGIN + 124f
        val room = WIDTH - MARGIN - x
        if (track.artist == null) {
            canvas.drawLine(track.title, x, top + 60f, room, text(36f, 600))
        } else {
            canvas.drawLine(track.title, x, top + 42f, room, text(36f, 600))
            canvas.drawLine(track.artist, x, top + 82f, room, text(29f, 400, MUTED))
        }
    }

    private fun drawCover(canvas: Canvas, track: Track, frame: RectF, corner: Float) {
        val cover = track.artworkFile?.let { BitmapFactory.decodeFile(artwork.file(it).path) }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        if (cover != null) {
            val fit = Matrix().apply {
                setRectToRect(
                    RectF(0f, 0f, cover.width.toFloat(), cover.height.toFloat()), frame, Matrix.ScaleToFit.CENTER,
                )
            }
            canvas.withClip(Path().apply { addRoundRect(frame, corner, corner, Path.Direction.CW) }) {
                drawBitmap(cover, fit, paint)
            }
            return
        }
        val (from, to) = placeholderColors(track.id)
        paint.shader = LinearGradient(
            frame.left, frame.top, frame.right, frame.bottom, from.toArgbInt(), to.toArgbInt(), Shader.TileMode.CLAMP,
        )
        canvas.drawRoundRect(frame, corner, corner, paint)
        val note = ResourcesCompat.getDrawable(context.resources, R.drawable.ic_music_note, null) ?: return
        val inset = frame.width() * 0.27f
        note.setBounds(
            (frame.left + inset).toInt(), (frame.top + inset).toInt(),
            (frame.right - inset).toInt(), (frame.bottom - inset).toInt(),
        )
        note.draw(canvas)
    }

    private fun Canvas.drawLine(value: String, x: Float, y: Float, room: Float, paint: TextPaint) {
        drawText(TextUtils.ellipsize(value, paint, room, TextUtils.TruncateAt.END).toString(), x, y, paint)
    }

    private fun fill(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }

    private fun androidx.compose.ui.graphics.Color.toArgbInt() =
        android.graphics.Color.argb(alpha, red, green, blue)

    companion object {
        private const val WIDTH = 1080
        private const val HEIGHT = 1920
        private const val MARGIN = 72f
        private const val MAX_SONGS = 3
        private const val MIN_SPAN_M = 200f
        private const val WHITE = -1
        private const val MUTED = 0xFFB4B7CE.toInt()
        private const val WARM = 0xFFFFB58A.toInt()
        private const val ROUTE_START = 0xFF9C8CFF.toInt()
        private const val ROUTE_END = 0xFF55A2FF.toInt()

        /** Enough to hide a home or an office. Short journeys give up less, or there would be nothing left. */
        fun privateRadiusM(distanceM: Double): Double = min(400.0, distanceM * 0.2)

        fun sharedFolder(context: Context) = File(context.cacheDir, "shared")
    }
}
