package com.lito.a5launcher

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RootSystemTweaksManagerTest {
    @Test
    fun `shouldRunBootTweaksForBootCount runs once per cold boot`() {
        assertTrue(shouldRunBootTweaksForBootCount(currentBootCount = 42, lastAppliedBootCount = -1))
        assertTrue(shouldRunBootTweaksForBootCount(currentBootCount = 43, lastAppliedBootCount = 42))
        assertFalse(shouldRunBootTweaksForBootCount(currentBootCount = 42, lastAppliedBootCount = 42))
        assertTrue(shouldRunBootTweaksForBootCount(currentBootCount = -1, lastAppliedBootCount = -1))
    }

    @Test
    fun `buildBootTweaksScript validates package name and checks overlays before restarting SystemUI`() {
        val script = buildBootTweaksScript("com.lito.a5launcher")
        assertNotNull(script)
        assertTrue(script!!.contains("force_resizable_activities"))
        assertTrue(script.contains("ACCESS_RESTRICTED_SETTINGS"))
        assertTrue(script.contains("WRITE_SECURE_SETTINGS"))
        assertTrue(script.contains("com.txznet.weather"))
        assertTrue(script.contains("SplitSnapMode"))
        assertTrue(script.contains("SplitFreeSnap"))
        assertFalse(script.contains("HideVolte"))
        assertFalse(script.contains("config_display_volte"))
        assertTrue(script.contains("if [ \"\$NEED_RESTART\" = \"1\" ]; then"))
        assertTrue(script.contains("TWEAKS_OK snap="))

        assertNull(buildBootTweaksScript("com.lito.a5launcher; rm -rf /"))
        assertNull(buildBootTweaksScript(""))
    }

    @Test
    fun `parseTweaksResultMarker recognizes confirmation line`() {
        assertTrue(parseTweaksResultMarker("TWEAKS_OK snap=0 free=true restarted=0"))
        assertTrue(
            parseTweaksResultMarker(
                "some warning\nTWEAKS_OK snap=0 free=true restarted=1\n",
            ),
        )
        assertFalse(parseTweaksResultMarker(""))
        assertFalse(parseTweaksResultMarker("error: permission denied"))
    }
}
