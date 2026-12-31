package com.routune.app.di

import android.content.Context
import android.os.SystemClock
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStoreFile
import com.routune.app.data.database.JourneyDao
import com.routune.app.data.database.MusicDao
import com.routune.app.data.database.RoutuneDatabase
import com.routune.app.data.lyrics.LyricsServices
import com.routune.app.data.net.HttpText
import com.routune.app.data.net.PlainHttpText
import com.routune.app.data.preferences.DataStoreSettingsRepository
import com.routune.app.data.repository.RoomJourneyRepository
import com.routune.app.data.repository.RoomProviderRepository
import com.routune.app.data.weather.OpenMeteoWeather
import com.routune.app.domain.TimeSource
import com.routune.app.domain.repository.JourneyRepository
import com.routune.app.domain.repository.ProviderRepository
import com.routune.app.domain.repository.RecordingRepository
import com.routune.app.domain.repository.SettingsRepository
import com.routune.app.domain.usecase.DiscardJourney
import com.routune.app.domain.usecase.RecordingSession
import com.routune.app.domain.usecase.WeatherSource
import com.routune.app.location.AndroidServiceLauncher
import com.routune.app.location.FusedLocationSource
import com.routune.app.location.JourneyTracker
import com.routune.app.location.LocationSource
import com.routune.app.location.ServiceLauncher
import com.routune.app.music.LyricsSource
import com.routune.app.music.MusicAccess
import com.routune.app.music.MusicPermission
import com.routune.app.music.MusicProvider
import com.routune.app.music.SpotifyMusicProvider
import com.routune.app.music.YouTubeMusicProvider
import com.routune.app.music.spotify.AppRemoteSpotifyLive
import com.routune.app.music.spotify.SpotifyLive
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import java.time.ZoneId
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

@Module
@InstallIn(SingletonComponent::class)
abstract class AppModule {
    @Binds abstract fun journeys(impl: RoomJourneyRepository): JourneyRepository
    @Binds abstract fun recording(impl: RoomJourneyRepository): RecordingRepository
    @Binds abstract fun providers(impl: RoomProviderRepository): ProviderRepository
    @Binds abstract fun settings(impl: DataStoreSettingsRepository): SettingsRepository
    @Binds abstract fun session(impl: JourneyTracker): RecordingSession
    @Binds abstract fun launcher(impl: AndroidServiceLauncher): ServiceLauncher
    @Binds abstract fun locations(impl: FusedLocationSource): LocationSource
    @Binds abstract fun musicPermission(impl: MusicAccess): MusicPermission
    @Binds abstract fun weather(impl: OpenMeteoWeather): WeatherSource
    @Binds abstract fun lyrics(impl: LyricsServices): LyricsSource
    @Binds abstract fun http(impl: PlainHttpText): HttpText
    @Binds abstract fun spotifyLive(impl: AppRemoteSpotifyLive): SpotifyLive

    @Binds @IntoSet
    abstract fun spotify(impl: SpotifyMusicProvider): MusicProvider

    @Binds @IntoSet
    abstract fun youTubeMusic(impl: YouTubeMusicProvider): MusicProvider

    companion object {
        @Provides
        @IoDispatcher
        fun ioDispatcher(): CoroutineDispatcher = Dispatchers.IO

        @Provides
        @DefaultDispatcher
        fun defaultDispatcher(): CoroutineDispatcher = Dispatchers.Default

        @Provides
        @Singleton
        @ApplicationScope
        fun applicationScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

        @Provides
        @Singleton
        fun database(@ApplicationContext context: Context, @IoDispatcher io: CoroutineDispatcher): RoutuneDatabase =
            RoutuneDatabase.build(context, io)

        @Provides
        fun journeyDao(database: RoutuneDatabase): JourneyDao = database.journeyDao()

        @Provides
        fun musicDao(database: RoutuneDatabase): MusicDao = database.musicDao()

        @Provides
        @Singleton
        fun preferences(@ApplicationContext context: Context): DataStore<Preferences> =
            PreferenceDataStoreFactory.create(
                corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
                produceFile = { context.preferencesDataStoreFile("settings") },
            )

        @Provides
        fun discard(journeys: JourneyRepository) = DiscardJourney { journeys.delete(it) }

        @Provides
        fun time(): TimeSource = object : TimeSource {
            override fun wallMs() = System.currentTimeMillis()
            override fun elapsedMs() = SystemClock.elapsedRealtime()
            override fun zoneId(): String = ZoneId.systemDefault().id
        }
    }
}
