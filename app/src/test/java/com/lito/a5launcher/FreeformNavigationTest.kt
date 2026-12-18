package com.lito.a5launcher

import android.content.Intent
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FreeformNavigationTest {

    @Test
    fun acceptsPositiveMapSlotBoundsOnly() {
        assertTrue(FreeformNavigation.isValidBounds(left = 120, top = 0, right = 2004, bottom = 896))
        assertFalse(FreeformNavigation.isValidBounds(left = 120, top = 0, right = 120, bottom = 896))
        assertFalse(FreeformNavigation.isValidBounds(left = 120, top = 896, right = 2004, bottom = 896))
        assertFalse(FreeformNavigation.isValidBounds(left = 2004, top = 0, right = 120, bottom = 896))
    }

    @Test
    fun distinguishesExternalHomePressFromInternalSuspend() {
        assertTrue(
            FreeformNavigation.isExternalHomeAction(
                action = Intent.ACTION_MAIN,
                hasHomeCategory = true,
                isInternalSuspend = false,
            ),
        )
        assertFalse(
            FreeformNavigation.isExternalHomeAction(
                action = Intent.ACTION_MAIN,
                hasHomeCategory = true,
                isInternalSuspend = true,
            ),
        )
        assertFalse(
            FreeformNavigation.isExternalHomeAction(
                action = Intent.ACTION_VIEW,
                hasHomeCategory = true,
                isInternalSuspend = false,
            ),
        )
        assertFalse(
            FreeformNavigation.isExternalHomeAction(
                action = Intent.ACTION_MAIN,
                hasHomeCategory = false,
                isInternalSuspend = false,
            ),
        )
    }
}
