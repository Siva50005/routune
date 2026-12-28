package com.routune.app.music

import android.graphics.Bitmap
import com.routune.app.domain.model.ProviderId
import com.routune.app.domain.model.Track
import java.util.Locale
import java.util.UUID

/** Everything one player reported at one moment. Any part of the metadata can be missing. */
data class PlaybackSnapshot(
    val provider: ProviderId,
    val title: String?,
    val artist: String?,
    val album: String? = null,
    val mediaId: String? = null,
    val durationMs: Long? = null,
    val positionMs: Long? = null,
    val isPlaying: Boolean,
    val isAdvert: Boolean = false,
    val artwork: Bitmap? = null,
    val elapsedMs: Long,
) {
    val key: TrackKey? = title?.trim()?.takeIf { it.isNotEmpty() && !isAdvert }
        ?.let { TrackKey(provider, it, artist?.trim().orEmpty()) }
}

/** What makes two reports the same song. Media ids are left out: some players change them between reports. */
data class TrackKey(val provider: ProviderId, val title: String, val artist: String)

/** The same song always gets the same id, so it is stored once however often it plays. */
fun trackId(key: TrackKey): String {
    val identity = listOf(key.provider.name, key.title.lowercase(Locale.ROOT), key.artist.lowercase(Locale.ROOT))
    return UUID.nameUUIDFromBytes(identity.joinToString("\u0000").toByteArray()).toString()
}

fun PlaybackSnapshot.toTrack(key: TrackKey) = Track(
    id = trackId(key),
    provider = provider,
    title = key.title,
    artist = key.artist.ifEmpty { null },
    album = album,
    durationMs = durationMs,
    externalId = mediaId,
    artworkFile = null,
)
