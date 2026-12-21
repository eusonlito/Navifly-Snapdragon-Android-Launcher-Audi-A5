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
        assertNull(formatAdbEndpoint("10.65.220.120", 70000))
    }

    @Test
    fun `parseAdbPort parses valid TCP ports and rejects invalid values`() {
        assertEquals(38051, parseAdbPort("38051"))
        assertEquals(5555, parseAdbPort("  5555  "))
        assertEquals(1, parseAdbPort("1"))
        assertEquals(65535, parseAdbPort("65535"))
        assertNull(parseAdbPort(null))
        assertNull(parseAdbPort(""))
        assertNull(parseAdbPort("0"))
        assertNull(parseAdbPort("-1"))
        assertNull(parseAdbPort("65536"))
        assertNull(parseAdbPort("abc"))
    }

    @Test
    fun `resolveAdbEndpointFromProperties prefers TLS port then TCP port`() {
        assertEquals(
            "10.65.220.120:41235",
            resolveAdbEndpointFromProperties("10.65.220.120", "41235", "5555"),
        )
        assertEquals(
            "10.65.220.120:5555",
            resolveAdbEndpointFromProperties("10.65.220.120", "", "5555"),
        )
        assertEquals(
            "10.65.220.120:5555",
            resolveAdbEndpointFromProperties("10.65.220.120", "-1", "5555"),
        )
        assertNull(resolveAdbEndpointFromProperties("10.65.220.120", "", "-1"))
        assertNull(resolveAdbEndpointFromProperties(null, "41235", "5555"))
    }
}
