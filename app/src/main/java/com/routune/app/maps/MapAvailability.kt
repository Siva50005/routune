package com.routune.app.maps

import android.content.Context
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.routune.app.BuildConfig
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

enum class MapStatus { READY, NO_KEY, NO_PLAY_SERVICES }

/** Whether Google Maps can be used in this build and on this phone. Without it, routes are drawn by Routune. */
@Singleton
class MapAvailability @Inject constructor(@ApplicationContext private val context: Context) {
    val status: MapStatus by lazy {
        when {
            BuildConfig.MAPS_API_KEY.isBlank() || BuildConfig.MAPS_API_KEY.startsWith("DEFAULT") -> MapStatus.NO_KEY
            GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context) != ConnectionResult.SUCCESS ->
                MapStatus.NO_PLAY_SERVICES
            else -> MapStatus.READY
        }
    }
}
