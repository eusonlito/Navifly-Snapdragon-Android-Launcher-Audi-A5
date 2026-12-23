package com.lito.a5launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecentAppsAccessibilityServiceTest {
    private val full = "com.lito.a5launcher/com.lito.a5launcher.RecentAppsAccessibilityService"
    private val short = "com.lito.a5launcher/.RecentAppsAccessibilityService"

    @Test
    fun `containsAccessibilityService matches full or short component names`() {
        assertTrue(containsAccessibilityService(full, full, short))
        assertTrue(containsAccessibilityService(short, full, short))
        assertTrue(containsAccessibilityService("com.other/.Svc:$short:com.third/.Svc", full, short))
        assertFalse(containsAccessibilityService(null, full, short))
        assertFalse(containsAccessibilityService("", full, short))
        assertFalse(containsAccessibilityService("com.other/.Svc", full, short))
    }

    @Test
    fun `appendAccessibilityService preserves existing services without duplicating`() {
        assertEquals(full, appendAccessibilityService(null, full, short))
        assertEquals(full, appendAccessibilityService("", full, short))
        assertEquals(
            "com.other/.Svc:$full",
            appendAccessibilityService("com.other/.Svc", full, short),
        )
        assertEquals(
            "com.other/.Svc:$short",
            appendAccessibilityService("com.other/.Svc:$short", full, short),
        )
        assertEquals(
            "com.other/.Svc:$full",
            appendAccessibilityService("com.other/.Svc:$full", full, short),
        )
    }

    @Test
    fun `isSplitActionLabel matches localized split screen actions`() {
        assertTrue(isSplitActionLabel("Pantalla dividida"))
        assertTrue(isSplitActionLabel("Split screen"))
        assertTrue(isSplitActionLabel("Split"))
        assertTrue(isSplitActionLabel("Dividir"))
        assertTrue(isSplitActionLabel("Divideix"))
        assertFalse(isSplitActionLabel(null))
        assertFalse(isSplitActionLabel(""))
        assertFalse(isSplitActionLabel("Información de la aplicación"))
        assertFalse(isSplitActionLabel("Cerrar"))
    }

    @Test
    fun `isCloseActionLabel matches close and dismiss labels`() {
        assertTrue(isCloseActionLabel("Cerrar"))
        assertTrue(isCloseActionLabel("Close"))
        assertTrue(isCloseActionLabel("Dismiss"))
        assertFalse(isCloseActionLabel("Pantalla dividida"))
        assertFalse(isCloseActionLabel(null))
    }

    @Test
    fun `isCompactDividerActionLabel matches localized 30 percent divider actions`() {
        assertTrue(isCompactDividerActionLabel("Left 30%"))
        assertTrue(isCompactDividerActionLabel("Pantalla esquerra al 30%"))
        assertTrue(isCompactDividerActionLabel("Venstre 30 %"))
        assertTrue(isCompactDividerActionLabel("Mover divisor al 30% izquierda"))
        assertFalse(isCompactDividerActionLabel("Left 70%"))
        assertFalse(isCompactDividerActionLabel("Left 50%"))
        assertFalse(isCompactDividerActionLabel("Left full"))
        assertFalse(isCompactDividerActionLabel(null))
        assertFalse(isCompactDividerActionLabel(""))
    }

    @Test
    fun `computeSplitDividerTargetX and shouldDragSplitDivider target 20-80 safely`() {
        val target2400 = computeSplitDividerTargetX(2400)
        assertEquals(516f, target2400, 0.5f)
        assertTrue(shouldDragSplitDivider(dividerCenterX = 1200, targetX = target2400))
        assertFalse(shouldDragSplitDivider(dividerCenterX = 480, targetX = target2400))
        assertEquals(2400f * 0.18f, computeSplitDividerTargetX(2400, 0.05f), 0.5f)
        assertEquals(2400f * 0.50f, computeSplitDividerTargetX(2400, 0.90f), 0.5f)
    }

    @Test
    fun `canDragSplitDividerToCompactRatio only allows drag when custom snap overlay is active`() {
        assertTrue(canDragSplitDividerToCompactRatio(snapMode = 0, freeSnapEnabled = false))
        assertTrue(canDragSplitDividerToCompactRatio(snapMode = 0, freeSnapEnabled = true))
        assertTrue(canDragSplitDividerToCompactRatio(snapMode = 2, freeSnapEnabled = true))
        assertFalse(canDragSplitDividerToCompactRatio(snapMode = 2, freeSnapEnabled = false))
        assertFalse(canDragSplitDividerToCompactRatio(snapMode = 1, freeSnapEnabled = false))
        assertFalse(canDragSplitDividerToCompactRatio(snapMode = null, freeSnapEnabled = null))
    }
}
