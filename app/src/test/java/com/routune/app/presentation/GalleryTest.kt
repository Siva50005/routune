package com.routune.app.presentation

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.core.graphics.createBitmap
import com.google.common.truth.Truth.assertThat
import com.routune.app.R
import com.routune.app.data.artwork.ArtworkStore
import com.routune.app.data.export.ShareCardMaker
import com.routune.app.data.export.ShareOptions
import com.routune.app.data.video.VideoScenes
import com.routune.app.domain.model.JourneyStatus
import com.routune.app.domain.model.ProviderCapability
import com.routune.app.domain.model.ProviderId
import com.routune.app.domain.model.RouteColour
import com.routune.app.domain.model.ThemeMode
import com.routune.app.domain.model.Totals
import com.routune.app.domain.model.TravelType
import com.routune.app.domain.model.UserSettings
import com.routune.app.domain.model.WeatherCondition
import com.routune.app.domain.model.WeatherSample
import com.routune.app.domain.usecase.routeHistory
import com.routune.app.domain.usecase.toLines
import com.routune.app.location.GpsState
import com.routune.app.music.LyricLine
import com.routune.app.music.Lyrics
import com.routune.app.music.LyricsCredit
import com.routune.app.music.NowLyrics
import com.routune.app.presentation.activetrip.ActiveActions
import com.routune.app.presentation.activetrip.ActiveJourneyScreen
import com.routune.app.presentation.activetrip.ActiveRoute
import com.routune.app.presentation.activetrip.ActiveUiState
import com.routune.app.presentation.connections.Connections
import com.routune.app.presentation.connections.ConnectionsScreen
import com.routune.app.presentation.connections.LocationAccess
import com.routune.app.presentation.connections.PlayerStatus
import com.routune.app.presentation.connections.TroubleshootingScreen
import com.routune.app.presentation.history.JourneysScreen
import com.routune.app.presentation.history.JourneysUiState
import com.routune.app.presentation.home.HomeScreen
import com.routune.app.presentation.home.HomeUiState
import com.routune.app.presentation.onboarding.OnboardingScreen
import com.routune.app.presentation.settings.SettingsScreen
import com.routune.app.presentation.settings.SettingsUiState
import com.routune.app.presentation.theme.LocalReduceMotion
import com.routune.app.presentation.wrap.Recap
import com.routune.app.presentation.wrap.RecapActions
import com.routune.app.presentation.wrap.RecapPhase
import com.routune.app.presentation.wrap.RecapScreen
import com.routune.app.presentation.wrap.RecapUiState
import com.routune.app.presentation.wrap.RouteSongsScreen
import com.routune.app.presentation.wrap.RouteSongsUiState
import com.routune.app.presentation.wrap.ShareUiState
import com.routune.app.presentation.wrap.VideoState
import com.routune.app.testing.MINUTE
import com.routune.app.testing.T0
import com.routune.app.testing.journey
import com.routune.app.testing.sampleDetails
import com.routune.app.testing.toSummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.robolectric.RuntimeEnvironment
import java.io.File

/**
 * Draws every main screen, which proves that each can be drawn, and keeps the pictures in build/reports/screens
 * for a person to look at. Nothing is compared, so a design change doesn't fail here.
 */
class GalleryTest : ScreenTest() {
    private val details = sampleDetails()
    private val connections = Connections(
        musicAccess = true,
        players = mapOf(ProviderId.SPOTIFY to PlayerStatus.WORKING, ProviderId.YOUTUBE_MUSIC to PlayerStatus.LIMITED),
        capabilities = mapOf(
            ProviderId.YOUTUBE_MUSIC to ProviderCapability(ProviderId.YOUTUBE_MUSIC, T0, true, false, true, true),
        ),
        location = LocationAccess.PRECISE,
    )

    private fun capture(name: String, theme: ThemeMode = ThemeMode.DARK, content: @Composable () -> Unit) {
        show(theme, content = content)
        save(name)
    }

