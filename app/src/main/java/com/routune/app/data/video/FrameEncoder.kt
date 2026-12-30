package com.routune.app.data.video

import android.graphics.Bitmap
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLExt
import android.opengl.GLES20
import android.opengl.GLUtils
import android.view.Surface
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Turns pictures into an H.264 video file, with the phone's own encoder. There is no sound track at all.
 *
 * Everything has to happen on one thread, because OpenGL belongs to the thread that started it.
 *
 * @throws IOException or IllegalStateException when the phone's encoder can't do it.
 */
internal class FrameEncoder(file: File, private val width: Int, private val height: Int, private val fps: Int) : Closeable {
    private val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
    private var muxer: MediaMuxer? = null
    private var surface: Surface? = null
    private var painter: GlPainter? = null
    private var track = -1
    private var frames = 0
    private val info = MediaCodec.BufferInfo()

    init {
        try {
            val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                // About 9 Mbit/s in full HD: thin lines and small text on a map need more than a film does.
                setInteger(MediaFormat.KEY_BIT_RATE, (width * height * fps * 0.15).toInt())
                setInteger(MediaFormat.KEY_FRAME_RATE, fps)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
                setInteger(MediaFormat.KEY_COLOR_STANDARD, MediaFormat.COLOR_STANDARD_BT709)
                setInteger(MediaFormat.KEY_COLOR_RANGE, MediaFormat.COLOR_RANGE_LIMITED)
                setInteger(MediaFormat.KEY_COLOR_TRANSFER, MediaFormat.COLOR_TRANSFER_SDR_VIDEO)
            }
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            val input = codec.createInputSurface().also { surface = it }
            painter = GlPainter(input, width, height)
            codec.start()
            muxer = MediaMuxer(file.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        } catch (e: Exception) {
            close()
            throw e
        }
    }

    fun add(frame: Bitmap) {
        // Empties the encoder first. A full one would never take the next picture.
        drain(untilEnd = false)
        checkNotNull(painter).draw(frame, frames * 1_000_000_000L / fps)
        frames++
    }

    /** Writes what is left. The file is complete only after this. */
    fun finish() {
        codec.signalEndOfInputStream()
        drain(untilEnd = true)
        checkNotNull(muxer).stop()
    }

    private fun drain(untilEnd: Boolean) {
        val muxer = checkNotNull(muxer)
        var waits = 0
        while (true) {
            val index = codec.dequeueOutputBuffer(info, if (untilEnd) WAIT_US else 0)
            when {
                index == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (!untilEnd) return
                    if (++waits > MAX_WAITS) throw IOException("The encoder stopped answering")
                }

                index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    track = muxer.addTrack(codec.outputFormat)
                    muxer.start()
                }

                index >= 0 -> {
                    waits = 0
                    val isSetup = info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0
                    val data = codec.getOutputBuffer(index)
                    // The set-up data already went to the file with the format.
                    if (!isSetup && info.size > 0 && data != null) muxer.writeSampleData(track, data, info)
                    codec.releaseOutputBuffer(index, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
                }
            }
        }
    }

    override fun close() {
        painter?.release()
        surface?.release()
        codec.release()
        try {
            muxer?.release()
        } catch (e: IllegalStateException) {
            // Stopped half-way, so there is no valid file. The caller deletes it.
        }
    }

    private companion object {
        const val WAIT_US = 10_000L
        const val MAX_WAITS = 1_000
    }
}

/** Puts a bitmap on the encoder's surface, with the exact time it should be shown at. */
private class GlPainter(surface: Surface, width: Int, height: Int) {
    private val display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
    private var context = EGL14.EGL_NO_CONTEXT
    private var target = EGL14.EGL_NO_SURFACE
    private var hasTexture = false

