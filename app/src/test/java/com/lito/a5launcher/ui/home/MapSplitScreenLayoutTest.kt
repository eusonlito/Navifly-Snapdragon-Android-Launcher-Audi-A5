package com.lito.a5launcher.ui.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MapSplitScreenLayoutTest {
    @Test
    fun `command rail keeps identical width across full screen and 20-80 split screen`() {
        val fullScreenRail = mapCommandRailWidthDp(heightDp = 448f, availableWidthDp = 1200f)
        val halfSplitRail = mapCommandRailWidthDp(heightDp = 448f, availableWidthDp = 600f)
        val narrowSplitRail = mapCommandRailWidthDp(heightDp = 448f, availableWidthDp = 240f)

        assertEquals(60f, fullScreenRail, 0.05f)
        assertEquals(fullScreenRail, halfSplitRail, 0.01f)
        assertEquals(fullScreenRail, narrowSplitRail, 0.01f)
    }

    @Test
    fun `command rail clamps gracefully on very narrow widths`() {
        val tinyRail = mapCommandRailWidthDp(heightDp = 448f, availableWidthDp = 150f)
        assertEquals(45f, tinyRail, 0.01f)
    }

    @Test
    fun `split value scale stays 1x at normal column width and shrinks gently when narrower`() {
        assertEquals(1.0f, mapSplitValueScale(240f), 0.001f)
        assertEquals(1.0f, mapSplitValueScale(198f), 0.001f)
        val scaleAt20Pct = mapSplitValueScale(179f)
        assertTrue("Expected gentle scale around 0.90, got $scaleAt20Pct", scaleAt20Pct in 0.88f..0.92f)
        assertEquals(0.76f, mapSplitValueScale(120f), 0.001f)
    }
}
