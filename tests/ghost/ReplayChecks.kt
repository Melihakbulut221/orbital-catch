package com.orbitalcatch.boosterlander

import com.orbitalcatch.boosterlander.FlightData as F

private fun checkFrames() {
    val b = FloatArray(F.HEADER + 9)
    val replay = FlightReplay(b)
    replay.capture()
    check(!replay.available && replay.snapshot().isEmpty())
    b[0] = 1f
    replay.capture()
    replay.begin()
    check(!replay.available && !replay.playing)
    b[4] = 0.002f
    replay.capture()
    check(replay.snapshot().size == 1)
    for (i in 1..360) {
        b[4] = i.toFloat() / FlightReplay.RATE
        b[11] = 2f * b[4]
        b[F.TIME] = b[4]
        b[54] = 8f
        replay.capture()
    }
    // Preserve the exact contact even if the preceding frame is in the same sample tick.
    b[0] = 2f
    b[4] = 12.008f
    b[F.TIME] = b[4]
    b[54] = 2f
    replay.capture()
    b[4] += 4f
    b[11] = -1234f
    replay.capture()
    val live = b.copyOf()
    val exported = replay.snapshot()
    check(exported.size == FlightReplay.RATE * FlightReplay.SECONDS + 2)
    check(exported.zipWithNext().all { (a, b) -> a[4] < b[4] })
    check(exported.last()[0] == 2f && exported.last()[4] == 12.008f)
    check(exported.last()[54] == 2f)
    replay.begin()
    check(replay.playing && b[0] == 1f && b[54] == 0f)
    near(b[4], 7.008f)
    replay.advance(-1f)
    near(b[4], 7.008f)
    replay.advance(0.5f)
    near(b[F.TIME], 7.258f)
    near(b[11], 2f * b[4])
    replay.capture()
    replay.begin()
    near(b[4], 7.258f)
    replay.advance(9.6f)
    check(!replay.playing && b.contentEquals(live))
    replay.begin()
    replay.clear()
    check(!replay.playing && !replay.available && b.contentEquals(live))
    b.fill(0f)
    b[0] = 1f
    replay.capture()
    check(replay.snapshot().size == 1)
    check(exported.first()[4] == 7f && exported.last()[4] == 12.008f)

    // The clip encoder uses the same interpolator. Particle identity, livery,
    // engine count and sound impulses must never be interpolated.
    val a = FloatArray(b.size) { 2f }
    val z = FloatArray(b.size) { 6f }
    FlightReplay.interpolate(a, z, 3f, b)
    for (i in listOf(4, 11, 12, 13, 15, 28, 48, F.TIME, F.SPIN, F.TARGET_X)) near(b[i], 3f)
    for (i in listOf(22, F.LIVERY, F.WEAR, F.HEADER)) check(b[i] == 2f)
    check(b[0] == 1f && b[54] == 0f)
}

private fun checkFocus(pass: Float, expected: Boolean, phase: Float = 4f, cause: Float = 5f,
                       tower: Boolean = true, fps: Int = 60) {
    val b = FloatArray(F.HEADER)
    val replay = FlightReplay(b)
    val end = 13.7167f
    val clockShift = 2.25f
    b[0] = 1f
    b[34] = if (tower) 1f else 0f
    b[F.PASS_TIME] = -1f
    for (i in 0..(end * 30).toInt()) {
        b[F.TIME] = i / 30f
        b[4] = b[F.TIME] + clockShift
        replay.capture()
    }
    b[0] = phase
    b[4] = end + clockShift
    b[F.TIME] = end
    b[F.CAUSE] = cause
    b[F.PASS_TIME] = pass
    b[F.PASS_DX] = 6.14672f
    b[F.IMPACT_DX] = 1.78998f
    replay.capture()
    // Animation continues while the pilot reads the report before pressing replay.
    b[4] += 22f
    val live = b.copyOf()
    replay.begin()
    check(replay.passFocus == null)
    var pausedFrames = 0
    var entries = 0
    var wasPaused = false
    var elapsed = 0
    while (replay.playing && elapsed < fps * 13) {
        replay.advance(1f / fps)
        elapsed++
        val focus = replay.passFocus
        if (focus != null) {
            if (!wasPaused) entries++
            pausedFrames++
            check(focus.missedPass && focus.reportDx == 6.14672f && focus[F.IMPACT_DX] == 1.78998f)
            check(replay.playing && b[0] == 1f && b[54] == 0f)
            near(b[F.TIME], pass)
            near(b[4], pass + clockShift)
        }
        wasPaused = focus != null
    }
    check(!replay.playing && replay.passFocus == null && b.contentEquals(live))
    check(entries == if (expected) 1 else 0)
    val hold = if (expected) 1.4f else 0f
    near(pausedFrames.toFloat() / fps, hold, 1.1f / fps)
    near(elapsed.toFloat() / fps, 10f + hold, 1.1f / fps)

    if (expected) {
        replay.begin()
        replay.advance(2f * (pass - (end - 5f)) + 0.1f)
        check(replay.passFocus != null)
        replay.stop()
        check(replay.passFocus == null && b.contentEquals(live))
        replay.begin()
        replay.advance(12f)
        check(!replay.playing && replay.passFocus == null && b.contentEquals(live))
    }
}

