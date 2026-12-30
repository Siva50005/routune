package com.routune.app.maps

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector3D
import androidx.compose.animation.core.TwoWayConverter
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.routune.app.R
import com.routune.app.domain.model.GeoPoint
import com.routune.app.domain.usecase.RouteRun
import com.routune.app.presentation.theme.LocalPalette
import com.routune.app.presentation.theme.LocalReduceMotion
import com.routune.app.presentation.theme.RoutunePalette
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.log2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlinx.coroutines.launch

/** Centre in projected metres, and the natural log of pixels per metre so that zooming feels even. */
private data class Camera(val x: Float, val y: Float, val logScale: Float) {
    val scale get() = exp(logScale)
}

private val CameraConverter = TwoWayConverter<Camera, AnimationVector3D>(
    { AnimationVector3D(it.x, it.y, it.logScale) },
    { Camera(it.v1, it.v2, it.v3) },
)

/**
 * The recorded route over OpenStreetMap. Until the streets arrive, and wherever there is no connection, the route is
 * drawn on Routune's own quiet background instead.
 */
@Composable
internal fun DrawnJourneyMap(
    lines: () -> List<RouteRun>,
    focus: MapFocus,
    modifier: Modifier,
    contentPadding: PaddingValues,
    head: () -> GeoPoint?,
    start: GeoPoint?,
    end: GeoPoint?,
    songs: List<MapSong>,
    isSongVisible: (MapSong) -> Boolean,
    isCompact: Boolean,
    selectedPlayId: String?,
    onSongClick: (String) -> Unit,
) {
    val palette = LocalPalette.current
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val reduceMotion = LocalReduceMotion.current
    val covers = rememberCovers(songs)
    val origin = start ?: when (focus) {
        is MapFocus.Fit -> focus.points.firstOrNull()
        is MapFocus.Place -> focus.point
        is MapFocus.Follow -> null
    } ?: GeoPoint(0.0, 0.0)
    val projection = remember(origin) { LocalProjection(origin) }
    val description = stringResource(R.string.map_description)

    BoxWithConstraints(modifier.clipToBounds().semantics { contentDescription = description }) {
        val width = constraints.maxWidth.toFloat()
        val height = constraints.maxHeight.toFloat()
        val area = with(density) {
            Rect(
                left = contentPadding.calculateStartPadding(direction).toPx(),
                top = contentPadding.calculateTopPadding().toPx(),
                right = width - contentPadding.calculateEndPadding(direction).toPx(),
                bottom = height - contentPadding.calculateBottomPadding().toPx(),
            )
        }
        val margin = with(density) { 52.dp.toPx() }

        fun fit(bounds: Rect): Camera {
            val scale = min(
                (area.width - 2 * margin).coerceAtLeast(1f) / max(bounds.width, MIN_SPAN_M),
                (area.height - 2 * margin).coerceAtLeast(1f) / max(bounds.height, MIN_SPAN_M),
            )
            return Camera(bounds.center.x, bounds.center.y, ln(scale))
        }

        fun span(point: GeoPoint, spanM: Double): Camera {
            val at = projection.project(point)
            return Camera(at.x, at.y, ln(area.width.coerceAtLeast(1f) / spanM.toFloat()))
        }

        fun target(): Camera? = when (focus) {
            is MapFocus.Fit -> projection.bounds(focus.points)?.let(::fit)
            is MapFocus.Place -> span(focus.point, focus.spanM)
            is MapFocus.Follow -> head()?.let { span(it, focus.spanM) }
        }

        val camera = remember(projection) { Animatable(target() ?: Camera(0f, 0f, 0f), CameraConverter) }
        val scope = rememberCoroutineScope()
        val currentHead by rememberUpdatedState(head)

        LaunchedEffect(focus, area, projection) {
            if (focus is MapFocus.Follow) {
                while (true) {
                    withFrameNanos { }
                    val to = currentHead()?.let { span(it, focus.spanM) } ?: continue
                    val now = camera.value
                    // Closing a fixed part of the distance each frame gives a camera that glides after the line.
                    camera.snapTo(
                        Camera(
                            now.x + (to.x - now.x) * FOLLOW,
                            now.y + (to.y - now.y) * FOLLOW,
                            now.logScale + (to.logScale - now.logScale) * FOLLOW / 2,
                        ),
                    )
                }
            } else {
                val to = target() ?: return@LaunchedEffect
                if (reduceMotion) camera.snapTo(to) else camera.animateTo(to, spring(stiffness = 60f))
            }
        }

        fun toScreen(flat: Offset): Offset {
            val c = camera.value
            return Offset(area.center.x + (flat.x - c.x) * c.scale, area.center.y + (flat.y - c.y) * c.scale)
        }

        val showsStreets = LocalMapKind.current == MapKind.STREETS
        var hasStreets by remember { mutableStateOf(false) }
        if (showsStreets) {
            StreetMap(
                view = {
                    val c = camera.value
                    // The camera looks at the middle of the free area. The map wants the middle of the whole view.
                    val x = c.x + (width / 2 - area.center.x) / c.scale
                    val y = c.y + (height / 2 - area.center.y) / c.scale
                    StreetView(projection.unproject(Offset(x, y)), projection.zoom(c.scale.toDouble() / density.density))
                },
                isDark = palette.isDark,
                onReady = { hasStreets = true },
                modifier = Modifier.fillMaxSize(),
            )
        }
        val ground by animateFloatAsState(if (hasStreets) 0f else 1f, tween(500), label = "ground")
        if (ground > 0f) {
            Canvas(Modifier.fillMaxSize().graphicsLayer { alpha = ground }) { drawGround(palette, camera.value, area.center) }
        }
        Canvas(
            Modifier.fillMaxSize().pointerInput(projection) {
                detectTransformGestures { centroid, pan, zoom, _ ->
                    val c = camera.value
                    val scale = (c.scale * zoom).coerceIn(MIN_SCALE, MAX_SCALE)
                    // Keep the ground under the fingers where it is while zooming.
                    val anchorX = c.x + (centroid.x - area.center.x) / c.scale
                    val anchorY = c.y + (centroid.y - area.center.y) / c.scale
                    val next = Camera(
                        anchorX - (centroid.x + pan.x - area.center.x) / scale,
                        anchorY - (centroid.y + pan.y - area.center.y) / scale,
                        ln(scale),
                    )
                    scope.launch { camera.snapTo(next) }
                }
            },
        ) {
            val paths = lines().filter { it.points.size > 1 }.map { run ->
                Path().apply {
                    run.points.forEachIndexed { i, point ->
                        val at = toScreen(projection.project(point))
                        if (i == 0) moveTo(at.x, at.y) else lineTo(at.x, at.y)
                    }
                } to run.shade?.let(palette::color)
            }
            drawRoute(paths, palette)
        }

        /** Centres its content on a place, following the camera in the layout phase. */
        fun Modifier.at(place: () -> GeoPoint?) = layout { measurable, constraints ->
            val placeable = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
            layout(0, 0) {
                val at = place()?.let { toScreen(projection.project(it)) } ?: return@layout
                placeable.place((at.x - placeable.width / 2).toInt(), (at.y - placeable.height / 2).toInt())
            }
        }

        if (showsStreets) MapCredit(Modifier.align(Alignment.BottomStart).padding(contentPadding))
        start?.let { EndMarker(isStart = true, Modifier.at { it }) }
        end?.let { EndMarker(isStart = false, Modifier.at { it }) }
        Box(Modifier.at { head() }) { HeadMarker() }
        songs.forEach { song ->
            key(song.playId) {
                val visible by remember(song, isSongVisible) { derivedStateOf { isSongVisible(song) } }
                val scale = animateFloatAsState(
                    if (visible) 1f else 0f,
                    if (reduceMotion) spring(stiffness = 100_000f) else spring(dampingRatio = 0.62f, stiffness = 320f),
                    label = "marker",
                )
                val isSelected = song.playId == selectedPlayId
                if (visible || scale.value > 0f) {
                    val label = stringResource(R.string.map_song_marker, song.index, song.track.title)
                    Box(
                        Modifier
                            .zIndex(if (isSelected) 1_000f else song.index.toFloat())
                            .at { song.point }
                            .graphicsLayer {
                                scaleX = scale.value
                                scaleY = scale.value
                            }
                            .clickable(
                                interactionSource = null,
                                indication = null,
                                onClickLabel = null,
                                role = Role.Button,
                            ) { onSongClick(song.playId) }
                            .semantics { contentDescription = label },
                    ) {
                        SongMarker(song, song.track.artworkFile?.let(covers::get), isSelected, isCompact)
                    }
                }
            }
        }
    }
}

