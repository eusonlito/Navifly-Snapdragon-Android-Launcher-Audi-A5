package com.lito.a5launcher.ui.components

import com.lito.a5launcher.location.MIN_COURSE_SPEED_MPS
import com.lito.a5launcher.normalizeDegrees
import com.lito.a5launcher.shortestBearingDelta
import kotlin.math.abs
import kotlin.math.max

/**
 * Tells a change of course from GPS noise before the camera turns.
 *
 * The receiver reports the course once per fix with a few degrees of error
 * that grows as the car slows down, so a camera that follows every fix sways
 * on a straight road. The filter keeps two values. The estimate averages the
 * fixes, slowly while they agree with it and at once when one is too far off
 * to be noise. The steady course is what the camera shows: it stays put until
 * the estimate leaves a band around it, then follows the estimate for as long
 * as it keeps moving the same way and stops at the first fix that pulls back.
 * The camera therefore holds still on a straight, turns with a curve and never
 * swings back and forth.
 */
internal class MapCourseFilter {
    // Unwrapped degrees, so a turn across north stays continuous.
    private var estimate = 0f
    private var steady = 0f
    private var turning = 0
    private var known = false

    /** The steady course in 0..360, or null before the first fix. */
    val course: Float?
        get() = if (known) normalizeDegrees(steady) else null

    fun reset() {
        known = false
        turning = 0
    }

    /** Takes the course of a new fix and returns the steady course in 0..360. */
    fun accept(bearing: Float, speedMps: Float): Float {
        if (!known) {
            estimate = bearing
            steady = bearing
            turning = 0
            known = true
            return normalizeDegrees(steady)
        }
        // Below this speed the course is the last one measured, not a new reading.
        if (speedMps < MIN_COURSE_SPEED_MPS) {
            turning = 0
            return normalizeDegrees(steady)
        }
        val noise = (COURSE_NOISE_DEGREES_MPS / max(speedMps, MIN_COURSE_SPEED_MPS))
            .coerceIn(MIN_NOISE_DEGREES, MAX_NOISE_DEGREES)
        val error = shortestBearingDelta(normalizeDegrees(estimate), bearing)
        val trust = ((abs(error) - DOUBT_BELOW * noise) / ((TRUST_ABOVE - DOUBT_BELOW) * noise))
            .coerceIn(if (turning != 0) TURNING_TRUST else STEADY_TRUST, 1f)
        estimate += trust * error

        val pending = estimate - steady
        // A fix that pulls back ends the turn; only a new one the other way,
        // beyond the band, moves the steady course again.
        if (pending * turning <= MIN_STEP_DEGREES) turning = 0
        if (turning == 0 && abs(pending) > HOLD_BAND * noise) {
            turning = if (pending > 0f) 1 else -1
        }
        if (turning != 0) steady = estimate
        return normalizeDegrees(steady)
    }

    private companion object {
        // Course error of one fix is about this many degrees divided by the
        // speed in m/s: 1.6 degrees at 45 km/h, 3 at 24 km/h, measured on
        // recorded drives of the head unit's receiver.
        const val COURSE_NOISE_DEGREES_MPS = 20f
        const val MIN_NOISE_DEGREES = 1f
        const val MAX_NOISE_DEGREES = 4f
        // A fix this many times the noise away from the estimate starts to
        // count as a real turn, and counts fully from the second multiple.
        const val DOUBT_BELOW = 1.5f
        const val TRUST_ABOVE = 4f
        // Weight of a fix that agrees with the estimate: light on a steady
        // course, heavier while a turn is being followed.
        const val STEADY_TRUST = .1f
        const val TURNING_TRUST = .6f
        // The steady course holds while the estimate stays within this many
        // times the noise of it.
        const val HOLD_BAND = 2.5f
        const val MIN_STEP_DEGREES = .05f
    }
}
