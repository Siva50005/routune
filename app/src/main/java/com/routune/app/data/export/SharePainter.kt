package com.routune.app.data.export

import android.content.Context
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
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.withClip
import com.routune.app.R
import com.routune.app.data.artwork.ArtworkStore
import com.routune.app.domain.model.GeoPoint
import com.routune.app.domain.model.Track
import com.routune.app.domain.usecase.RouteRun
import com.routune.app.presentation.components.placeholderColors
import com.routune.app.presentation.theme.DarkPalette
import kotlin.math.max
import kotlin.math.min

/** What the shared picture and the shared video are painted with. Always in the dark colours. */
internal class SharePainter(private val context: Context, private val artwork: ArtworkStore) {
    private val inter: Typeface? by lazy { ResourcesCompat.getFont(context, R.font.inter) }
    private val covers = mutableMapOf<String, Bitmap?>()

    fun text(size: Float, weight: Int, color: Int = WHITE, tight: Boolean = false) =
        TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = inter
            fontVariationSettings = "'wght' $weight, 'opsz' ${if (size > 40) 32 else 14}"
            textSize = size
            this.color = color
            if (tight) letterSpacing = -0.02f
        }

    fun fill(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }

    /** One line of text, cut off with dots where [room] ends. */
    fun line(canvas: Canvas, value: String, x: Float, y: Float, room: Float, paint: TextPaint) {
        canvas.drawText(TextUtils.ellipsize(value, paint, room, TextUtils.TruncateAt.END).toString(), x, y, paint)
    }

    fun brand(canvas: Canvas, x: Float, y: Float) {
        val brand = text(30f, 700).apply { letterSpacing = 0.22f }
        canvas.drawText(context.getString(R.string.app_name).uppercase(), x, y, brand)
    }

    fun background(canvas: Canvas) {
        val w = SHARE_WIDTH.toFloat()
        val h = SHARE_HEIGHT.toFloat()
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

    /** A faint grid, for when there are no streets. */
    fun grid(canvas: Canvas, area: RectF) {
        canvas.drawRect(area, fill(0xFF0E1122.toInt()))
        val grid = Paint().apply { color = 0xFF1B2039.toInt(); strokeWidth = 2f }
        var x = area.left
        while (x < area.right) {
            canvas.drawLine(x, area.top, x, area.bottom, grid)
            x += 74f
        }
        var y = area.top
        while (y < area.bottom) {
            canvas.drawLine(area.left, y, area.right, y, grid)
            y += 74f
        }
    }

    /** [gradient] is where the usual colours run from corner to corner. Blurring looks best, but takes longer. */
    fun route(canvas: Canvas, runs: List<RouteRun>, gradient: RectF, blurs: Boolean, place: (GeoPoint) -> Pair<Float, Float>) {
        val paths = runs.filter { it.points.size > 1 }.map { run ->
            Path().apply {
                run.points.map(place).forEachIndexed { i, (px, py) -> if (i == 0) moveTo(px, py) else lineTo(px, py) }
            } to run.shade?.let { DarkPalette.color(it).toArgb() }
        }
        val usual = LinearGradient(
            gradient.left, gradient.top, gradient.right, gradient.bottom, ROUTE_START, ROUTE_END, Shader.TileMode.CLAMP,
        )
        fun stroke(width: Float, alpha: Int, blur: Float?) {
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeJoin = Paint.Join.ROUND
                strokeWidth = width
                maskFilter = blur?.let { BlurMaskFilter(it, BlurMaskFilter.Blur.NORMAL) }
            }
            paths.forEach { (path, color) ->
                paint.shader = usual.takeIf { color == null }
                paint.color = color ?: WHITE
                paint.alpha = alpha
                paint.strokeCap = if (color != null && alpha < 255) Paint.Cap.BUTT else Paint.Cap.ROUND
                canvas.drawPath(path, paint)
            }
        }
        if (blurs) {
            stroke(34f, 110, 26f)
        } else {
            stroke(46f, 28, null)
            stroke(28f, 56, null)
        }
        stroke(13f, 255, null)
    }

    fun end(canvas: Canvas, x: Float, y: Float, isStart: Boolean) {
        canvas.drawCircle(x, y, 22f, fill(WHITE))
        canvas.drawCircle(x, y, 14f, fill(if (isStart) ROUTE_START else ROUTE_END))
    }

    /** A cover on the map, with its number in the list. */
    fun marker(canvas: Canvas, track: Track, number: Int, x: Float, y: Float, color: Int? = null) {
        val half = 40f
        val frame = RectF(x - half, y - half, x + half, y + half)
        canvas.drawRoundRect(frame, 22f, 22f, fill(WHITE))
        frame.inset(5f, 5f)
        cover(canvas, track, frame, 17f)
        val label = text(22f, 700, if (color == null) WHITE else DarkPalette.onRoute.toArgb())
        canvas.drawCircle(x + half - 4, y + half - 4, 19f, fill(color ?: 0xFF6B5AE8.toInt()))
        canvas.drawText(number.toString(), x + half - 4 - label.measureText(number.toString()) / 2, y + half + 4, label)
    }

    fun cover(canvas: Canvas, track: Track, frame: RectF, corner: Float) {
        val cover = track.artworkFile?.let { name -> covers.getOrPut(name) { BitmapFactory.decodeFile(artwork.file(name).path) } }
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
            frame.left, frame.top, frame.right, frame.bottom, from.toArgb(), to.toArgb(), Shader.TileMode.CLAMP,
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

    companion object {
        const val WHITE = -1
        const val MUTED = 0xFFB4B7CE.toInt()
        const val WARM = 0xFFFFB58A.toInt()
        private const val ROUTE_START = 0xFF9C8CFF.toInt()
        private const val ROUTE_END = 0xFF55A2FF.toInt()
    }
}

internal const val SHARE_WIDTH = 1080
internal const val SHARE_HEIGHT = 1920
