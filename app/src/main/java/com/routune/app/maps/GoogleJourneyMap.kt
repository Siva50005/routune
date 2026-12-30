package com.routune.app.maps

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.JointType
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.LatLngBounds
import com.google.android.gms.maps.model.MapStyleOptions
import com.google.android.gms.maps.model.RoundCap
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.MapProperties
import com.google.maps.android.compose.MapUiSettings
import com.google.maps.android.compose.MarkerComposable
import com.google.maps.android.compose.Polyline
import com.google.maps.android.compose.rememberCameraPositionState
import com.google.maps.android.compose.rememberUpdatedMarkerState
import com.routune.app.R
import com.routune.app.domain.model.GeoPoint
import com.routune.app.domain.usecase.RouteRun
import com.routune.app.domain.usecase.lerp
import com.routune.app.presentation.theme.LocalPalette
import com.routune.app.presentation.theme.LocalReduceMotion
import kotlin.math.cos
import kotlin.math.log2

private fun GeoPoint.latLng() = LatLng(latitude, longitude)

@Composable
internal fun GoogleJourneyMap(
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
    val reduceMotion = LocalReduceMotion.current
    val covers = rememberCovers(songs)
    val camera = rememberCameraPositionState()
    var isLoaded by remember { mutableStateOf(false) }
    var widthDp by remember { mutableStateOf(360f) }
    val currentLines by rememberUpdatedState(lines)
    val currentHead by rememberUpdatedState(head)
    val drawn by remember { derivedStateOf { currentLines() } }
    val headPoint by remember { derivedStateOf { currentHead() } }
    val style = remember(palette.isDark) { MapStyleOptions(if (palette.isDark) DarkMapStyle else LightMapStyle) }

    fun zoomFor(point: GeoPoint, spanM: Double): Float {
        val metresAroundEarth = EARTH_AROUND_M * cos(Math.toRadians(point.latitude))
        return log2(metresAroundEarth * widthDp / TILE_DP / spanM).toFloat().coerceIn(2f, 19f)
    }

    GoogleMap(
        modifier = modifier.onSizeChanged { widthDp = it.width / density.density },
        cameraPositionState = camera,
        properties = remember(style) { MapProperties(mapStyleOptions = style) },
        uiSettings = remember {
            MapUiSettings(zoomControlsEnabled = false, mapToolbarEnabled = false, compassEnabled = false)
        },
        contentDescription = stringResource(R.string.map_description),
        // Also moves Google's logo clear of the panels. It has to stay visible.
        contentPadding = contentPadding,
        onMapLoaded = { isLoaded = true },
    ) {
        val width = with(density) { 5.dp.toPx() }
        drawn.filter { it.points.size > 1 }.forEach { run ->
            val points = run.points.map { it.latLng() }
            val color = run.shade?.let(palette::color) ?: palette.routeStart
            RouteStroke(points, color.copy(alpha = 0.14f), width * 4)
            RouteStroke(points, color.copy(alpha = 0.28f), width * 2.2f)
            RouteStroke(points, color, width)
        }
        start?.let { point ->
            MarkerComposable(state = rememberUpdatedMarkerState(point.latLng()), anchor = Centre) { EndMarker(isStart = true) }
        }
        end?.let { point ->
            MarkerComposable(state = rememberUpdatedMarkerState(point.latLng()), anchor = Centre) { EndMarker(isStart = false) }
        }
        headPoint?.let { point ->
            MarkerComposable(state = rememberUpdatedMarkerState(point.latLng()), anchor = Centre, zIndex = 500f) { HeadMarker() }
        }
        songs.forEach { song ->
            key(song.playId) {
                val visible by remember(song, isSongVisible) { derivedStateOf { isSongVisible(song) } }
                // The marker is a bitmap, so it fades in: scaling would mean drawing a new one for every frame.
                val alpha by animateFloatAsState(if (visible) 1f else 0f, tween(if (reduceMotion) 0 else 350), label = "marker")
                val isSelected = song.playId == selectedPlayId
                val cover = song.track.artworkFile?.let(covers::get)
                if (alpha > 0f) {
                    MarkerComposable(
                        keys = arrayOf(song, isSelected, isCompact, cover ?: Unit),
                        state = rememberUpdatedMarkerState(song.point.latLng()),
                        contentDescription = stringResource(R.string.map_song_marker, song.index, song.track.title),
                        alpha = alpha,
                        anchor = Centre,
                        zIndex = if (isSelected) 1_000f else song.index.toFloat(),
                        onClick = {
                            onSongClick(song.playId)
                            true
                        },
                    ) { SongMarker(song, cover, isSelected, isCompact) }
                }
            }
        }
    }

    // Camera moves made before the map has loaded fail.
    LaunchedEffect(isLoaded, focus, contentPadding) {
        if (!isLoaded) return@LaunchedEffect
        when (focus) {
            is MapFocus.Fit -> {
                if (focus.points.isEmpty()) return@LaunchedEffect
                val margin = with(density) { 52.dp.roundToPx() }
                val update = if (focus.points.distinct().size == 1) {
                    CameraUpdateFactory.newLatLngZoom(focus.points.first().latLng(), 16f)
                } else {
                    val bounds = LatLngBounds.builder().apply { focus.points.forEach { include(it.latLng()) } }.build()
                    CameraUpdateFactory.newLatLngBounds(bounds, margin)
                }
                if (reduceMotion) camera.move(update) else camera.animate(update, 1_100)
            }

            is MapFocus.Place -> {
                val zoom = zoomFor(focus.point, focus.spanM)
                val update = CameraUpdateFactory.newLatLngZoom(focus.point.latLng(), zoom)
                if (reduceMotion) camera.move(update) else camera.animate(update, 900)
            }

            is MapFocus.Follow -> while (true) {
                withFrameNanos { }
                val to = currentHead() ?: continue
                val now = camera.position
                val centre = lerp(GeoPoint(now.target.latitude, now.target.longitude), to, FOLLOW)
                val zoom = now.zoom + (zoomFor(to, focus.spanM) - now.zoom) * FOLLOW.toFloat() / 2
                camera.move(CameraUpdateFactory.newCameraPosition(CameraPosition.fromLatLngZoom(centre.latLng(), zoom)))
            }
        }
    }
}

@Composable
@com.google.maps.android.compose.GoogleMapComposable
private fun RouteStroke(points: List<LatLng>, color: Color, width: Float) {
    Polyline(
        points = points,
        color = color,
        width = width,
        jointType = JointType.ROUND,
        startCap = RoundCap(),
        endCap = RoundCap(),
    )
}

private val Centre = Offset(0.5f, 0.5f)
private const val FOLLOW = 0.07
private const val EARTH_AROUND_M = 40_075_016.0
private const val TILE_DP = 256.0