/** A faint grid that keeps its density at every zoom level, so movement and scale can be felt. */
private fun DrawScope.drawGround(palette: RoutunePalette, camera: Camera, centre: Offset) {
    drawRect(palette.mapGround)
    val wantedM = GRID_DP.dp.toPx() / camera.scale
    val level = log2(wantedM)
    val stepM = 2f.pow(floor(level))
    // The finer lines fade out as they get too close together, and are gone when the next level takes over.
    val fade = 1f - (level - floor(level))
    fun grid(step: Float, alpha: Float) {
        val stepPx = step * camera.scale
        val firstX = (centre.x - camera.x * camera.scale).mod(stepPx)
        val firstY = (centre.y - camera.y * camera.scale).mod(stepPx)
        var x = firstX
        while (x < size.width) {
            drawLine(palette.mapGrid, Offset(x, 0f), Offset(x, size.height), 1.dp.toPx(), alpha = alpha)
            x += stepPx
        }
        var y = firstY
        while (y < size.height) {
            drawLine(palette.mapGrid, Offset(0f, y), Offset(size.width, y), 1.dp.toPx(), alpha = alpha)
            y += stepPx
        }
    }
    grid(stepM, fade * 0.7f)
    grid(stepM * 2, 0.7f)
    drawRect(
        Brush.radialGradient(
            listOf(palette.glowViolet.copy(alpha = palette.glowViolet.alpha * 0.6f), palette.glowViolet.copy(alpha = 0f)),
            center = Offset(size.width * 0.5f, size.height * 0.35f),
            radius = size.maxDimension * 0.6f,
        ),
    )
}

