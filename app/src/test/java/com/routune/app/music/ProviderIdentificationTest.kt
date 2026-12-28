package com.routune.app.music

import com.google.common.truth.Truth.assertThat
import com.routune.app.domain.model.ProviderId
import org.junit.Test

class ProviderIdentificationTest {
    private val selector = SessionSelector()

    private fun playing(id: ProviderId, title: String, isPlaying: Boolean = true) =
        PlaybackSnapshot(id, title, "Artist", isPlaying = isPlaying, elapsedMs = 0)

    private val spotify = ProviderId.SPOTIFY
    private val youTube = ProviderId.YOUTUBE_MUSIC

    @Test
    fun `players are recognised by their package name and nothing else is`() {
        assertThat(ProviderId.ofPackage("com.spotify.music")).isEqualTo(spotify)
        assertThat(ProviderId.ofPackage("com.google.android.apps.youtube.music")).isEqualTo(youTube)
        assertThat(ProviderId.ofPackage("com.google.android.youtube")).isNull()
        assertThat(ProviderId.ofPackage("com.example.player")).isNull()
        assertThat(ProviderId.detectable).containsExactly(spotify, youTube)
    }

    @Test
    fun `a track keeps its id across spelling of case, and differs between players`() {
        val id = trackId(TrackKey(spotify, "One", "Ada"))
        assertThat(trackId(TrackKey(spotify, "ONE", "ada"))).isEqualTo(id)
        assertThat(trackId(TrackKey(youTube, "One", "Ada"))).isNotEqualTo(id)
        assertThat(trackId(TrackKey(spotify, "One", "Bo"))).isNotEqualTo(id)
    }

    @Test
    fun `the player started last is followed`() {
        assertThat(selector.offer(spotify, playing(spotify, "One"), null, 0)?.title).isEqualTo("One")
        assertThat(selector.offer(youTube, playing(youTube, "Two"), null, 1_000)?.provider).isEqualTo(youTube)
        // The first player's next report no longer matters.
        assertThat(selector.offer(spotify, playing(spotify, "Three"), null, 2_000)).isNull()
    }

    @Test
    fun `a preferred player wins while both play`() {
        selector.offer(spotify, playing(spotify, "One"), spotify, 0)
        assertThat(selector.offer(youTube, playing(youTube, "Two"), spotify, 1_000)).isNull()
    }

    @Test
    fun `when one player stops, the other one that is still playing takes over`() {
        selector.offer(spotify, playing(spotify, "One"), null, 0)
        selector.offer(youTube, playing(youTube, "Two"), null, 1_000)
        val next = selector.offer(youTube, playing(youTube, "Two", isPlaying = false), null, 5_000)
        assertThat(next?.title).isEqualTo("One")
        assertThat(next?.elapsedMs).isEqualTo(5_000)
    }

    @Test
    fun `a player that closes is reported as stopped`() {
        selector.offer(spotify, playing(spotify, "One"), null, 0)
        val gone = selector.offer(spotify, null, null, 5_000)
        assertThat(gone?.isPlaying).isFalse()
        assertThat(gone?.key).isNull()
    }
}
