package com.orbitalcatch.boosterlander

class NativeSimulation {
    private var handle: Long = nativeCreate()
    val bufferSize: Int = nativeGetBufferSize()

    fun stepAndPack(
        dt: Float,
        steerLeft: Boolean,
        steerRight: Boolean,
        boostHold: Boolean,
        cutEngines: Boolean,
        outBuffer: FloatArray, throttleUp: Boolean = false, throttleDown: Boolean = false
    ) {
        if (handle != 0L) {
            nativeStepAndPack(handle, dt, steerLeft, steerRight, boostHold, cutEngines, outBuffer, throttleUp, throttleDown)
        }
    }

    fun getTexts(): Array<String> {
        return if (handle != 0L) nativeGetTexts(handle) else Array(6) { "" }
    }

    fun start() { if (handle != 0L) nativeStart(handle) }
    fun training() { if (handle != 0L) nativeTraining(handle) }
    fun scenario(mode: Int, day: Int) { if (handle != 0L) nativeScenario(handle, mode, day) }
    /** Launch a practice flight. Distances in m, wind in m/s, fuel and thrust in percent. */
    fun freeFlight(mission: Int, altitude: Float, fuel: Float, wind: Float, wave: Float,
                   gravity: Float = 9.81f, power: Float = 100f, singleIgnition: Boolean = false) {
        if (handle != 0L) nativeFreeFlight(handle, mission, altitude, fuel, wind, wave, gravity, power, singleIgnition)
    }
    fun restart() { if (handle != 0L) nativeRestart(handle) }
    fun nextMission() { if (handle != 0L) nativeNextMission(handle) }
    fun loadMission(index: Int, startNow: Boolean) { if (handle != 0L) nativeLoadMission(handle, index, startNow) }
    fun toggleSAS() { if (handle != 0L) nativeToggleSAS(handle) }
    fun toggleAutopilot() { if (handle != 0L) nativeToggleAutopilot(handle) }
    fun cycleCamera() { if (handle != 0L) nativeCycleCamera(handle) }
    fun toggleLegs() { if (handle != 0L) nativeToggleLegs(handle) }
    fun setThrottle(t: Float) { if (handle != 0L) nativeSetThrottle(handle, t) }

    fun release() {
        if (handle != 0L) {
            nativeDestroy(handle)
            handle = 0L
        }
    }

    private external fun nativeCreate(): Long
    private external fun nativeDestroy(handle: Long)
    private external fun nativeGetBufferSize(): Int
    private external fun nativeStart(handle: Long)
    private external fun nativeTraining(handle: Long)
    private external fun nativeScenario(handle: Long, mode: Int, day: Int)
    private external fun nativeFreeFlight(handle: Long, mission: Int, altitude: Float, fuel: Float,
                                          wind: Float, wave: Float, gravity: Float, power: Float,
                                          singleIgnition: Boolean)
    private external fun nativeRestart(handle: Long)
    private external fun nativeNextMission(handle: Long)
    private external fun nativeLoadMission(handle: Long, idx: Int, startNow: Boolean)
    private external fun nativeToggleSAS(handle: Long)
    private external fun nativeToggleAutopilot(handle: Long)
    private external fun nativeCycleCamera(handle: Long)
    private external fun nativeToggleLegs(handle: Long)
    private external fun nativeSetThrottle(handle: Long, throttle: Float)
    private external fun nativeStepAndPack(
        handle: Long,
        dt: Float,
        steerLeft: Boolean,
        steerRight: Boolean,
        boostHold: Boolean,
        cutEngines: Boolean,
        outArray: FloatArray, throttleUp: Boolean, throttleDown: Boolean
    )
    private external fun nativeGetTexts(handle: Long): Array<String>

    companion object {
        init {
            System.loadLibrary("orbitalcatch")
        }
    }
}

// Indices of the extended JNI header in jni_bridge.cpp.
internal object FlightData {
    const val TRAINING = 56
    const val MAX_FALL = 57
    const val MAX_DRIFT = 58
    const val MAX_TILT = 59
    const val MAX_OFFSET = 60
    const val MAX_SPIN = 61
    const val IMPACT_VY = 62
    const val IMPACT_VX = 63 // m/s, positive right, relative to the landing surface
    const val IMPACT_TILT = 64
    const val IMPACT_OFFSET = 65
    const val IMPACT_SPIN = 66
    const val FUEL_LEFT = 67
    const val CAUSE = 68
    const val ASSISTED = 69
    const val TARGET_X = 70
    const val TARGET_Y = 71
    const val CAMERA = 72
    const val SPIN = 73
    const val TIME = 74
    const val SHIP_WIDTH = 75
    const val SCENARIO = 76
    const val LIVERY = 77
    const val IMPACT_DX = 78 // signed horizontal offset at contact, positive right
    const val PASS_TIME = 79 // -1 if the catch pins never reached the vertical window
    const val PASS_DX = 80
    const val PASS_DY = 81
    const val PASS_VY = 82 // descent positive
    const val PASS_VX = 83
    const val PASS_TILT = 84
    const val PASS_SPIN = 85
    const val BRAKE_STAGE = 86 // approach, ready, hold, release, early, on time, late
    const val BRAKE_HOLD = 87 // simulated seconds
    const val WEAR = 88
    const val BURN_CUE = 89 // none, prepare, press, hold, release, finished
    const val BURN_ETA = 90 // s to press or release, -1 if unavailable
    const val BURN_ALT = 91 // high-thrust initiation altitude above target (m)
    const val DECK_VX = 92 // m/s right positive. Slots 13 and 14 are relative to deck.
    const val DECK_VY = 93 // m/s up positive
    const val SCORE_SPEED = 94
    const val SCORE_ANGLE = 95
    const val SCORE_CENTER = 96
    const val SCORE_FUEL = 97
    const val IGNITION = 98 // Single ignition in 14 or 15. 1 armed, 0 firing, -1 spent
    const val GRAVITY = 99 // m/s²
    const val HEADER = 100
}
