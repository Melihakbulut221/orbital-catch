package com.orbitalcatch.boosterlander

import com.orbitalcatch.boosterlander.FlightData as F

internal fun checkFeedback() {
    // The early burn route passes right of the arms, then hits much nearer the centre.
    val b = FloatArray(F.HEADER)
    b[0] = 4f
    b[34] = 1f
    b[F.CAUSE] = 5f
    b[F.PASS_TIME] = 12.5833f
    b[F.PASS_DX] = 6.14672f
    b[F.IMPACT_DX] = 1.78998f
    b[48] = -42f
    check(b.missedPass && b.reportDx == b[F.PASS_DX])
    b[F.PASS_DX] *= -1f
    b[F.IMPACT_DX] *= -1f
    check(b.reportDx == -6.14672f)
    for ((field, value) in listOf(0 to 1f, 0 to 2f, 0 to 3f, 34 to 0f,
        F.CAUSE to 7f, F.CAUSE to 1f, F.PASS_TIME to -1f)) {
        val other = b.copyOf()
        other[field] = value
        check(!other.missedPass && other.reportDx == -1.78998f)
    }

    check(driftArrow(-4.4f) == "← " && driftArrow(4.4f) == "→ ")
    check(driftArrow(0f).isEmpty() && driftArrow(-.0001f).isEmpty())
    val cue = FloatArray(F.HEADER)
    cue[14] = -75f
    cue[33] = 265f
    cue[49] = 200f
    check(cue.thrustCue() == ThrustCue.THROTTLE)
    cue[20] = .35f
    check(cue.thrustCue() == ThrustCue.NONE)
    listOf(ThrustCue.READY,ThrustCue.PRESS,ThrustCue.HOLD,ThrustCue.RELEASE,ThrustCue.DONE)
        .forEachIndexed { index, expected ->
            cue[F.BURN_CUE] = (1 + index).toFloat()
            check(cue.thrustCue() == expected)
        }
    cue[F.SCENARIO]=14f
    cue[F.IGNITION]=-1f
    check(cue.thrustCue() == ThrustCue.LOCKED)
    cue[7]=1f
    check(cue.thrustCue() == ThrustCue.NONE)

    val log = BurnLog()
    check(log.start == -1f && log.duration == 0f)
    log.record(0f, 5f, false)
    log.record(5f, 5.1f, true)
    log.record(5.1f, 5.1f, true)
    log.record(5.1f, 5.8f, true)
    log.record(5.8f, 14.4f, false)
    near(log.start, 5f)
    near(log.duration, 0.8f)
    log.record(14.4f, 14.45f, true)
    near(log.start, 14.4f)
    near(log.duration, 0.05f)
    log.reset()
    check(log.start == -1f && log.duration == 0f)
    log.record(0.1f, 0.2f, true)
    near(log.start, 0.1f)
    near(log.duration, 0.1f)

    for (lang in listOf(L.EN, L.TR, L.PT_BR)) {
        L.select(lang)
        val decimal = if (lang == L.EN) "." else ","
        check(precision(-0.00003f, 4.3f) == "0" + decimal + "00")
        check(precision(1f, 1f) == "1" + decimal + "00")
        check(precision(-0.999f, 1f) == "-0" + decimal + "999")
        check(precision(0.9999f, 1f) == "0" + decimal + "9999")
        check(precision(4.3001f, 4.3f) == "4" + decimal + "3001")
        check(precision(6.14672f, 4.3f) == "6" + decimal + "15")
        // Show the correct side of each threshold even for neighbouring Float values.
        for (limit in listOf(1f, 4.3f, 7.8f, 18f, 72f)) {
            for (value in listOf(Math.nextDown(limit), limit - 0.00001f,
                limit + 0.00001f, Math.nextUp(limit))) {
                for (sign in listOf(-1f, 1f)) {
                    val label = precision(sign * value, limit)
                    val rendered = label.replace(',', '.').toFloat() * sign
                    check(rendered.compareTo(limit) == value.compareTo(limit)) {
                        "$value vs $limit rendered as $label in ${L.tag}"
                    }
                }
            }
        }
    }
    println("PASS arm pass vs impact, burn log and threshold precision in EN, TR and PT-BR")
}
