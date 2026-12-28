package com.routune.app.presentation

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import com.google.common.truth.Truth.assertThat
import com.routune.app.R
import com.routune.app.domain.model.JourneyStatus
import com.routune.app.domain.model.ThemeMode
import com.routune.app.domain.model.UserSettings
import com.routune.app.location.GpsState
import com.routune.app.presentation.activetrip.ActiveActions
import com.routune.app.presentation.activetrip.ActiveJourneyScreen
import com.routune.app.presentation.activetrip.ActiveUiState
import com.routune.app.presentation.connections.Connections
import com.routune.app.presentation.connections.LocationAccess
import com.routune.app.presentation.history.JourneysScreen
import com.routune.app.presentation.history.JourneysUiState
import com.routune.app.presentation.home.HomeScreen
import com.routune.app.presentation.home.HomeUiState
import com.routune.app.presentation.onboarding.OnboardingScreen
import com.routune.app.presentation.settings.SettingsScreen
import com.routune.app.presentation.settings.SettingsUiState
import com.routune.app.presentation.wrap.Recap
import com.routune.app.presentation.wrap.RecapActions
import com.routune.app.presentation.wrap.RecapPhase
import com.routune.app.presentation.wrap.RecapScreen
import com.routune.app.presentation.wrap.RecapUiState
import com.routune.app.testing.MINUTE
import com.routune.app.testing.T0
import com.routune.app.testing.journey
import com.routune.app.testing.sampleDetails
import com.routune.app.testing.toSummary
import org.junit.Test

class ScreensTest : ScreenTest() {
    @Test
    fun `home starts a journey`() {
        var starts = 0
        show {
            HomeScreen(HomeUiState(isLoading = false, nowMs = T0), { starts++ }, {}, {}, {})
        }
        compose.onNodeWithText(text(R.string.start_journey)).performClick()
        assertThat(starts).isEqualTo(1)
    }

    @Test
    fun `home offers an interrupted journey instead of starting another`() {
        var resumes = 0
        val open = journey(status = JourneyStatus.INTERRUPTED)
        show { HomeScreen(HomeUiState(isLoading = false, nowMs = T0, open = open), { resumes++ }, {}, {}, {}) }
        compose.onAllNodesWithText(text(R.string.start_journey)).assertCountEquals(0)
        compose.onNodeWithText(text(R.string.open_interrupted_text)).assertIsDisplayed()
        compose.onNodeWithText(text(R.string.action_resume)).performClick()
        assertThat(resumes).isEqualTo(1)
    }

    @Test
    fun `onboarding can be finished without granting anything`() {
        var name: String? = null
        show { OnboardingScreen(Connections(notifications = false), false, {}, {}, {}, { name = it }) }
        compose.onNodeWithText(text(R.string.action_get_started)).performClick()
        repeat(3) { compose.onNodeWithText(text(R.string.action_not_now)).performClick() }
        compose.onNode(hasSetTextAction()).performTextInput("Asha")
        compose.onNodeWithText(text(R.string.onboarding_finish)).performClick()
        assertThat(name).isEqualTo("Asha")
    }

    @Test
    fun `onboarding asks for location only when the button is pressed`() {
        var asked = 0
        var connections by mutableStateOf(Connections())
        show { OnboardingScreen(connections, false, { asked++ }, {}, {}, {}) }
        compose.onNodeWithText(text(R.string.action_get_started)).performClick()
        assertThat(asked).isEqualTo(0)
        compose.onNodeWithText(text(R.string.onboarding_location_allow)).performClick()
        assertThat(asked).isEqualTo(1)
        connections = Connections(location = LocationAccess.PRECISE)
        compose.onAllNodesWithText(text(R.string.onboarding_location_allow)).assertCountEquals(0)
        compose.onNodeWithText(text(R.string.action_continue)).assertIsDisplayed()
    }

    private fun active(status: JourneyStatus) = ActiveUiState(
        isLoading = false,
        journey = journey(status = status),
        plays = sampleDetails().plays.dropLast(1) + sampleDetails().plays.last().copy(endedAtMs = null, isPlaying = true),
        gps = GpsState.GOOD,
        connections = Connections(musicAccess = true),
    )

