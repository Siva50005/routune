package com.routune.app.domain

import com.google.common.truth.Truth.assertThat
import com.routune.app.domain.model.JourneyDetails
import com.routune.app.domain.model.JourneyStatus
import com.routune.app.domain.usecase.journeyStats
import com.routune.app.testing.MINUTE
import com.routune.app.testing.T0
import com.routune.app.testing.journey
import com.routune.app.testing.play
import com.routune.app.testing.track
import org.junit.Test

class JourneyStatsTest {
    private val first = track("One", "Ada")
    private val second = track("Two", "Ada")
    private val long = track("Three", "Bo")

    private val details = JourneyDetails(
        journey(distanceM = 9_000.0, durationMs = 20 * MINUTE, pausedMs = 5 * MINUTE),
        emptyList(),
        listOf(
            play(first, T0, 2 * MINUTE),
            play(second, T0 + 3 * MINUTE, MINUTE),
            play(first, T0 + 5 * MINUTE, MINUTE),
            play(long, T0 + 7 * MINUTE, 6 * MINUTE),
        ),
    )

    @Test
    fun `numbers come from what was recorded`() {
        val stats = journeyStats(details)
        assertThat(stats.durationMs).isEqualTo(15 * MINUTE)
        assertThat(stats.pausedMs).isEqualTo(5 * MINUTE)
        assertThat(stats.listenedMs).isEqualTo(10 * MINUTE)
        assertThat(stats.songCount).isEqualTo(4)
        assertThat(stats.uniqueTracks).isEqualTo(3)
        assertThat(stats.averageSpeedMps).isWithin(0.01).of(10.0)
        assertThat(stats.longestPlay?.track).isEqualTo(long)
    }

    @Test
    fun `heard most often and listened to longest can be different artists`() {
        val stats = journeyStats(details)
        assertThat(stats.mostFrequentArtist?.artist).isEqualTo("Ada")
        assertThat(stats.mostFrequentArtist?.plays).isEqualTo(3)
        assertThat(stats.mostPlayedArtist?.artist).isEqualTo("Bo")
        assertThat(stats.mostPlayedArtist?.listenedMs).isEqualTo(6 * MINUTE)
    }

    @Test
    fun `what is not known stays empty instead of being invented`() {
        val quiet = journeyStats(JourneyDetails(journey(distanceM = 50.0, durationMs = 30_000), emptyList(), emptyList()))
        assertThat(quiet.averageSpeedMps).isNull()
        assertThat(quiet.mostPlayedArtist).isNull()
        assertThat(quiet.mostFrequentArtist).isNull()
        assertThat(quiet.longestPlay).isNull()

        val nameless = journeyStats(details.copy(plays = listOf(play(track("Untitled artist", artist = null), T0))))
        assertThat(nameless.mostPlayedArtist).isNull()
        assertThat(nameless.songCount).isEqualTo(1)
    }

    @Test
    fun `an open pause does not count as travelling`() {
        val paused = journey(status = JourneyStatus.PAUSED, durationMs = 10 * MINUTE)
        assertThat(paused.activeDurationMs(nowMs = T0 + 30 * MINUTE)).isEqualTo(10 * MINUTE)
    }
}
