package com.routune.app.location

import com.routune.app.domain.SessionClock
import com.routune.app.domain.TimeSource
import com.routune.app.domain.model.BatterySaver
import com.routune.app.domain.model.GeoPoint
import com.routune.app.domain.model.Journey
import com.routune.app.domain.model.RoutePoint
import com.routune.app.domain.model.TravelType
import com.routune.app.domain.repository.RecordingRepository
import com.routune.app.domain.repository.SettingsRepository
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch

enum class GpsState { SEARCHING, GOOD, WEAK, LOST, NO_PERMISSION }

/** Turns GPS readings into saved route points. Knows nothing about music. */
class RouteRecorder @Inject constructor(
    private val source: LocationSource,
    private val recording: RecordingRepository,
    private val settings: SettingsRepository,
    private val time: TimeSource,
) {
    private data class Sampling(val intervalMs: Long, val minMoveM: Int, val saver: BatterySaver)

    @OptIn(ExperimentalCoroutinesApi::class)
    suspend fun record(
        journey: Journey,
        clock: SessionClock,
        gps: MutableStateFlow<GpsState>,
        savesBattery: MutableStateFlow<Boolean>,
        onPointSaved: suspend () -> Unit,
    ) = coroutineScope {
        val startedAt = time.elapsedMs()
        val filter = LocationFilter(FilterConfig(maxSpeedMps = journey.travelType.topSpeedMps))
        val resting = MutableStateFlow(false)
        fun isLong() = journey.activeDurationMs(clock.toWallMs(time.elapsedMs())) >= LONG_JOURNEY_MS
        val long = MutableStateFlow(isLong())
        var segment = journey.segment
        var lastUsableAt: Long? = null
        var lastMovedAt = startedAt
        var lastSavedAt = 0L

        suspend fun save(position: GeoPoint, accuracyM: Float, elapsedMs: Long, addedM: Double) {
            recording.addPoint(
                journey.id,
                RoutePoint(segment, position.latitude, position.longitude, accuracyM, clock.toWallMs(elapsedMs)),
                addedM,
            )
            lastSavedAt = elapsedMs
            onPointSaved()
        }

        gps.value = GpsState.SEARCHING
        val watchdog = launch {
            while (true) {
                delay(WATCH_EVERY_MS)
                val since = time.elapsedMs() - (lastUsableAt ?: startedAt)
                if (since > GAP_MS && gps.value != GpsState.WEAK) gps.value = GpsState.LOST
            }
        }
        val sampling = settings.settings
            .map { Sampling(it.samplingIntervalS * 1000L, it.minMoveM, it.batterySaver) }
            .distinctUntilChanged()
            .onEach { filter.config = filter.config.copy(minMoveM = it.minMoveM.toDouble()) }
        combine(sampling, resting, long) { chosen, still, isLong ->
            val saves = chosen.saver == BatterySaver.ON || chosen.saver == BatterySaver.AUTO && isLong
            savesBattery.value = saves
            when {
                // Standing still for a while: ask less often. The first real movement brings the full rate back.
                still -> maxOf(chosen.intervalMs, RESTING_INTERVAL_MS)
                saves -> maxOf(chosen.intervalMs, SAVING_INTERVAL_MS)
                else -> chosen.intervalMs
            }
        }
            .distinctUntilChanged()
            .flatMapLatest { source.fixes(it) }
            .collect { fix ->
                if (!long.value) long.value = isLong()
                // The first reading can be an old one that Play services had kept.
                if (fix.elapsedMs < startedAt - STALE_MS) return@collect
                val usedAt = lastUsableAt
                if (usedAt != null && fix.elapsedMs - usedAt > GAP_MS && fix.accuracyM <= filter.config.maxAccuracyM) {
                    // Nobody knows what happened during the gap, so no line and no distance across it.
                    filter.reset()
                    segment = recording.raiseSegment(journey.id)
                }
                when (val result = filter.offer(fix)) {
                    is FilterResult.Moved -> {
                        lastUsableAt = fix.elapsedMs
                        lastMovedAt = fix.elapsedMs
                        resting.value = false
                        gps.value = GpsState.GOOD
                        save(fix.position, fix.accuracyM, fix.elapsedMs, result.addedDistanceM)
                    }

                    is FilterResult.Still -> {
                        lastUsableAt = fix.elapsedMs
                        gps.value = GpsState.GOOD
                        if (fix.elapsedMs - lastMovedAt > REST_AFTER_MS) resting.value = true
                        if (fix.elapsedMs - lastSavedAt >= HOLD_EVERY_MS) {
                            save(result.at, fix.accuracyM, fix.elapsedMs, 0.0)
                        }
                    }

                    FilterResult.Inaccurate ->
                        if (fix.elapsedMs - (lastUsableAt ?: startedAt) > WEAK_AFTER_MS) gps.value = GpsState.WEAK

                    FilterResult.OutOfOrder, FilterResult.ImplausibleSpeed -> Unit
                }
            }
        watchdog.cancel()
    }

    private companion object {
        const val GAP_MS = 60_000L
        const val STALE_MS = 2_000L
        const val WATCH_EVERY_MS = 10_000L
        const val WEAK_AFTER_MS = 20_000L
        const val REST_AFTER_MS = 3 * 60_000L
        const val RESTING_INTERVAL_MS = 20_000L
        const val LONG_JOURNEY_MS = 60 * 60_000L

        /** Long enough for the GPS chip to rest in between, and short enough to keep the shape of a road. */
        const val SAVING_INTERVAL_MS = 15_000L

        /** How often a "still here" point is kept. Shorter than the gap songs are interpolated across. */
        const val HOLD_EVERY_MS = 20_000L
    }
}

/** Faster than this is a bad reading. Generous, because a wrong choice must not lose a real route. */
private val TravelType?.topSpeedMps: Double
    get() = when (this) {
        TravelType.WALK -> 15.0
        TravelType.BIKE -> 60.0
        TravelType.CAR -> 75.0
        TravelType.TRAIN -> 110.0
        null -> 90.0
    }
