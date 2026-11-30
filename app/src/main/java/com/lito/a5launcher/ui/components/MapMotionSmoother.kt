package com.lito.a5launcher.ui.components

import com.lito.a5launcher.MAX_PLAUSIBLE_LOCATION_SPEED_MPS
import com.lito.a5launcher.geodesicDistanceMetres
import com.lito.a5launcher.normalizeDegrees
import com.lito.a5launcher.shortestBearingDelta
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin

internal data class MapMotionSample(
    val latitude: Double,
    val longitude: Double,
    val bearing: Float,
    val speedMps: Float,
    val elapsedRealtimeMs: Long,
)

/**
 * Converts low-frequency GPS fixes into a continuous, time-based camera position.
 *
 * Rendering deliberately trails the sensor slightly so normal fixes can be
 * interpolated. Once the newest fix is reached, movement is projected only for
 * a short bounded horizon; a missing GPS signal can therefore never create
 * indefinite dead reckoning.
 *
 * The heading is handled apart from the position. [MapCourseFilter] first
 * removes the noise of the GPS course, so the camera holds still on a straight
 * road. Courses arrive once per fix, so turning straight to each one shows a
 * curve as a series of short rotations. Instead the camera sweeps from the
 * heading on screen to the new course during one whole fix interval, which
 * keeps a steady turn at a steady rate, and a critically damped follower
 * rounds every change of rate and eases into the final course without ever
 * passing it. Nothing is extrapolated: predicting the turn from consecutive
 * courses amplifies GPS noise and overshoots when the curve ends.
 */
