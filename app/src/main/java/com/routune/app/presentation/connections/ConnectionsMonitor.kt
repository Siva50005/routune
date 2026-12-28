package com.routune.app.presentation.connections

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import com.routune.app.domain.model.MusicMode
import com.routune.app.domain.model.ProviderCapability
import com.routune.app.domain.model.ProviderId
import com.routune.app.domain.repository.ProviderRepository
import com.routune.app.domain.repository.SettingsRepository
import com.routune.app.maps.MapAvailability
import com.routune.app.maps.MapStatus
import com.routune.app.music.MusicPermission
import com.routune.app.music.PlayerApps
import com.routune.app.music.spotify.SpotifyLive
import com.routune.app.music.spotify.SpotifyState
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine

enum class PlayerStatus {
    NOT_INSTALLED,
    NEEDS_ACCESS,

    /** Access is on, and nothing has played yet to prove that it works. */
    READY,

    /** Songs have been detected from it. */
    WORKING,

    /** Detected, but this version of the player leaves something out. */
    LIMITED,
}

enum class LocationAccess { NONE, APPROXIMATE, PRECISE }

data class Connections(
    val musicAccess: Boolean = false,
    val musicMode: MusicMode = MusicMode.AUTOMATIC,
    val players: Map<ProviderId, PlayerStatus> = emptyMap(),
    val capabilities: Map<ProviderId, ProviderCapability> = emptyMap(),
    val spotifyLive: SpotifyState = SpotifyState.NotConfigured,
    val map: MapStatus = MapStatus.NO_KEY,
    val location: LocationAccess = LocationAccess.NONE,
    val isLocationOn: Boolean = true,
    val notifications: Boolean = true,
)

/** One answer to "is everything set up?", shared by every screen that shows it. */
@Singleton
class ConnectionsMonitor @Inject constructor(
    @ApplicationContext private val context: Context,
    private val access: MusicPermission,
    private val apps: PlayerApps,
    private val maps: MapAvailability,
    providers: ProviderRepository,
    settings: SettingsRepository,
    spotify: SpotifyLive,
) {
    private data class Phone(
        val installed: Set<ProviderId>,
        val location: LocationAccess,
        val isLocationOn: Boolean,
        val notifications: Boolean,
    )

    private val phone = MutableStateFlow(readPhone())

    val connections: Flow<Connections> =
        combine(
            access.granted, providers.observeCapabilities(), spotify.state, phone, settings.settings,
        ) { granted, seen, live, now, chosen ->
            val capabilities = seen.associateBy { it.provider }
            Connections(
                musicAccess = granted,
                musicMode = chosen.musicMode,
                players = ProviderId.detectable.associateWith { status(it, granted, capabilities[it], now.installed) },
                capabilities = capabilities,
                spotifyLive = live,
                map = maps.status,
                location = now.location,
                isLocationOn = now.isLocationOn,
                notifications = now.notifications,
            )
        }

    /** Permissions and installed apps change while the app is away, and Android sends no event for either. */
    fun refresh() {
        access.refresh()
        phone.value = readPhone()
    }

    private fun status(id: ProviderId, granted: Boolean, seen: ProviderCapability?, installed: Set<ProviderId>) = when {
        id !in installed -> PlayerStatus.NOT_INSTALLED
        !granted -> PlayerStatus.NEEDS_ACCESS
        seen == null -> PlayerStatus.READY
        seen.reportsArtist && seen.reportsDuration -> PlayerStatus.WORKING
        else -> PlayerStatus.LIMITED
    }

    private fun readPhone() = Phone(
        installed = ProviderId.detectable.filter { apps.isInstalled(it) }.toSet(),
        location = when {
            has(Manifest.permission.ACCESS_FINE_LOCATION) -> LocationAccess.PRECISE
            has(Manifest.permission.ACCESS_COARSE_LOCATION) -> LocationAccess.APPROXIMATE
            else -> LocationAccess.NONE
        },
        isLocationOn = LocationManagerCompat.isLocationEnabled(context.getSystemService(LocationManager::class.java)),
        notifications = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || has(Manifest.permission.POST_NOTIFICATIONS),
    )

    private fun has(permission: String) =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
}
