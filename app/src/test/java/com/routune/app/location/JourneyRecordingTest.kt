package com.routune.app.location

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.collect.Range
import com.google.common.truth.Truth.assertThat
import com.routune.app.domain.model.BatterySaver
import com.routune.app.domain.model.JourneyStatus
import com.routune.app.domain.model.MusicMode
import com.routune.app.domain.model.PlaySource
import com.routune.app.domain.model.ProviderId
import com.routune.app.domain.model.TravelType
import com.routune.app.domain.usecase.SongsOfRoute
import com.routune.app.domain.usecase.StartResult
import com.routune.app.domain.usecase.distanceM
import com.routune.app.testing.FakeDrive.Companion.north
import com.routune.app.testing.MINUTE
import com.routune.app.testing.Recorder
import com.routune.app.testing.T0
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith

/** Whole journeys from Start to End, with the real database. */
@RunWith(AndroidJUnit4::class)
class JourneyRecordingTest {
    /** 1.2 km at 10 m/s, less at most one five-second reading at the end of each of the two stretches. */
    private val recordedTwoMinutes = Range.closed(1_099.0, 1_201.0)

    private fun journeyTest(block: suspend Recorder.() -> Unit) = runTest {
        val recorder = Recorder(this)
        recorder.block()
        recorder.loseProcess()
        delay(1)
        recorder.database.close()
    }

    @Test
    fun `starting creates one journey, and starting again opens the same one`() = journeyTest {
        val started = lifecycle.start() as StartResult.Started
        assertThat(lifecycle.start()).isEqualTo(StartResult.AlreadyOpen(started.journeyId))
        assertThat(launcher.launches).isEqualTo(1)
        val journey = open()
        assertThat(journey.status).isEqualTo(JourneyStatus.RECORDING)
        assertThat(journey.startedAtMs).isEqualTo(T0)
        assertThat(journey.zoneId).isEqualTo("Asia/Kolkata")
    }

    @Test
    fun `when Android refuses to start, no empty journey is left behind`() = journeyTest {
        launcher.allows = false
        assertThat(lifecycle.start()).isEqualTo(StartResult.Refused)
        assertThat(repository.openJourney()).isNull()
    }

    @Test
    fun `a drive is saved with its points, distance and duration`() = journeyTest {
        val id = begin()
        delay(10 * MINUTE)
        assertThat(lifecycle.end()).isEqualTo(id)

        val saved = checkNotNull(repository.details(id))
        assertThat(saved.journey.status).isEqualTo(JourneyStatus.FINISHED)
        assertThat(saved.journey.endedAtMs).isEqualTo(T0 + 10 * MINUTE)
        // 10 m/s for ten minutes, read every five seconds.
        assertThat(saved.points.size).isIn(118..122)
        assertThat(saved.journey.distanceM).isWithin(60.0).of(6_000.0)
        assertThat(saved.points.map { it.timeMs }).isInStrictOrder()
        assertThat(repository.openJourney()).isNull()
    }

    @Test
    fun `points are saved as they come, not at the end`() = journeyTest {
        val id = begin()
        delay(MINUTE)
        val soFar = repository.points(id).size
        assertThat(soFar).isAtLeast(11)
        assertThat(open().distanceM).isGreaterThan(500.0)
    }

    @Test
    fun `songs are placed where they started`() = journeyTest {
        val id = begin()
        delay(62_000)
        spotify.play("One", "Ada")
        delay(3 * MINUTE)
        spotify.play("Two", "Bo")
        delay(2 * MINUTE)
        lifecycle.end()

        val (one, two) = repository.details(id)!!.plays
        assertThat(one.track.title).isEqualTo("One")
        assertThat(one.track.artist).isEqualTo("Ada")
        assertThat(one.track.provider).isEqualTo(ProviderId.SPOTIFY)
        assertThat(one.source).isEqualTo(PlaySource.MEDIA_SESSION)
        assertThat(one.startedAtMs).isEqualTo(T0 + 62_000)
        assertThat(one.listenedMs).isEqualTo(3 * MINUTE)
        assertThat(one.endedAtMs).isEqualTo(two.startedAtMs)
        assertThat(two.listenedMs).isEqualTo(2 * MINUTE)
        // 62 s at 10 m/s, between two readings.
        assertThat(distanceM(one.location!!.point, north(620.0))).isLessThan(2.0)
        assertThat(one.location!!.isApproximate).isFalse()
        assertThat(distanceM(two.location!!.point, north(2_420.0))).isLessThan(2.0)
    }

