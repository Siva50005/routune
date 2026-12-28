package com.routune.app.music

import android.content.ComponentName
import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.core.net.toUri
import com.routune.app.domain.model.ProviderId
import java.io.IOException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow

/** Watches one player through Android's media sessions. It uses callbacks only and never polls. */
open class MediaSessionMusicProvider(
    override val id: ProviderId,
    private val context: Context,
) : MusicProvider {
    private val manager = context.getSystemService(MediaSessionManager::class.java)
    private val listener = ComponentName(context, SessionAccessService::class.java)

    override fun snapshots(): Flow<PlaybackSnapshot?> = callbackFlow {
        val handler = Handler(Looper.getMainLooper())
        val attached = mutableMapOf<MediaSession.Token, Pair<MediaController, MediaController.Callback>>()

        /** Several sessions of one player are rare. The one that is playing speaks for it. */
        fun report() {
            val controllers = attached.values.map { it.first }
            val speaker = controllers.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
                ?: controllers.firstOrNull()
            trySend(speaker?.let { snapshot(it) })
        }

        fun sync(all: List<MediaController>) {
            val ours = all.filter { it.packageName == id.packageName }
            val live = ours.map { it.sessionToken }.toSet()
            // A session that is gone must be let go, or its callback leaks and events double.
            attached.keys.filter { it !in live }.forEach { token ->
                attached.remove(token)?.let { (controller, callback) -> controller.unregisterCallback(callback) }
            }
            ours.filter { it.sessionToken !in attached }.forEach { controller ->
                val callback = object : MediaController.Callback() {
                    override fun onMetadataChanged(metadata: MediaMetadata?) = report()
                    override fun onPlaybackStateChanged(state: PlaybackState?) = report()
                    override fun onSessionDestroyed() {
                        attached.remove(controller.sessionToken)
                        report()
                    }
                }
                controller.registerCallback(callback, handler)
                attached[controller.sessionToken] = controller to callback
            }
            report()
        }

        val sessionsChanged = MediaSessionManager.OnActiveSessionsChangedListener { sync(it.orEmpty()) }
        try {
            manager.addOnActiveSessionsChangedListener(sessionsChanged, listener, handler)
            val now = manager.getActiveSessions(listener)
            handler.post { sync(now) }
        } catch (e: SecurityException) {
            close(e)
        }
        awaitClose {
            manager.removeOnActiveSessionsChangedListener(sessionsChanged)
            handler.post {
                attached.values.forEach { (controller, callback) -> controller.unregisterCallback(callback) }
                attached.clear()
            }
        }
    }.buffer(Channel.UNLIMITED)

    /** Null when the player has no active session or access is off. */
    fun controls(): PlayerControls? {
        val controller = try {
            manager.getActiveSessions(listener).firstOrNull { it.packageName == id.packageName }
        } catch (e: SecurityException) {
            null
        } ?: return null
        return object : PlayerControls {
            override fun playPause() {
                if (controller.playbackState?.state == PlaybackState.STATE_PLAYING) {
                    controller.transportControls.pause()
                } else {
                    controller.transportControls.play()
                }
            }

            override fun next() = controller.transportControls.skipToNext()
            override fun previous() = controller.transportControls.skipToPrevious()
        }
    }

    private fun snapshot(controller: MediaController): PlaybackSnapshot {
        val now = SystemClock.elapsedRealtime()
        val metadata = controller.metadata
        val state = controller.playbackState
        return PlaybackSnapshot(
            provider = id,
            title = metadata.text(MediaMetadata.METADATA_KEY_TITLE)
                ?: metadata.text(MediaMetadata.METADATA_KEY_DISPLAY_TITLE),
            artist = metadata.text(MediaMetadata.METADATA_KEY_ARTIST)
                ?: metadata.text(MediaMetadata.METADATA_KEY_ALBUM_ARTIST),
            album = metadata.text(MediaMetadata.METADATA_KEY_ALBUM),
            mediaId = metadata.text(MediaMetadata.METADATA_KEY_MEDIA_ID),
            durationMs = metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION)?.takeIf { it > 0 },
            positionMs = state?.positionAt(now),
            isPlaying = state?.state == PlaybackState.STATE_PLAYING,
            isAdvert = metadata?.getLong(KEY_ADVERT) == 1L,
            artwork = metadata?.let { artwork(it) },
            elapsedMs = now,
        )
    }

    private fun artwork(metadata: MediaMetadata): Bitmap? =
        ART_KEYS.firstNotNullOfOrNull { metadata.getBitmap(it) }
            ?: ART_URI_KEYS.firstNotNullOfOrNull { key -> metadata.getString(key)?.let { localImage(it) } }

    /** Only images on this phone. A web address is left alone: fetching it would tell a server what is playing. */
    private fun localImage(address: String): Bitmap? {
        val uri = address.toUri()
        if (uri.scheme != ContentResolver.SCHEME_CONTENT) return null
        return try {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val longest = maxOf(info.size.width, info.size.height)
                decoder.setTargetSampleSize((longest / MAX_SIDE_PX).coerceAtLeast(1))
            }
        } catch (e: IOException) {
            null
        } catch (e: SecurityException) {
            null
        }
    }

    private fun MediaMetadata?.text(key: String): String? = this?.getText(key)?.toString()?.takeIf { it.isNotBlank() }

    /** PlaybackState.position is where the player was when it last reported, not where it is now. */
    private fun PlaybackState.positionAt(now: Long): Long? = when {
        position == PlaybackState.PLAYBACK_POSITION_UNKNOWN -> null
        state != PlaybackState.STATE_PLAYING || lastPositionUpdateTime == 0L -> position
        else -> position + ((now - lastPositionUpdateTime) * playbackSpeed).toLong()
    }

    private companion object {
        const val MAX_SIDE_PX = 512

        /** Set by players that follow the AndroidX media convention for adverts. */
        const val KEY_ADVERT = "android.media.metadata.ADVERTISEMENT"
        val ART_KEYS = listOf(
            MediaMetadata.METADATA_KEY_ALBUM_ART,
            MediaMetadata.METADATA_KEY_ART,
            MediaMetadata.METADATA_KEY_DISPLAY_ICON,
        )
        val ART_URI_KEYS = listOf(
            MediaMetadata.METADATA_KEY_ALBUM_ART_URI,
            MediaMetadata.METADATA_KEY_ART_URI,
            MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI,
        )
    }
}
