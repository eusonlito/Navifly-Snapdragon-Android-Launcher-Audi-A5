package com.lito.a5launcher.functional

import android.os.SystemClock
import com.lito.a5launcher.model.VehicleClimateState
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

internal enum class RawStreamEventKind {
    SESSION,
    CLIMATE_DECISION,
    CLIMATE_OVERLAY,
    ENGINE,
    BROADCAST,
    AIDL,
}

internal data class RawStreamPreviewEntry(
    val id: Long,
    val timestampEpochMs: Long,
    val deltaMs: Long,
    val kind: RawStreamEventKind,
    val badge: String,
    val summary: String,
    val detail: String,
    val important: Boolean,
)

internal data class RawEventStreamSnapshot(
    val recording: Boolean = false,
    val startedAtEpochMs: Long = 0L,
    val totalEvents: Long = 0L,
    val climateDecisionEvents: Long = 0L,
    val broadcastEvents: Long = 0L,
    val aidlEvents: Long = 0L,
    val fileSizeBytes: Long = 0L,
    val capReached: Boolean = false,
    val recentEntries: List<RawStreamPreviewEntry> = emptyList(),
)

/**
 * Low-overhead, on-demand RAW vehicle event stream recorder writing JSON Lines
 * (`raw_events.jsonl`) for diagnosing EventCenter / CAN / climate / engine transitions.
 *
 * When [isRecording] is `false`, callers pay only a single volatile boolean read with
 * zero allocations or I/O.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal class RawEventStreamRecorder(
    private val directory: File,
    private val wallClockMs: () -> Long = System::currentTimeMillis,
    private val elapsedClockMs: () -> Long = SystemClock::elapsedRealtime,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO.limitedParallelism(1),
    private val maxFileBytes: Long = DEFAULT_MAX_FILE_BYTES,
) {
    private val writerDispatcher = ioDispatcher
    private val scope = CoroutineScope(SupervisorJob() + writerDispatcher)
    private val file = File(directory, RAW_STREAM_FILE_NAME)

    @Volatile
    var isRecording: Boolean = false
        private set

    private var writer: BufferedOutputStream? = null
    private var startedAtElapsedMs: Long = 0L
    private var nextPreviewId: Long = 1L
    private var bytesWritten: Long = 0L
    private var capReached: Boolean = false
    private var totalEvents: Long = 0L
    private var climateDecisionEvents: Long = 0L
    private var broadcastEvents: Long = 0L
    private var aidlEvents: Long = 0L

    private val importantPreview = ArrayDeque<RawStreamPreviewEntry>(MAX_PREVIEW_ENTRIES)
    private val allPreview = ArrayDeque<RawStreamPreviewEntry>(MAX_PREVIEW_ENTRIES)

    private val _snapshot = MutableStateFlow(initialSnapshot())
    val snapshot: StateFlow<RawEventStreamSnapshot> = _snapshot.asStateFlow()

    private fun initialSnapshot(): RawEventStreamSnapshot {
        val existingBytes = if (file.isFile) file.length() else 0L
        bytesWritten = existingBytes
        return RawEventStreamSnapshot(fileSizeBytes = existingBytes)
    }

    fun start(sessionContext: JSONObject = JSONObject()) {
        if (isRecording) return
        val startEpoch = wallClockMs()
        val startElapsed = elapsedClockMs()
        isRecording = true
        scope.launch {
            directory.mkdirs()
            startedAtElapsedMs = startElapsed
            capReached = false
            // Each new recording starts a clean capture file so exported traces
            // contain only the user's targeted test session.
            closeWriterQuietly()
            if (file.exists()) {
                file.delete()
            }
            bytesWritten = 0L
            totalEvents = 0L
            climateDecisionEvents = 0L
            broadcastEvents = 0L
            aidlEvents = 0L
            importantPreview.clear()
            allPreview.clear()
            writer = BufferedOutputStream(FileOutputStream(file, false), WRITER_BUFFER_BYTES)

            val payload = JSONObject().apply {
                put("event", "SESSION_START")
                put("context", sessionContext)
            }
            writeRecordLocked(
                epochMs = startEpoch,
                elapsedMs = startElapsed,
                kind = RawStreamEventKind.SESSION,
                badge = "SESSION",
                summary = "Captura RAW iniciada",
                detail = sessionContext.toString(),
                important = true,
                payload = payload,
            )
            publishSnapshotLocked(recording = true, startedAtEpochMs = startEpoch)
        }
    }

    fun stop(sessionContext: JSONObject = JSONObject()) {
        if (!isRecording) return
        val stopEpoch = wallClockMs()
        val stopElapsed = elapsedClockMs()
        isRecording = false
        scope.launch {
            if (writer != null && !capReached) {
                val payload = JSONObject().apply {
                    put("event", "SESSION_STOP")
                    put("context", sessionContext)
                }
                writeRecordLocked(
                    epochMs = stopEpoch,
                    elapsedMs = stopElapsed,
                    kind = RawStreamEventKind.SESSION,
                    badge = "SESSION",
                    summary = "Captura RAW detenida",
                    detail = sessionContext.toString(),
                    important = true,
                    payload = payload,
                )
            }
            closeWriterQuietly()
            publishSnapshotLocked(recording = false, startedAtEpochMs = _snapshot.value.startedAtEpochMs)
        }
    }

    fun recordAidlEvent(
        msgWhat: Int,
        arg1: Int,
        arg2: Int,
        rawHex: String?,
        str: String?,
        decodedSummary: String? = null,
        elapsedMs: Long = elapsedClockMs(),
    ) {
        if (!isRecording) return
        val epochMs = wallClockMs()
        val important = msgWhat != 90 && msgWhat != 96
        scope.launch {
            if (writer == null || capReached) return@launch
            aidlEvents++
            val payload = JSONObject().apply {
                put("msg_what", msgWhat)
                put("arg1", arg1)
                put("arg2", arg2)
                if (!rawHex.isNullOrEmpty()) put("bytes_hex", rawHex)
                if (!str.isNullOrEmpty()) put("str", str)
                if (!decodedSummary.isNullOrEmpty()) put("decoded", decodedSummary)
            }
            val summary = decodedSummary
                ?: str?.takeIf { it.isNotBlank() }
                ?: "msg=$msgWhat arg1=$arg1 arg2=$arg2"
            val detail = buildString {
                if (!rawHex.isNullOrEmpty()) append(rawHex)
                if (!str.isNullOrEmpty()) {
                    if (isNotEmpty()) append(" · ")
                    append("str=").append(str)
                }
            }
            writeRecordLocked(
                epochMs = epochMs,
                elapsedMs = elapsedMs,
                kind = RawStreamEventKind.AIDL,
                badge = "AIDL $msgWhat",
                summary = summary,
                detail = detail,
                important = important,
                payload = payload,
            )
            publishSnapshotLocked(recording = isRecording, startedAtEpochMs = _snapshot.value.startedAtEpochMs)
        }
    }

    fun recordBroadcastEvent(
        action: String,
        rawHex: String? = null,
        extras: Map<String, Any?> = emptyMap(),
        elapsedMs: Long = elapsedClockMs(),
    ) {
        if (!isRecording) return
        val epochMs = wallClockMs()
        scope.launch {
            if (writer == null || capReached) return@launch
            broadcastEvents++
            val shortAction = action.substringAfterLast('.')
            val extrasObj = JSONObject()
            extras.forEach { (k, v) ->
                if (v != null) extrasObj.put(k, v)
            }
            val payload = JSONObject().apply {
                put("action", action)
                if (!rawHex.isNullOrEmpty()) put("bytes_hex", rawHex)
                if (extrasObj.length() > 0) put("extras", extrasObj)
            }
            val detail = buildString {
                if (!rawHex.isNullOrEmpty()) append(rawHex)
                if (extrasObj.length() > 0) {
                    if (isNotEmpty()) append(" · ")
                    append(extrasObj.toString())
                }
            }
            writeRecordLocked(
                epochMs = epochMs,
                elapsedMs = elapsedMs,
                kind = RawStreamEventKind.BROADCAST,
                badge = "BCAST",
                summary = shortAction,
                detail = detail,
                important = true,
                payload = payload,
            )
            publishSnapshotLocked(recording = isRecording, startedAtEpochMs = _snapshot.value.startedAtEpochMs)
        }
    }

    fun recordEngineTransition(
        fromRunning: Boolean,
        toRunning: Boolean,
        rpm: Int,
        speed: Int,
        elapsedMs: Long = elapsedClockMs(),
    ) {
        if (!isRecording) return
        val epochMs = wallClockMs()
        scope.launch {
            if (writer == null || capReached) return@launch
            val payload = JSONObject().apply {
                put("from_running", fromRunning)
                put("to_running", toRunning)
                put("rpm", rpm)
                put("speed", speed)
            }
            val summary = if (toRunning) {
                "Motor ENCENDIDO ($rpm rpm · $speed km/h)"
            } else {
                "Motor APAGADO ($rpm rpm · $speed km/h)"
            }
            writeRecordLocked(
                epochMs = epochMs,
                elapsedMs = elapsedMs,
                kind = RawStreamEventKind.ENGINE,
                badge = "MOTOR",
                summary = summary,
                detail = "from=$fromRunning -> to=$toRunning",
                important = true,
                payload = payload,
            )
            publishSnapshotLocked(recording = isRecording, startedAtEpochMs = _snapshot.value.startedAtEpochMs)
        }
    }

    fun recordClimateDecision(
        action: String,
        rawHex: String,
        previous: VehicleClimateState,
        incoming: VehicleClimateState,
        resolved: VehicleClimateState,
        hasHydratedBefore: Boolean,
        elapsedSinceServiceStartMs: Long,
        engineRunning: Boolean,
        currentRpm: Int,
        elapsedSinceEngineTransitionMs: Long,
        suppressPowerOff: Boolean,
        suppressEngineTransition: Boolean,
        suppressStoppedHydrationOrPowerOn: Boolean,
        suppressStartupHydration: Boolean,
        sameContent: Boolean,
        openedPanel: Boolean,
        elapsedMs: Long = elapsedClockMs(),
    ) {
        if (!isRecording) return
        val epochMs = wallClockMs()
        scope.launch {
            if (writer == null || capReached) return@launch
            climateDecisionEvents++
            val payload = JSONObject().apply {
                put("action", action)
                put("bytes_hex", rawHex)
                put("opened_panel", openedPanel)
                put("same_content", sameContent)
                put("has_hydrated_before", hasHydratedBefore)
                put("elapsed_since_service_start_ms", elapsedSinceServiceStartMs)
                put("engine_running", engineRunning)
                put("current_rpm", currentRpm)
                put(
                    "elapsed_since_engine_transition_ms",
                    if (elapsedSinceEngineTransitionMs == Long.MAX_VALUE) -1L else elapsedSinceEngineTransitionMs,
                )
                put("suppress_power_off", suppressPowerOff)
                put("suppress_engine_transition", suppressEngineTransition)
                put("suppress_stopped_hydration_or_power_on", suppressStoppedHydrationOrPowerOn)
                put("suppress_startup_hydration", suppressStartupHydration)
                put("previous", previous.toDiagnosticJson())
                put("incoming", incoming.toDiagnosticJson())
                put("resolved_sequence", resolved.interactionSequence)
            }
            val verdict = if (openedPanel) "ABRE PANEL" else "SUPRIMIDO"
            val summary = "$verdict · pwr=${incoming.powerOn} menu=${incoming.menuOn} rpm=$currentRpm"
            val detail = "hex=$rawHex · engRun=$engineRunning · engDelta=${
                if (elapsedSinceEngineTransitionMs == Long.MAX_VALUE) "none" else "${elapsedSinceEngineTransitionMs}ms"
            } · hyd=$hasHydratedBefore · same=$sameContent"
            writeRecordLocked(
                epochMs = epochMs,
                elapsedMs = elapsedMs,
                kind = RawStreamEventKind.CLIMATE_DECISION,
                badge = "CLIMA",
                summary = summary,
                detail = detail,
                important = true,
                payload = payload,
            )
            publishSnapshotLocked(recording = isRecording, startedAtEpochMs = _snapshot.value.startedAtEpochMs)
        }
    }

    fun recordClimateOverlayVisibility(
        surface: String,
        visible: Boolean,
        sequence: Long,
        powerOn: Boolean,
        reason: String,
        elapsedMs: Long = elapsedClockMs(),
    ) {
        if (!isRecording) return
        val epochMs = wallClockMs()
        scope.launch {
            if (writer == null || capReached) return@launch
            val payload = JSONObject().apply {
                put("surface", surface)
                put("visible", visible)
                put("sequence", sequence)
                put("power_on", powerOn)
                put("reason", reason)
            }
            val stateLabel = if (visible) "VISIBLE" else "OCULTO"
            writeRecordLocked(
                epochMs = epochMs,
                elapsedMs = elapsedMs,
                kind = RawStreamEventKind.CLIMATE_OVERLAY,
                badge = "UI",
                summary = "Panel clima $stateLabel ($surface)",
                detail = "seq=$sequence · powerOn=$powerOn · $reason",
                important = true,
                payload = payload,
            )
            publishSnapshotLocked(recording = isRecording, startedAtEpochMs = _snapshot.value.startedAtEpochMs)
        }
    }

    suspend fun exportTo(output: OutputStream): Boolean = withContext(writerDispatcher) {
        runCatching {
            writer?.flush()
            if (!file.isFile || file.length() == 0L) return@runCatching false
            FileInputStream(file).use { input ->
                input.copyTo(output)
            }
            output.flush()
            true
        }.getOrDefault(false)
    }

    suspend fun clear(): Boolean = withContext(writerDispatcher) {
        if (isRecording) return@withContext false
        runCatching {
            closeWriterQuietly()
            if (file.exists()) {
                file.delete()
            }
            bytesWritten = 0L
            capReached = false
            totalEvents = 0L
            climateDecisionEvents = 0L
            broadcastEvents = 0L
            aidlEvents = 0L
            importantPreview.clear()
            allPreview.clear()
            publishSnapshotLocked(recording = false, startedAtEpochMs = 0L)
            true
        }.getOrDefault(false)
    }

    fun exportFileName(): String {
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date(wallClockMs()))
        return "a5-raw-stream-$stamp.jsonl"
    }

    fun close() {
        isRecording = false
        scope.launch {
            closeWriterQuietly()
            scope.cancel()
        }
    }

    private fun writeRecordLocked(
        epochMs: Long,
        elapsedMs: Long,
        kind: RawStreamEventKind,
        badge: String,
        summary: String,
        detail: String,
        important: Boolean,
        payload: JSONObject,
    ) {
        val out = writer ?: return
        val deltaMs = (elapsedMs - startedAtElapsedMs).coerceAtLeast(0L)
        val lineObj = JSONObject().apply {
            put("ts_epoch_ms", epochMs)
            put("ts_elapsed_ms", elapsedMs)
            put("delta_ms", deltaMs)
            put("kind", kind.name)
            put("data", payload)
        }
        val bytes = (lineObj.toString() + "\n").toByteArray(Charsets.UTF_8)
        if (bytesWritten + bytes.size > maxFileBytes) {
            capReached = true
            isRecording = false
            closeWriterQuietly()
            return
        }
        out.write(bytes)
        if (important) {
            out.flush()
        }
        bytesWritten += bytes.size
        totalEvents++

        val preview = RawStreamPreviewEntry(
            id = nextPreviewId++,
            timestampEpochMs = epochMs,
            deltaMs = deltaMs,
            kind = kind,
            badge = badge,
            summary = summary,
            detail = detail,
            important = important,
        )
        addCapped(allPreview, preview)
        if (important) {
            addCapped(importantPreview, preview)
        }
    }

    private fun addCapped(deque: ArrayDeque<RawStreamPreviewEntry>, entry: RawStreamPreviewEntry) {
        if (deque.size >= MAX_PREVIEW_ENTRIES) {
            deque.removeLast()
        }
        deque.addFirst(entry)
    }

    private fun publishSnapshotLocked(recording: Boolean, startedAtEpochMs: Long) {
        // Merge important events + latest raw entries (deduplicated by id, newest first)
        // so high-rate 10 Hz AIDL frames never evict climate/motor/broadcast entries from preview.
        val merged = LinkedHashMap<Long, RawStreamPreviewEntry>(MAX_PREVIEW_ENTRIES)
        for (entry in importantPreview) {
            merged[entry.id] = entry
        }
        for (entry in allPreview) {
            if (merged.size >= MAX_PREVIEW_ENTRIES) break
            merged.putIfAbsent(entry.id, entry)
        }
        val sorted = merged.values.sortedByDescending(RawStreamPreviewEntry::id)
        _snapshot.value = RawEventStreamSnapshot(
            recording = recording,
            startedAtEpochMs = startedAtEpochMs,
            totalEvents = totalEvents,
            climateDecisionEvents = climateDecisionEvents,
            broadcastEvents = broadcastEvents,
            aidlEvents = aidlEvents,
            fileSizeBytes = bytesWritten,
            capReached = capReached,
            recentEntries = sorted,
        )
    }

    private fun closeWriterQuietly() {
        runCatching { writer?.flush() }.let { }
        runCatching { writer?.close() }.let { }
        writer = null
    }

    companion object {
        const val RAW_STREAM_FILE_NAME = "raw_events.jsonl"
        const val DEFAULT_MAX_FILE_BYTES = 20L * 1024L * 1024L
        private const val WRITER_BUFFER_BYTES = 16 * 1024
        private const val MAX_PREVIEW_ENTRIES = 120
    }
}

internal fun VehicleClimateState.toDiagnosticJson(): JSONObject = JSONObject().apply {
    put("available", available)
    put("powerOn", powerOn)
    put("acOn", acOn)
    put("recircOn", recircOn)
    put("menuOn", menuOn)
    put("frontDefrost", frontDefrost)
    put("rearDefrost", rearDefrost)
    put("sync", sync)
    put("eco", eco)
    put("leftTemp", leftTemp?.toString() ?: JSONObject.NULL)
    put("rightTemp", rightTemp?.toString() ?: JSONObject.NULL)
    put("leftAirflow", leftAirflow.logToken())
    put("rightAirflow", rightAirflow.logToken())
    put("leftFanSpeed", leftFanSpeed ?: JSONObject.NULL)
    put("leftFanAuto", leftFanAuto)
    put("rightFanSpeed", rightFanSpeed ?: JSONObject.NULL)
    put("rightFanAuto", rightFanAuto)
    put("updatedAtElapsedMs", updatedAtElapsedMs)
    put("interactionSequence", interactionSequence)
}
