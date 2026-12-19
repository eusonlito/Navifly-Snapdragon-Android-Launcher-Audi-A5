package com.lito.a5launcher.ui.components

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class SystemDeviceDiagnosticsTest {

    @Test
    fun calculatesUsedBytesAndClampedFraction() {
        val cap = ByteCapacitySnapshot(
            totalBytes = 8L * 1024 * 1024 * 1024,
            availableBytes = 3L * 1024 * 1024 * 1024,
        )
        assertEquals(5L * 1024 * 1024 * 1024, cap.usedBytes)
        assertEquals(0.625f, cap.usedFraction, 0.001f)
        assertEquals(0f, ByteCapacitySnapshot(0L, 0L).usedFraction, 0.001f)
    }

    @Test
    fun formatsUsageLineWithTotalUsedAndFree() {
        val cap = ByteCapacitySnapshot(
            totalBytes = 256L * 1024 * 1024 * 1024,
            availableBytes = 200L * 1024 * 1024 * 1024,
        )
        assertEquals(
            "56.0 GB / 256 GB · 200 GB free",
            formatDeviceUsageLine(cap, freeLabel = "free", locale = Locale.US),
        )
        assertEquals(
            "—",
            formatDeviceUsageLine(ByteCapacitySnapshot(0L, 0L), freeLabel = "free", locale = Locale.US),
        )
    }

    @Test
    fun formatsUptimeAcrossMinutesHoursAndDays() {
        assertEquals("0m", formatDeviceUptime(0L))
        assertEquals("42m", formatDeviceUptime(42L * 60_000L))
        assertEquals("3h 15m", formatDeviceUptime((3L * 60 + 15) * 60_000L))
        assertEquals("2d 4h 5m", formatDeviceUptime(((2L * 24 + 4) * 60 + 5) * 60_000L))
    }

    @Test
    fun buildsCpuSummaryWithFallbackToHardware() {
        assertEquals(
            "SM6225 · 8 cores · arm64-v8a",
            buildCpuSummary(
                socModel = "SM6225",
                hardware = "qcom",
                coreCount = 8,
                primaryAbi = "arm64-v8a",
                coresLabel = "cores",
            ),
        )
        assertEquals(
            "ranchu · 4 núcleos · x86_64",
            buildCpuSummary(
                socModel = "unknown",
                hardware = "ranchu",
                coreCount = 4,
                primaryAbi = "x86_64",
                coresLabel = "núcleos",
            ),
        )
    }
}
