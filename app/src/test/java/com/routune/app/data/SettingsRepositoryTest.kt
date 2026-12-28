package com.routune.app.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.google.common.truth.Truth.assertThat
import com.routune.app.data.preferences.DataStoreSettingsRepository
import com.routune.app.domain.model.ProviderId
import com.routune.app.domain.model.ThemeMode
import com.routune.app.domain.model.UserSettings
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SettingsRepositoryTest {
    @get:Rule val folder = TemporaryFolder()

    @Test
    fun `settings are kept, limited to sensible values, and can be cleared`() = runTest {
        val store = PreferenceDataStoreFactory.create(scope = backgroundScope) { folder.newFolder().resolve("s.preferences_pb") }
        val repository = DataStoreSettingsRepository(store)
        assertThat(repository.settings.first()).isEqualTo(UserSettings())

        repository.update {
            it.copy(onboardingDone = true, theme = ThemeMode.LIGHT, preferredProvider = ProviderId.YOUTUBE_MUSIC, samplingIntervalS = 500)
        }
        val saved = repository.settings.first()
        assertThat(saved.onboardingDone).isTrue()
        assertThat(saved.theme).isEqualTo(ThemeMode.LIGHT)
        assertThat(saved.preferredProvider).isEqualTo(ProviderId.YOUTUBE_MUSIC)
        assertThat(saved.samplingIntervalS).isIn(UserSettings.INTERVAL_RANGE_S)

        repository.update { it.copy(preferredProvider = null) }
        assertThat(repository.settings.first().preferredProvider).isNull()
        repository.clear()
        assertThat(repository.settings.first()).isEqualTo(UserSettings())
    }
}