    init {
        val version = IntArray(2)
        check(EGL14.eglInitialize(display, version, 0, version, 1)) { "No EGL" }
        val configs = arrayOfNulls<EGLConfig>(1)
        val count = IntArray(1)
        val wanted = intArrayOf(
            EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT, EGLExt.EGL_RECORDABLE_ANDROID, 1, EGL14.EGL_NONE,
        )
        check(EGL14.eglChooseConfig(display, wanted, 0, configs, 0, 1, count, 0) && count[0] > 0) { "No EGL set-up" }
        context = EGL14.eglCreateContext(
            display, configs[0], EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0,
        )
        target = EGL14.eglCreateWindowSurface(display, configs[0], surface, intArrayOf(EGL14.EGL_NONE), 0)
        check(EGL14.eglMakeCurrent(display, target, target, context)) { "No EGL surface" }

        val program = GLES20.glCreateProgram()
        listOf(GLES20.GL_VERTEX_SHADER to VERTEX, GLES20.GL_FRAGMENT_SHADER to FRAGMENT).forEach { (type, source) ->
            val shader = GLES20.glCreateShader(type)
            GLES20.glShaderSource(shader, source)
            GLES20.glCompileShader(shader)
            GLES20.glAttachShader(program, shader)
        }
        GLES20.glLinkProgram(program)
        val linked = IntArray(1)
        GLES20.glGetProgramiv(program, GLES20.GL_LINK_STATUS, linked, 0)
        check(linked[0] == GLES20.GL_TRUE) { "Shaders don't work here" }
        GLES20.glUseProgram(program)
        GLES20.glViewport(0, 0, width, height)

        val corners = ByteBuffer.allocateDirect(CORNERS.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        corners.put(CORNERS).position(0)
        // OpenGL keeps its own copy. It would only borrow the memory otherwise, and that is freed during a long video.
        val buffer = IntArray(1)
        GLES20.glGenBuffers(1, buffer, 0)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, buffer[0])
        GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, CORNERS.size * 4, corners, GLES20.GL_STATIC_DRAW)
        val at = GLES20.glGetAttribLocation(program, "at")
        GLES20.glEnableVertexAttribArray(at)
        GLES20.glVertexAttribPointer(at, 2, GLES20.GL_FLOAT, false, 0, 0)

        val texture = IntArray(1)
        GLES20.glGenTextures(1, texture, 0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texture[0])
        listOf(GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_TEXTURE_MAG_FILTER).forEach {
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, it, GLES20.GL_LINEAR)
        }
        // Without these, sizes that aren't a power of two stay black on some phones.
        listOf(GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_TEXTURE_WRAP_T).forEach {
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, it, GLES20.GL_CLAMP_TO_EDGE)
        }
    }

    fun draw(frame: Bitmap, timeNs: Long) {
        if (hasTexture) {
            GLUtils.texSubImage2D(GLES20.GL_TEXTURE_2D, 0, 0, 0, frame)
        } else {
            GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, frame, 0)
            hasTexture = true
        }
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        EGLExt.eglPresentationTimeANDROID(display, target, timeNs)
        check(EGL14.eglSwapBuffers(display, target)) { "The encoder took no picture" }
    }

    fun release() {
        EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
        EGL14.eglDestroySurface(display, target)
        EGL14.eglDestroyContext(display, context)
        // The display itself is shared with the rest of the app, which is still drawing.
        EGL14.eglReleaseThread()
    }

    private companion object {
        val CORNERS = floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)

        // A bitmap begins at the top and OpenGL at the bottom, so the picture is turned over here.
        const val VERTEX =
            "attribute vec2 at; varying vec2 uv; void main() { gl_Position = vec4(at, 0.0, 1.0); " +
                "uv = vec2(at.x * 0.5 + 0.5, 0.5 - at.y * 0.5); }"
        const val FRAGMENT =
            "precision mediump float; varying vec2 uv; uniform sampler2D picture; " +
                "void main() { gl_FragColor = vec4(texture2D(picture, uv).rgb, 1.0); }"
    }
}
