package com.lito.a5launcher

import com.lito.a5launcher.functional.FunctionalEventCategory
import com.lito.a5launcher.functional.FunctionalEventDraft
import com.lito.a5launcher.functional.FunctionalEventJournal
import com.lito.a5launcher.functional.FunctionalEventSource
import com.lito.a5launcher.functional.FunctionalEventTypes
import com.lito.a5launcher.functional.FunctionalEventValue
import com.lito.a5launcher.functional.VehicleTraceRecorder
import com.lito.a5launcher.model.ClimateAirflow
import com.lito.a5launcher.model.ClimateTemperature
import com.lito.a5launcher.model.ParkingRadarState
import com.lito.a5launcher.model.VehicleClimateState
import com.lito.a5launcher.model.VehicleLightsState
import com.lito.a5launcher.ui.components.panelAirflow
import com.lito.a5launcher.ui.home.LightsWitnessMode
import com.lito.a5launcher.ui.home.resolveLightsWitnessMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class VehicleSignalsDecoderTest {

    @Test
    fun `automatic air distribution is distinct from manual all outlets and automatic fan speed`() {
        fun panel(directions: Int, fan: Int = 0, power: Int = 0x80) =
            TelemetryDecoder.decodeFrontClimateFrame(
                byteArrayOf(0xF2.toByte(), 0, 0xA1.toByte(), 0x06, 0x1C,
                    power.toByte(), directions.toByte(), 12, 12, fan.toByte(), 0),
            )!!.panelAirflow()

        val auto = ClimateAirflow(auto = true)
        assertEquals(auto, panel(0x10))
        assertEquals(auto, panel(0xF0))
        assertEquals(auto, panel(0x01))
        assertEquals(ClimateAirflow(up = true, front = true, down = true), panel(0xE0, fan = 0x14))
        assertEquals(ClimateAirflow(front = true), panel(0x41))
        assertEquals(ClimateAirflow(), panel(0x11, power = 0))
    }

    @Test
    fun `decodes 00 A1 10 lights blinkers handbrake belt and gear`() {
        val frame = byteArrayOf(
            0xF2.toByte(), 0x00, 0xA1.toByte(), 0x03, 0x10,
            // b[5]: position(0x01) + handbrake(0x08) + lowBeam(0x10) + highBeam(0x20) + autoHighBeam(0x40)
            0x79,
            // b[6]: belt(0x01) + gear=3(0x06) + leftTurn(0x08) + rightTurn(0x10)
            0x1F,
            0x00,
        )

        val state = TelemetryDecoder.decodeImmediateState(frame)
        assertNotNull(state)
        state!!
        assertTrue(state.lights.position)
        assertTrue(state.lights.lowBeam)
        assertTrue(state.lights.highBeam)
        assertTrue(state.lights.autoHighBeam)
        assertTrue(state.handbrake)
        assertFalse(state.autoPark)
        assertFalse(state.pKey)
        assertTrue(state.seatbeltRaw)
        assertEquals(3, state.rawGearType)
        assertTrue(state.turnSignals.left)
        assertTrue(state.turnSignals.right)
        assertTrue(state.turnSignals.hazard)
    }

    @Test
    fun `decodes msg 96 summary state and attitude hex`() {
        val frame = byteArrayOf(3, 1, 1, 0, 0x00, 0x1A, 0xFF.toByte(), 0x02, 0x00, 0x00)
        val summary = TelemetryDecoder.decodeSummaryState(frame)
        assertNotNull(summary)
        summary!!
        assertEquals(3, summary.rawGearType)
        assertTrue(summary.smallLight)
        assertTrue(summary.leftTurn)
        assertFalse(summary.rightTurn)
        assertEquals("001AFF020000", summary.attitudeHex)
        assertTrue(summary.hasNonZeroAttitude)
    }

    @Test
    fun `decodes 00 A1 1C front climate frame including airflow directions and menu flag`() {
        // leftTemp=12 -> 12/2 + 15.5 = 21.5C; rightTemp=13 -> 22.0C; b9: eco(0x20)+auto(0x10)+speed(4)
        // b6: left up(0x80)+front(0x40), right down(0x02)+auto(0x01) -> 0xC3
        val frame = byteArrayOf(
            0xF2.toByte(), 0x00, 0xA1.toByte(), 0x07, 0x1C,
            0xD9.toByte(), // powerOn(0x80) + acOn(0x40) + menuOn(0x10) + frontDefrost(0x08) + sync(0x01)
            0xC3.toByte(),
            12,
            13,
            0x34,
            0x05,
            0x00,
        )

        val climate = TelemetryDecoder.decodeFrontClimateFrame(frame, elapsedRealtimeMs = 42_000L)
        assertNotNull(climate)
        climate!!
        assertTrue(climate.available)
        assertTrue(climate.powerOn)
        assertTrue(climate.acOn)
        assertTrue(climate.menuOn)
        assertTrue(climate.frontDefrost)
        assertTrue(climate.sync)
        assertTrue(climate.eco)
        assertEquals(ClimateTemperature.Celsius(21.5), climate.leftTemp)
        assertEquals(ClimateTemperature.Celsius(22.0), climate.rightTemp)
        assertEquals(ClimateAirflow(up = true, front = true, down = false, auto = false), climate.leftAirflow)
        assertEquals(ClimateAirflow(up = false, front = false, down = true, auto = true), climate.rightAirflow)
        assertEquals(4, climate.leftFanSpeed)
        assertTrue(climate.leftFanAuto)
        assertEquals(5, climate.rightFanSpeed)
        assertFalse(climate.rightFanAuto)
        assertEquals(42_000L, climate.updatedAtElapsedMs)
    }

    @Test
    fun `suppresses startup hydration popup but triggers on airflow or button adjustment`() {
        val base = VehicleClimateState(
            available = true,
            powerOn = true,
            leftTemp = ClimateTemperature.Celsius(21.0),
            rightTemp = ClimateTemperature.Celsius(21.0),
            leftAirflow = ClimateAirflow(front = true),
            rightAirflow = ClimateAirflow(front = true),
        )
        // Initial 00/A1/1C during startup window without menuOn stays silent (interactionSequence == 0).
        val hydrated = resolveFrontClimateUpdate(
            current = VehicleClimateState(),
            incoming = base,
            hasHydratedFrontClimate = false,
            elapsedSinceServiceStartMs = 1_200L,
        )
        assertEquals(0L, hydrated.interactionSequence)

        // Changing airflow direction triggers the climate map panel.
        val directionChanged = resolveFrontClimateUpdate(
            current = hydrated,
            incoming = base.copy(leftAirflow = ClimateAirflow(up = true, down = true)),
            hasHydratedFrontClimate = true,
            elapsedSinceServiceStartMs = 12_000L,
        )
        assertEquals(1L, directionChanged.interactionSequence)

        // First 00/A1/1C arriving well after launcher startup immediately opens the panel.
        val firstAfterStartup = resolveFrontClimateUpdate(
            current = VehicleClimateState(),
            incoming = base,
            hasHydratedFrontClimate = false,
            elapsedSinceServiceStartMs = STARTUP_CLIMATE_SUPPRESS_MS + 500L,
        )
        assertEquals(1L, firstAfterStartup.interactionSequence)

        // Pressing an AC menu button re-triggers the panel even if settings stayed identical.
        val menuPressed = resolveFrontClimateUpdate(
            current = directionChanged,
            incoming = directionChanged.copy(menuOn = true),
            hasHydratedFrontClimate = true,
            elapsedSinceServiceStartMs = 15_000L,
        )
        assertEquals(2L, menuPressed.interactionSequence)

        // Turning off the engine / climate powering off never opens the panel.
        val poweredOff = resolveFrontClimateUpdate(
            current = menuPressed,
            incoming = base.copy(powerOn = false, leftFanSpeed = 0),
            hasHydratedFrontClimate = true,
            elapsedSinceServiceStartMs = 20_000L,
            engineRunning = false,
            elapsedSinceEngineTransitionMs = 200L,
        )
        assertEquals(2L, poweredOff.interactionSequence)

        // Starting the engine suppresses automatic climate power-up / fan ramp during transition window.
        val engineStarting = resolveFrontClimateUpdate(
            current = poweredOff,
            incoming = base.copy(powerOn = true, leftFanSpeed = 4),
            hasHydratedFrontClimate = true,
            elapsedSinceServiceStartMs = 30_000L,
            engineRunning = true,
            elapsedSinceEngineTransitionMs = 1_500L,
        )
        assertEquals(2L, engineStarting.interactionSequence)

        // Turning ignition on while engine is stopped (rpm == 0) hydrates climate silently.
        val ignitionOnlyPowerOn = resolveFrontClimateUpdate(
            current = poweredOff,
            incoming = base.copy(powerOn = true, leftFanSpeed = 3),
            hasHydratedFrontClimate = true,
            elapsedSinceServiceStartMs = 45_000L,
            engineRunning = false,
            elapsedSinceEngineTransitionMs = 25_000L,
        )
        assertEquals(2L, ignitionOnlyPowerOn.interactionSequence)

        // Adjusting temperature once engine is steadily running (or steadily stopped with AC already on) opens panel.
        val steadyAdjustment = resolveFrontClimateUpdate(
            current = ignitionOnlyPowerOn,
            incoming = ignitionOnlyPowerOn.copy(leftTemp = ClimateTemperature.Celsius(22.5)),
            hasHydratedFrontClimate = true,
            elapsedSinceServiceStartMs = 50_000L,
            engineRunning = false,
            elapsedSinceEngineTransitionMs = 30_000L,
        )
        assertEquals(3L, steadyAdjustment.interactionSequence)
    }

    @Test
    fun `preserves previously known temperature fan and airflow when MCU sends partial climate frames`() {
        val known = VehicleClimateState(
            available = true,
            powerOn = true,
            acOn = true,
            leftTemp = ClimateTemperature.Celsius(21.5),
            rightTemp = ClimateTemperature.Celsius(21.5),
            leftAirflow = ClimateAirflow(front = true, down = true),
            rightAirflow = ClimateAirflow(front = true),
            leftFanSpeed = 4,
            leftFanAuto = false,
            rightFanSpeed = 4,
            rightFanAuto = false,
        )

        // Partial MCU frame: only temperature changed, fan=0 and airflow=empty (uninitialized shadow bytes)
        val partialTempOnly = VehicleClimateState(
            available = true,
            powerOn = true,
            acOn = true,
            leftTemp = ClimateTemperature.Celsius(22.0),
            rightTemp = null,
            leftAirflow = ClimateAirflow(),
            rightAirflow = ClimateAirflow(),
            leftFanSpeed = 0,
            leftFanAuto = false,
            rightFanSpeed = 0,
            rightFanAuto = false,
        )
        val resolved = resolveFrontClimateUpdate(
            current = known,
            incoming = partialTempOnly,
            hasHydratedFrontClimate = true,
            elapsedSinceServiceStartMs = 20_000L,
        )
        assertEquals(ClimateTemperature.Celsius(22.0), resolved.leftTemp)
        assertEquals(ClimateTemperature.Celsius(21.5), resolved.rightTemp)
        assertEquals(4, resolved.leftFanSpeed)
        assertEquals(ClimateAirflow(front = true, down = true), resolved.leftAirflow)
        assertEquals(1L, resolved.interactionSequence)

        // Partial MCU frame with temp missing (null) and fan changed: preserves temp and airflow
        val partialFanOnly = partialTempOnly.copy(
            leftTemp = null,
            leftFanSpeed = 6,
        )
        val resolvedFan = resolveFrontClimateUpdate(
            current = resolved,
            incoming = partialFanOnly,
            hasHydratedFrontClimate = true,
            elapsedSinceServiceStartMs = 25_000L,
        )
        assertEquals(ClimateTemperature.Celsius(22.0), resolvedFan.leftTemp)
        assertEquals(6, resolvedFan.leftFanSpeed)
        assertEquals(ClimateAirflow(front = true, down = true), resolvedFan.leftAirflow)
        assertEquals(2L, resolvedFan.interactionSequence)
    }

    @Test
    fun `decodes 00 A1 1E rear climate frame`() {
        val frame = byteArrayOf(
            0xF2.toByte(), 0x00, 0xA1.toByte(), 0x06, 0x1E,
            0xC5.toByte(), // power + ac + rest + sync
            0x00,
            0x00, // LO
            0xFF.toByte(), // HI
            0x35, // left=3, right=5
        )
        val rear = TelemetryDecoder.decodeRearClimateFrame(frame)
        assertNotNull(rear)
        rear!!
        assertTrue(rear.powerOn)
        assertTrue(rear.acOn)
        assertTrue(rear.rest)
        assertTrue(rear.sync)
        assertEquals(ClimateTemperature.Lo, rear.leftTemp)
        assertEquals(ClimateTemperature.Hi, rear.rightTemp)
        assertEquals(3, rear.leftFanSpeed)
        assertEquals(5, rear.rightFanSpeed)
    }

    @Test
    fun `ignores uninitialized LO LO placeholder in msg 95 unless climate is already known`() {
        assertNull(TelemetryDecoder.decodeClimateSummaryText("LO/LO"))
        assertNull(TelemetryDecoder.decodeClimateSummaryText("/"))
        val explicitLo = TelemetryDecoder.decodeClimateSummaryText("LO/LO", allowDefaultLoPair = true)
        assertEquals(ClimateTemperature.Lo to ClimateTemperature.Lo, explicitLo)

        val temps = TelemetryDecoder.decodeClimateSummaryText("21.5℃/22.0℃")
        assertEquals(
            ClimateTemperature.Celsius(21.5) to ClimateTemperature.Celsius(22.0),
            temps,
        )
    }

    @Test
    fun `resolves light witness priority from auto high beam down to position`() {
        assertEquals(
            LightsWitnessMode.OFF,
            resolveLightsWitnessMode(VehicleLightsState(), fallbackActive = false),
        )
        assertEquals(
            LightsWitnessMode.POSITION,
            resolveLightsWitnessMode(VehicleLightsState(), fallbackActive = true),
        )
        assertEquals(
            LightsWitnessMode.LOW_BEAM,
            resolveLightsWitnessMode(
                VehicleLightsState(position = true, lowBeam = true),
                fallbackActive = true,
            ),
        )
        assertEquals(
            LightsWitnessMode.HIGH_BEAM,
            resolveLightsWitnessMode(
                VehicleLightsState(position = true, lowBeam = true, highBeam = true),
                fallbackActive = true,
            ),
        )
        assertEquals(
            LightsWitnessMode.AUTO_HIGH_BEAM,
            resolveLightsWitnessMode(
                VehicleLightsState(autoHighBeam = true, highBeam = true),
                fallbackActive = false,
            ),
        )
    }

    @Test
    fun `journal category filter returns matching events only`() {
        val dir = Files.createTempDirectory("journal-filter-test").toFile()
        val journal = FunctionalEventJournal(dir)
        try {
            journal.append(
                FunctionalEventDraft(
                    bootSession = 1,
                    capturedAtEpochMs = 1_000L,
                    capturedAtElapsedMs = 100L,
                    source = FunctionalEventSource.EVENT_CENTER,
                    category = FunctionalEventCategory.VEHICLE_LIGHTS,
                    type = FunctionalEventTypes.LIGHTS_CHANGED,
                    context = mapOf("lowBeam" to FunctionalEventValue.Flag(true)),
                ),
            )
            journal.append(
                FunctionalEventDraft(
                    bootSession = 1,
                    capturedAtEpochMs = 2_000L,
                    capturedAtElapsedMs = 200L,
                    source = FunctionalEventSource.EVENT_CENTER,
                    category = FunctionalEventCategory.MMI_INPUT,
                    type = FunctionalEventTypes.CAN_KEY_PRESSED,
                    context = mapOf("keyName" to FunctionalEventValue.Text("NAV")),
                ),
            )
            journal.flush()

            val mmiOnly = journal.page(limit = 10, categoryFilter = FunctionalEventCategory.MMI_INPUT)
            assertEquals(1, mmiOnly.events.size)
            assertEquals(FunctionalEventCategory.MMI_INPUT, mmiOnly.events.single().category)
            assertNull(mmiOnly.nextBeforeSequence)
        } finally {
            journal.close()
            dir.deleteRecursively()
        }
    }

    @Test
    fun `vehicle trace recorder emits expected category and payload`() {
        val captured = mutableListOf<Pair<FunctionalEventCategory, Map<String, FunctionalEventValue>>>()
        val recorder = VehicleTraceRecorder { category, _, context, _ ->
            captured += category to context
        }
        recorder.recordCanKey(55, EventCenterContracts.mcuCanKeyName(55), FunctionalEventSource.EVENT_CENTER)
        assertEquals(1, captured.size)
        assertEquals(FunctionalEventCategory.MMI_INPUT, captured.single().first)
        assertEquals(
            FunctionalEventValue.Text("NAV"),
            captured.single().second["keyName"],
        )
    }

    @Test
    fun `decodes 13-byte CameraUtilXYQ radar frame and proximity rings`() {
        val clear = ParkingRadarState.CLEAR_VALUE.toByte()
        val payload = byteArrayOf(
            0,
            clear, 120.toByte(), 70.toByte(), 24.toByte(), clear, clear,
            clear, clear, 48.toByte(), 150.toByte(), clear, clear,
        )
        val radar = TelemetryDecoder.decodeRadarInfoFrame(payload, elapsedRealtimeMs = 99_000L)
        assertNotNull(radar)
        radar!!
        assertEquals(120, radar.frontLeft)
        assertEquals(70, radar.frontCenterLeft)
        assertEquals(24, radar.frontCenterRight)
        assertEquals(ParkingRadarState.CLEAR_VALUE, radar.frontRight)
        assertEquals(48, radar.rearCenterLeft)
        assertEquals(150, radar.rearCenterRight)
        assertTrue(radar.hasAnyObstacle)
        assertEquals(6, ParkingRadarState.proximityLevel(24))
        assertEquals(5, ParkingRadarState.proximityLevel(48))
        assertEquals(4, ParkingRadarState.proximityLevel(70))
        assertEquals(2, ParkingRadarState.proximityLevel(120))
        assertEquals(1, ParkingRadarState.proximityLevel(150))
        assertEquals(0, ParkingRadarState.proximityLevel(ParkingRadarState.CLEAR_VALUE))
    }

    @Test
    fun `decodes CameraUtilXYQ wheel track bit 7 direction and magnitude`() {
        // Right turn 22 steps (bit 7 = 0)
        assertEquals(22, TelemetryDecoder.decodeWheelTrackSteps(22))
        // Left turn 19 steps (bit 7 = 1 -> 0x80 | 19)
        assertEquals(-19, TelemetryDecoder.decodeWheelTrackSteps(0x80 or 19))
        // Clamps above MAX_STEERING_STEPS (38)
        assertEquals(-38, TelemetryDecoder.decodeWheelTrackSteps(0x80 or 60))
    }
}
