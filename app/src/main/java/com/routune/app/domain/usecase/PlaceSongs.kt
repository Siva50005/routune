package com.routune.app.domain.usecase

import com.routune.app.domain.repository.RecordingRepository
import javax.inject.Inject

/** Gives songs their place once the route has caught up with them. */
class PlaceSongs @Inject constructor(private val recording: RecordingRepository) {
    private val locator = SongLocator()

    /**
     * A song waits until a point from after its start exists, because interpolating needs both sides.
     * [isLast] settles for the nearest known point, when no more points will come.
     */
    suspend operator fun invoke(journeyId: String, isLast: Boolean = false) {
        val waiting = recording.playsWithoutLocation(journeyId)
        if (waiting.isEmpty()) return
        val points = recording.recentPoints(journeyId, waiting.first().startedAtMs - LOOK_BACK_MS)
        val newest = points.lastOrNull()?.timeMs ?: return
        waiting.filter { isLast || it.startedAtMs <= newest }.forEach { play ->
            locator.locate(points, play.startedAtMs)?.let { recording.setPlayLocation(play.id, it) }
        }
    }

    private companion object {
        const val LOOK_BACK_MS = 10 * 60_000L
    }
}
