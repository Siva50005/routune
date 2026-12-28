package com.routune.app.domain.usecase

import com.routune.app.domain.TimeSource
import com.routune.app.domain.model.PlaySource
import com.routune.app.domain.model.PlaybackEvent
import com.routune.app.domain.model.ProviderId
import com.routune.app.domain.model.Track
import com.routune.app.domain.repository.RecordingRepository
import java.util.UUID
import javax.inject.Inject

/** For a song that wasn't detected. It gets the current time and place, and no listening time, because none was seen. */
class AddManualSong @Inject constructor(
    private val recording: RecordingRepository,
    private val placeSongs: PlaceSongs,
    private val time: TimeSource,
) {
    suspend operator fun invoke(journeyId: String, title: String, artist: String) {
        val cleanTitle = title.trim()
        require(cleanTitle.isNotEmpty()) { "A song needs a title" }
        val cleanArtist = artist.trim().ifEmpty { null }
        val identity = "MANUAL\u0000${cleanTitle.lowercase()}\u0000${cleanArtist.orEmpty().lowercase()}"
        val track = Track(
            id = UUID.nameUUIDFromBytes(identity.toByteArray()).toString(),
            provider = ProviderId.MANUAL,
            title = cleanTitle,
            artist = cleanArtist,
            album = null,
            durationMs = null,
            externalId = null,
            artworkFile = null,
        )
        val now = time.wallMs()
        recording.saveTrack(track)
        recording.startPlay(
            PlaybackEvent(
                id = UUID.randomUUID().toString(),
                journeyId = journeyId,
                track = track,
                startedAtMs = now,
                endedAtMs = now,
                listenedMs = 0,
                startPositionMs = null,
                isPlaying = false,
                location = null,
                source = PlaySource.MANUAL,
            ),
        )
        placeSongs(journeyId)
    }
}
