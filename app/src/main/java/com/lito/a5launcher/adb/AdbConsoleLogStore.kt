package com.lito.a5launcher.adb

import android.content.Context
import androidx.core.content.edit
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.Executors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal enum class AdbLineTone {
    HEADER,
    STDOUT,
    SUCCESS,
    ERROR,
}

internal data class AdbConsoleLine(
    val text: String,
    val tone: AdbLineTone = AdbLineTone.STDOUT,
)

internal enum class AdbConnectionStatus {
    IDLE,
    BUSY,
    CONNECTED,
    ERROR,
}

internal data class AdbConsoleSnapshot(
    val lines: List<AdbConsoleLine> = emptyList(),
    val status: AdbConnectionStatus = AdbConnectionStatus.IDLE,
    val statusDetail: String = "",
    val lastScriptLabel: String = "",
)

private val ADB_LINE_TIMESTAMP_FORMATTER: DateTimeFormatter =
    DateTimeFormatter.ofPattern("HH:mm:ss.SSS", Locale.US)
private val LEADING_TIMESTAMP_REGEX = Regex("^\\[\\d{2}:\\d{2}:\\d{2}(?:\\.\\d{3})?\\]\\s*")

internal fun stripLeadingAdbTimestamp(line: String): String =
    line.trim().replaceFirst(LEADING_TIMESTAMP_REGEX, "")

internal fun formatTimestampedAdbLine(
    line: String,
    timestampMs: Long = System.currentTimeMillis(),
    zoneId: ZoneId = ZoneId.systemDefault(),
): String {
    val clean = line.replace("\r", "")
    if (clean.isBlank() || LEADING_TIMESTAMP_REGEX.containsMatchIn(clean.trimStart())) {
        return clean
    }
    val stamp = Instant.ofEpochMilli(timestampMs)
        .atZone(zoneId)
        .format(ADB_LINE_TIMESTAMP_FORMATTER)
    return "[$stamp] $clean"
}

internal fun classifyAdbOutputTone(line: String): AdbLineTone {
    val trimmed = stripLeadingAdbTimestamp(line)
    return when {
        trimmed.startsWith("===") || trimmed.startsWith("$ ") -> AdbLineTone.HEADER
        trimmed.contains("uid=0(root)") || trimmed.startsWith("[OK]") -> AdbLineTone.SUCCESS
        trimmed.startsWith("ERROR") ||
            trimmed.startsWith("Exception") ||
            trimmed.startsWith("java.lang.") ||
            trimmed.startsWith("Error:") ||
            trimmed.contains("Permission denied", ignoreCase = true) ||
            trimmed.contains("Connection refused", ignoreCase = true) -> AdbLineTone.ERROR
        else -> AdbLineTone.STDOUT
    }
}

/**
 * Disk-backed buffer for the ADB console output.
 *
 * Every line is flushed immediately to `filesDir/adb/console-output.log`, so logs
 * survive SystemUI restarts (`killall com.android.systemui`), leaving Settings,
 * Activity recreation, and full head-unit reboots until the user explicitly taps Clear.
 */
