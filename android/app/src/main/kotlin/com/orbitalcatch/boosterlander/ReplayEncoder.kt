package com.orbitalcatch.boosterlander

import android.graphics.Bitmap
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.opengl.EGL14.*
import android.opengl.EGLExt
import android.opengl.GLES20.*
import android.opengl.GLUtils
import android.os.SystemClock
import android.view.Surface
import java.io.Closeable
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Offline encoding. Presentation timestamps follow simulation time, independent of device load. */
internal object ReplayEncoder {
    fun encode(file: File, count: Int, frame: (Int) -> Bitmap) {
        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        try {
            val caps = codec.codecInfo.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC).videoCapabilities
            val width = if (caps?.isSizeSupported(720, 1280) != false) 720 else 576
            val height = width * 16 / 9
            val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_FRAME_RATE, FlightReplay.RATE)
                setInteger(MediaFormat.KEY_BIT_RATE, 4_500_000)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            }
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            val surface = codec.createInputSurface()
            try {
                codec.start()
                val muxer = MediaMuxer(file.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                try {
                    val output = Output(codec, muxer)
                    TextureSurface().use { target ->
                        target.setup(surface, width, height)
                        repeat(count) { index ->
                            output.drain(false)
                            target.post(frame(index), index * 1_000_000_000L / FlightReplay.RATE)
                        }
                        codec.signalEndOfInputStream()
                        output.drain(true)
                    }
                    muxer.stop()
                } finally {
                    muxer.release()
                }
            } finally {
                surface.release()
            }
        } finally {
            codec.release()
        }
    }

    private class Output(private val codec: MediaCodec, private val muxer: MediaMuxer) {
        private var track = -1
        private val info = MediaCodec.BufferInfo()

        fun drain(end: Boolean) {
            val deadline = SystemClock.elapsedRealtime() + 10_000
            while (true) {
                if (Thread.currentThread().isInterrupted) throw InterruptedException()
                check(SystemClock.elapsedRealtime() < deadline) { "Encoder timed out" }
                val index = codec.dequeueOutputBuffer(info, if (end) 10_000L else 0L)
                when {
                    index == MediaCodec.INFO_TRY_AGAIN_LATER -> if (!end) return
                    index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        track = muxer.addTrack(codec.outputFormat)
                        muxer.start()
                    }
                    index >= 0 -> {
                        try {
                            if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                                val data = checkNotNull(codec.getOutputBuffer(index))
                                data.position(info.offset)
                                data.limit(info.offset + info.size)
                                muxer.writeSampleData(track, data, info)
                            }
                        } finally {
                            codec.releaseOutputBuffer(index, false)
                        }
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
                    }
                }
            }
        }
    }

    // Upload one reusable software canvas to an encoder surface. This avoids vendor-
    // dependent YUV layouts and lets us timestamp frames, unlike Surface.lockCanvas.
    // The EGL_ANDROID_recordable token is also valid on API 24–25, before its Java constant.
    private const val RECORDABLE_ANDROID = 0x3142

    private class TextureSurface : Closeable {
        private val display = eglGetDisplay(EGL_DEFAULT_DISPLAY)
        private var context = EGL_NO_CONTEXT
        private var window = EGL_NO_SURFACE
        private val vertices = ByteBuffer.allocateDirect(8 * 4).order(ByteOrder.nativeOrder())
            .asFloatBuffer().apply { put(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)); rewind() }

        fun setup(surface: Surface, width: Int, height: Int) {
            val version = IntArray(2)
            check(eglInitialize(display, version, 0, version, 1))
            val configAttrs = intArrayOf(
                EGL_RED_SIZE, 8, EGL_GREEN_SIZE, 8, EGL_BLUE_SIZE, 8,
                EGL_RENDERABLE_TYPE, EGL_OPENGL_ES2_BIT, EGL_SURFACE_TYPE, EGL_WINDOW_BIT,
                RECORDABLE_ANDROID, 1, EGL_NONE
            )
            val configs = arrayOfNulls<android.opengl.EGLConfig>(1)
            check(eglChooseConfig(display, configAttrs, 0, configs, 0, 1, IntArray(1), 0))
            val config = checkNotNull(configs[0])
            context = eglCreateContext(display, config, EGL_NO_CONTEXT,
                intArrayOf(EGL_CONTEXT_CLIENT_VERSION, 2, EGL_NONE), 0)
            check(context != EGL_NO_CONTEXT)
            window = eglCreateWindowSurface(display, config, surface, intArrayOf(EGL_NONE), 0)
            check(window != EGL_NO_SURFACE && eglMakeCurrent(display, window, window, context))
            val program = glCreateProgram()
            fun attach(type: Int, code: String) {
                val shader = glCreateShader(type)
                glShaderSource(shader, code)
                glCompileShader(shader)
                glAttachShader(program, shader)
                glDeleteShader(shader)
            }
            attach(GL_VERTEX_SHADER, """
                attribute vec2 p;
                varying mediump vec2 uv;
                void main(){ gl_Position=vec4(p,0.,1.); uv=p*vec2(.5,-.5)+.5; }
            """)
            attach(GL_FRAGMENT_SHADER, """
                precision mediump float;
                varying mediump vec2 uv;
                uniform sampler2D frame;
                void main(){ gl_FragColor=texture2D(frame,uv); }
            """)
            glBindAttribLocation(program, 0, "p")
            glLinkProgram(program)
            val linked = IntArray(1)
            glGetProgramiv(program, GL_LINK_STATUS, linked, 0)
            check(linked[0] == GL_TRUE) { glGetProgramInfoLog(program) }
            glUseProgram(program)
            glViewport(0, 0, width, height)
            glVertexAttribPointer(0, 2, GL_FLOAT, false, 0, vertices)
            glEnableVertexAttribArray(0)
            val texture = IntArray(1)
            glGenTextures(1, texture, 0)
            glBindTexture(GL_TEXTURE_2D, texture[0])
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR)
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR)
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE)
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE)
        }

        fun post(bitmap: Bitmap, nanos: Long) {
            if (nanos == 0L) GLUtils.texImage2D(GL_TEXTURE_2D, 0, bitmap, 0)
            else GLUtils.texSubImage2D(GL_TEXTURE_2D, 0, 0, 0, bitmap)
            glDrawArrays(GL_TRIANGLE_STRIP, 0, 4)
            check(glGetError() == GL_NO_ERROR)
            check(EGLExt.eglPresentationTimeANDROID(display, window, nanos))
            check(eglSwapBuffers(display, window))
        }

        override fun close() {
            // The private context owns the program, shaders and texture.
            eglMakeCurrent(display, EGL_NO_SURFACE, EGL_NO_SURFACE, EGL_NO_CONTEXT)
            if (window != EGL_NO_SURFACE) eglDestroySurface(display, window)
            if (context != EGL_NO_CONTEXT) eglDestroyContext(display, context)
            eglReleaseThread()
            eglTerminate(display)
        }
    }
}
