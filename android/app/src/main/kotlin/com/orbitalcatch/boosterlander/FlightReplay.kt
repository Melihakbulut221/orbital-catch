package com.orbitalcatch.boosterlander

import com.orbitalcatch.boosterlander.FlightData as F

/**
 * Keep the final five seconds for sharing. A separate, bounded window follows
 * the last BURN release even when touchdown is minutes later. Playback uses
 * only the view's buffer and restores it without stepping the simulator.
 */
internal class FlightReplay(private val buf: FloatArray) {
    private class Window(frameSize: Int) {
        private val frames = Array(CAPACITY) { FloatArray(frameSize) }
        private val controls = IntArray(CAPACITY)
        private var oldest = 0
        var size = 0
            private set

        fun clear() { size = 0; oldest = 0 }
        private fun slot(i: Int) = (oldest + i) % CAPACITY
        fun frame(i: Int) = frames[slot(i)]
        fun command(i: Int) = controls[slot(i)]
        fun add(value: FloatArray, input: Int) {
            if (size == CAPACITY) oldest = (oldest + 1) % CAPACITY else size++
            value.copyInto(frame(size - 1))
            controls[slot(size - 1)] = input
        }
        fun end() = frame(size - 1)[4]
    }

    private val final = Window(buf.size)
    private val burn = Window(buf.size)
    private val live = FloatArray(buf.size)
    private var lastTick = -1
    private var finished = false
    private var cursor = 0
    private var time = 0f
    private var start = 0f
    private var focus = Float.NaN
    private var remaining = 0f
    private var wasBurning = false
    private var burnOn = Float.NaN
    private var burnOff = Float.NaN
    private var previousTime = 0f
    private var previousHold = 0f

    var playing = false
        private set
    var paused = false
        private set
    var showingBurn = false
        private set
    val available get() = final.size >= 2
    val hasBurn get() = burn.size >= 2
    private val current get() = if (showingBurn) burn else final
    val passFocus get() = if (playing && !showingBurn && remaining > 0f) live else null
    val releaseFocus get() = playing && showingBurn && remaining > 0f
    private fun fraction(t: Float) = ((t - start) / (current.end() - start).coerceAtLeast(.001f)).coerceIn(0f,1f)
    val progress get() = fraction(time)
    val burnStart get() = fraction(burnOn)
    val burnEnd get() = fraction(burnOff)
    val burning get() = time >= burnOn && time < burnOff
    val turningLeft get() = current.command(cursor) and LEFT != 0
    val turningRight get() = current.command(cursor) and RIGHT != 0
    val cutting get() = current.command(cursor) and CUT != 0

    // The exported clip always uses the original final approach, never the training window.
    fun snapshot(): List<FloatArray> = List(final.size) { final.frame(it).copyOf() }

    fun clear() {
        stop()
        final.clear()
        burn.clear()
        lastTick = -1
        finished = false
        wasBurning = false
        burnOn = Float.NaN
        burnOff = Float.NaN
        previousTime = 0f
        previousHold = 0f
    }

    private fun rememberRelease(at: Float = previousTime) {
        burnOff = at
        burn.clear()
        // Pre-roll before the press, capped for a sustained burn. Reserve enough
        // room after release to see the vehicle's response without losing it.
        val from = maxOf(burnOn - 1.2f, burnOff - 3.3f)
        for (i in 0 until final.size) {
            val frame = final.frame(i)
            if (frame[4] >= from) burn.add(frame,final.command(i))
        }
    }