    @Test
    fun `music already playing before Start is recorded from Start`() = journeyTest {
        spotify.play("One", positionMs = 90_000)
        delay(30_000)
        val id = begin()
        delay(MINUTE)
        lifecycle.end()
        val play = repository.details(id)!!.plays.single()
        assertThat(play.startedAtMs).isEqualTo(T0 + 30_000)
        assertThat(play.listenedMs).isEqualTo(MINUTE)
    }

    @Test
    fun `music that keeps playing after End stops counting`() = journeyTest {
        val id = begin()
        spotify.play("One")
        delay(MINUTE)
        lifecycle.end()
        delay(5 * MINUTE)
        val play = repository.details(id)!!.plays.single()
        assertThat(play.listenedMs).isEqualTo(MINUTE)
        assertThat(play.endedAtMs).isEqualTo(T0 + MINUTE)
        assertThat(play.isPlaying).isFalse()
    }

    @Test
    fun `switching players keeps both, each under its own name`() = journeyTest {
        val id = begin()
        spotify.play("One")
        delay(MINUTE)
        spotify.pause()
        youTube.play("Two")
        delay(MINUTE)
        lifecycle.end()
        assertThat(repository.details(id)!!.plays.map { it.track.provider to it.listenedMs })
            .containsExactly(ProviderId.SPOTIFY to MINUTE, ProviderId.YOUTUBE_MUSIC to MINUTE).inOrder()
        assertThat(providers.observeCapabilities().first().map { it.provider })
            .containsExactly(ProviderId.SPOTIFY, ProviderId.YOUTUBE_MUSIC)
    }

    @Test
    fun `a pause records nothing, and the same song carries on afterwards`() = journeyTest {
        val id = begin()
        spotify.play("One", positionMs = 0, durationMs = 400_000)
        delay(MINUTE)
        spotify.play("One", positionMs = MINUTE, durationMs = 400_000)
        lifecycle.pause()
        assertThat(open().status).isEqualTo(JourneyStatus.PAUSED)
        val atPause = repository.points(id).size
        delay(2 * MINUTE)
        assertThat(repository.points(id)).hasSize(atPause)

        spotify.play("One", positionMs = 3 * MINUTE, durationMs = 400_000)
        assertThat(lifecycle.resume()).isTrue()
        delay(MINUTE)
        lifecycle.end()

        val saved = repository.details(id)!!
        assertThat(saved.journey.pausedMs).isEqualTo(2 * MINUTE)
        assertThat(saved.journey.activeDurationMs(0)).isEqualTo(2 * MINUTE)
        assertThat(saved.points.map { it.segment }.distinct()).hasSize(2)
        // 1.2 km were travelled during the pause and belong to nobody.
        assertThat(saved.journey.distanceM).isIn(recordedTwoMinutes)
        val play = saved.plays.single()
        assertThat(play.listenedMs).isEqualTo(2 * MINUTE)
    }

    @Test
    fun `a song that outlives a lost process and a pause is still one song`() = journeyTest {
        val id = begin()
        spotify.play("One", positionMs = 0, durationMs = 900_000)
        delay(MINUTE)
        loseProcess()
        delay(MINUTE)
        spotify.play("One", positionMs = 2 * MINUTE, durationMs = 900_000)
        startService()
        delay(MINUTE)
        lifecycle.pause()
        delay(MINUTE)
        spotify.play("One", positionMs = 4 * MINUTE, durationMs = 900_000)
        lifecycle.resume()
        delay(MINUTE)
        lifecycle.end()

        assertThat(repository.details(id)!!.plays).hasSize(1)
    }