internal class MapMotionSmoother(
    private val interpolationDelayMs: Long = 250L,
    private val predictionHorizonMs: Long = 1_000L,
    private val correctionDurationMs: Long = 750L,
) {
    private var previous: MapMotionSample? = null
    private var latest: MapMotionSample? = null
    private var finalPrediction: MapMotionSample? = null
    private var lastRendered: MapMotionSample? = null
    private var lastRenderedAtMs: Long = 0L
    private var correction: MotionCorrection? = null
    private val courseFilter = MapCourseFilter()

    // Heading in unwrapped degrees, so sweeps across north stay continuous.
    private var sweepFrom = 0f
    private var sweepTo = 0f
    private var sweepBearing = 0f
    private var sweepStartedAtMs = 0L
    private var sweepDurationMs = 0L
    private var heading = 0f
    private var headingRate = 0f
    private var headingSweep = 0f
    private var headingAtMs = 0L
    private var headingKnown = false

    @Synchronized
    fun add(sample: MapMotionSample) {
        finalPrediction = null
        val current = latest
        if (current == null || shouldReset(current, sample)) {
            previous = null
            latest = sample
            correction = null
            lastRendered = null
            headingKnown = false
            courseFilter.reset()
            courseFilter.accept(sample.bearing, sample.speedMps)
            return
        }
        previous = current
        latest = sample
        val course = courseFilter.accept(sample.bearing, sample.speedMps)
        val renderedBeforeFix = lastRendered ?: return
        startSweep(
            toBearing = course,
            fixIntervalMs = sample.elapsedRealtimeMs - current.elapsedRealtimeMs,
        )
        val correctionStartMs = lastRenderedAtMs
        val uncorrectedAfterFix = rawPositionAt(correctionStartMs) ?: return
        correction = MotionCorrection(
            latitudeOffset = renderedBeforeFix.latitude - uncorrectedAfterFix.latitude,
            longitudeOffset = shortestLongitudeDelta(
                uncorrectedAfterFix.longitude,
                renderedBeforeFix.longitude,
            ),
            speedOffset = renderedBeforeFix.speedMps - uncorrectedAfterFix.speedMps,
            startedAtMs = correctionStartMs,
        )
    }

    @Synchronized
    fun positionAt(nowElapsedRealtimeMs: Long): MapMotionSample? {
        val raw = rawPositionAt(nowElapsedRealtimeMs) ?: return null
        val activeCorrection = correction
        val position = if (activeCorrection == null || correctionDurationMs <= 0L) {
            raw
        } else {
            val progress = (
                (nowElapsedRealtimeMs - activeCorrection.startedAtMs).toDouble() /
                    correctionDurationMs
                ).coerceIn(0.0, 1.0)
            val remaining = 1.0 - smoothStep(progress)
            if (progress >= 1.0) correction = null
            raw.copy(
                latitude = raw.latitude + activeCorrection.latitudeOffset * remaining,
                longitude = normalizeLongitude(
                    raw.longitude + activeCorrection.longitudeOffset * remaining
                ),
                speedMps = raw.speedMps + activeCorrection.speedOffset * remaining.toFloat(),
            )
        }
        val bearing = headingAt(
            nowElapsedRealtimeMs,
            fallbackBearing = courseFilter.course ?: raw.bearing,
        )
        val rendered = if (bearing == position.bearing) position else position.copy(bearing = bearing)
        lastRendered = rendered
        lastRenderedAtMs = nowElapsedRealtimeMs
        return rendered
    }

    /** Starts a steady sweep from the heading on screen to [toBearing]. */
    private fun startSweep(toBearing: Float, fixIntervalMs: Long) {
        // An unchanged course lets the running sweep finish instead of stretching it.
        if (!headingKnown || toBearing == sweepBearing) return
        val shown = sweepAt(lastRenderedAtMs)
        sweepFrom = shown
        sweepTo = shown + shortestBearingDelta(normalizeDegrees(shown), toBearing)
        sweepBearing = toBearing
        sweepStartedAtMs = lastRenderedAtMs
        sweepDurationMs = fixIntervalMs.coerceIn(MIN_SWEEP_MS, MAX_SWEEP_MS)
    }

    private fun sweepAt(nowElapsedRealtimeMs: Long): Float {
        if (sweepDurationMs <= 0L) return sweepTo
        val progress = (
            (nowElapsedRealtimeMs - sweepStartedAtMs).toFloat() / sweepDurationMs
            ).coerceIn(0f, 1f)
        return sweepFrom + (sweepTo - sweepFrom) * progress
    }

    /**
     * Follows the sweep with a critically damped spring: it settles on a steady
     * sweep a constant [HEADING_STIFFNESS]-dependent moment behind it, rounds
     * the changes of rate and never overshoots. The step is the exact solution
     * for a sweep that moved evenly since the last frame, stable for any frame time.
     */
    private fun headingAt(nowElapsedRealtimeMs: Long, fallbackBearing: Float): Float {
        val elapsedMs = nowElapsedRealtimeMs - headingAtMs
        if (!headingKnown || elapsedMs > HEADING_SNAP_AFTER_MS) {
            val start = if (headingKnown) sweepAt(nowElapsedRealtimeMs) else fallbackBearing
            if (!headingKnown) {
                sweepFrom = start
                sweepTo = start
                sweepBearing = fallbackBearing
                sweepDurationMs = 0L
            }
            heading = start
            headingRate = 0f
            headingSweep = start
            headingAtMs = nowElapsedRealtimeMs
            headingKnown = true
            return normalizeDegrees(heading)
        }
        if (elapsedMs <= 0L) return normalizeDegrees(heading)
        val seconds = elapsedMs / 1_000f
        val sweep = sweepAt(nowElapsedRealtimeMs)
        val sweepRate = (sweep - headingSweep) / seconds
        // Distance to where the follower settles behind an evenly moving sweep.
        val settledLag = 2f * sweepRate / HEADING_STIFFNESS
        val offset = heading - headingSweep + settledLag
        val relativeRate = headingRate - sweepRate
        val decay = exp(-HEADING_STIFFNESS * seconds)
        val drive = relativeRate + HEADING_STIFFNESS * offset
        heading = sweep - settledLag + (offset + drive * seconds) * decay
        headingRate = sweepRate + (relativeRate - drive * HEADING_STIFFNESS * seconds) * decay
        headingSweep = sweep
        headingAtMs = nowElapsedRealtimeMs
        return normalizeDegrees(heading)
    }

    private fun rawPositionAt(nowElapsedRealtimeMs: Long): MapMotionSample? {
        val end = latest ?: return null
        val renderTime = nowElapsedRealtimeMs - interpolationDelayMs
        val start = previous
        if (
            start != null &&
            renderTime >= start.elapsedRealtimeMs &&
            renderTime <= end.elapsedRealtimeMs
        ) {
            val duration = (end.elapsedRealtimeMs - start.elapsedRealtimeMs).coerceAtLeast(1L)
            val fraction = (renderTime - start.elapsedRealtimeMs).toDouble() / duration
            return interpolate(start, end, fraction)
        }

        if (renderTime <= end.elapsedRealtimeMs || end.speedMps < MIN_PREDICTION_SPEED_MPS) {
            return end
        }

        val predictionMs = min(renderTime - end.elapsedRealtimeMs, predictionHorizonMs)
        if (predictionMs == predictionHorizonMs) {
            return finalPrediction ?: project(end, predictionMs / 1_000.0).also {
                finalPrediction = it
            }
        }
        return project(end, predictionMs / 1_000.0)
    }

    private fun smoothStep(progress: Double): Double =
        progress * progress * (3.0 - 2.0 * progress)

    private fun shouldReset(previous: MapMotionSample, next: MapMotionSample): Boolean {
        val elapsedMs = next.elapsedRealtimeMs - previous.elapsedRealtimeMs
        if (elapsedMs <= 0L || elapsedMs > RESET_AFTER_GAP_MS) return true
        val metresPerSecond = geodesicDistanceMetres(
            previous.latitude,
            previous.longitude,
            next.latitude,
            next.longitude,
        ) / (elapsedMs / 1_000.0)
        return metresPerSecond > MAX_PLAUSIBLE_LOCATION_SPEED_MPS
    }

    private fun interpolate(
        start: MapMotionSample,
        end: MapMotionSample,
        fraction: Double,
    ): MapMotionSample {
        val progress = fraction.coerceIn(0.0, 1.0)
        return MapMotionSample(
            latitude = start.latitude + (end.latitude - start.latitude) * progress,
            longitude = interpolateLongitude(start.longitude, end.longitude, progress),
            bearing = end.bearing,
            speedMps = start.speedMps + (end.speedMps - start.speedMps) * progress.toFloat(),
            elapsedRealtimeMs = start.elapsedRealtimeMs +
                ((end.elapsedRealtimeMs - start.elapsedRealtimeMs) * progress).toLong(),
        )
    }

    private fun project(sample: MapMotionSample, elapsedSeconds: Double): MapMotionSample {
        val angularDistance = sample.speedMps * elapsedSeconds / EARTH_RADIUS_METRES
        val bearingRadians = Math.toRadians(sample.bearing.toDouble())
        val latitudeRadians = Math.toRadians(sample.latitude)
        val longitudeRadians = Math.toRadians(sample.longitude)
        val projectedLatitude = asin(
            sin(latitudeRadians) * cos(angularDistance) +
                cos(latitudeRadians) * sin(angularDistance) * cos(bearingRadians)
        )
        val projectedLongitude = longitudeRadians + atan2(
            sin(bearingRadians) * sin(angularDistance) * cos(latitudeRadians),
            cos(angularDistance) - sin(latitudeRadians) * sin(projectedLatitude),
        )
        return sample.copy(
            latitude = Math.toDegrees(projectedLatitude),
            longitude = normalizeLongitude(Math.toDegrees(projectedLongitude)),
            elapsedRealtimeMs = sample.elapsedRealtimeMs + (elapsedSeconds * 1_000).toLong(),
        )
    }

    private fun interpolateLongitude(start: Double, end: Double, progress: Double): Double {
        return normalizeLongitude(start + shortestLongitudeDelta(start, end) * progress)
    }

    private fun shortestLongitudeDelta(start: Double, end: Double): Double {
        var delta = end - start
        if (delta > 180.0) delta -= 360.0
        if (delta < -180.0) delta += 360.0
        return delta
    }

    private fun normalizeLongitude(value: Double): Double =
        ((value + 540.0) % 360.0) - 180.0

    private companion object {
        const val EARTH_RADIUS_METRES = 6_371_000.0
        const val MIN_PREDICTION_SPEED_MPS = .8f
        // A sweep lasts as long as the gap between the two fixes that define it.
        const val MIN_SWEEP_MS = 250L
        const val MAX_SWEEP_MS = 1_500L
        // Natural frequency of the follower, in rad/s: it trails a steady sweep
        // by 2/16 s and rounds each change of rate in about a quarter of a second.
        const val HEADING_STIFFNESS = 16f
        // After a pause this long the heading jumps instead of replaying the gap.
        const val HEADING_SNAP_AFTER_MS = 1_000L
        const val RESET_AFTER_GAP_MS = 10_000L
    }

    private data class MotionCorrection(
        val latitudeOffset: Double,
        val longitudeOffset: Double,
        val speedOffset: Float,
        val startedAtMs: Long,
    )
}
