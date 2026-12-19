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
}
