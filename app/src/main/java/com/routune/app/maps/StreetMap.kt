package com.routune.app.maps

import android.content.Context
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.routune.app.BuildConfig
import com.routune.app.domain.model.GeoPoint
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.log.Logger
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.module.http.HttpRequestUtil
import org.maplibre.android.offline.OfflineManager
import org.maplibre.android.tile.TileOperation

/** What the map shows: the place in the middle of the view, and MapLibre's zoom level. */
data class StreetView(val centre: GeoPoint, val zoom: Double)

/**
 * Streets, water, parks and names from OpenStreetMap, drawn by MapLibre with tiles from OpenFreeMap. It is only the
 * ground: it takes no touches and shows no route, and goes wherever [view] says.
 *
 * [onReady] is called once there is something to see, so the caller can keep its own background until then.
 */
@Composable
internal fun StreetMap(view: () -> StreetView, isDark: Boolean, onReady: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val currentView by rememberUpdatedState(view)
    val currentOnReady by rememberUpdatedState(onReady)
    var map by remember { mutableStateOf<MapLibreMap?>(null) }

    val mapView = remember {
        StreetMapEngine.start(context)
        val first = view()
        val options = MapLibreMapOptions.createFromAttributes(context)
            // A texture moves, fades and clips together with the rest of the screen. A surface doesn't.
            .textureMode(true)
            // The credit is shown by JourneyMap, clear of the panels.
            .attributionEnabled(false)
            .logoEnabled(false)
            .compassEnabled(false)
            .camera(first.toCamera())
        MapView(context, options).apply {
            onCreate(null)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            // Comes from the drawing thread, once for each finished tile.
            addOnTileActionListener { action, _, _, _, _, _, _ ->
                if (action == TileOperation.EndParse) post { currentOnReady() }
            }
            getMapAsync {
                it.uiSettings.setAllGesturesEnabled(false)
                map = it
            }
        }
    }

    DisposableEffect(lifecycle, mapView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                else -> Unit
            }
        }
        // Adding it replays the events up to the present state.
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) mapView.onPause()
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) mapView.onStop()
            mapView.onDestroy()
        }
    }

    LaunchedEffect(map, isDark) {
        val style = if (isDark) "asset://map/streets-dark.json" else "asset://map/streets-light.json"
        map?.setStyle(Style.Builder().fromUri(style))
    }
    LaunchedEffect(map) {
        val ready = map ?: return@LaunchedEffect
        snapshotFlow { currentView() }.collect { ready.moveCamera(CameraUpdateFactory.newCameraPosition(it.toCamera())) }
    }

    AndroidView({ mapView }, modifier)
}

private fun StreetView.toCamera(): CameraPosition =
    CameraPosition.Builder().target(LatLng(centre.latitude, centre.longitude)).zoom(zoom.coerceIn(0.0, 22.0)).build()

object StreetMapEngine {
    /** Call before anything else from MapLibre. */
    fun start(context: Context) {
        MapLibre.getInstance(context.applicationContext)
        // Tile addresses say where the user is, so they stay out of the log.
        HttpRequestUtil.setLogEnabled(false)
        HttpRequestUtil.setPrintRequestUrlOnFailure(false)
        Logger.setVerbosity(if (BuildConfig.DEBUG) Logger.WARN else Logger.NONE)
    }

    /** Forgets the places that were looked at. False when it didn't work. */
    suspend fun clearCache(context: Context): Boolean = withContext(Dispatchers.Main) {
        start(context)
        suspendCancellableCoroutine { done ->
            OfflineManager.getInstance(context.applicationContext).clearAmbientCache(
                object : OfflineManager.FileSourceCallback {
                    override fun onSuccess() = done.resume(true)
                    override fun onError(message: String) = done.resume(false)
                },
            )
        }
    }
}
