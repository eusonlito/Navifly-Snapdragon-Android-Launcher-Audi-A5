package com.lito.a5launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AdbWifiAutoControllerTest {
    @Test
    fun `normalizeWifiSsid strips quotes and rejects unknown or blank values`() {
        assertEquals("LitoPhone", normalizeWifiSsid("\"LitoPhone\""))
        assertEquals("My Hotspot", normalizeWifiSsid("  \"My Hotspot\"  "))
        assertEquals("CarNet", normalizeWifiSsid("CarNet"))
        assertNull(normalizeWifiSsid(null))
        assertNull(normalizeWifiSsid(""))
        assertNull(normalizeWifiSsid("   "))
        assertNull(normalizeWifiSsid("\"<unknown ssid>\""))
        assertNull(normalizeWifiSsid("<unknown ssid>"))
    }

    @Test
    fun `shouldAutoEnableAdbWifi triggers only on exact trusted SSID with permission while off`() {
        assertTrue(
            shouldAutoEnableAdbWifi(
                connectedSsid = "LitoPhone",
                trustedSsid = "LitoPhone",
                hasPermission = true,
                currentlyEnabled = false,
            ),
        )
        assertFalse(
            shouldAutoEnableAdbWifi(
                connectedSsid = "OtherWifi",
                trustedSsid = "LitoPhone",
                hasPermission = true,
                currentlyEnabled = false,
            ),
        )
        assertFalse(
            shouldAutoEnableAdbWifi(
                connectedSsid = "LitoPhone",
                trustedSsid = "LitoPhone",
                hasPermission = false,
                currentlyEnabled = false,
            ),
        )
        assertFalse(
            shouldAutoEnableAdbWifi(
                connectedSsid = "LitoPhone",
                trustedSsid = "LitoPhone",
                hasPermission = true,
                currentlyEnabled = true,
            ),
        )
        assertFalse(
            shouldAutoEnableAdbWifi(
                connectedSsid = null,
                trustedSsid = "LitoPhone",
                hasPermission = true,
                currentlyEnabled = false,
            ),
        )
        assertFalse(
            shouldAutoEnableAdbWifi(
                connectedSsid = "LitoPhone",
                trustedSsid = null,
                hasPermission = true,
                currentlyEnabled = false,
            ),
        )
    }

    @Test
    fun `formatAdbEndpoint validates host and port`() {
        assertEquals("10.65.220.120:38051", formatAdbEndpoint("10.65.220.120", 38051))
        assertNull(formatAdbEndpoint(null, 38051))
        assertNull(formatAdbEndpoint("", 38051))
        assertNull(formatAdbEndpoint("10.65.220.120", 0))
        assertNull(formatAdbEndpoint("10.65.220.120", -1))
    }
}
