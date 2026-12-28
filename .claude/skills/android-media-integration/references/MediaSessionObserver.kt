package com.routune.reference.media

import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

enum class Provider(val packageName: String) {
    SPOTIFY("com.spotify.music"),
    YOUTUBE_MUSIC("com.google.android.apps.youtube.music"),
    ;

    companion object {
        fun of(packageName: String): Provider? = entries.firstOrNull { it.packageName == packageName }
    }
}

/**
 * Exists only because an enabled notification listener may call getActiveSessions().
 * It overrides no notification callback: Routune never reads notifications.
 */
class SessionAccessService : NotificationListenerService() {
    override fun onListenerDisconnected() {
        requestRebind(ComponentName(this, SessionAccessService::class.java))
    }
}

fun hasSessionAccess(context: Context): Boolean =
    NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)

/**
 * Emits a snapshot whenever a supported player changes. Closes with SecurityException when the
 * user has not enabled notification access, or revokes it before collection starts.
 */
fun playbackSnapshots(context: Context): Flow<PlaybackSnapshot> = callbackFlow {
    val manager = context.getSystemService(MediaSessionManager::class.java)
    val listener = ComponentName(context, SessionAccessService::class.java)
    val handler = Handler(Looper.getMainLooper())
    val attached = mutableMapOf<android.media.session.MediaSession.Token, Pair<MediaController, MediaController.Callback>>()

    fun sync(controllers: List<MediaController>) {
        val supported = controllers.filter { Provider.of(it.packageName) != null }
        val live = supported.map { it.sessionToken }.toSet()
        // Always unregister what is gone, or each session change leaks a callback.
        attached.keys.filter { it !in live }.forEach { token ->
            attached.remove(token)?.let { (controller, callback) -> controller.unregisterCallback(callback) }
        }
        supported.filter { it.sessionToken !in attached }.forEach { controller ->
            val callback = object : MediaController.Callback() {
                override fun onMetadataChanged(metadata: MediaMetadata?) {
                    trySend(controller.snapshot())
                }

                override fun onPlaybackStateChanged(state: PlaybackState?) {
                    trySend(controller.snapshot())
                }

                override fun onSessionDestroyed() {
                    attached.remove(controller.sessionToken)
                    trySend(controller.snapshot().copy(isPlaying = false))
                }
            }
            controller.registerCallback(callback, handler)
            attached[controller.sessionToken] = controller to callback
            trySend(controller.snapshot())
        }
    }

    val sessionsChanged = MediaSessionManager.OnActiveSessionsChangedListener { sync(it.orEmpty()) }
    try {
        manager.addOnActiveSessionsChangedListener(sessionsChanged, listener, handler)
        val initial = manager.getActiveSessions(listener)
        handler.post { sync(initial) }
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
}

fun MediaController.snapshot(nowMs: Long = SystemClock.elapsedRealtime()): PlaybackSnapshot {
    val m = metadata
    val s = playbackState
    return PlaybackSnapshot(
        packageName = packageName,
        title = m?.text(MediaMetadata.METADATA_KEY_TITLE) ?: m?.text(MediaMetadata.METADATA_KEY_DISPLAY_TITLE),
        artist = m?.text(MediaMetadata.METADATA_KEY_ARTIST) ?: m?.text(MediaMetadata.METADATA_KEY_ALBUM_ARTIST),
        album = m?.text(MediaMetadata.METADATA_KEY_ALBUM),
        durationMs = m?.getLong(MediaMetadata.METADATA_KEY_DURATION)?.takeIf { it > 0 },
        isPlaying = s?.state == PlaybackState.STATE_PLAYING,
        positionMs = s?.estimatedPosition(nowMs),
        elapsedRealtimeMs = nowMs,
    )
}

/** PlaybackState.position is the position at lastPositionUpdateTime, not now. */
fun PlaybackState.estimatedPosition(nowMs: Long): Long? {
    if (position == PlaybackState.PLAYBACK_POSITION_UNKNOWN) return null
    if (state != PlaybackState.STATE_PLAYING || lastPositionUpdateTime == 0L) return position
    return position + ((nowMs - lastPositionUpdateTime) * playbackSpeed).toLong()
}

private fun MediaMetadata.text(key: String): String? = getText(key)?.toString()?.takeIf { it.isNotBlank() }
