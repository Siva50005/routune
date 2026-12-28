package com.routune.reference.media

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class TrackTransitionDetectorTest {
    private val detector = TrackTransitionDetector(settleMs = 1_500)

    private fun snap(
        title: String?,
        at: Long,
        artist: String? = "Artist",
        playing: Boolean = true,
        position: Long? = null,
        duration: Long? = null,
    ) = PlaybackSnapshot("com.spotify.music", title, artist, null, duration, playing, position, at)

    @Test
    fun repeatedCallbacks_startOnce_atTheFirstSighting() {
        assertThat(detector.offer(snap("A", 1_000))).isEmpty()
        assertThat(detector.offer(snap("A", 1_100))).isEmpty()
        val started = detector.tick(2_600).single() as TrackEvent.Started
        assertThat(started.atElapsedMs).isEqualTo(1_000)
        assertThat(detector.offer(snap("A", 5_000))).isEmpty()
    }

    @Test
    fun titleBeforeArtist_isOneTrack() {
        detector.offer(snap("A", 0, artist = null))
        detector.offer(snap("A", 200, artist = "Artist"))
        assertThat(detector.tick(1_700).single().key.artist).isEqualTo("Artist")
    }

    @Test
    fun skippingQuickly_recordsOnlyTheTrackThatStayed() {
        detector.offer(snap("A", 0))
        detector.offer(snap("B", 500))
        detector.offer(snap("C", 1_000))
        assertThat(detector.tick(2_500).map { it.key.title }).containsExactly("C")
    }

    @Test
    fun pausedTime_isNotListened() {
        detector.offer(snap("A", 0))
        detector.tick(1_500)
        detector.offer(snap("A", 10_000, playing = false))
        detector.offer(snap("A", 60_000))
        val ended = detector.finish(65_000).single() as TrackEvent.Ended
        assertThat(ended.listenedMs).isEqualTo(15_000)
    }

    @Test
    fun missingTitle_neverStartsATrack() {
        detector.offer(snap(null, 0))
        assertThat(detector.tick(5_000)).isEmpty()
        assertThat(detector.finish(6_000)).isEmpty()
    }

    @Test
    fun repeatOne_isASecondPlay_butSeekingBackIsNot() {
        detector.offer(snap("A", 0, position = 0, duration = 100_000))
        detector.tick(1_500)
        assertThat(detector.offer(snap("A", 30_000, position = 30_000, duration = 100_000))).isEmpty()
        assertThat(detector.offer(snap("A", 31_000, position = 0, duration = 100_000))).isEmpty()
        assertThat(detector.offer(snap("A", 130_000, position = 99_000, duration = 100_000))).isEmpty()
        val events = detector.offer(snap("A", 131_000, position = 0, duration = 100_000))
        assertThat(events.map { it::class }).containsExactly(TrackEvent.Ended::class, TrackEvent.Started::class).inOrder()
    }
}
