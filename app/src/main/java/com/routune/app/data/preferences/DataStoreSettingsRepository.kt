package com.routune.app.data.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.routune.app.domain.model.BatterySaver
import com.routune.app.domain.model.MusicMode
import com.routune.app.domain.model.ProviderId
import com.routune.app.domain.model.RouteColour
import com.routune.app.domain.model.ThemeMode
import com.routune.app.domain.model.TravelType
import com.routune.app.domain.model.UserSettings
import com.routune.app.domain.repository.SettingsRepository
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

@Singleton
class DataStoreSettingsRepository @Inject constructor(
    private val store: DataStore<Preferences>,
) : SettingsRepository {

    override val settings: Flow<UserSettings> = store.data
        .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
        .map { it.toSettings() }
        .distinctUntilChanged()

    override suspend fun update(change: (UserSettings) -> UserSettings) {
        store.edit { preferences ->
            val new = change(preferences.toSettings())
            preferences[ONBOARDING_DONE] = new.onboardingDone
            preferences[DISPLAY_NAME] = new.displayName
            preferences[THEME] = new.theme.name
            preferences[INTERVAL_S] = new.samplingIntervalS.coerceIn(UserSettings.INTERVAL_RANGE_S)
            preferences[MIN_MOVE_M] = new.minMoveM.coerceIn(UserSettings.MIN_MOVE_RANGE_M)
            preferences[BATTERY_SAVER] = new.batterySaver.name
            preferences[TRAVEL_TYPE] = new.travelType?.name.orEmpty()
            preferences[ROUTE_COLOUR] = new.routeColour.name
            preferences[WEATHER] = new.weatherEnabled
            preferences[LYRICS] = new.lyricsEnabled
            preferences[MUSIC_MODE] = new.musicMode.name
            preferences[PREFERRED_PROVIDER] = new.preferredProvider?.name.orEmpty()
            preferences[SPOTIFY_LIVE] = new.spotifyLiveEnabled
            preferences[LOCATION_ASKED] = new.locationAsked
            preferences[NOTIFICATIONS_ASKED] = new.notificationsAsked
        }
    }

    override suspend fun clear() {
        store.edit { it.clear() }
    }

    private fun Preferences.toSettings(): UserSettings {
        val defaults = UserSettings()
        return UserSettings(
            onboardingDone = this[ONBOARDING_DONE] ?: defaults.onboardingDone,
            displayName = this[DISPLAY_NAME] ?: defaults.displayName,
            theme = enumOrNull<ThemeMode>(this[THEME]) ?: defaults.theme,
            samplingIntervalS = this[INTERVAL_S] ?: defaults.samplingIntervalS,
            minMoveM = this[MIN_MOVE_M] ?: defaults.minMoveM,
            batterySaver = enumOrNull<BatterySaver>(this[BATTERY_SAVER]) ?: defaults.batterySaver,
            travelType = enumOrNull<TravelType>(this[TRAVEL_TYPE]),
            routeColour = enumOrNull<RouteColour>(this[ROUTE_COLOUR]) ?: defaults.routeColour,
            weatherEnabled = this[WEATHER] ?: defaults.weatherEnabled,
            lyricsEnabled = this[LYRICS] ?: defaults.lyricsEnabled,
            musicMode = enumOrNull<MusicMode>(this[MUSIC_MODE]) ?: defaults.musicMode,
            preferredProvider = enumOrNull<ProviderId>(this[PREFERRED_PROVIDER]),
            spotifyLiveEnabled = this[SPOTIFY_LIVE] ?: defaults.spotifyLiveEnabled,
            locationAsked = this[LOCATION_ASKED] ?: defaults.locationAsked,
            notificationsAsked = this[NOTIFICATIONS_ASKED] ?: defaults.notificationsAsked,
        )
    }

    private inline fun <reified T : Enum<T>> enumOrNull(name: String?): T? =
        enumValues<T>().firstOrNull { it.name == name }

    private companion object {
        val ONBOARDING_DONE = booleanPreferencesKey("onboarding_done")
        val DISPLAY_NAME = stringPreferencesKey("display_name")
        val THEME = stringPreferencesKey("theme")
        val INTERVAL_S = intPreferencesKey("sampling_interval_s")
        val MIN_MOVE_M = intPreferencesKey("min_move_m")
        val BATTERY_SAVER = stringPreferencesKey("battery_saver")
        val TRAVEL_TYPE = stringPreferencesKey("travel_type")
        val ROUTE_COLOUR = stringPreferencesKey("route_colour")
        val WEATHER = booleanPreferencesKey("weather")
        val LYRICS = booleanPreferencesKey("lyrics")
        val MUSIC_MODE = stringPreferencesKey("music_mode")
        val PREFERRED_PROVIDER = stringPreferencesKey("preferred_provider")
        val SPOTIFY_LIVE = booleanPreferencesKey("spotify_live")
        val LOCATION_ASKED = booleanPreferencesKey("location_asked")
        val NOTIFICATIONS_ASKED = booleanPreferencesKey("notifications_asked")
    }
}
