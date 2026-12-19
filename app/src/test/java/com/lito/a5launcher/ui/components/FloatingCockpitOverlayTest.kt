package com.lito.a5launcher.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FloatingCockpitOverlayTest {

    @Test
    fun floatingHudShowsOnlyWhenLauncherIsBackgroundedEnabledAndPermitted() {
        assertTrue(shouldShowFloatingHud(launcherVisible = false, enabled = true, canDrawOverlays = true))
        assertFalse(shouldShowFloatingHud(launcherVisible = true, enabled = true, canDrawOverlays = true))
        assertFalse(shouldShowFloatingHud(launcherVisible = false, enabled = false, canDrawOverlays = true))
        assertFalse(shouldShowFloatingHud(launcherVisible = false, enabled = true, canDrawOverlays = false))
    }

    @Test
    fun parkingOverlayTakesPriorityOverClimateWhenBothAreActive() {
        assertEquals(
            FloatingModalKind.PARKING,
            resolveFloatingModalKind(hudActive = true, parkingActive = true, climateActive = true),
        )
        assertEquals(
            FloatingModalKind.CLIMATE,
            resolveFloatingModalKind(hudActive = true, parkingActive = false, climateActive = true),
        )
        assertEquals(
            FloatingModalKind.NONE,
            resolveFloatingModalKind(hudActive = false, parkingActive = true, climateActive = true),
        )
    }

    @Test
    fun clampsDraggedOverlayInsideDisplayBounds() {
        assertEquals(
            8 to 8,
            clampOverlayPosition(
                x = -120,
                y = -40,
                viewWidth = 460,
                viewHeight = 140,
                screenWidth = 2400,
                screenHeight = 896,
            ),
        )
        assertEquals(
            1932 to 748,
            clampOverlayPosition(
                x = 2600,
                y = 1100,
                viewWidth = 460,
                viewHeight = 140,
                screenWidth = 2400,
                screenHeight = 896,
            ),
        )
    }

    @Test
    fun placesDefaultHudAtTopRightClearOfStatusBar() {
        assertEquals(
            1900 to 76,
            defaultHudPosition(
                screenWidth = 2400,
                hudWidthPx = 464,
                topMarginPx = 76,
                rightMarginPx = 36,
            ),
        )
    }
}
