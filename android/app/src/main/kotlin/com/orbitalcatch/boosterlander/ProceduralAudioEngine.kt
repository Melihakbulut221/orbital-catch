package com.orbitalcatch.boosterlander

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.tanh

class ProceduralAudioEngine {
    private val running = AtomicBoolean(false)
    val muted = AtomicBoolean(false)

    @Volatile private var engineIntensity = 0f
    @Volatile private var engineBass = 0.5f
    @Volatile private var rcsIntensity = 0f

    private val explosionSeq = AtomicInteger(0)
    private val catchSeq = AtomicInteger(0)
    private val touchdownSeq = AtomicInteger(0)
    private val ignitionSeq = AtomicInteger(0)

    private var thread: Thread? = null

    fun start() {
        if (running.getAndSet(true)) return
        thread = Thread({ runAudioLoop() }, "OrbitalCatchAudio").apply {
            priority = Thread.MAX_PRIORITY
            start()
        }
    }

    fun stop() {
        running.set(false)
        thread?.join(250)
        thread = null
    }

    fun toggleMute(): Boolean {
        val next = !muted.get()
        muted.set(next)
        return next
    }

    fun update(eng: Float, bass: Float, rcs: Float, oneShotBits: Int) {
        engineIntensity = eng
        engineBass = bass
        rcsIntensity = rcs
        if ((oneShotBits and 1) != 0) explosionSeq.incrementAndGet()
        if ((oneShotBits and 2) != 0) catchSeq.incrementAndGet()
        if ((oneShotBits and 4) != 0) touchdownSeq.incrementAndGet()
        if ((oneShotBits and 8) != 0) ignitionSeq.incrementAndGet()
    }

    private fun runAudioLoop() {
        val sampleRate = 22050
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(1024)

        val track = try {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(minBuf * 2)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        } catch (_: Throwable) {
            return
        }

        val chunk = ShortArray(512)
        var rng = 0x13579BDF
        var brownLP = 0f
        var engLP = 0f
        var prevW = 0f
        var rumblePhase = 0f
        var expEnv = 0f
        var catchEnv = 0f
        var catchPhase = 0f
        var tdEnv = 0f
        var igEnv = 0f

        // Returning from the menu must not replay a previous landing or explosion.
        var seenExp = explosionSeq.get()
        var seenCatch = catchSeq.get()
        var seenTd = touchdownSeq.get()
        var seenIg = ignitionSeq.get()

        try {
            track.play()
            while (running.get()) {
                if (muted.get()) {
                    seenExp = explosionSeq.get()
                    seenCatch = catchSeq.get()
                    seenTd = touchdownSeq.get()
                    seenIg = ignitionSeq.get()
                    expEnv = 0f; catchEnv = 0f; tdEnv = 0f; igEnv = 0f
                    try { Thread.sleep(32) } catch (_: InterruptedException) {}
                    continue
                }

                val eSeq = explosionSeq.get()
                if (eSeq != seenExp) { seenExp = eSeq; expEnv = 1f }
                val cSeq = catchSeq.get()
                if (cSeq != seenCatch) { seenCatch = cSeq; catchEnv = 1f; catchPhase = 0f }
                val tSeq = touchdownSeq.get()
                if (tSeq != seenTd) { seenTd = tSeq; tdEnv = 1f }
                val iSeq = ignitionSeq.get()
                if (iSeq != seenIg) { seenIg = iSeq; igEnv = 1f }

                val eng = engineIntensity
                val bass = engineBass
                val rcs = rcsIntensity

                for (i in chunk.indices) {
                    rng = rng * 1664525 + 1013904223
                    val white = ((rng ushr 8).toFloat() / 8388608f) - 1f
                    brownLP += (white - brownLP) * 0.055f
                    engLP += (white - engLP) * 0.22f
                    val hp = white - prevW
                    prevW = white

                    var sample = 0f
                    if (eng > 0.005f) {
                        rumblePhase += (2.0 * PI * (44.0 + 24.0 * eng) / sampleRate).toFloat()
                        if (rumblePhase > 6.283185f) rumblePhase -= 6.283185f
                        val sub = sin(rumblePhase) * 0.25f * bass
                        val crackle = if (abs(white) > 0.96f) white * 0.6f * bass else 0f
                        sample += (brownLP * 2.0f + engLP * 0.7f + sub + crackle) * eng * 0.58f
                    }
                    if (rcs > 0.05f) {
                        sample += hp * rcs * 0.11f
                    }
                    if (igEnv > 0.003f) {
                        sample += (brownLP * 2.2f + white * 0.35f) * igEnv * 0.42f
                        igEnv *= 0.9986f
                    }
                    if (catchEnv > 0.003f) {
                        catchPhase += (2.0 * PI / sampleRate).toFloat()
                        val clank = sin(catchPhase * 210f) * 0.45f +
                            sin(catchPhase * 540f) * 0.35f +
                            sin(catchPhase * 890f) * 0.20f
                        sample += (clank + brownLP * 1.4f) * catchEnv * 0.55f
                        catchEnv *= 0.9996f
                    }
                    if (tdEnv > 0.003f) {
                        sample += brownLP * 2.5f * tdEnv * 0.52f
                        tdEnv *= 0.9991f
                    }
                    if (expEnv > 0.003f) {
                        sample += (brownLP * 3.6f + engLP * 1.1f) * expEnv * 0.82f
                        expEnv *= 0.99984f
                    }

                    chunk[i] = (tanh(sample * 1.15f) * 26000f).toInt().toShort()
                }
                track.write(chunk, 0, chunk.size)
            }
        } catch (_: Throwable) {
        } finally {
            try {
                track.stop()
                track.release()
            } catch (_: Throwable) {
            }
        }
    }
}
