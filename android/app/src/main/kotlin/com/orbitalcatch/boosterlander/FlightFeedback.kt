package com.orbitalcatch.boosterlander

import com.orbitalcatch.boosterlander.FlightData as F
import kotlin.math.abs

/** A missed tower catch can end at ground level long after the pins have passed the arms. */
internal val FloatArray.missedPass:Boolean
    get()=this[0]==4f && this[34]>.5f && this[F.CAUSE]==5f && this[F.PASS_TIME]>=0f
internal val FloatArray.reportDx:Float
    get()=if(missedPass) this[F.PASS_DX] else this[F.IMPACT_DX]

/** Keep the last manual BURN outside the short replay ring, in simulation seconds. */
internal class BurnLog {
    var start=-1f
        private set
    var duration=0f
        private set
    private var pressed=false
    fun reset() { start=-1f;duration=0f;pressed=false }
    fun record(from:Float,to:Float,held:Boolean) {
        if(held && !pressed) start=from
        if(held) duration=(to-start).coerceAtLeast(0f)
        pressed=held
    }
}

// Avoid displaying 1.00 m for a position that earned the strictly sub-metre medal.
internal fun precision(v:Float,limit:Float):String {
    val x=abs(v)
    if(x==limit || abs(x-limit)>=.0051f) return L.number(v,2)
    for(places in 2..7) {
        if(L.number(x,places)!=L.number(limit,places)) return L.number(v,places)
    }
    return L.number(v,8)
}

internal fun offsetText(dx:Float,limit:Float)=
    precision(dx,if(abs(abs(dx)-1f)<.01f) 1f else limit)

/** Distinguish the throttle slider from the high-thrust button. ETA is for
 * full thrust, not the low-power stopping estimate in telemetry slot 33. */
internal enum class ThrustCue { NONE, THROTTLE, READY, PRESS, HOLD, RELEASE, DONE, LOCKED }

internal fun FloatArray.thrustCue(): ThrustCue {
    // Lesson 05 demonstrates the identical press/release at normal speed.
    if (this[7] > .5f && this[F.SCENARIO]!=11f) return ThrustCue.NONE
    if ((this[F.SCENARIO] == 14f || this[F.SCENARIO] == 15f) && this[F.IGNITION] < 0f) return ThrustCue.LOCKED
    return when (this[F.BURN_CUE].toInt()) {
        1 -> ThrustCue.READY
        2 -> ThrustCue.PRESS
        3 -> ThrustCue.HOLD
        4 -> ThrustCue.RELEASE
        5 -> ThrustCue.DONE
        else -> if (this[33] > 8f && this[14] < -8f && this[49] < this[33] * 1.25f &&
            this[20] < .32f && this[F.SCENARIO] != 11f) ThrustCue.THROTTLE else ThrustCue.NONE
    }
}

/** Arrow and number must agree at the displayed precision, including signed zero. */
internal fun driftArrow(v: Float) = when {
    v <= -.05f -> "← "
    v >= .05f -> "→ "
    else -> ""
}
