package com.routune.app.music

import com.routune.app.domain.model.MusicMode
import com.routune.app.domain.model.ProviderId
import com.routune.app.domain.repository.SettingsRepository
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch

/** Lyrics, and where in the song the player was at one moment. The rest follows from the clock. */
data class NowLyrics(
    val trackId: String,
    val lyrics: Lyrics,
    val positionMs: Long,
    val atElapsedMs: Long,
    val isPlaying: Boolean,
) {
    fun positionAt(elapsedMs: Long): Long = if (isPlaying) positionMs + (elapsedMs - atElapsedMs) else positionMs
}

/**
 * Finds the lyrics of the song that is playing and follows it. Both come from Android's media sessions, never from
 * Spotify's SDK, whose terms don't allow lyrics next to its content.
 *
 * It works only while someone collects [follow], so nothing is asked for while the screen is off.
 */
@Singleton
class LiveLyrics @Inject constructor(
    private val sessions: MusicSessionManager,
    private val source: LyricsSource,
    private val settings: SettingsRepository,
    private val access: MusicPermission,
) {
    private data class Wanted(val isOn: Boolean, val preferred: ProviderId?)

    /** Songs asked for since the app started, with null for those without lyrics. */
    private val known = object : LinkedHashMap<LyricsQuery, Lyrics?>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<LyricsQuery, Lyrics?>) = size > REMEMBERED_SONGS
    }

    /** Null while there is nothing to show. It says so at once, because players stay silent until music plays. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun follow(): Flow<NowLyrics?> =
        combine(settings.settings, access.granted) { chosen, granted ->
            Wanted(chosen.lyricsEnabled && chosen.musicMode == MusicMode.AUTOMATIC && granted, chosen.preferredProvider)
        }
            .distinctUntilChanged()
            .flatMapLatest { if (it.isOn) playing(it.preferred) else flowOf(null) }
            .onStart { emit(null) }
            .distinctUntilChanged()

    private fun playing(preferred: ProviderId?): Flow<NowLyrics?> = channelFlow {
        var song: TrackKey? = null
        var lyrics: Lyrics? = null
        var latest: PlaybackSnapshot? = null
        var search: Job? = null

        suspend fun report() {
            val key = song
            val found = lyrics
            val now = latest
            val position = now?.positionMs
            send(
                if (key == null || found == null || position == null) {
                    null
                } else {
                    NowLyrics(trackId(key), found, position, now.elapsedMs, now.isPlaying)
                },
            )
        }

        sessions.snapshots { preferred }.collect { snapshot ->
            val key = snapshot.key
            if (key != song) {
                search?.cancel()
                search = null
                song = key
                lyrics = null
            }
            latest = snapshot
            val duration = snapshot.durationMs
            // Without the length there is no telling whether the times belong to this recording of the song.
            if (key != null && key.artist.isNotEmpty() && duration != null && snapshot.isPlaying && search == null) {
                search = launch {
                    lyrics = find(LyricsQuery(key.title, key.artist, snapshot.album, duration)) ?: return@launch
                    report()
                }
            }
            report()
        }
    }.catch { if (it is SecurityException) emit(null) else throw it }

    private suspend fun find(query: LyricsQuery): Lyrics? {
        if (query in known) return known[query]
        // Someone skipping through a playlist isn't waiting for lyrics.
        delay(SETTLE_MS)
        repeat(TRIES) {
            when (val answer = ask(query)) {
                is LyricsAnswer.Found -> return answer.lyrics.also { known[query] = it }
                LyricsAnswer.None -> {
                    known[query] = null
                    return null
                }
                LyricsAnswer.Failed -> delay(RETRY_MS)
            }
        }
        return null
    }

    /** Lyrics are an extra. An answer nobody foresaw means no lyrics, and never a broken recording screen. */
    private suspend fun ask(query: LyricsQuery): LyricsAnswer = try {
        source.find(query)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        LyricsAnswer.None
    }

    private companion object {
        const val REMEMBERED_SONGS = 30
        const val SETTLE_MS = 1_500L
        const val RETRY_MS = 20_000L
        const val TRIES = 3
    }
}
