package com.routune.app.data.video

import android.content.Context
import android.graphics.Bitmap
import android.net.ConnectivityManager
import com.routune.app.data.export.RouteFrame
import com.routune.app.data.export.SHARE_HEIGHT
import com.routune.app.data.export.SHARE_WIDTH
import com.routune.app.maps.MapAvailability
import com.routune.app.maps.StreetMapEngine
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.Style
import org.maplibre.android.snapshotter.MapSnapshotter

/** The streets behind a shared video: one still picture from MapLibre, with the same style and tiles as the map in the app. */
class MapPicture @Inject constructor(
    @ApplicationContext private val context: Context,
    private val maps: MapAvailability,
) {
    /** Null without a connection, or on a phone that can't draw the map. */
    internal suspend fun take(frame: RouteFrame): Bitmap? {
        if (!maps.hasStreets) return null
        return withContext(Dispatchers.Main) {
            StreetMapEngine.start(context)
            val centre = frame.under(SHARE_WIDTH / 2f, SHARE_HEIGHT / 2f)
            val camera = CameraPosition.Builder().target(LatLng(centre.latitude, centre.longitude))
                .zoom(frame.zoom(DENSITY).coerceIn(0.0, 20.0)).build()
            val options = MapSnapshotter.Options((SHARE_WIDTH / DENSITY).toInt(), (SHARE_HEIGHT / DENSITY).toInt())
                .withPixelRatio(DENSITY)
                .withStyleBuilder(Style.Builder().fromUri("asset://map/streets-dark.json"))
                .withCameraPosition(camera)
                // The video shows the credit itself, where the buttons of other apps don't cover it.
                .withLogo(false)
                .withAttribution(false)
            withTimeoutOrNull(if (isOnline()) ONLINE_MS else OFFLINE_MS) {
                suspendCancellableCoroutine { done ->
                    val snapshotter = MapSnapshotter(context, options)
                    snapshotter.start({ done.resume(it.bitmap) }, { done.resume(null) })
                    done.invokeOnCancellation { snapshotter.cancel() }
                }
            }
        }
    }

    private fun isOnline() = context.getSystemService(ConnectivityManager::class.java)?.activeNetwork != null

    private companion object {
        /** Names come out as large as on a phone. */
        const val DENSITY = 3f
        const val ONLINE_MS = 60_000L

        /** Enough for streets that are still on the phone. The map would go on asking for the others. */
        const val OFFLINE_MS = 8_000L
    }
}
