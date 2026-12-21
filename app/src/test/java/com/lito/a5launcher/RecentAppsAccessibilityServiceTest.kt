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
}