    @Test
    fun `a journey pauses, resumes, and ends only after being confirmed`() {
        val done = mutableListOf<String>()
        var state by mutableStateOf(active(JourneyStatus.RECORDING))
        val actions = ActiveActions(pause = { done += "pause" }, resume = { done += "resume" }, end = { done += "end" })
        show { ActiveJourneyScreen(state, { T0 + 21 * MINUTE }, actions) }
        compose.onNodeWithText("Corner Window").assertIsDisplayed()
        compose.onNodeWithText(text(R.string.action_pause)).performClick()
        state = active(JourneyStatus.PAUSED)
        compose.onNodeWithText(text(R.string.action_resume)).performClick()

        compose.onNodeWithText(text(R.string.action_end)).performClick()
        assertThat(done).containsExactly("pause", "resume").inOrder()
        compose.onNodeWithText(text(R.string.end_keep)).performClick()
        compose.onNodeWithText(text(R.string.action_end)).performClick()
        compose.onNodeWithText(text(R.string.end_confirm)).performClick()
        assertThat(done).containsExactly("pause", "resume", "end").inOrder()
    }

    @Test
    fun `a song is added by hand only with a title`() {
        var added: Pair<String, String>? = null
        val actions = ActiveActions(addSong = { title, artist -> added = title to artist })
        show { ActiveJourneyScreen(active(JourneyStatus.RECORDING), { T0 }, actions) }
        compose.onNodeWithContentDescription(text(R.string.add_song)).performClick()
        val save = compose.onNode(hasText(text(R.string.add_song)) and hasClickAction())
        save.assertIsNotEnabled()
        compose.onNode(hasSetTextAction() and hasText(text(R.string.song_title))).performTextInput("Kites")
        save.performClick()
        assertThat(added).isEqualTo("Kites" to "")
    }

    @Test
    fun `choosing a song in the timeline selects it on the map`() {
        val details = sampleDetails()
        var state by mutableStateOf(RecapUiState(isLoading = false, recap = Recap(details)))
        show {
            RecapScreen(state, RecapPhase.EXPLORE, RecapActions(select = { state = state.copy(selectedPlayId = it) }))
        }
        compose.onNodeWithText("Paper Satellites").performScrollTo().performClick()
        assertThat(state.selectedPlayId).isEqualTo(details.plays[1].id)
    }

    @Test
    fun `history renames and deletes, and deleting asks first`() {
        val summary = sampleDetails().toSummary().let { it.copy(journey = it.journey.copy(title = "Coast road")) }
        var renamed: String? = null
        var deleted: String? = null
        show {
            JourneysScreen(
                JourneysUiState(isLoading = false, journeys = listOf(summary)), {}, {},
                onRename = { _, name -> renamed = name }, onDelete = { deleted = it },
            )
        }
        val more = text(R.string.more_actions, "Coast road")
        compose.onNodeWithContentDescription(more).performClick()
        compose.onNodeWithText(text(R.string.action_rename)).performClick()
        compose.onNode(hasSetTextAction()).performTextReplacement("Night drive")
        compose.onNodeWithText(text(R.string.action_save)).performClick()
        assertThat(renamed).isEqualTo("Night drive")

        compose.onNodeWithContentDescription(more).performClick()
        compose.onNodeWithText(text(R.string.action_delete)).performClick()
        assertThat(deleted).isNull()
        compose.onNodeWithText(text(R.string.delete_text)).assertIsDisplayed()
        compose.onNodeWithText(text(R.string.action_delete)).performClick()
        assertThat(deleted).isEqualTo("j1")
    }

    @Test
    fun `settings change the theme, and deleting everything asks first`() {
        var settings = UserSettings()
        var deletions = 0
        show {
            SettingsScreen(
                SettingsUiState(settings), { settings = it(settings) }, {}, {}, {}, { deletions++ }, {}, {},
            )
        }
        compose.onNodeWithText(text(R.string.theme_light)).performClick()
        assertThat(settings.theme).isEqualTo(ThemeMode.LIGHT)
        val delete = text(R.string.settings_delete)
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(delete))
        compose.onNodeWithText(delete).performClick()
        assertThat(deletions).isEqualTo(0)
        compose.onNodeWithText(text(R.string.delete_all_confirm)).performClick()
        assertThat(deletions).isEqualTo(1)
    }
}
