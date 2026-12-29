package com.routune.app.maps

import android.content.Context
import android.content.pm.PackageManager
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.routune.app.BuildConfig
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

enum class MapKind {
    GOOGLE,

    /** OpenStreetMap, which needs no key. */
    STREETS,

    /** Routune's own background, for phones without Vulkan, tests and previews. */
    PLAIN,
}

/** Google Maps when this build has a key and the phone can show it, and OpenStreetMap otherwise. */
@Singleton
class MapAvailability @Inject constructor(@ApplicationContext private val context: Context) {
    val kind: MapKind by lazy {
        val hasKey = BuildConfig.MAPS_API_KEY.isNotBlank() && !BuildConfig.MAPS_API_KEY.startsWith("DEFAULT")
        val hasPlayServices = GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context) ==
            ConnectionResult.SUCCESS
        // MapLibre draws with Vulkan, which nearly every phone with Android 10 has.
        val hasVulkan =
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_VULKAN_HARDWARE_VERSION, VULKAN_1_0)
        when {
            hasKey && hasPlayServices -> MapKind.GOOGLE
            hasVulkan -> MapKind.STREETS
            else -> MapKind.PLAIN
        }
    }

    private companion object {
        const val VULKAN_1_0 = 0x400000
    }
}