internal fun checkReplay() {
    checkFrames()
    checkLastBurn()
    checkAssistedRelease()
    for (fps in listOf(30, 60, 90, 120, 144)) checkFocus(12.5833f, true, fps = fps)
    checkFocus(12.5833f, false, phase = 2f)
    checkFocus(12.5833f, false, cause = 7f)
    checkFocus(12.5833f, false, tower = false)
    checkFocus(5f, false) // Before the recorded interval.
    checkFocus(-1f, false)
    checkFocus(14f, false)
    println("PASS final and burn windows, control strip, pause, independent exports and exact arm/release focus")
}

// A 750 ms early release has fallen out of the shared five-second clip long
// before touchdown. Both windows must still be playable, including on replay.
private fun checkLastBurn() {
    for (guided in listOf(false, true)) {
        val b = FloatArray(F.HEADER)
        val r = FlightReplay(b)
        b[0] = 1f
        b[34] = 1f
        if (guided) b[F.SCENARIO] = 10f
        for (i in 0..1646) {
            b[4] = 1f + i/120f
            b[F.TIME] = i/120f
            if (guided) {
                b[F.BRAKE_HOLD] = (i-600).coerceIn(0,90)/120f
                b[F.BRAKE_STAGE] = if (i <= 600) 1f else if (i <= 690) 2f else 4f
            }
            if (i == 1646) {
                b[0] = 4f
                b[F.PASS_TIME] = 12.5833f
                b[F.CAUSE] = 5f
            }
            r.capture(!guided && (i in 61..90 || i in 601..690), left=i in 602..689)
        }
        val report = b.copyOf()
        check(r.hasBurn && r.available)
        r.begin()
        near(b[F.TIME],1646/120f - 5f)
        r.selectBurn()
        check(r.showingBurn && b[F.TIME] in 3.7f..4f)
        val first = b[F.TIME]
        r.advance(2f * (5.4f-first))
        check(r.burning && r.turningLeft && r.progress in r.burnStart..r.burnEnd)
        r.advance(.8f)
        check(r.releaseFocus && !r.burning && r.passFocus == null)
        near(b[F.TIME],5.75f)
        r.togglePause()
        val stopped = b.copyOf()
        r.advance(8f)
        check(r.paused && b.contentEquals(stopped))
        check(r.snapshot().first()[F.TIME] > 8f)
        r.togglePause()
        r.advance(1.0f)
        check(b[F.TIME]>5.75f)
        r.selectFinal()
        check(!r.showingBurn && b[F.TIME] > 8f)
        r.advance(8.1f)
        check(r.passFocus != null)
        r.selectBurn()
        r.advance(16f)
        check(!r.playing && !r.paused && b.contentEquals(report))
        r.clear()
        check(!r.hasBurn && !r.available)
    }
}

// The full-speed lesson can finish its assisted burn between two 30 Hz
// display updates. Recover the exact end at 5.800 s from the simulation log.
private fun checkAssistedRelease() {
    val b = FloatArray(F.HEADER)
    b[0] = 1f
    b[F.SCENARIO] = 11f
    val r = FlightReplay(b)
    for (i in 0..432) {
        b[4] = i/30f
        b[F.TIME] = b[4]
        b[F.BRAKE_HOLD] = ((i - 150)/30f).coerceIn(0f,.8f)
        b[F.BRAKE_STAGE] = when {
            i<150 -> 0f
            i==150 -> 1f
            i<174 -> 2f
            else -> 5f
        }
        if (i==432) b[0]=2f
        r.capture()
    }
    r.begin()
    r.selectBurn()
    r.advance(2f*(5.8f-b[F.TIME]) + .15f)
    check(r.releaseFocus && !r.burning)
    near(b[F.TIME],5.8f)
    r.stop()
    check(b[0]==2f)
    // A burn spanning contact must still be visible and independently playable.
    r.clear()
    for(i in 0..500) {
        b[0]=if(i==500) 4f else 1f
        b[F.SCENARIO]=0f
        b[4]=i/30f
        b[F.TIME]=b[4]
        r.capture(i>200)
    }
    check(r.hasBurn)
    r.begin()
    r.selectBurn()
    check(r.burning && !r.releaseFocus && r.burnEnd==1f)
    r.togglePause()
    r.stop()
    check(!r.paused && !r.playing && b[0]==4f)
}
