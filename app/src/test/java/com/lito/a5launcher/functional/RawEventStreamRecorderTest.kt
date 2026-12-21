package com.lito.a5launcher.functional

import com.lito.a5launcher.evaluateFrontClimateUpdate
import com.lito.a5launcher.model.ClimateAirflow
import com.lito.a5launcher.model.ClimateTemperature
import com.lito.a5launcher.model.VehicleClimateState
import com.lito.a5launcher.ui.components.LogsSubPanel
import com.lito.a5launcher.ui.components.formatRawStreamDelta
import com.lito.a5launcher.ui.components.parseLogsSubPanel
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RawEventStreamRecorderTest {
    private fun createRecorder(
        dir: java.io.File,
        wallClock: () -> Long,
        elapsedClock: () -> Long,
        maxFileBytes: Long = RawEventStreamRecorder.DEFAULT_MAX_FILE_BYTES,
    ): RawEventStreamRecorder = RawEventStreamRecorder(
        directory = dir,
        wallClockMs = wallClock,
        elapsedClockMs = elapsedClock,
        ioDispatcher = Dispatchers.IO.limitedParallelism(1),
        maxFileBytes = maxFileBytes,
    )

    @Test
    fun `ignores all events while stopped`() = runBlocking {
        val dir = Files.createTempDirectory("raw-stream-stopped").toFile()
        var nowWall = 1_700_000_000_000L
        var nowElapsed = 5_000L
        val recorder = createRecorder(dir, { nowWall }, { nowElapsed })
        try {
            recorder.recordAidlEvent(90, 0, 0, "01 02", null)
            recorder.recordBroadcastEvent("ZXW_ACTION_SEND_AIR_DATA", "00 A1 1C")
            recorder.recordEngineTransition(false, true, 900, 0)
            recorder.recordClimateOverlayVisibility("dashboard_map", true, 1L, true, "sequence_trigger")

            val out = ByteArrayOutputStream()
            assertFalse(recorder.exportTo(out))
            assertEquals(0L, recorder.snapshot.value.totalEvents)
            assertEquals(0L, recorder.snapshot.value.fileSizeBytes)
        } finally {
            recorder.close()
            dir.deleteRecursively()
        }
    }

    @Test
    fun `records session, broadcasts, engine transitions, climate decisions and overlay visibility to JSONL`() = runBlocking {
        val dir = Files.createTempDirectory("raw-stream-full").toFile()
        var nowWall = 1_700_000_000_000L
        var nowElapsed = 10_000L
        val recorder = createRecorder(dir, { nowWall }, { nowElapsed })
        try {
            recorder.start(JSONObject().put("rpm", 0).put("engine_running", false))

            nowWall += 500L
            nowElapsed += 500L
            recorder.recordAidlEvent(
                msgWhat = 90,
                arg1 = 0,
                arg2 = 0,
                rawHex = "00 A1 19 00",
                str = null,
                decodedSummary = "spd=0 rpm=850 fuel=40L temp=18.5",
                elapsedMs = nowElapsed,
            )

            nowWall += 100L
            nowElapsed += 100L
            recorder.recordEngineTransition(
                fromRunning = false,
                toRunning = true,
                rpm = 850,
                speed = 0,
                elapsedMs = nowElapsed,
            )

            nowWall += 250L
            nowElapsed += 250L
            recorder.recordBroadcastEvent(
                action = "ZXW_ACTION_SEND_AIR_DATA",
                rawHex = "00 A1 1C 80 08 08 20 04",
                extras = mapOf("keys" to "ZXW_ACTION_SEND_AIR_DATA_KEY"),
                elapsedMs = nowElapsed,
            )

            val previous = VehicleClimateState(available = true, powerOn = false, interactionSequence = 0L)
            val incoming = VehicleClimateState(
                available = true,
                powerOn = true,
                acOn = true,
                leftTemp = ClimateTemperature.Celsius(21.5),
                leftAirflow = ClimateAirflow(front = true),
                leftFanSpeed = 4,
                updatedAtElapsedMs = nowElapsed,
            )
            val decision = evaluateFrontClimateUpdate(
                current = previous,
                incoming = incoming,
                hasHydratedFrontClimate = true,
                elapsedSinceServiceStartMs = 30_000L,
                engineRunning = true,
                elapsedSinceEngineTransitionMs = 250L,
            )
            recorder.recordClimateDecision(
                action = "ZXW_ACTION_SEND_AIR_DATA",
                rawHex = "00 A1 1C 80 08 08 20 04",
                previous = previous,
                incoming = incoming,
                resolved = decision.resolved,
                hasHydratedBefore = true,
                elapsedSinceServiceStartMs = 30_000L,
                engineRunning = true,
                currentRpm = 850,
                elapsedSinceEngineTransitionMs = 250L,
                suppressPowerOff = decision.suppressPowerOff,
                suppressEngineTransition = decision.suppressEngineTransition,
                suppressStoppedHydrationOrPowerOn = decision.suppressStoppedHydrationOrPowerOn,
                suppressStartupHydration = decision.suppressStartupHydration,
                sameContent = decision.sameContent,
                openedPanel = decision.openedPanel,
                elapsedMs = nowElapsed,
            )

            nowWall += 50L
            nowElapsed += 50L
            recorder.recordClimateOverlayVisibility(
                surface = "dashboard_map",
                visible = true,
                sequence = 1L,
                powerOn = true,
                reason = "sequence_trigger",
                elapsedMs = nowElapsed,
            )

            nowWall += 100L
            nowElapsed += 100L
            recorder.stop(JSONObject().put("rpm", 850).put("engine_running", true))

            val exported = ByteArrayOutputStream()
            assertTrue(recorder.exportTo(exported))
            val lines = exported.toString(Charsets.UTF_8.name()).trim().lines()
            assertEquals(7, lines.size)

            val parsedKinds = lines.map { JSONObject(it).getString("kind") }
            assertEquals(
                listOf(
                    "SESSION",
                    "AIDL",
                    "ENGINE",
                    "BROADCAST",
                    "CLIMATE_DECISION",
                    "CLIMATE_OVERLAY",
                    "SESSION",
                ),
                parsedKinds,
            )

            val decisionJson = JSONObject(lines[4]).getJSONObject("data")
            assertFalse(decisionJson.getBoolean("opened_panel"))
            assertTrue(decisionJson.getBoolean("suppress_engine_transition"))
            assertEquals(850, decisionJson.getInt("current_rpm"))
            assertEquals(250L, decisionJson.getLong("elapsed_since_engine_transition_ms"))

            val snapshot = recorder.snapshot.value
            assertFalse(snapshot.recording)
            assertEquals(7L, snapshot.totalEvents)
            assertEquals(1L, snapshot.climateDecisionEvents)
            assertEquals(1L, snapshot.broadcastEvents)
            assertEquals(1L, snapshot.aidlEvents)
            assertTrue(snapshot.fileSizeBytes > 0L)

            assertTrue(recorder.clear())
            assertEquals(0L, recorder.snapshot.value.fileSizeBytes)
            assertEquals(0L, recorder.snapshot.value.totalEvents)
        } finally {
            recorder.close()
            dir.deleteRecursively()
        }
    }

    @Test
    fun `keeps important climate and engine entries in preview under high-rate AIDL traffic`() = runBlocking {
        val dir = Files.createTempDirectory("raw-stream-flood").toFile()
        var nowWall = 1_700_000_000_000L
        var nowElapsed = 1_000L
        val recorder = createRecorder(dir, { nowWall }, { nowElapsed })
        try {
            recorder.start()
            recorder.recordEngineTransition(false, true, 900, 0, elapsedMs = nowElapsed)
            recorder.recordBroadcastEvent("ZXW_ACTION_SEND_AIR_DATA", "00 A1 1C", elapsedMs = nowElapsed)

            repeat(150) { idx ->
                nowWall += 100L
                nowElapsed += 100L
                recorder.recordAidlEvent(
                    msgWhat = 90,
                    arg1 = idx,
                    arg2 = 0,
                    rawHex = "00 A1 19",
                    str = null,
                    elapsedMs = nowElapsed,
                )
            }
            recorder.stop()
            // Wait for single-threaded writer queue to drain.
            assertTrue(recorder.exportTo(ByteArrayOutputStream()))

            val preview = recorder.snapshot.value.recentEntries
            assertTrue(preview.any { it.kind == RawStreamEventKind.ENGINE })
            assertTrue(preview.any { it.kind == RawStreamEventKind.BROADCAST })
            assertTrue(preview.any { it.kind == RawStreamEventKind.SESSION })
        } finally {
            recorder.close()
            dir.deleteRecursively()
        }
    }

    @Test
    fun `stops recording cleanly once maxFileBytes cap is reached`() = runBlocking {
        val dir = Files.createTempDirectory("raw-stream-cap").toFile()
        var nowWall = 1_700_000_000_000L
        var nowElapsed = 1_000L
        val recorder = createRecorder(dir, { nowWall }, { nowElapsed }, maxFileBytes = 512L)
        try {
            recorder.start()
            repeat(20) {
                nowWall += 10L
                nowElapsed += 10L
                recorder.recordBroadcastEvent(
                    action = "ZXW_ACTION_SEND_MCU_DATA_FROM_EVENTCENTER",
                    rawHex = "00 A1 1C 80 08 08 20 04 11 22 33 44 55 66",
                    elapsedMs = nowElapsed,
                )
            }
            assertTrue(recorder.exportTo(ByteArrayOutputStream()))
            assertTrue(recorder.snapshot.value.capReached)
            assertFalse(recorder.isRecording)
            assertTrue(recorder.snapshot.value.fileSizeBytes <= 512L)
        } finally {
            recorder.close()
            dir.deleteRecursively()
        }
    }

    @Test
    fun `subpanel parser and delta formatter behave deterministically`() {
        assertEquals(LogsSubPanel.FUNCTIONAL, parseLogsSubPanel(null))
        assertEquals(LogsSubPanel.FUNCTIONAL, parseLogsSubPanel("UNKNOWN"))
        assertEquals(LogsSubPanel.RAW_STREAM, parseLogsSubPanel("RAW_STREAM"))
        assertEquals(LogsSubPanel.ADB, parseLogsSubPanel("ADB"))
        assertEquals("+00:00.000", formatRawStreamDelta(0L))
        assertEquals("+00:00.000", formatRawStreamDelta(-50L))
        assertEquals("+01:05.234", formatRawStreamDelta(65_234L))
    }
}
