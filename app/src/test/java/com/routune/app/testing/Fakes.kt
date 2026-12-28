package com.routune.app.testing

import com.routune.app.domain.TimeSource
import com.routune.app.domain.model.GeoPoint
import com.routune.app.domain.model.ProviderId
import com.routune.app.domain.model.UserSettings
import com.routune.app.domain.repository.SettingsRepository
import com.routune.app.domain.usecase.distanceM
import com.routune.app.location.Fix
import com.routune.app.location.LocationSource
import com.routune.app.location.ServiceLauncher
import com.routune.app.music.MusicPermission
import com.routune.app.music.MusicProvider
import com.routune.app.music.PlaybackSnapshot
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.TestCoroutineScheduler

/** 2026-01-10T08:00:00Z */
const val T0 = 1_768_032_000_000L

/** Both clocks follow the test scheduler, so `delay` and timestamps agree. */
class FakeTime(private val scheduler: TestCoroutineScheduler, var wallStartMs: Long = T0) : TimeSource {
    override fun wallMs() = wallStartMs + scheduler.currentTime
    override fun elapsedMs() = BOOT_MS + scheduler.currentTime
    override fun zoneId() = "Asia/Kolkata"

    companion object {
        const val BOOT_MS = 5_000_000L
    }
}

/** A phone moving due north at a steady speed. For tests only: the app has no simulated location source. */
class FakeDrive(private val time: TimeSource, var speedMps: Double = 10.0) : LocationSource {
    var accuracyM = 5f
    var hasSignal = true
    var failure: Exception? = null
    var lastIntervalMs = 0L
    private var travelledM = 0.0
    private var lastAt = time.elapsedMs()

    fun position(): GeoPoint {
        val now = time.elapsedMs()
        travelledM += speedMps * (now - lastAt) / 1000.0
        lastAt = now
        return north(travelledM)
    }

    override fun fixes(intervalMs: Long): Flow<Fix> = flow {
        lastIntervalMs = intervalMs
        while (true) {
            failure?.let { throw it }
            val at = position()
            if (hasSignal) emit(Fix(at, accuracyM, time.elapsedMs()))
            delay(intervalMs)
        }
    }

    companion object {
        val START = GeoPoint(12.9716, 77.5946)
        private val M_PER_DEGREE = distanceM(START, GeoPoint(START.latitude + 1, START.longitude))
        fun north(metres: Double) = GeoPoint(START.latitude + metres / M_PER_DEGREE, START.longitude)
    }
}

/** A player whose reports are written by the test. For tests only. */
class FakePlayer(override val id: ProviderId, private val time: TimeSource) : MusicProvider {
    private val reports = Channel<PlaybackSnapshot?>(Channel.UNLIMITED)
    private var last: PlaybackSnapshot? = null
    var failure: Exception? = null

    /** Like a real player, it reports its current state to whoever starts listening. */
    override fun snapshots(): Flow<PlaybackSnapshot?> = flow {
        failure?.let { throw it }
        while (reports.tryReceive().isSuccess) Unit
        emit(last?.copy(elapsedMs = time.elapsedMs()))
        for (report in reports) emit(report)
    }

    fun play(title: String?, artist: String? = "Artist", positionMs: Long? = null, durationMs: Long? = 200_000) =
        send(title, artist, positionMs, durationMs, isPlaying = true)

    fun pause(positionMs: Long? = null) =
        send(last?.title, last?.artist, positionMs, last?.durationMs, isPlaying = false)

    fun close() {
        last = null
        reports.trySend(null)
    }

    private fun send(title: String?, artist: String?, positionMs: Long?, durationMs: Long?, isPlaying: Boolean) {
        val report = PlaybackSnapshot(
            provider = id, title = title, artist = artist, durationMs = durationMs, positionMs = positionMs,
            isPlaying = isPlaying, elapsedMs = time.elapsedMs(),
        )
        last = report
        reports.trySend(report)
    }
}

class FakeMusicPermission(isGranted: Boolean = true) : MusicPermission {
    override val granted = MutableStateFlow(isGranted)
    override fun refresh() = Unit
}

class FakeSettings(initial: UserSettings = UserSettings()) : SettingsRepository {
    override val settings = MutableStateFlow(initial)
    override suspend fun update(change: (UserSettings) -> UserSettings) = settings.update(change)
    override suspend fun clear() {
        settings.value = UserSettings()
    }
}

class FakeLauncher(var allows: Boolean = true) : ServiceLauncher {
    var launches = 0
    override fun launch(): Boolean {
        launches++
        return allows
    }
}