    @Test
    fun `losing the signal leaves a gap instead of a line`() = journeyTest {
        val id = begin()
        delay(MINUTE)
        drive.hasSignal = false
        delay(3 * MINUTE)
        assertThat(tracker.gps.value).isEqualTo(GpsState.LOST)
        drive.hasSignal = true
        delay(MINUTE)
        assertThat(tracker.gps.value).isEqualTo(GpsState.GOOD)
        lifecycle.end()
        val saved = repository.details(id)!!
        assertThat(saved.points.map { it.segment }.distinct()).hasSize(2)
        assertThat(saved.journey.distanceM).isIn(recordedTwoMinutes)
    }

    @Test
    fun `standing still adds no distance, saves battery, and songs are still placed`() = journeyTest {
        val id = begin()
        drive.speedMps = 0.0
        delay(5 * MINUTE)
        assertThat(drive.lastIntervalMs).isEqualTo(20_000)
        spotify.play("One")
        delay(MINUTE)
        lifecycle.end()
        val saved = repository.details(id)!!
        assertThat(saved.journey.distanceM).isEqualTo(0.0)
        assertThat(saved.plays.single().location!!.isApproximate).isFalse()
    }

    @Test
    fun `without location permission the music is still recorded`() = journeyTest {
        drive.failure = SecurityException()
        val id = begin()
        spotify.play("One")
        delay(MINUTE)
        assertThat(tracker.gps.value).isEqualTo(GpsState.NO_PERMISSION)
        lifecycle.end()
        val saved = repository.details(id)!!
        assertThat(saved.points).isEmpty()
        assertThat(saved.plays.single().location).isNull()
    }

    @Test
    fun `without music access the route is still recorded, and turning it on takes effect at once`() = journeyTest {
        access.granted.value = false
        val id = begin()
        spotify.play("One")
        delay(MINUTE)
        assertThat(repository.details(id)!!.plays).isEmpty()
        assertThat(repository.points(id)).isNotEmpty()
        access.granted.value = true
        delay(MINUTE)
        lifecycle.end()
        assertThat(repository.details(id)!!.plays.single().startedAtMs).isEqualTo(T0 + MINUTE)
    }

    @Test
    fun `adding by hand mode never listens to the players`() = journeyTest {
        settings.update { it.copy(musicMode = MusicMode.MANUAL_ONLY) }
        val id = begin()
        spotify.play("Detected")
        delay(MINUTE)
        addSong(id, "  My song ", " ")
        delay(MINUTE)
        lifecycle.end()
        val play = repository.details(id)!!.plays.single()
        assertThat(play.track.title).isEqualTo("My song")
        assertThat(play.track.artist).isNull()
        assertThat(play.track.provider).isEqualTo(ProviderId.MANUAL)
        assertThat(play.source).isEqualTo(PlaySource.MANUAL)
        assertThat(play.listenedMs).isEqualTo(0)
        assertThat(play.location).isNotNull()
    }

    @Test
    fun `after the process is lost, opening the app shows an interrupted journey that can be resumed`() = journeyTest {
        val id = begin()
        spotify.play("One", positionMs = null)
        delay(5 * MINUTE)
        loseProcess()
        delay(10 * MINUTE)
        lifecycle.checkForInterruption()

        val cut = open()
        assertThat(cut.id).isEqualTo(id)
        assertThat(cut.status).isEqualTo(JourneyStatus.INTERRUPTED)
        // The heartbeat and each point say when it was last alive.
        assertThat(cut.activeDurationMs(0)).isAtLeast(5 * MINUTE - 15_000)
        assertThat(cut.activeDurationMs(0)).isAtMost(5 * MINUTE)

        assertThat(lifecycle.resume()).isTrue()
        startService()
        delay(MINUTE)
        lifecycle.end()
        val saved = repository.details(id)!!
        assertThat(saved.points.map { it.segment }.distinct()).hasSize(2)
        assertThat(saved.journey.pausedMs).isAtLeast(10 * MINUTE)
        assertThat(repository.finishedIds()).containsExactly(id)
    }

    @Test
    fun `an interrupted journey that is ended later ends when it was cut off`() = journeyTest {
        val id = begin()
        delay(5 * MINUTE)
        loseProcess()
        delay(60 * MINUTE)
        lifecycle.checkForInterruption()
        lifecycle.end()
        assertThat(repository.details(id)!!.journey.endedAtMs).isAtMost(T0 + 5 * MINUTE)
    }