    private fun save(name: String) {
        compose.waitForIdle()
        val folder = File("build/reports/screens").apply { mkdirs() }
        // A sheet has a window, and so a root, of its own.
        val hasSheet = compose.onAllNodes(isDialog()).fetchSemanticsNodes().isNotEmpty()
        compose.onNode(if (hasSheet) isDialog() else isRoot()).captureToImage().asAndroidBitmap()
            .let { image -> File(folder, "$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) } }
    }

    @Composable
    private fun Home() = HomeScreen(
        HomeUiState(
            isLoading = false, nowMs = T0, zoneId = "Asia/Kolkata", settings = UserSettings(displayName = "Asha", travelType = TravelType.CAR),
            totals = Totals(12, 184_300.0, 21_600_000), recent = details.toSummary(), connections = connections,
        ),
        {}, {}, {}, {},
    )

    @Composable
    private fun Active(status: JourneyStatus) = ActiveJourneyScreen(
        ActiveUiState(
            isLoading = false,
            journey = journey(status = status, durationMs = 14 * MINUTE),
            route = ActiveRoute(
                details.points.take(100).toLines(), details.points.first().position, details.points[99].position,
            ),
            plays = details.plays.take(4).mapIndexed { i, it -> if (i == 3) it.copy(endedAtMs = null, isPlaying = true) else it },
            gps = GpsState.GOOD,
            connections = connections,
        ),
        { T0 + 14 * MINUTE }, ActiveActions(),
    )

    @Composable
    private fun Explore(selected: Int? = null) = RecapScreen(
        RecapUiState(isLoading = false, recap = Recap(details), selectedPlayId = selected?.let { details.plays[it].id }),
        RecapPhase.EXPLORE, RecapActions(),
    )

    @Composable
    private fun Journeys() = JourneysScreen(
        JourneysUiState(
            isLoading = false,
            journeys = listOf(
                details.toSummary(),
                details.toSummary().let { it.copy(journey = it.journey.copy(id = "j2", title = "Coast road", isDemo = true)) },
            ),
        ),
        {}, {}, { _, _ -> }, {},
    )

    @Composable
    private fun Settings() = SettingsScreen(
        SettingsUiState(UserSettings(displayName = "Asha"), connections, 4_300_000, canAddDemo = true), {}, {}, {}, {}, {}, {}, {},
    )

    @Test fun home() = capture("home") { Home() }
    @Test fun homeLight() = capture("home-light", ThemeMode.LIGHT) { Home() }
    @Test fun homeNew() = capture("home-new") {
        HomeScreen(HomeUiState(isLoading = false, nowMs = T0, connections = Connections()), {}, {}, {}, {})
    }
    @Test fun homeInterrupted() = capture("home-interrupted") {
        HomeScreen(
            HomeUiState(isLoading = false, nowMs = T0, open = journey(status = JourneyStatus.INTERRUPTED), connections = connections),
            {}, {}, {}, {},
        )
    }
    @Test fun active() = capture("active") { Active(JourneyStatus.RECORDING) }
    @Composable
    private fun Singing(line: LyricLine, atMs: Long, next: LyricLine? = null, isCalm: Boolean = false, credit: LyricsCredit? = null) {
        val plays = details.plays.take(4).mapIndexed { i, it -> if (i == 3) it.copy(endedAtMs = null, isPlaying = true) else it }
        CompositionLocalProvider(LocalReduceMotion provides isCalm) {
            ActiveJourneyScreen(
                ActiveUiState(
                    isLoading = false, journey = journey(status = JourneyStatus.RECORDING, durationMs = 14 * MINUTE),
                    route = ActiveRoute(details.points.take(100).toLines(), details.points.first().position, details.points[99].position),
                    plays = plays, gps = GpsState.GOOD, connections = connections, savesBattery = isCalm,
                    lyrics = NowLyrics(plays[3].track.id, Lyrics(listOfNotNull(line, next), credit), atMs, 0, isPlaying = false),
                ),
                { T0 + 14 * MINUTE }, ActiveActions(),
            )
        }
    }

    // Made-up words: real lyrics don't belong in this repository.
    private val shortLine = LyricLine("We count the boats till morning", 1_000, 5_000)
    private val wideLine = LyricLine("And every window on the far side of the harbour turns its light toward the water", 1_000, 9_000)

    @Test fun lyrics() = capture("lyrics") { Singing(shortLine, 2_600) }
    @Test fun lyricsLight() = capture("lyrics-light", ThemeMode.LIGHT) { Singing(shortLine, 2_600) }
    @Test fun lyricsWide() = capture("lyrics-wide") { Singing(wideLine, 4_800) }
    @Test fun lyricsWaiting() = capture("lyrics-waiting") { Singing(shortLine, 0) }
    @Test fun lyricsCredit() = capture("lyrics-credit") { Singing(shortLine, 0, credit = LyricsCredit("https://example.org/song", "Halden", "https://example.org/person")) }
    @Test fun lyricsCalm() = capture("lyrics-calm") { Singing(wideLine, 4_800, isCalm = true) }
    @Test fun lyricsKannada() = capture("lyrics-kannada", ThemeMode.LIGHT) { Singing(LyricLine("ನದಿಯ ದಡದಲ್ಲಿ ಒಂದು ದೀಪ", 1_000, 4_000), 2_000) }
    @Test fun lyricsUrdu() = capture("lyrics-urdu") { Singing(LyricLine("دریا کے کنارے ایک چراغ", 1_000, 4_000), 2_000) }
    @Test fun activeLight() = capture("active-light", ThemeMode.LIGHT) { Active(JourneyStatus.PAUSED) }
    @Test fun end() {
        show { Active(JourneyStatus.RECORDING) }
        compose.onNodeWithText(text(R.string.action_end)).performClick()
        save("active-end")
    }
    @Test fun intro() {
        compose.mainClock.autoAdvance = false
        show(reduceMotion = false) {
            RecapScreen(RecapUiState(isLoading = false, recap = Recap(details)), RecapPhase.INTRO, RecapActions())
        }
        compose.mainClock.advanceTimeBy(1_800)
        save("recap-intro")
    }
    @Test fun reveal() {
        compose.mainClock.autoAdvance = false
        show(reduceMotion = false) {
            RecapScreen(RecapUiState(isLoading = false, recap = Recap(details)), RecapPhase.REVEAL, RecapActions())
        }
        compose.mainClock.advanceTimeBy(6_000)
        save("recap-reveal")
    }
    @Test fun explore() = capture("recap-explore") { Explore() }
    @Test fun exploreSelected() = capture("recap-selected") { Explore(2) }
    @Test fun exploreLight() = capture("recap-explore-light", ThemeMode.LIGHT) { Explore(1) }
    private val weathered = details.copy(
        journey = details.journey.copy(travelType = TravelType.CAR),
        weather = listOf(
            WeatherSample(T0, 23.6, WeatherCondition.CLEAR, true, 0.0, 6.0),
            WeatherSample(T0 + 60 * MINUTE, 26.2, WeatherCondition.PARTLY_CLOUDY, true, 0.0, 9.0),
            WeatherSample(T0 + 120 * MINUTE, 25.1, WeatherCondition.RAIN, true, 2.4, 14.0),
        ),
    )

    @Composable
    private fun Coloured(colour: RouteColour) = RecapScreen(
        RecapUiState(isLoading = false, recap = Recap(weathered, colour), tripsOnRoute = 4), RecapPhase.EXPLORE, RecapActions(),
    )

    @Test fun colourSpeed() = capture("recap-speed") { Coloured(RouteColour.SPEED) }
    @Test fun colourSong() = capture("recap-song") { Coloured(RouteColour.SONG) }
    @Test fun colourArtistLight() = capture("recap-artist-light", ThemeMode.LIGHT) { Coloured(RouteColour.ARTIST) }
    @Test fun recapCards() {
        show { Coloured(RouteColour.PLAIN) }
        compose.onAllNodes(hasScrollAction())[0].performScrollToNode(hasText(text(R.string.weather_credit)))
        save("recap-cards")
    }
    @Test fun weatherOffer() {
        show { Explore() }
        compose.onAllNodes(hasScrollAction())[0].performScrollToNode(hasText(text(R.string.weather_turn_on)))
        save("recap-weather-offer")
    }
    @Test fun recapMenu() {
        show { Coloured(RouteColour.PLAIN) }
        compose.onNodeWithContentDescription(text(R.string.journey_options)).performClick()
        save("recap-menu")
    }
    @Test fun routeSongs() = capture("route-songs") {
        val trips = List(4) { i ->
            details.toSummary().let { it.copy(journey = it.journey.copy(id = "t$i", travelType = TravelType.CAR)) }
        }
        val plays = trips.flatMapIndexed { i, trip ->
            details.plays.drop(i % 3).map { it.copy(id = "${it.id}-$i", journeyId = trip.journey.id) }
        }
        RouteSongsScreen(RouteSongsUiState(false, routeHistory(trips, plays)), {}, {})
    }
    @Test fun shareVideo() = capture("share-video") {
        RecapScreen(
            RecapUiState(
                isLoading = false, recap = Recap(details),
                share = ShareUiState(showsVideo = true, video = VideoState.Making(0.42f)),
            ),
            RecapPhase.EXPLORE, RecapActions(),
        )
    }

    /** Moments of the video, without streets, since a test has no map engine. */
    @Test fun videoFrames() {
        val context = RuntimeEnvironment.getApplication()
        val folder = File("build/reports/screens").apply { mkdirs() }
        val scenes = VideoScenes(
            context, ArtworkStore(context, Dispatchers.IO), weathered, ShareOptions(hideEnds = false, RouteColour.SONG),
        )
        assertThat(scenes.lengthMs).isAtMost(30_000)
        mapOf("intro" to 1_500, "ride" to scenes.lengthMs / 2, "poster" to scenes.posterMs, "end" to scenes.lengthMs - 100)
            .forEach { (name, at) ->
                val frame = createBitmap(1_080, 1_920)
                scenes.draw(Canvas(frame), at, scenes.ground(null))
                File(folder, "video-$name.png").outputStream().use { frame.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
        // A journey without a route or songs still gives a video.
        val empty = VideoScenes(
            context, ArtworkStore(context, Dispatchers.IO), details.copy(points = emptyList(), plays = emptyList()),
            ShareOptions(hideEnds = true),
        )
        val ground = empty.ground(null)
        (0..empty.lengthMs step 700).forEach { empty.draw(Canvas(createBitmap(1_080, 1_920)), it, ground) }
    }
    @Test fun journeys() = capture("journeys") { Journeys() }
    @Test fun journeysLight() = capture("journeys-light", ThemeMode.LIGHT) { Journeys() }
    @Test fun journeysEmpty() = capture("journeys-empty") {
        JourneysScreen(JourneysUiState(isLoading = false), {}, {}, { _, _ -> }, {})
    }
    @Test fun settings() = capture("settings") { Settings() }
    @Test fun settingsLight() = capture("settings-light", ThemeMode.LIGHT) { Settings() }
    @Test fun connections() = capture("connections") { ConnectionsScreen(connections, {}, {}, {}, {}, {}) }
    @Test fun troubleshooting() = capture("troubleshooting") { TroubleshootingScreen(connections, {}, {}, {}) }
    @Test fun shareCard() = runTest {
        val context = RuntimeEnvironment.getApplication()
        val dispatcher = StandardTestDispatcher(testScheduler)
        val maker = ShareCardMaker(context, ArtworkStore(context, dispatcher), dispatcher)
        listOf("share-card" to false, "share-card-private" to true).forEach { (name, hideEnds) ->
            val colour = if (hideEnds) RouteColour.PLAIN else RouteColour.SONG
            maker.create(weathered, ShareOptions(hideEnds, colour))!!.file.copyTo(File("build/reports/screens/$name.png"), overwrite = true)
        }
    }
    @Test fun onboarding() {
        show { OnboardingScreen(Connections(notifications = false), false, {}, {}, {}, {}) }
        save("onboarding-1")
        compose.onNodeWithText(text(R.string.action_get_started)).performClick()
        save("onboarding-2")
        repeat(2) { compose.onNodeWithText(text(R.string.action_not_now)).performClick() }
        save("onboarding-3")
        compose.onNodeWithText(text(R.string.action_not_now)).performClick()
        save("onboarding-4")
    }
}
