package com.lito.a5launcher.obd

import com.lito.a5launcher.MemorySharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ObdProtocolDecoderTest {

    @Test
    fun parsesSupportedPidBitmapsAndChecksIndividualPids() {
        val bitmap01 = ObdProtocolDecoder.parseSupportedPidsBitmap("SEARCHING...\r4100BE3FA813\r\r>", 0x00)
        val bitmap41 = ObdProtocolDecoder.parseSupportedPidsBitmap("41 40 00 00 00 04", 0x40)

        assertEquals(0xBE3FA813L, bitmap01)
        assertEquals(0x00000004L, bitmap41)

        val info = ObdAdapterInfo(
            supportedPidBitmap01_20 = bitmap01!!,
            supportedPidBitmap41_60 = bitmap41!!,
        )
        assertTrue(info.supportsMode01Pid(0x04)) // Engine load
        assertTrue(info.supportsMode01Pid(0x05)) // Coolant temp
        assertTrue(info.supportsMode01Pid(0x0C)) // RPM
        assertTrue(info.supportsMode01Pid(0x10)) // MAF
        assertTrue(info.supportsMode01Pid(0x5E)) // Fuel rate (bit 2 -> 0x04 in 41..60)
        assertFalse(info.supportsMode01Pid(0x5D))
    }

    @Test
    fun parsesPid5EFuelRatePid9DFuelRateAndUdsF45E() {
        // 01 5E: 0x008C = 140 -> 140 * 0.05 = 7.00 L/h
        assertEquals(7.0, ObdProtocolDecoder.parseFuelRatePid5E("415E008C")!!, 0.001)
        // 01 5E idle: 0x000E = 14 -> 0.70 L/h
        assertEquals(0.7, ObdProtocolDecoder.parseFuelRatePid5E("41 5E 00 0E")!!, 0.001)
        assertNull(ObdProtocolDecoder.parseFuelRatePid5E("NO DATA"))

        // 01 9D: 0x0032 = 50 -> 1.0 g/s -> 3600 / 835 = 4.311 L/h
        assertEquals(4.311, ObdProtocolDecoder.parseFuelRatePid9D("419D00320000")!!, 0.01)

        // UDS 22 F4 5E: 62 F4 5E 00 64 -> 100 * 0.05 = 5.0 L/h
        assertEquals(5.0, ObdProtocolDecoder.parseUdsFuelRateF45E("62F45E0064")!!, 0.001)
        // Negative UDS response 7F 22 31 (requestOutOfRange)
        assertNull(ObdProtocolDecoder.parseUdsFuelRateF45E("7F2231"))
    }

    @Test
    fun parsesCoolantLoadMafMapRpmLambdaAndBatteryVoltage() {
        assertEquals(90.0, ObdProtocolDecoder.parseCoolantTempCelsius("410582")!!, 0.001)
        assertEquals(50.196, ObdProtocolDecoder.parseEngineLoadPercent("410480")!!, 0.01)
        assertEquals(185, ObdProtocolDecoder.parseIntakeManifoldPressureKpa("410BB9"))
        assertEquals(1500, ObdProtocolDecoder.parseRpm("410C1770"))
        assertEquals(32.5, ObdProtocolDecoder.parseMafGramsPerSec("41100CB2")!!, 0.01)
        // Lambda 1.25 -> raw = 1.25 * 32768 = 40960 = 0xA000
        assertEquals(1.25, ObdProtocolDecoder.parseWidebandLambda("4124A0000000", 0x24)!!, 0.001)
        assertEquals(14.3, ObdProtocolDecoder.parseBatteryVoltage("14.3V\r>")!!, 0.001)
    }

    @Test
    fun computesDieselFuelFlowFromUnsaturatedMafAndLambdaAndRejectsSaturatedLeanIdle() {
        // 30 g/s air at lambda 1.3 (AFR = 18.85) -> 1.5915 g/s -> 6.86 L/h
        val flow = ObdProtocolDecoder.dieselFuelFlowFromMafAndLambda(
            mafGramsPerSec = 30.0,
            lambdaEquivalenceRatio = 1.3,
        )
        assertEquals(6.86, flow!!, 0.05)

        // Saturated lean idle lambda (~1.99) must return null so DFCO / physics model handles it
        assertNull(
            ObdProtocolDecoder.dieselFuelFlowFromMafAndLambda(
                mafGramsPerSec = 10.0,
                lambdaEquivalenceRatio = 1.99,
            ),
        )
    }

    @Test
    fun handlesIsoTpMultiframeHexExtraction() {
        val raw = "00A\r0:62F45E006400\r1:000000000000\r>"
        assertEquals(5.0, ObdProtocolDecoder.parseUdsFuelRateF45E(raw)!!, 0.001)
    }

    @Test
    fun identifiesRecommendedVgateAndObdAdapterNames() {
        assertTrue(ObdKnownProfiles.isRecommendedAdapterName("IOS-Vlink"))
        assertTrue(ObdKnownProfiles.isRecommendedAdapterName("Android-Vlink"))
        assertTrue(ObdKnownProfiles.isRecommendedAdapterName("Vgate iCar Pro"))
        assertTrue(ObdKnownProfiles.isRecommendedAdapterName("OBDII"))
        assertFalse(ObdKnownProfiles.isRecommendedAdapterName("Mi Band 7"))
        assertFalse(ObdKnownProfiles.isRecommendedAdapterName(null))
    }

    @Test
    fun liveTelemetryFreshnessRejectsStaleSamples() {
        val telemetry = ObdLiveTelemetry(
            fuelFlowLitresPerHour = 5.4,
            fuelRateSource = ObdFuelRateSource.PID_5E_FUEL_RATE,
            coolantTempCelsius = 88.0,
            updatedAtElapsedMs = 10_000L,
            fuelUpdatedAtElapsedMs = 10_000L,
            coolantUpdatedAtElapsedMs = 10_000L,
        )
        assertEquals(5.4, telemetry.freshFuelFlowLitresPerHour(12_000L)!!, 0.001)
        assertNull(telemetry.freshFuelFlowLitresPerHour(14_000L))
        assertEquals(88.0, telemetry.freshCoolantTempCelsius(20_000L)!!, 0.001)
        assertNull(telemetry.freshCoolantTempCelsius(30_000L))
    }

    @Test
    fun settingsStorePersistsDefaultsAndConfiguredAdapter() {
        val prefs = MemorySharedPreferences()
        val store = ObdSettingsStore(prefs)

        assertEquals(ObdSettings(), store.read())
        assertFalse(store.read().enabled)

        val configured = ObdSettings(
            enabled = true,
            deviceAddress = "AA:BB:CC:DD:EE:FF",
            deviceName = "IOS-Vlink",
            transport = ObdTransportType.BLE,
            autoConnect = false,
        )
        store.write(configured)
        assertEquals(configured, store.read())

        store.write(configured.copy(deviceAddress = null, deviceName = null))
        assertNull(store.read().deviceAddress)
        assertFalse(store.read().isConfigured)
    }
}
