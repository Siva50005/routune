package com.routune.app.music

import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Looper
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.routune.app.domain.model.ProviderId
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

/** What Routune makes of Android's media sessions. The sessions are mocked; no real player is involved. */
@RunWith(AndroidJUnit4::class)
class MediaSessionMusicProviderTest {
    private val manager = mockk<MediaSessionManager>(relaxed = true)
    private val context = mockk<Context>(relaxed = true) {
        every { getSystemService(MediaSessionManager::class.java) } returns manager
        every { packageName } returns RuntimeEnvironment.getApplication().packageName
    }

    private fun controller(from: String, title: String?, artist: String?, state: Int = PlaybackState.STATE_PLAYING) =
        mockk<MediaController>(relaxed = true) {
            every { packageName } returns from
            every { sessionToken } returns mockk<MediaSession.Token>()
            every { metadata } returns MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, title)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, artist)
                .putLong(MediaMetadata.METADATA_KEY_DURATION, 180_000)
                .build()
            every { playbackState } returns PlaybackState.Builder().setState(state, 42_000, 1f, 0).build()
        }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    @Test
    fun `only the provider's own app is read, and changes arrive through its callback`() = runTest {
        val spotify = controller("com.spotify.music", "One", "Ada")
        val other = controller("com.example.podcasts", "Episode", "Host")
        every { manager.getActiveSessions(any<ComponentName>()) } returns listOf(other, spotify)
        val callback = slot<MediaController.Callback>()
        every { spotify.registerCallback(capture(callback), any()) } returns Unit

        val seen = mutableListOf<PlaybackSnapshot?>()
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            MediaSessionMusicProvider(ProviderId.SPOTIFY, context).snapshots().toList(seen)
        }
        idle()
        val first = seen.single()!!
        assertThat(first.title).isEqualTo("One")
        assertThat(first.artist).isEqualTo("Ada")
        assertThat(first.provider).isEqualTo(ProviderId.SPOTIFY)
        assertThat(first.durationMs).isEqualTo(180_000)
        assertThat(first.positionMs).isEqualTo(42_000)
        assertThat(first.isPlaying).isTrue()
        verify(exactly = 0) { other.registerCallback(any(), any()) }

        every { spotify.playbackState } returns
            PlaybackState.Builder().setState(PlaybackState.STATE_PAUSED, 50_000, 0f, 0).build()
        callback.captured.onPlaybackStateChanged(null)
        assertThat(seen.last()!!.isPlaying).isFalse()
        callback.captured.onSessionDestroyed()
        assertThat(seen.last()).isNull()

        job.cancel()
        idle()
        verify { manager.removeOnActiveSessionsChangedListener(any()) }
    }

    @Test
    fun `missing metadata stays missing`() = runTest {
        every { manager.getActiveSessions(any<ComponentName>()) } returns
            listOf(controller("com.google.android.apps.youtube.music", "One", artist = null))
        val seen = mutableListOf<PlaybackSnapshot?>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            MediaSessionMusicProvider(ProviderId.YOUTUBE_MUSIC, context).snapshots().toList(seen)
        }
        idle()
        assertThat(seen.single()!!.artist).isNull()
        assertThat(seen.single()!!.artwork).isNull()
    }

    @Test
    fun `without access it fails openly instead of pretending`() = runTest {
        every { manager.addOnActiveSessionsChangedListener(any(), any(), any()) } throws SecurityException()
        val result = runCatching { MediaSessionMusicProvider(ProviderId.SPOTIFY, context).snapshots().toList() }
        assertThat(result.exceptionOrNull()).isInstanceOf(SecurityException::class.java)
    }
}