    fun capture(burn: Boolean = false, left: Boolean = false, right: Boolean = false, cut: Boolean = false) {
        if (playing || finished || buf[0] == 0f) return
        val tick = (buf[4] * RATE + 0.0001f).toInt()
        finished = buf[0] != FLYING
        // Lessons 04–05 stretch or assist the release. Use the recorded
        // simulated interval, even when a display frame straddles its end.
        val guided = buf[F.SCENARIO] in 10f..11f
        val held = if (guided) {
            val stage = buf[F.BRAKE_STAGE].toInt()
            stage in 2..3 || (stage == 6 && buf[F.BRAKE_HOLD] > previousHold)
        } else burn
        if (held && !wasBurning) {
            burnOn = if (guided) buf[4] - buf[F.BRAKE_HOLD] else previousTime
            burnOff = Float.NaN
            this.burn.clear()
        }
        if (wasBurning && !held) {
            val end = if (guided) burnOn + buf[F.BRAKE_HOLD] else previousTime
            rememberRelease(end)
        }
        previousTime = buf[4]
        previousHold = buf[F.BRAKE_HOLD]
        wasBurning = held
        if (!finished && tick == lastTick) return
        lastTick = tick
        val input = (if (left) LEFT else 0) or (if (right) RIGHT else 0) or (if (cut) CUT else 0)
        final.add(buf,input)
        if (finished && held) rememberRelease()
        else if (buf[4] <= burnOff + 1.45f) this.burn.add(buf,input)
    }

    fun begin() {
        if (!available || playing) return
        buf.copyInto(live)
        playing = true
        selectFinal()
    }

    fun selectBurn() { if (playing && hasBurn) select(true) }
    fun selectFinal() { if (playing) select(false) }
    fun togglePause() { if (playing) paused = !paused }

    private fun select(savedBurn: Boolean) {
        showingBurn = savedBurn
        paused = false
        cursor = 0
        start = maxOf(current.frame(0)[4], current.end() - SECONDS)
        time = start
        remaining = 0f
        val last = current.frame(current.size - 1)
        val moment = if (savedBurn) burnOff else last[4] - (last[F.TIME] - last[F.PASS_TIME])
        focus = if ((savedBurn || live.missedPass) && moment >= start && moment < last[4]) moment else Float.NaN
        display()
    }

    fun advance(rawDt: Float) {
        if (!playing || paused) return
        var dt=rawDt.coerceAtLeast(0f)
        if(remaining>0f) {
            val used=minOf(remaining,dt)
            remaining-=used
            dt-=used
        }
        if(!focus.isNaN() && time+dt*.5f>=focus) {
            dt-=(focus-time)*2f
            time=focus
            focus=Float.NaN
            val duration=if(showingBurn) .85f else 1.4f
            remaining=(duration-dt).coerceAtLeast(0f)
            dt=(dt-duration).coerceAtLeast(0f)
        }
        time += dt * 0.5f
        if (time >= current.end()) stop() else display()
    }

    private fun display() {
        while (cursor < current.size - 2 && current.frame(cursor + 1)[4] <= time) cursor++
        interpolate(current.frame(cursor), current.frame(cursor + 1), time, buf)
    }

    fun stop() {
        if (!playing) return
        live.copyInto(buf)
        playing = false
        paused = false
        showingBurn = false
        remaining = 0f
    }

    companion object {
        fun interpolate(a: FloatArray, b: FloatArray, time: Float, buf: FloatArray) {
            a.copyInto(buf)
            // Particle identities and engine states are discrete. Interpolate only
            // continuous poses and telemetry to keep a slow flyby smooth at 60+ Hz.
            val mix = ((time - a[4]) / (b[4] - a[4]).coerceAtLeast(0.00001f)).coerceIn(0f, 1f)
            for (i in CONTINUOUS) buf[i] = a[i] + (b[i] - a[i]) * mix
            buf[0] = FLYING
            buf[54] = 0f // never replay one-shot sound events
        }

        private const val LEFT = 1
        private const val RIGHT = 2
        private const val CUT = 4
        private const val FLYING = 1f
        const val RATE = 30
        const val SECONDS = 5
        private const val CAPACITY = RATE * SECONDS + 2 // bracketing sample and contact frame
        private val CONTINUOUS = intArrayOf(
            4, 5, 8, 9, 10, 11, 12, 13, 14, 15, 16, 20, 21, 24, 25, 26, 27, 28,
            30, 31, 32, 33, 40, 41, 42, 45, 46, 47, 48, 49,
            F.TARGET_X, F.TARGET_Y, F.SPIN, F.TIME
        )
    }
}