/** Three strokes: a wide faint halo, a tighter one, and the bright line itself. */
internal fun DrawScope.drawRoute(
    /** Each with its own colour, or null for the route's usual gradient. */
    paths: List<Pair<Path, Color?>>,
    palette: RoutunePalette,
    width: Float = 5.dp.toPx(),
) {
    if (paths.isEmpty()) return
    val bounds = paths.map { it.first.getBounds() }.reduce { a, b ->
        Rect(min(a.left, b.left), min(a.top, b.top), max(a.right, b.right), max(a.bottom, b.bottom))
    }
    // A gradient needs two different ends, which a perfectly still route doesn't have.
    val brush = Brush.linearGradient(
        listOf(palette.routeStart, palette.routeEnd),
        start = bounds.topLeft,
        end = Offset(bounds.right + 1f, bounds.bottom + 1f),
    )
    listOf(width * 4.2f to 0.10f, width * 2.3f to 0.20f, width to 1f).forEach { (stroke, alpha) ->
        paths.forEach { (path, color) ->
            // Round ends of two faint strokes would add up to a bright dot wherever the colour changes.
            val cap = if (color != null && alpha < 1f) StrokeCap.Butt else StrokeCap.Round
            drawPath(path, color?.let(::SolidColor) ?: brush, alpha, Stroke(stroke, cap = cap, join = StrokeJoin.Round))
        }
    }
}

private const val FOLLOW = 0.07f
private const val MIN_SPAN_M = 250f
private const val MIN_SCALE = 1e-4f
private const val MAX_SCALE = 12f
private const val GRID_DP = 56
