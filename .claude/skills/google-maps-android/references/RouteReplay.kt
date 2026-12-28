package com.routune.reference.maps

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.GoogleMapOptions
import com.google.android.gms.maps.model.JointType
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.LatLngBounds
import com.google.android.gms.maps.model.RoundCap
import com.google.maps.android.compose.AdvancedMarker
import com.google.maps.android.compose.ComposeMapColorScheme
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.MapUiSettings
import com.google.maps.android.compose.Polyline
import com.google.maps.android.compose.rememberCameraPositionState
import com.google.maps.android.compose.rememberUpdatedMarkerState
import kotlin.math.floor

/** Route points up to [progress] (0..1 by point count), ending on an interpolated head. */
fun routeUpTo(route: List<LatLng>, progress: Float): List<LatLng> {
    if (route.size < 2) return route
    val exact = progress.coerceIn(0f, 1f) * (route.size - 1)
    val index = floor(exact).toInt()
    if (index >= route.size - 1) return route
    val t = (exact - index).toDouble()
    val a = route[index]
    val b = route[index + 1]
    val head = LatLng(
        a.latitude + (b.latitude - a.latitude) * t,
        a.longitude + (b.longitude - a.longitude) * t,
    )
    return route.subList(0, index + 1) + head
}

/** [route] must already be simplified (PolyUtil.simplify); aim for at most ~1,000 points. */
@Composable
fun RouteReplay(
    route: List<LatLng>,
    mapId: String,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    durationMs: Int = 20_000,
) {
    val camera = rememberCameraPositionState()
    val progress = remember(route) { Animatable(0f) }
    var mapLoaded by remember { mutableStateOf(false) }
    val visible by remember(route) { derivedStateOf { routeUpTo(route, progress.value) } }

    GoogleMap(
        modifier = modifier,
        cameraPositionState = camera,
        googleMapOptionsFactory = { GoogleMapOptions().mapId(mapId) },
        mapColorScheme = ComposeMapColorScheme.FOLLOW_SYSTEM,
        uiSettings = remember { MapUiSettings(zoomControlsEnabled = false, mapToolbarEnabled = false) },
        // Moves the Google logo clear of overlays. Attribution must stay visible.
        contentPadding = contentPadding,
        onMapLoaded = { mapLoaded = true },
    ) {
        if (visible.size >= 2) {
            Polyline(
                points = visible,
                color = Color(0xFF7C5CFF),
                width = 14f,
                jointType = JointType.ROUND,
                startCap = RoundCap(),
                endCap = RoundCap(),
            )
        }
        visible.lastOrNull()?.let { head ->
            AdvancedMarker(
                state = rememberUpdatedMarkerState(position = head),
                contentDescription = "Current position in the replay",
            )
        }
    }

    // Camera calls made before the map has loaded and been laid out fail.
    if (mapLoaded && route.size >= 2) {
        LaunchedEffect(route) {
            val bounds = LatLngBounds.builder().apply { route.forEach(::include) }.build()
            camera.animate(CameraUpdateFactory.newLatLngBounds(bounds, 96), 900)
            progress.snapTo(0f)
            progress.animateTo(1f, tween(durationMs, easing = LinearEasing))
        }
    }
}
