package com.routune.app.data.video

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.core.graphics.createBitmap
import com.routune.app.data.artwork.ArtworkStore
import com.routune.app.data.export.SHARE_HEIGHT
import com.routune.app.data.export.SHARE_WIDTH
import com.routune.app.data.export.ShareCardMaker
import com.routune.app.data.export.ShareOptions
import com.routune.app.di.IoDispatcher
import com.routune.app.domain.model.JourneyDetails
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Makes the replay as an upright video. It is made on the phone, it has no sound, and nothing leaves the phone until
 * the user shares it. Only the streets behind the route come from the internet, as they do on the map in the app.
 */
class JourneyVideoMaker @Inject constructor(
    @ApplicationContext private val context: Context,
    private val artwork: ArtworkStore,
    private val streets: MapPicture,
    @param:IoDispatcher private val io: CoroutineDispatcher,
) {
    /** Null when the phone can't make it. [onProgress] goes from 0 to 1. */
    suspend fun create(details: JourneyDetails, options: ShareOptions, onProgress: (Float) -> Unit): File? = withContext(io) {
        val scenes = VideoScenes(context, artwork, details, options)
        val ground = scenes.ground(scenes.frame?.let { streets.take(it) })
        val folder = ShareCardMaker.sharedFolder(context).apply { mkdirs() }
        val file = File(folder, "routune-journey.mp4")
        var done = false
        try {
            // Nearly every phone can encode full HD. The few that can't get a smaller video.
            done = SIZES.any { (width, height) -> encode(scenes, ground, file, width, height, onProgress) }
        } finally {
            // Also when the user leaves half-way.
            if (!done) file.delete()
        }
        file.takeIf { done }
    }

    private suspend fun encode(
        scenes: VideoScenes, ground: Bitmap, file: File, width: Int, height: Int, onProgress: (Float) -> Unit,
    ): Boolean = withContext(io) {
        try {
            FrameEncoder(file, width, height, FPS).use { encoder ->
                val frame = createBitmap(width, height)
                val canvas = Canvas(frame)
                canvas.scale(width / SHARE_WIDTH.toFloat(), height / SHARE_HEIGHT.toFloat())
                val count = scenes.lengthMs * FPS / 1000
                for (i in 0 until count) {
                    ensureActive()
                    scenes.draw(canvas, i * 1000 / FPS, ground)
                    encoder.add(frame)
                    onProgress((i + 1f) / count)
                }
                encoder.finish()
            }
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            false
        } catch (e: IllegalStateException) {
            // What an encoder answers when it can't handle this size, or gives up half-way.
            false
        } catch (e: IllegalArgumentException) {
            false
        }
    }

    /** Puts a copy among the phone's own videos. Needs no permission. Null when there is no room. */
    suspend fun save(file: File): Uri? = withContext(io) {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, "routune-journey.mp4")
            put(MediaStore.Video.Media.MIME_TYPE, VIDEO_TYPE)
            put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/Routune")
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values)
            ?: return@withContext null
        try {
            val output = resolver.openOutputStream(uri) ?: throw IOException("No file to write to")
            output.use { target -> file.inputStream().use { it.copyTo(target) } }
            resolver.update(uri, ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }, null, null)
            uri
        } catch (e: IOException) {
            resolver.delete(uri, null, null)
            null
        }
    }

    companion object {
        const val VIDEO_TYPE = "video/mp4"
        private const val FPS = 30
        private val SIZES = listOf(SHARE_WIDTH to SHARE_HEIGHT, 720 to 1_280)
    }
}
