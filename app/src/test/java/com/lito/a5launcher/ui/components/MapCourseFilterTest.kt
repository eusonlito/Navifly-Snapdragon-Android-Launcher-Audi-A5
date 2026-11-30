package com.lito.a5launcher.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MapCourseFilterTest {
    @Test
    fun `recorded straight road keeps one course despite GPS noise`() {
        val filter = MapCourseFilter()
        // Course and speed of 24 consecutive fixes on a straight street, as recorded in the car.
        val fixes = listOf(
            184.7f to 9.3f, 186.1f to 11.2f, 187.2f to 11.9f, 188.0f to 10.5f,
            188.7f to 11.1f, 186.7f to 12.1f, 187.4f to 12.5f, 186.9f to 12.5f,
            187.0f to 12.6f, 188.1f to 12.8f, 187.6f to 12.7f, 188.7f to 12.3f,
            188.8f to 11.8f, 188.2f to 11.5f, 188.5f to 10.7f, 190.4f to 10.7f,
            190.6f to 11.5f, 188.7f to 11.0f, 190.8f to 12.0f, 183.3f to 11.8f,
            187.2f to 12.7f, 186.8f to 12.1f, 190.7f to 11.0f, 192.3f to 10.1f,
        )

        val courses = fixes.map { (bearing, speed) -> filter.accept(bearing, speed) }

        courses.forEach { assertEquals(184.7f, it, .001f) }
    }

    @Test
    fun `clear turn is followed on the fix that reports it`() {
        val filter = MapCourseFilter()
        filter.accept(0f, 10f)

        assertEquals(40f, filter.accept(40f, 10f), .001f)
        assertEquals(80f, filter.accept(80f, 10f), .001f)
    }

    @Test
    fun `turn across north takes the short way`() {
        val filter = MapCourseFilter()
        filter.accept(350f, 10f)

        assertEquals(10f, filter.accept(10f, 10f), .001f)
        assertEquals(340f, filter.accept(340f, 10f), .001f)
    }

    @Test
    fun `gentle noisy curve is followed without ever turning back`() {
        val filter = MapCourseFilter()
        filter.accept(0f, 14f)
        // Three degrees per second, each fix off by up to a degree and a half.
        val noise = listOf(
            .8f, -1.2f, .3f, 1.5f, -.7f, -1.4f, 1.1f, .2f, -.9f, 1.3f,
            -.4f, .6f, -1.5f, 1f, .1f, -1.1f, 1.4f, -.2f, .7f, -1.3f,
        )
        val courses = noise.mapIndexed { index, error ->
            filter.accept((index + 1) * 3f + error, 14f)
        }

        assertTrue(courses.zipWithNext().all { (a, b) -> b >= a })
        courses.forEachIndexed { index, course ->
            val behind = (index + 1) * 3f - course
            assertTrue("fix $index is $behind behind", behind in -2f..6f)
        }
    }

    @Test
    fun `fix that pulls back after a turn holds the course instead of swinging`() {
        val filter = MapCourseFilter()
        filter.accept(0f, 12f)
        filter.accept(40f, 12f)

        val courses = listOf(38f, 41f, 39f, 42f, 38.5f).map { filter.accept(it, 12f) }

        courses.forEach { assertEquals(40f, it, .001f) }
    }

    @Test
    fun `slower driving tolerates the larger error of its fixes`() {
        val fast = MapCourseFilter().apply { accept(0f, 30f) }
        val slow = MapCourseFilter().apply { accept(0f, 5f) }

        // Six degrees are a change of course on a motorway and noise in a car park.
        assertTrue(fast.accept(6f, 30f) > 5f)
        assertEquals(0f, slow.accept(6f, 5f), .001f)
    }

    @Test
    fun `course is held below the speed at which GPS measures it`() {
        val filter = MapCourseFilter()
        filter.accept(0f, 10f)

        assertEquals(0f, filter.accept(90f, 1f), .001f)
        assertEquals(0f, filter.course!!, .001f)
    }

    @Test
    fun `reset starts again from the next fix`() {
        val filter = MapCourseFilter()
        filter.accept(0f, 10f)
        filter.reset()

        assertEquals(null, filter.course)
        assertEquals(3f, filter.accept(3f, 10f), .001f)
    }
}
