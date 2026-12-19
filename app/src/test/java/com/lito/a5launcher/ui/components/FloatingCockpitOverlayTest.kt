package com.lito.a5launcher.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FloatingCockpitOverlayTest {

    @Test
    fun showsFloatingHudOnlyWhenLauncherIsBackgroundedEnabledAndPermitted() {
        assertTrue(
            shouldShowFloatingHud(
                launcherVisible = false,
                enabled = true,
                canDrawOverlays = true,
            ),
        )
        assertFalse(
            shouldShowFloatingHud(
                launcherVisible = true,
                enabled = true,
                canDrawOverlays = true,
            ),
        )
        assertFalse(
            shouldShowFloatingHud(
                launcherVisible = false,
                enabled = false,
                canDrawOverlays = true,
            ),
        )
        assertFalse(
            shouldShowFloatingHud(
                launcherVisible = false,
                enabled = true,
                canDrawOverlays = false,
            ),
        )
    }

    @Test
    fun hidesDockWhenDismissedForSessionWhileKeepingModalEligibility() {
        assertTrue(shouldShowFloatingHudDock(hudActive = true, dismissedForSession = false))
        assertFalse(shouldShowFloatingHudDock(hudActive = true, dismissedForSession = true))
        assertFalse(shouldShowFloatingHudDock(hudActive = false, dismissedForSession = false))
    }

    @Test
    fun parkingModalTakesPriorityOverClimateModal() {
        assertEquals(
            FloatingModalKind.PARKING,
            resolveFloatingModalKind(
                hudActive = true,
                parkingActive = true,
                climateActive = true,
            ),
        )
        assertEquals(
            FloatingModalKind.CLIMATE,
            resolveFloatingModalKind(
                hudActive = true,
                parkingActive = false,
                climateActive = true,
            ),
        )
        assertEquals(
            FloatingModalKind.NONE,
            resolveFloatingModalKind(
                hudActive = false,
                parkingActive = true,
                climateActive = true,
            ),
        )
    }

    @Test
    fun clampsRightDockedOverlayPositionInsideDisplayBounds() {
        assertEquals(
            8 to 8,
            clampRightDockedOverlayPosition(
                rightInset = -50,
                topInset = -20,
                viewWidth = 472,
                viewHeight = 440,
                screenWidth = 1920,
                screenHeight = 720,
                marginPx = 8,
            ),
        )
        assertEquals(
            1440 to 272,
            clampRightDockedOverlayPosition(
                rightInset = 1800,
                topInset = 700,
                viewWidth = 472,
                viewHeight = 440,
                screenWidth = 1920,
                screenHeight = 720,
                marginPx = 8,
            ),
        )
    }

    @Test
    fun clampsFloatingHudSizeWithinMinAndDisplayBounds() {
        val minClamped = clampFloatingHudSizeDp(
            widthDp = 80f,
            heightDp = 90f,
            maxWidthDp = 700f,
            maxHeightDp = 420f,
        )
        assertEquals(FLOATING_HUD_MIN_WIDTH_DP, minClamped.widthDp, 0.001f)
        assertEquals(FLOATING_HUD_MIN_HEIGHT_DP, minClamped.heightDp, 0.001f)

        val maxClamped = clampFloatingHudSizeDp(
            widthDp = 999f,
            heightDp = 999f,
            maxWidthDp = 620f,
            maxHeightDp = 410f,
        )
        assertEquals(620f, maxClamped.widthDp, 0.001f)
        assertEquals(410f, maxClamped.heightDp, 0.001f)

        val nanFallback = clampFloatingHudSizeDp(
            widthDp = Float.NaN,
            heightDp = Float.POSITIVE_INFINITY,
            maxWidthDp = 620f,
            maxHeightDp = 410f,
        )
        assertEquals(FLOATING_HUD_DEFAULT_WIDTH_DP, nanFallback.widthDp, 0.001f)
        assertEquals(FLOATING_HUD_DEFAULT_HEIGHT_DP, nanFallback.heightDp, 0.001f)
    }

    @Test
    fun computesProportionalContentScaleWithoutOverflowingNarrowAxis() {
        assertEquals(
            1.0f,
            computeHudContentScale(FLOATING_HUD_DEFAULT_WIDTH_DP, FLOATING_HUD_DEFAULT_HEIGHT_DP),
            0.001f,
        )
        assertEquals(
            1.5f,
            computeHudContentScale(
                FLOATING_HUD_DEFAULT_WIDTH_DP * 1.5f,
                FLOATING_HUD_DEFAULT_HEIGHT_DP * 1.5f,
            ),
            0.001f,
        )
        // Stretched wider only: content scale stays bounded by height so vertical layout never clips.
        assertEquals(
            1.0f,
            computeHudContentScale(
                FLOATING_HUD_DEFAULT_WIDTH_DP * 1.7f,
                FLOATING_HUD_DEFAULT_HEIGHT_DP,
            ),
            0.001f,
        )
    }

    @Test
    fun detectsResizeEdgesForExpandedAndCompactHud() {
        val bottomLeft = detectHudResizeEdges(
            localX = 12f,
            localY = 390f,
            viewWidth = 400,
            viewHeight = 400,
            edgeHitPx = 56f,
            allowVertical = true,
        )
        assertTrue(bottomLeft.left)
        assertTrue(bottomLeft.bottom)
        assertFalse(bottomLeft.right)
        assertFalse(bottomLeft.top)

        val center = detectHudResizeEdges(
            localX = 200f,
            localY = 200f,
            viewWidth = 400,
            viewHeight = 400,
            edgeHitPx = 56f,
            allowVertical = true,
        )
        assertFalse(center.any)

        val compactBottomLeft = detectHudResizeEdges(
            localX = 12f,
            localY = 140f,
            viewWidth = 400,
            viewHeight = 150,
            edgeHitPx = 56f,
            allowVertical = false,
        )
        assertTrue(compactBottomLeft.left)
        assertFalse(compactBottomLeft.bottom)
        assertFalse(compactBottomLeft.top)
    }

    @Test
    fun computesIndependentFreeWidthAndHeightResizeFromEdgesAndCorners() {
        // Bottom-left corner: width grows leftward independently of height growing downward.
        val corner = computeFreeResizeDrag(
            edges = HudResizeEdges(left = true, bottom = true),
            startWidthPx = 412,
            startHeightPx = 456,
            startRightInset = 28,
            startTopInset = 108,
            deltaX = -120f,
            deltaY = 60f,
            minWidthPx = 352,
            minHeightPx = 380,
            screenWidth = 2400,
            screenHeight = 896,
            marginPx = 16,
        )
        assertEquals(532, corner.widthPx)
        assertEquals(516, corner.heightPx)
        assertEquals(28, corner.rightInset)
        assertEquals(108, corner.topInset)

        // Right edge: left edge stays anchored while rightInset shrinks as width grows.
        val rightEdge = computeFreeResizeDrag(
            edges = HudResizeEdges(right = true),
            startWidthPx = 412,
            startHeightPx = 456,
            startRightInset = 200,
            startTopInset = 108,
            deltaX = 80f,
            deltaY = 50f,
            minWidthPx = 352,
            minHeightPx = 380,
            screenWidth = 2400,
            screenHeight = 896,
            marginPx = 16,
        )
        assertEquals(492, rightEdge.widthPx)
        assertEquals(456, rightEdge.heightPx)
        assertEquals(120, rightEdge.rightInset)
        assertEquals(108, rightEdge.topInset)

        // Top edge: bottom edge stays anchored while topInset shrinks as height grows upward.
        val topEdge = computeFreeResizeDrag(
            edges = HudResizeEdges(top = true),
            startWidthPx = 412,
            startHeightPx = 456,
            startRightInset = 28,
            startTopInset = 200,
            deltaX = 40f,
            deltaY = -70f,
            minWidthPx = 352,
            minHeightPx = 380,
            screenWidth = 2400,
            screenHeight = 896,
            marginPx = 16,
        )
        assertEquals(412, topEdge.widthPx)
        assertEquals(526, topEdge.heightPx)
        assertEquals(28, topEdge.rightInset)
        assertEquals(130, topEdge.topInset)
    }
}
