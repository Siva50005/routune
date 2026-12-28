package com.routune.app.testing

import android.content.Context
import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.test.core.app.ApplicationProvider
import com.routune.app.data.artwork.ArtworkStore
import com.routune.app.data.database.RoutuneDatabase
import com.routune.app.data.repository.RoomJourneyRepository
import com.routune.app.data.repository.RoomProviderRepository
import com.routune.app.domain.model.Journey
import com.routune.app.domain.model.JourneyStatus
import com.routune.app.domain.model.ProviderId
import com.routune.app.domain.usecase.AddManualSong
import com.routune.app.domain.usecase.JourneyLifecycle
import com.routune.app.domain.usecase.PlaceSongs
import com.routune.app.location.JourneyTracker
import com.routune.app.location.RouteRecorder
import com.routune.app.music.MusicSessionManager
import com.routune.app.music.PlayRecorder
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope

/**
 * The real recorder, repositories and database, with a simulated drive and simulated players around them. Everything
 * runs on the test's own clock, so a half-hour journey takes a moment.
 */
class Recorder(private val scope: TestScope) {
    private val context: Context = ApplicationProvider.getApplicationContext()
    val coroutines = StandardTestDispatcher(scope.testScheduler)
    val database = Room.inMemoryDatabaseBuilder<RoutuneDatabase>(context)
        .setDriver(BundledSQLiteDriver())
        .setQueryCoroutineContext(coroutines)
        .build()

    val time = FakeTime(scope.testScheduler)
    val artwork = ArtworkStore(context, coroutines)
    val repository = RoomJourneyRepository(database.journeyDao(), database.musicDao(), artwork)
    val providers = RoomProviderRepository(database.musicDao())
    val settings = FakeSettings()
    val access = FakeMusicPermission()
    val launcher = FakeLauncher()
    val drive = FakeDrive(time)
    val spotify = FakePlayer(ProviderId.SPOTIFY, time)
    val youTube = FakePlayer(ProviderId.YOUTUBE_MUSIC, time)

    private val placeSongs = PlaceSongs(repository)
    val addSong = AddManualSong(repository, placeSongs, time)
    var tracker = newTracker()
    var lifecycle = newLifecycle()
    private var service: Job? = null

    private fun newTracker() = JourneyTracker(
        launcher,
        RouteRecorder(drive, repository, settings, time),
        PlayRecorder(MusicSessionManager(setOf(spotify, youTube), time), repository, providers, artwork, time),
        placeSongs, repository, settings, access, time,
    )

    private fun newLifecycle() =
        JourneyLifecycle(repository, tracker, placeSongs, time, discard = { repository.delete(it) })

    /** Does what the foreground service does: record while the open journey says so. */
    fun startService() {
        tracker.serviceStarted()
        service = scope.backgroundScope.launch {
            repository.observeOpenJourney()
                .distinctUntilChangedBy { Triple(it?.id, it?.status, it?.pausedMs) }
                .collectLatest { if (it?.status == JourneyStatus.RECORDING) tracker.record(it) }
        }
    }

    /** Android ends the process: nothing gets the chance to tidy up, and memory is empty afterwards. */
    fun loseProcess() {
        service?.cancel()
        tracker = newTracker()
        lifecycle = newLifecycle()
    }

    suspend fun begin(): String {
        lifecycle.start()
        startService()
        return open().id
    }

    suspend fun open(): Journey = checkNotNull(repository.openJourney())
}
