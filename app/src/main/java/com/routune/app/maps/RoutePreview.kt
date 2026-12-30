package com.routune.app.maps

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.unit.dp
import com.routune.app.domain.model.RoutePoint
import com.routune.app.domain.usecase.toLines
import com.routune.app.presentation.theme.LocalPalette
import kotlin.math.max
import kotlin.math.min

/** A small still picture of a route for lists. A real map in every row would be slow and cost map loads. */
@Composable
fun RoutePreview(points: List<RoutePoint>, modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    val flat = remember(points) {
        val projection = points.firstOrNull()?.let { LocalProjection(it.position) } ?: return@remember emptyList()
        points.toLines().map { line -> line.map(projection::project) }
    }
    Canvas(modifier.background(Brush.linearGradient(listOf(palette.cardRaised, palette.mapGround)))) {
        val all = flat.flatten()
        if (all.size < 2) return@Canvas
        val left = all.minOf { it.x }
        val top = all.minOf { it.y }
        val w = max(all.maxOf { it.x } - left, 1f)
        val h = max(all.maxOf { it.y } - top, 1f)
        val margin = size.minDimension * 0.17f
        val scale = min((size.width - 2 * margin) / w, (size.height - 2 * margin) / h)
        fun place(p: Offset) = Offset(
            (size.width - w * scale) / 2 + (p.x - left) * scale,
            (size.height - h * scale) / 2 + (p.y - top) * scale,
        )
        val paths = flat.filter { it.size > 1 }.map { line ->
            Path().apply {
                line.map(::place).forEachIndexed { i, p -> if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) }
            }
        }
        drawRoute(paths.map { it to null }, palette, width = 3.dp.toPx())
        drawCircle(palette.markerBorder, 4.dp.toPx(), place(all.first()))
        drawCircle(palette.routeStart, 2.5.dp.toPx(), place(all.first()))
        drawCircle(palette.markerBorder, 4.dp.toPx(), place(all.last()))
        drawCircle(palette.routeEnd, 2.5.dp.toPx(), place(all.last()))
    }
}
