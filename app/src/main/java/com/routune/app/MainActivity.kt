package com.routune.app

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.routune.app.data.artwork.ArtworkStore
import com.routune.app.domain.model.ThemeMode
import com.routune.app.maps.LocalMapStatus
import com.routune.app.maps.MapAvailability
import com.routune.app.notifications.JourneyNotifications
import com.routune.app.presentation.components.LocalArtworkFile
import com.routune.app.presentation.navigation.AppViewModel
import com.routune.app.presentation.navigation.RoutuneApp
import com.routune.app.presentation.theme.RoutuneTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject lateinit var artwork: ArtworkStore
    @Inject lateinit var maps: MapAvailability
    @Inject lateinit var notifications: JourneyNotifications

    private val viewModel: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        splash.setKeepOnScreenCondition { viewModel.start.value == null }
        enableEdgeToEdge()
        setContent {
            val start by viewModel.start.collectAsStateWithLifecycle()
            val theme by viewModel.theme.collectAsStateWithLifecycle()
            val dark = theme == ThemeMode.DARK || theme == ThemeMode.SYSTEM && isSystemInDarkTheme()
            LaunchedEffect(dark) {
                val style = if (dark) {
                    SystemBarStyle.dark(Color.TRANSPARENT)
                } else {
                    SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                }
                enableEdgeToEdge(style, style)
            }
            RoutuneTheme(theme) {
                CompositionLocalProvider(
                    LocalArtworkFile provides { name -> artwork.file(name) },
                    LocalMapStatus provides maps.status,
                ) {
                    start?.let { RoutuneApp(it) }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        viewModel.appOpened()
        notifications.clearInterrupted()
    }

    override fun onStop() {
        super.onStop()
        // The Spotify connection is for what is on screen. Recording never depends on it.
        if (!isChangingConfigurations) viewModel.appClosed()
    }
}
