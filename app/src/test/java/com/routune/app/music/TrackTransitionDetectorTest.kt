package com.routune.app.music

import com.google.common.truth.Truth.assertThat
import com.routune.app.domain.model.ProviderId
import org.junit.Test

class TrackTransitionDetectorTest {
    private val detector = TrackTransitionDetector()

    private fun report(
        at: Long,
        title: String?,
        artist: String? = "Artist",
        playing: Boolean = true,
        provider: ProviderId = ProviderId.SPOTIFY,
        position: Long? = null,
        duration: Long? = null,
        advert: Boolean = false,
    ) = PlaybackSnapshot(
        provider, title, artist, durationMs = duration, positionMs = position, isPlaying = playing, isAdvert = advert,
        elapsedMs = at,
    )

    private fun started(events: List<TrackEvent>) = events.filterIsInstance<TrackEvent.Started>()
    private fun ended(events: List<TrackEvent>) = events.filterIsInstance<TrackEvent.Ended>()

    @Test
    fun `a song counts once it has settled, from when it first appeared`() {
        assertThat(detector.offer(report(1_000, "One"))).isEmpty()
        assertThat(detector.nextTickAtMs).isEqualTo(2_500)
        assertThat(started(detector.tick(2_500)).single().atElapsedMs).isEqualTo(1_000)
    }

    @Test
    fun `repeated reports of one song are one play`() {
        val events = (0L..60_000L step 1_000).flatMap { detector.offer(report(it, "One")) }
        assertThat(started(events)).hasSize(1)
        assertThat(ended(events)).isEmpty()
    }

    @Test
    fun `a title that arrives before its artist does not make two songs`() {
        val events = detector.offer(report(0, "One", artist = null)) +
            detector.offer(report(300, "One")) + detector.tick(2_000)
        assertThat(started(events).single().key.artist).isEqualTo("Artist")
    }

    @Test
    fun `skipping quickly through songs records only the one that stays`() {
        val events = listOf("One", "Two", "Three").flatMapIndexed { i, title -> detector.offer(report(i * 500L, title)) } +
            detector.tick(5_000)
        assertThat(started(events).map { it.key.title }).containsExactly("Three")
    }

    @Test
    fun `pausing and resuming stays one play and only playing time counts`() {
        detector.offer(report(0, "One"))
        detector.tick(1_500)
        detector.offer(report(30_000, "One", playing = false))
        detector.offer(report(90_000, "One"))
        val end = ended(detector.offer(report(100_000, "Two")) + detector.tick(101_500)).single()
        assertThat(end.listenedMs).isEqualTo(40_000)
        assertThat(end.atElapsedMs).isEqualTo(100_000)
    }

    @Test
    fun `playing the same song again is a new play`() {
        detector.offer(report(0, "One", position = 0, duration = 180_000))
        detector.tick(1_500)
        val events = detector.offer(report(180_000, "One", position = 500, duration = 180_000))
        assertThat(ended(events).single().listenedMs).isEqualTo(180_000)
        assertThat(started(events)).hasSize(1)
    }

    @Test
    fun `jumping back early in a song is not a new play`() {
        detector.offer(report(0, "One", position = 0, duration = 180_000))
        detector.tick(1_500)
        assertThat(detector.offer(report(60_000, "One", position = 0, duration = 180_000))).isEmpty()
    }

    @Test
    fun `missing metadata and adverts are never a song`() {
        val events = detector.offer(report(0, null)) + detector.offer(report(2_000, "  ")) +
            detector.offer(report(4_000, "Buy this", advert = true)) + detector.tick(10_000) + detector.finish(20_000)
        assertThat(events).isEmpty()
    }

    @Test
    fun `an advert stops the clock of the song before it`() {
        detector.offer(report(0, "One"))
        detector.tick(1_500)
        detector.offer(report(10_000, "Buy this", advert = true))
        assertThat(ended(detector.finish(40_000)).single().listenedMs).isEqualTo(10_000)
    }

    @Test
    fun `the same song in the other player is a different play`() {
        detector.offer(report(0, "One"))
        detector.tick(1_500)
        val events = detector.offer(report(20_000, "One", provider = ProviderId.YOUTUBE_MUSIC)) + detector.tick(21_500)
        assertThat(ended(events).single().key.provider).isEqualTo(ProviderId.SPOTIFY)
        assertThat(started(events).single().key.provider).isEqualTo(ProviderId.YOUTUBE_MUSIC)
    }

    @Test
    fun `a song that is paused when seen is not recorded`() {
        val events = detector.offer(report(0, "One", playing = false)) + detector.tick(10_000)
        assertThat(events).isEmpty()
        assertThat(detector.currentKey).isNull()
    }

    @Test
    fun `finishing closes the song with what was heard`() {
        detector.offer(report(0, "One"))
        assertThat(ended(detector.finish(25_000)).single().listenedMs).isEqualTo(25_000)
        assertThat(detector.finish(30_000)).isEmpty()
    }
}
