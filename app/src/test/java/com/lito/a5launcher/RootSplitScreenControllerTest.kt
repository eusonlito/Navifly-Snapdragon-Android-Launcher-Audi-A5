package com.lito.a5launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RootSplitScreenControllerTest {
    @Test
    fun `validates package and component names strictly before shell interpolation`() {
        assertTrue(isSafePackageName("com.waze"))
        assertTrue(isSafePackageName("com.google.android.apps.maps"))
        assertTrue(isSafePackageName("com.lito.a5launcher"))
        assertFalse(isSafePackageName("com.waze; rm -rf /"))
        assertFalse(isSafePackageName("com.waze/.Main"))
        assertFalse(isSafePackageName("com.waze'$(id)"))
        assertFalse(isSafePackageName(""))

        assertTrue(isSafeFlattenedComponent("com.waze/.FreeMapAppActivity"))
        assertTrue(isSafeFlattenedComponent("com.lito.a5launcher/.SplitCockpitActivity"))
        assertFalse(isSafeFlattenedComponent("com.waze/.Main; rm -rf /"))
        assertFalse(isSafeFlattenedComponent("com.waze"))
    }

    @Test
    fun `builds atomic WMShell moveToSideStage script with warm reuse and cold-start ordering`() {
        val script = buildWmshellSplitScript(
            sidePackageName = "com.waze",
            sideComponent = "com.waze/.FreeMapAppActivity",
            compactTargetX = null,
        )
        assertNotNull(script)
        assertTrue(script!!.contains("find_running_side_id"))
        assertTrue(script.contains("com\\.waze/.*topActivity="))
        assertTrue(script.contains("am start -W --activity-no-animation -f 0x10010000 -n \"com.waze/.FreeMapAppActivity\""))
        assertTrue(script.contains("am start -W --activity-no-animation -f 0x10010000 -n \"com.lito.a5launcher/.SplitCockpitActivity\""))
        assertTrue(script.contains("ALREADY_PAIRED=1"))
        assertTrue(script.contains("WMShell splitscreen moveToSideStage"))
        assertTrue(script.contains("WMShell splitscreen removeFromSideStage"))
        assertTrue(script.contains("SplitCockpitActivity.*visible=true.*topActivity="))
        assertFalse(script.contains("Splitscreen.startTask"))
        assertFalse(script.contains("input swipe"))

        val withSwipe = buildWmshellSplitScript(
            sidePackageName = "com.waze",
            sideComponent = "com.waze/.FreeMapAppActivity",
            compactTargetX = 516,
        )
        assertNotNull(withSwipe)
        assertTrue(withSwipe!!.contains("input swipe"))
        assertTrue(withSwipe.contains("516"))
        assertTrue(withSwipe.contains("config_dockedStackDividerSnapMode"))

        assertNull(
            buildWmshellSplitScript(
                sidePackageName = "bad package",
                sideComponent = "com.waze/.FreeMapAppActivity",
            ),
        )
        assertNull(
            buildWmshellSplitScript(
                sidePackageName = "com.waze",
                sideComponent = "bad component",
            ),
        )
    }

    @Test
    fun `builds OEM exit split broadcast keeping mainSide true`() {
        assertEquals(
            "am broadcast -a com.szchoiceway.systemui.Splitscreen.exit --ez mainSide true",
            buildOemSplitExitCommand(),
        )
    }

    @Test
    fun `detects uid 0 root identity output cleanly`() {
        assertTrue(isRootIdentityOutput("uid=0(root) gid=0(root) context=u:r:magisk:s0"))
        assertFalse(isRootIdentityOutput("uid=10140(u0_a140) gid=10140(u0_a140)"))
        assertFalse(isRootIdentityOutput(""))
    }
}
