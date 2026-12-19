package com.lito.a5launcher.ui.components

import com.lito.a5launcher.model.DoorStatus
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
    fun resolvesCompactAlertSeverityForIndicatorDot() {
        assertEquals(
            CompactAlertLevel.NONE,
            resolveCompactAlertLevel(
                doors = DoorStatus(),
                seatbeltAlert = false,
                parkingBrake = false,
                fuelLitres = 35,
            ),
        )
        assertEquals(
            CompactAlertLevel.WARNING,
            resolveCompactAlertLevel(
                doors = DoorStatus(),
                seatbeltAlert = false,
                parkingBrake = false,
                fuelLitres = 22,
            ),
        )
        assertEquals(
            CompactAlertLevel.CRITICAL,
            resolveCompactAlertLevel(
                doors = DoorStatus(driverOpen = true),
                seatbeltAlert = false,
                parkingBrake = false,
                fuelLitres = 35,
            ),
        )
        assertEquals(
            CompactAlertLevel.CRITICAL,
            resolveCompactAlertLevel(
                doors = DoorStatus(),
                seatbeltAlert = true,
                parkingBrake = false,
                fuelLitres = 35,
            ),
        )
        assertEquals(
            CompactAlertLevel.CRITICAL,
            resolveCompactAlertLevel(
                doors = DoorStatus(),
                seatbeltAlert = false,
                parkingBrake = true,
                fuelLitres = 35,
            ),
        )
        assertEquals(
            CompactAlertLevel.CRITICAL,
            resolveCompactAlertLevel(
                doors = DoorStatus(),
                seatbeltAlert = false,
                parkingBrake = false,
                fuelLitres = 4,
            ),
        )
    }

    @Test
    fun clampsAndStepsFloatingHudScaleWithinConfiguredBounds() {
        assertEquals(FLOATING_HUD_MIN_SCALE, clampFloatingHudScale(0.25f), 0.0001f)
        assertEquals(FLOATING_HUD_MAX_SCALE, clampFloatingHudScale(2.50f), 0.0001f)
        assertEquals(
            FLOATING_HUD_DENSE_MAX_SCALE,
            clampFloatingHudScale(1.90f, maxScale = FLOATING_HUD_DENSE_MAX_SCALE),
            0.0001f,
        )
        assertEquals(FLOATING_HUD_DEFAULT_SCALE, clampFloatingHudScale(Float.NaN), 0.0001f)
        assertEquals(1.23f, clampFloatingHudScale(1.234f), 0.0001f)

        assertEquals(
            1.10f,
            stepFloatingHudScale(FLOATING_HUD_DEFAULT_SCALE, FLOATING_HUD_SCALE_STEP),
            0.0001f,
        )
        assertEquals(
            0.90f,
            stepFloatingHudScale(FLOATING_HUD_DEFAULT_SCALE, -FLOATING_HUD_SCALE_STEP),
            0.0001f,
        )
        assertEquals(
            FLOATING_HUD_MAX_SCALE,
            stepFloatingHudScale(FLOATING_HUD_MAX_SCALE, FLOATING_HUD_SCALE_STEP),
            0.0001f,
        )
    }

    @Test
    fun computesDraggedHudScaleFromBottomLeftCornerMotion() {
        val enlarged = computeDraggedHudScale(
            startScale = 1.00f,
            startWidthPx = 400,
            startHeightPx = 400,
            deltaX = -100f,
            deltaY = 100f,
        )
        assertEquals(1.25f, enlarged, 0.0001f)

        val shrunk = computeDraggedHudScale(
            startScale = 1.20f,
            startWidthPx = 480,
            startHeightPx = 480,
            deltaX = 96f,
            deltaY = -96f,
        )
        assertEquals(0.96f, shrunk, 0.0001f)

        val clampedMax = computeDraggedHudScale(
            startScale = 1.40f,
            startWidthPx = 400,
            startHeightPx = 400,
            deltaX = -400f,
            deltaY = 400f,
        )
        assertEquals(FLOATING_HUD_MAX_SCALE, clampedMax, 0.0001f)

        assertEquals(
            1.10f,
            computeDraggedHudScale(
                startScale = 1.10f,
                startWidthPx = 0,
                startHeightPx = 400,
                deltaX = -50f,
                deltaY = 50f,
            ),
            0.0001f,
        )
    }
}