internal class AdbConsoleLogStore(
    storageDir: File,
    private val loadMeta: () -> Triple<AdbConnectionStatus, String, String>,
    private val saveMeta: (AdbConnectionStatus, String, String) -> Unit,
) {
    private val logFile = File(storageDir, "console-output.log")
    private val ioExecutor = Executors.newSingleThreadExecutor()
    private val taskScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Any()
    private val bufferedLines = ArrayList<AdbConsoleLine>()
    private val _snapshot: MutableStateFlow<AdbConsoleSnapshot>
    val snapshot: StateFlow<AdbConsoleSnapshot>

    init {
        if (!storageDir.exists()) {
            storageDir.mkdirs()
        }
        val initialLines = loadLinesFromDisk()
        bufferedLines.addAll(initialLines)
        val (savedStatus, savedDetail, savedScript) = loadMeta()
        val effectiveStatus = if (savedStatus == AdbConnectionStatus.BUSY) {
            AdbConnectionStatus.IDLE
        } else {
            savedStatus
        }
        _snapshot = MutableStateFlow(
            AdbConsoleSnapshot(
                lines = initialLines,
                status = effectiveStatus,
                statusDetail = savedDetail,
                lastScriptLabel = savedScript,
            ),
        )
        snapshot = _snapshot.asStateFlow()
    }

    fun appendLine(
        text: String,
        tone: AdbLineTone = classifyAdbOutputTone(text),
        includeTimestamp: Boolean = true,
    ) {
        val clean = if (includeTimestamp) {
            formatTimestampedAdbLine(text)
        } else {
            text.replace("\r", "")
        }
        val entry = AdbConsoleLine(clean, tone)
        val trimmedToDisk: List<AdbConsoleLine>?
        val updatedSnapshot: AdbConsoleSnapshot
        synchronized(lock) {
            var overflowed = false
            while (bufferedLines.size >= MAX_CONSOLE_LINES) {
                bufferedLines.removeAt(0)
                overflowed = true
            }
            bufferedLines.add(entry)
            trimmedToDisk = if (overflowed) bufferedLines.toList() else null
            updatedSnapshot = _snapshot.value.copy(lines = bufferedLines.toList())
            _snapshot.value = updatedSnapshot
        }
        ioExecutor.execute {
            runCatching {
                if (trimmedToDisk != null) {
                    writeAllLines(trimmedToDisk)
                } else {
                    logFile.parentFile?.mkdirs()
                    logFile.appendText(clean + "\n", Charsets.UTF_8)
                }
            }.let { }
        }
    }

    fun updateStatus(
        status: AdbConnectionStatus,
        detail: String = _snapshot.value.statusDetail,
        lastScriptLabel: String = _snapshot.value.lastScriptLabel,
    ) {
        synchronized(lock) {
            _snapshot.value = _snapshot.value.copy(
                status = status,
                statusDetail = detail,
                lastScriptLabel = lastScriptLabel,
            )
        }
        val persistedStatus = if (status == AdbConnectionStatus.BUSY) {
            AdbConnectionStatus.IDLE
        } else {
            status
        }
        ioExecutor.execute {
            runCatching { saveMeta(persistedStatus, detail, lastScriptLabel) }.let { }
        }
    }

    fun clear() {
        synchronized(lock) {
            bufferedLines.clear()
            _snapshot.value = AdbConsoleSnapshot()
        }
        ioExecutor.execute {
            runCatching {
                if (logFile.exists()) {
                    logFile.delete()
                }
                saveMeta(AdbConnectionStatus.IDLE, "", "")
            }.let { }
        }
    }

    fun launchTask(block: suspend () -> Unit) {
        taskScope.launch { block() }
    }

    fun exportText(): String = synchronized(lock) {
        if (bufferedLines.isEmpty()) "" else bufferedLines.joinToString("\n") { it.text } + "\n"
    }

    fun flushForTest() {
        ioExecutor.submit {}.get()
    }

    private fun loadLinesFromDisk(): List<AdbConsoleLine> {
        if (!logFile.isFile) return emptyList()
        return runCatching {
            logFile.readLines(Charsets.UTF_8)
                .takeLast(MAX_CONSOLE_LINES)
                .map { line -> AdbConsoleLine(line, classifyAdbOutputTone(line)) }
        }.getOrDefault(emptyList())
    }

    private fun writeAllLines(lines: List<AdbConsoleLine>) {
        logFile.parentFile?.mkdirs()
        val text = if (lines.isEmpty()) "" else lines.joinToString("\n") { it.text } + "\n"
        logFile.writeText(text, Charsets.UTF_8)
    }

    companion object {
        private const val MAX_CONSOLE_LINES = 4_000
        private const val PREFS_NAME = "adb_console_meta"
        private const val KEY_STATUS = "status"
        private const val KEY_DETAIL = "detail"
        private const val KEY_SCRIPT = "script"

        @Volatile
        private var instance: AdbConsoleLogStore? = null

        fun get(context: Context): AdbConsoleLogStore {
            instance?.let { return it }
            return synchronized(this) {
                instance ?: create(context.applicationContext).also { instance = it }
            }
        }

        private fun create(appContext: Context): AdbConsoleLogStore {
            val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            return AdbConsoleLogStore(
                storageDir = File(appContext.filesDir, "adb"),
                loadMeta = {
                    val statusName = prefs.getString(KEY_STATUS, null)
                    val status = AdbConnectionStatus.entries
                        .firstOrNull { it.name == statusName }
                        ?: AdbConnectionStatus.IDLE
                    Triple(
                        status,
                        prefs.getString(KEY_DETAIL, "").orEmpty(),
                        prefs.getString(KEY_SCRIPT, "").orEmpty(),
                    )
                },
                saveMeta = { status, detail, script ->
                    prefs.edit {
                        putString(KEY_STATUS, status.name)
                        putString(KEY_DETAIL, detail)
                        putString(KEY_SCRIPT, script)
                    }
                },
            )
        }
    }
}
