package com.lito.a5launcher.ui.components

import org.maplibre.android.maps.MapLibreMap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class MapMotionSmootherTest {
    private companion object {
        const val FRAME_MS = 16L
    }

    @Test
    fun `interpolates between fixes at delayed render time`() {
        val smoother = MapMotionSmoother(interpolationDelayMs = 250L)
        smoother.add(MapMotionSample(40.0, -3.0, 350f, 10f, 1_000L))
        smoother.add(MapMotionSample(40.0005, -2.9995, 10f, 10f, 2_000L))

        val rendered = requireNotNull(smoother.positionAt(1_750L))

        assertEquals(40.00025, rendered.latitude, 0.000001)
        assertEquals(-2.99975, rendered.longitude, 0.000001)
    }

    @Test
    fun `turn crosses north by the short arc even when another fix arrives mid-turn`() {
        val start = MapMotionSample(43.0, -8.0, 350f, 10f, 1_000L)
        val frames = drive(
            start,
            until = 4_500L,
            start.copy(bearing = 10f, elapsedRealtimeMs = 2_000L),
            start.copy(bearing = 340f, elapsedRealtimeMs = 2_500L),
        )

        // Every heading stays within the 30 degrees around north that the courses span.
        frames.forEach { (_, heading) ->
            assertTrue("heading $heading", shortestDelta(0f, heading) in -20.01f..10.01f)
        }
        assertTrue(frames.any { (_, heading) -> shortestDelta(350f, heading) > 5f })
        assertEquals(340f, frames.last().second, .1f)
    }

    @Test
    fun `steady turn rotates continuously instead of once per fix`() {
        val start = MapMotionSample(43.0, -8.0, 0f, 10f, 1_000L)
        // One fix per second, 20 degrees further each time, as in a real curve.
        val fixes = (1..6).map { second ->
            start.copy(bearing = second * 20f, elapsedRealtimeMs = 1_000L + second * 1_000L)
        }
        val frames = drive(start, until = 8_000L, *fixes.toTypedArray())

        // Once the turn is under way the camera never pauses, speeds up or swings back.
        val settled = rates(frames.filter { (time, _) -> time in 3_500L..8_000L })
        assertTrue("slowest ${settled.min()}", settled.min() > 19f)
        assertTrue("fastest ${settled.max()}", settled.max() < 21f)
    }

    @Test
    fun `GPS noise on a straight road leaves the camera still`() {
        val start = MapMotionSample(43.0, -8.0, 90f, 12f, 1_000L)
        // Courses a couple of degrees either side of the road, one per second.
        val noise = listOf(1.4f, -1.1f, 2f, -.6f, .9f, -2.2f, 1.7f, -1.3f, .4f, -1.8f)
        val fixes = noise.mapIndexed { index, error ->
            start.copy(bearing = 90f + error, elapsedRealtimeMs = 2_000L + index * 1_000L)
        }
        val frames = drive(start, until = 12_500L, *fixes.toTypedArray())

        frames.forEach { (_, heading) -> assertEquals(90f, heading, .001f) }
    }

    @Test
    fun `turn eases in and out without overshooting`() {
        val start = MapMotionSample(43.0, -8.0, 0f, 10f, 1_000L)
        val frames = drive(start, until = 4_000L, start.copy(bearing = 40f, elapsedRealtimeMs = 2_000L))

        val speeds = rates(frames)
        val largestChange = speeds.zipWithNext { a, b -> kotlin.math.abs(b - a) }.max()
        // The sweep runs at 40 degrees per second; no frame changes the speed by a quarter of it.
        assertTrue("largest change $largestChange", largestChange < 10f)
        // It never turns back, so it never passes the new course either.
        assertTrue("slowest ${speeds.min()}", speeds.min() > -.001f)
        // The turn lasts about one fix interval, not a 150 ms flick, then holds the course.
        val at = { time: Long -> frames.first { it.first >= time }.second }
        assertTrue(at(2_250L) < 10f)
        assertTrue(at(3_000L) > 30f)
        assertEquals(40f, at(3_500L), .1f)
        assertEquals(40f, frames.last().second, .01f)
    }

    @Test
    fun `predicts briefly from speed and bearing then stops`() {
        val smoother = MapMotionSmoother(
            interpolationDelayMs = 250L,
            predictionHorizonMs = 1_000L,
        )
        smoother.add(MapMotionSample(40.0, -3.0, 0f, 20f, 1_000L))

        val predicted = requireNotNull(smoother.positionAt(2_250L))
        val stopped = requireNotNull(smoother.positionAt(8_000L))

        assertTrue(predicted.latitude > 40.00017)
        assertEquals(predicted.latitude, stopped.latitude, 0.0000001)
        assertEquals(predicted.longitude, stopped.longitude, 0.0000001)
        assertSame(predicted, stopped)
    }

    @Test
    fun `resets instead of animating an implausible jump`() {
        val smoother = MapMotionSmoother(interpolationDelayMs = 250L)
        smoother.add(MapMotionSample(40.0, -3.0, 0f, 10f, 1_000L))
        smoother.add(MapMotionSample(43.0, -8.0, 0f, 10f, 2_000L))

        val rendered = requireNotNull(smoother.positionAt(2_100L))

        assertEquals(43.0, rendered.latitude, 0.0)
        assertEquals(-8.0, rendered.longitude, 0.0)
    }

    @Test
    fun `does not predict movement below walking speed`() {
        val smoother = MapMotionSmoother(interpolationDelayMs = 250L)
        smoother.add(MapMotionSample(40.0, -3.0, 90f, .4f, 1_000L))

        val rendered = requireNotNull(smoother.positionAt(2_000L))

        assertEquals(40.0, rendered.latitude, 0.0)
        assertEquals(-3.0, rendered.longitude, 0.0)
    }

    @Test
    fun `new fix during a turn preserves the rendered camera position`() {
        val smoother = MapMotionSmoother(
            interpolationDelayMs = 250L,
            predictionHorizonMs = 1_000L,
        )
        val tenMetresLatitude = Math.toDegrees(10.0 / 6_371_000.0)
        val latitude = 43.0
        val longitude = -8.0
        val northFix = MapMotionSample(
            latitude = latitude + tenMetresLatitude,
            longitude = longitude,
            bearing = 0f,
            speedMps = 10f,
            elapsedRealtimeMs = 2_000L,
        )
        smoother.add(MapMotionSample(latitude, longitude, 0f, 10f, 1_000L))
        smoother.add(northFix)

        val beforeTurn = requireNotNull(smoother.positionAt(3_000L))
        val tenMetresLongitude = Math.toDegrees(
            10.0 / (6_371_000.0 * kotlin.math.cos(Math.toRadians(northFix.latitude)))
        )
        smoother.add(
            MapMotionSample(
                latitude = northFix.latitude,
                longitude = longitude + tenMetresLongitude,
                bearing = 90f,
                speedMps = 10f,
                elapsedRealtimeMs = 3_000L,
            )
        )

        val afterTurn = requireNotNull(smoother.positionAt(3_000L))

        assertEquals(beforeTurn.latitude, afterTurn.latitude, 0.000001)
        assertEquals(beforeTurn.longitude, afterTurn.longitude, 0.000001)
        assertEquals(beforeTurn.bearing, afterTurn.bearing, 0.1f)
        val turn = generateSequence(3_016L) { it + FRAME_MS }
            .takeWhile { it <= 4_600L }
            .map { requireNotNull(smoother.positionAt(it)).bearing }
            .toList()
        assertTrue(turn.zipWithNext().all { (a, b) -> shortestDelta(a, b) > -.001f })
        assertEquals(90f, turn.last(), 0.1f)
    }

    /**
     * Draws every frame from [start] to [until] at the display rate, feeding each
     * fix when its time comes. Returns the time and heading of each frame.
     */
    private fun drive(
        start: MapMotionSample,
        until: Long,
        vararg fixes: MapMotionSample,
    ): List<Pair<Long, Float>> {
        val smoother = MapMotionSmoother()
        smoother.add(start)
        val pending = fixes.toMutableList()
        val frames = mutableListOf<Pair<Long, Float>>()
        var time = start.elapsedRealtimeMs
        while (time <= until) {
            while (pending.isNotEmpty() && pending.first().elapsedRealtimeMs <= time) {
                smoother.add(pending.removeAt(0))
            }
            frames += time to requireNotNull(smoother.positionAt(time)).bearing
            time += FRAME_MS
        }
        return frames
    }

    /** Rotation speed between consecutive frames, in degrees per second. */
    private fun rates(frames: List<Pair<Long, Float>>): List<Float> =
        frames.zipWithNext { (_, a), (_, b) -> shortestDelta(a, b) / (FRAME_MS / 1_000f) }

    private fun shortestDelta(from: Float, to: Float): Float = ((to - from + 540f) % 360f) - 180f

    @Test
    fun `camera threshold accumulates sub-pixel movement`() {
        val previous = MapMotionSample(43.0, -8.0, 0f, 20f, 1_000L)
        val subPixel = previous.copy(latitude = 43.000001)
        val visible = previous.copy(latitude = 43.00001)

        assertEquals(false, subPixel.differsVisuallyFrom(previous, zoom = 16.0))
        assertEquals(true, visible.differsVisuallyFrom(previous, zoom = 16.0))
    }

    @Test
    fun `camera threshold preserves meaningful bearing changes`() {
        val previous = MapMotionSample(43.0, -8.0, 10f, 0f, 1_000L)
        val sameDirection = previous.copy(bearing = 10.1f)
        val changedDirection = previous.copy(bearing = 10.2f)

        assertEquals(false, sameDirection.differsVisuallyFrom(previous, zoom = 16.0))
        assertEquals(true, changedDirection.differsVisuallyFrom(previous, zoom = 16.0))
    }

    @Test
    fun `manual exploration pauses tracked camera updates`() {
        val rendered = MapMotionSample(43.0, -8.0, 10f, 0f, 1_000L)
        val tracking = MapCameraTrackingState()
        tracking.startExploration()

        assertEquals(
            false,
            tracking.shouldUpdate(
                frameDue = true,
                gestureActive = false,
                rendered = rendered,
                previous = null,
                zoom = 16.0,
            ),
        )
    }

    @Test
    fun `any manual camera gesture including zoom starts exploration`() {
        val tracking = MapCameraTrackingState()

        assertEquals(
            true,
            tracking.onCameraMoveStarted(
                MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE,
            ),
        )
        assertEquals(false, tracking.isFollowing)
    }

    @Test
    fun `recenter forces a camera update while vehicle is stationary`() {
        val stationary = MapMotionSample(43.0, -8.0, 10f, 0f, 1_000L)
        val tracking = MapCameraTrackingState()
        tracking.markUpdated()
        tracking.startExploration()
        tracking.recenter()

        assertEquals(
            true,
            tracking.shouldUpdate(
                frameDue = true,
                gestureActive = false,
                rendered = stationary,
                previous = stationary,
                zoom = 16.0,
            ),
        )
    }

    @Test
    fun `only one-finger movement starts manual exploration`() {
        assertEquals(true, shouldStartMapExploration(pointerCount = 1))
        assertEquals(false, shouldStartMapExploration(pointerCount = 2))
    }

    @Test
    fun `zooming out shrinks the vehicle marker without making it disappear`() {
        assertEquals(1f, mapVehicleMarkerScale(16.0, 16.0, false), 0f)
        assertEquals(.7071f, mapVehicleMarkerScale(15.0, 16.0, false), .0001f)
        assertEquals(.5f, mapVehicleMarkerScale(14.0, 16.0, false), 0f)
        assertEquals(.5f, mapVehicleMarkerScale(MAP_MINIMUM_ZOOM, 16.0, false), 0f)
        assertEquals(1f, mapVehicleMarkerScale(MAP_MAXIMUM_ZOOM, 16.0, false), 0f)
    }

    @Test
    fun `recenter restores full marker size even at minimum zoom`() {
        val tracking = MapCameraTrackingState()
        tracking.startExploration()
        assertEquals(.5f, mapVehicleMarkerScale(0.0, 16.0, tracking.isFollowing), 0f)

        tracking.recenter()

        assertEquals(1f, mapVehicleMarkerScale(0.0, 16.0, tracking.isFollowing), 0f)
        assertEquals(.5f, mapVehicleMarkerScale(7.0, 9.0, false), 0f)
    }
}
