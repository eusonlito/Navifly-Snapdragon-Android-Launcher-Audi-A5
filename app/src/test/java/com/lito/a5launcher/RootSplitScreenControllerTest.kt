package com.lito.a5launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RootSplitScreenControllerTest {
    @Test
    fun `validates flattened component names strictly before shell interpolation`() {
        assertTrue(isSafeFlattenedComponent("com.lito.a5launcher/.SplitCockpitActivity"))
        assertTrue(isSafeFlattenedComponent("com.waze/.FreeMapAppActivity"))
        assertTrue(isSafeFlattenedComponent("com.waze/com.waze.FreeMapAppActivity"))
        assertFalse(isSafeFlattenedComponent("com.waze/.Main; rm -rf /"))
        assertFalse(isSafeFlattenedComponent("com.waze/.Main'$(id)"))
        assertFalse(isSafeFlattenedComponent("com.waze"))
        assertFalse(isSafeFlattenedComponent(""))
    }

    @Test
    fun `builds OEM split start broadcast command with clamped split ratio`() {
        val cmd = buildOemSplitStartCommand(
            mainComponent = "com.lito.a5launcher/.SplitCockpitActivity",
            sideComponent = "com.waze/.FreeMapAppActivity",
            splitRatio = 0.205f,
        )
        assertEquals(
            "am broadcast -a com.szchoiceway.systemui.Splitscreen.startTask " +
                "--es mainTask 'com.lito.a5launcher/.SplitCockpitActivity' " +
                "--es sideTask 'com.waze/.FreeMapAppActivity' " +
                "--ef splitRatio 0.205",
            cmd,
        )

        val clampedLow = buildOemSplitStartCommand(
            mainComponent = "com.lito.a5launcher/.SplitCockpitActivity",
            sideComponent = "com.waze/.FreeMapAppActivity",
            splitRatio = 0.05f,
        )
        assertTrue(clampedLow!!.endsWith("--ef splitRatio 0.180"))

        assertNull(
            buildOemSplitStartCommand(
                mainComponent = "com.lito.a5launcher/.SplitCockpitActivity",
                sideComponent = "bad component",
            ),
        )
    }

    @Test
    fun `detects uid 0 root identity output cleanly`() {
        assertTrue(isRootIdentityOutput("uid=0(root) gid=0(root) context=u:r:magisk:s0"))
        assertFalse(isRootIdentityOutput("uid=10140(u0_a140) gid=10140(u0_a140)"))
        assertFalse(isRootIdentityOutput(""))
    }
}
