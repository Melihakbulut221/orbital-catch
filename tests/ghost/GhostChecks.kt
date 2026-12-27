package com.orbitalcatch.boosterlander

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.abs

internal fun near(actual: Float, expected: Float, epsilon: Float = 0.0001f) {
    check(abs(actual - expected) <= epsilon) { "Expected $expected, got $actual" }
}

private val course = GhostCourse(4, 0, 20000, 0)
private const val points = 803

private fun GhostTrack.encode(): ByteArray {
    val bytes = ByteArrayOutputStream()
    java.io.DataOutputStream(bytes).use { write(it) }
    return bytes.toByteArray()
}

private fun ByteArray.decode(key: GhostCourse = course, score: Int = points) =
    java.io.DataInputStream(inputStream()).use { GhostTrack.load(it, key, score) }

private fun checkTrack() {
    val end = 14.425f // A fractional last interval must land on the actual recorded pose.
    val p = GhostPose()
    for (fps in listOf(15, 30, 60, 90, 120, 144)) {
        val track = GhostTrack(course)
        fun record(t: Float, final: Boolean = false) {
            p.set(8f - 2f * t, 500f - 15f * t, 0.1f * t, t / end)
            track.sample(t, p, final)
        }
        record(0f)
        check(!track.poseAt(0f, p))
        for (frame in 0..(fps * end).toInt()) {
            val t = frame.toFloat() / fps
            if (t < end) record(t)
        }
        record(end, true)
        p.set(-999f, -999f, -999f, -999f) // Source poses are mutable and reused by the view.
        check(track.finish(points)) { "Could not finish at $fps Hz" }
        val bytes = track.encode()
        val loaded = checkNotNull(bytes.decode())
        check(loaded.course == course && loaded.score == points)
        check(loaded.encode().contentEquals(bytes))
        for (time in listOf(0f, 0.027f, 1f, 6.31f, 14.4f, 14.419f, end)) {
            for (candidate in listOf(track, loaded)) {
                check(candidate.poseAt(time, p))
                near(p.x, 8f - 2f * time)
                near(p.y, 500f - 15f * time)
                near(p.angle, 0.1f * time)
                near(p.gear, time / end)
            }
        }
        for (bad in listOf(-0.01f, end + 0.001f, Float.NaN, Float.POSITIVE_INFINITY))
            check(!loaded.poseAt(bad, p))
    }
    for (sign in listOf(-1f, 1f)) {
        // Cross +/- pi along the short arc.
        val track = GhostTrack(course)
        track.sample(0f, GhostPose(angle = sign * 3.1f))
        track.sample(0.02f, GhostPose(angle = -sign * 3.1f), true)
        check(track.finish(1) && track.poseAt(0.01f, p))
        near(abs(p.angle), PI.toFloat())
    }
    // Contact can be delivered at a timestamp already sampled by the view.
    // Both a full interval and a fractional one must close exactly once.
    for (t in listOf(14.4f, end)) {
        val repeated = GhostTrack(course)
        repeated.sample(0f, GhostPose())
        repeated.sample(t, GhostPose(32f))
        repeated.sample(t, GhostPose(32f), true)
        check(repeated.finish(points)) { "Duplicate contact timestamp dropped at $t" }
        check(checkNotNull(repeated.encode().decode()).poseAt(t, p))
        near(p.x, 32f)
    }
    val full = GhostTrack(course)
    full.sample(0f, GhostPose())
    full.sample(300f, GhostPose(300f), true)
    check(full.finish(1000))
    val longest = checkNotNull(full.encode().decode(score = 1000))
    check(longest.poseAt(299.95f, p))
    near(p.x, 299.95f)
}

private fun checkRejections() {
    fun invalid(test: GhostTrack.() -> Unit) {
        val track = GhostTrack(course)
        track.test()
        check(!track.finish(points))
        check(runCatching { track.encode() }.isFailure)
    }
    invalid { sample(1f, GhostPose()); sample(2f, GhostPose(), true) }
    invalid { sample(0f, GhostPose()); sample(2f, GhostPose()); sample(1f, GhostPose(), true) }
    invalid { sample(0f, GhostPose()); sample(301f, GhostPose(), true) }
    invalid { sample(0f, GhostPose()); sample(Float.NaN, GhostPose(), true) }
    invalid { sample(0f, GhostPose()); sample(1f, GhostPose(y = Float.NEGATIVE_INFINITY), true) }

    val track = GhostTrack(course)
    track.sample(0f, GhostPose())
    track.sample(0.125f, GhostPose(1f, 2f, 3f, 1f), true)
    check(!track.finish(0) && !track.finish(1001))
    check(track.finish(points))
    val bytes = track.encode()
    check(course.file != course.copy(day = 20001).file)
    check(course.copy(mode = 0).file != course.copy(mode = 0, mission = 1).file)
    for (different in listOf(course.copy(day = 20001), course.copy(model = 1),
        course.copy(mission = 1), course.copy(mode = 0))) {
        check(bytes.decode(different) == null)
    }
    check(bytes.decode(score = points - 1) == null)
    val fixed=course.copy(fixed=true)
    check(course.file!=fixed.file && bytes.decode(fixed)==null)
    val locked=GhostTrack(fixed)
    locked.sample(0f,GhostPose()); locked.sample(1f,GhostPose(21f),true)
    check(locked.finish(points))
    check(locked.encode().decode(fixed)!=null && locked.encode().decode(course)==null)
    check((bytes + 0.toByte()).decode() == null)
    for (n in bytes.indices) check(bytes.copyOf(n).decode() == null)

    // Header words: magic, rules, four course identifiers, score, end time, sample count.
    fun corrupt(word: Int, value: Int) {
        val damaged = bytes.copyOf()
        ByteBuffer.wrap(damaged).putInt(word * 4, value)
        check(damaged.decode() == null) { "Bad word $word accepted" }
    }
    corrupt(0, 0)
    corrupt(1, GhostTrack.RULES - 1)
    for (bad in listOf(0f, 1f, Float.NaN, 300.1f)) corrupt(7, bad.toRawBits())
    for (bad in listOf(-1, 1, 4502, Int.MAX_VALUE)) corrupt(8, bad)
    corrupt(9, Float.NaN.toRawBits())
    corrupt(10, (-100001f).toRawBits())
    corrupt(11, Float.POSITIVE_INFINITY.toRawBits())
    corrupt(12, 1.1f.toRawBits())
}

fun main() {
    checkTrack()
    checkRejections()
    println("PASS ghost sampling, interpolation, file round trips and invalid data rejection")
    checkFeedback()
    checkReplay()
}