    @Test
    fun `when Android brings the service back it carries on without the user`() = journeyTest {
        val id = begin()
        delay(5 * MINUTE)
        loseProcess()
        delay(MINUTE)
        tracker.serviceStarted()
        lifecycle.continueAfterRestart()
        startService()
        delay(MINUTE)
        assertThat(open().status).isEqualTo(JourneyStatus.RECORDING)
        assertThat(repository.points(id).last().segment).isEqualTo(1)
    }

    @Test
    fun `correcting the phone clock during a journey does not move anything`() = journeyTest {
        val id = begin()
        delay(MINUTE)
        time.wallStartMs += 3_600_000
        spotify.play("One")
        delay(MINUTE)
        val play = repository.details(id)!!.plays.single()
        assertThat(play.startedAtMs).isEqualTo(T0 + MINUTE)
        assertThat(repository.points(id).last().timeMs).isAtMost(T0 + 2 * MINUTE)
    }

    @Test
    fun `the way of travelling is saved from the start and can be changed later`() = journeyTest {
        lifecycle.start(TravelType.BIKE)
        startService()
        delay(5 * MINUTE)
        val id = lifecycle.end()!!
        assertThat(repository.details(id)!!.journey.travelType).isEqualTo(TravelType.BIKE)
        repository.setTravelType(id, null)
        assertThat(repository.details(id)!!.journey.travelType).isNull()
    }

    @Test
    fun `battery saver asks less often, and the route has no gaps`() = journeyTest {
        settings.update { it.copy(batterySaver = BatterySaver.ON) }
        val id = begin()
        delay(10 * MINUTE)
        assertThat(drive.lastIntervalMs).isEqualTo(15_000)
        assertThat(tracker.savesBattery.value).isTrue()
        lifecycle.end()
        val saved = repository.details(id)!!
        assertThat(saved.points.size).isIn(39..42)
        assertThat(saved.points.map { it.segment }.distinct()).hasSize(1)
        assertThat(saved.journey.distanceM).isWithin(160.0).of(6_000.0)
    }

    @Test
    fun `on long trips battery saver begins after an hour of recording`() = journeyTest {
        settings.update { it.copy(batterySaver = BatterySaver.AUTO) }
        val id = begin()
        delay(58 * MINUTE)
        assertThat(drive.lastIntervalMs).isEqualTo(5_000)
        assertThat(tracker.savesBattery.value).isFalse()
        delay(4 * MINUTE)
        assertThat(drive.lastIntervalMs).isEqualTo(15_000)
        assertThat(tracker.savesBattery.value).isTrue()
        settings.update { it.copy(batterySaver = BatterySaver.OFF) }
        delay(MINUTE)
        assertThat(drive.lastIntervalMs).isEqualTo(5_000)
        lifecycle.end()
        assertThat(repository.details(id)!!.points.map { it.segment }.distinct()).hasSize(1)
    }

    @Test
    fun `two trips the same way are one route, and a trip elsewhere is not`() = journeyTest {
        val songs = SongsOfRoute(repository, coroutines)
        val first = begin()
        spotify.play("One", "Ada")
        delay(10 * MINUTE)
        lifecycle.end()
        loseProcess()
        assertThat(songs.observeTrips(first).first()).hasSize(1)
        // The same ten minutes again: the simulated phone carries on north, so the points are written as they were.
        val route = repository.points(first)
        val second = repository.create(T0 + 60 * MINUTE, "UTC").id
        route.forEach { repository.addPoint(second, it.copy(timeMs = it.timeMs + 60 * MINUTE), 50.0) }
        repository.finish(second, T0 + 70 * MINUTE)
        val third = repository.create(T0 + 120 * MINUTE, "UTC").id
        route.forEach { repository.addPoint(third, it.copy(longitude = it.longitude + 0.2), 50.0) }
        repository.finish(third, T0 + 130 * MINUTE)

        val history = songs.observe(first).first()!!
        assertThat(history.trips.map { it.journey.id }).containsExactly(second, first).inOrder()
        assertThat(history.songs.single().track.title).isEqualTo("One")
        assertThat(songs.observe("gone").first()).isNull()
    }
}
