package com.routune.app.data.artwork

import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import com.routune.app.di.IoDispatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.max
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

/** Album covers in app-private storage, named by their content so the same cover is stored once. */
@Singleton
class ArtworkStore @Inject constructor(
    @ApplicationContext context: Context,
    @param:IoDispatcher private val io: CoroutineDispatcher,
) {
    private val folder = File(context.filesDir, "artwork")

    fun file(name: String): File = File(folder, name)

    /** Returns the file name, or null when the phone has no room for it. A missing cover is never fatal. */
    suspend fun save(bitmap: Bitmap): String? = withContext(io) {
        try {
            folder.mkdirs()
            val temporary = File.createTempFile("cover", ".tmp", folder)
            temporary.outputStream().use { out -> scaled(bitmap).compress(webp, QUALITY, out) }
            val hash = MessageDigest.getInstance("SHA-256").digest(temporary.readBytes())
            val name = hash.take(HASH_BYTES).joinToString("") { "%02x".format(it) } + ".webp"
            // Renaming last means a crash can't leave half an image under a real name.
            if (temporary.renameTo(file(name))) name else null
        } catch (e: IOException) {
            null
        }
    }

    suspend fun deleteAllExcept(names: Set<String>) = withContext(io) {
        folder.listFiles().orEmpty().filter { it.name !in names }.forEach { it.delete() }
    }

    suspend fun sizeBytes(): Long = withContext(io) { folder.listFiles().orEmpty().sumOf { it.length() } }

    private fun scaled(source: Bitmap): Bitmap {
        // Covers may arrive as hardware bitmaps, which can't be compressed directly on every version.
        val readable = if (source.config == Bitmap.Config.HARDWARE) {
            source.copy(Bitmap.Config.ARGB_8888, false) ?: source
        } else {
            source
        }
        val longest = max(readable.width, readable.height)
        if (longest <= MAX_SIDE_PX) return readable
        val scale = MAX_SIDE_PX.toFloat() / longest
        return Bitmap.createScaledBitmap(
            readable,
            (readable.width * scale).toInt().coerceAtLeast(1),
            (readable.height * scale).toInt().coerceAtLeast(1),
            true,
        )
    }

    private companion object {
        const val MAX_SIDE_PX = 512
        const val QUALITY = 88
        const val HASH_BYTES = 16

        @Suppress("DEPRECATION") // WEBP_LOSSY only exists from Android 11.
        val webp = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Bitmap.CompressFormat.WEBP_LOSSY
        } else {
            Bitmap.CompressFormat.WEBP
        }
    }
}
