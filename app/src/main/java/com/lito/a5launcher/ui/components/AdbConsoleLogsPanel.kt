package com.lito.a5launcher.ui.components

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.snapshotFlow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.edit
import com.lito.a5launcher.AdbWifiState
import com.lito.a5launcher.R
import com.lito.a5launcher.adb.AdbKeyStore
import com.lito.a5launcher.adb.AdbLocalClient
import com.lito.a5launcher.adb.AdbShellResult
import com.lito.a5launcher.openWirelessDebuggingSettings
import com.lito.a5launcher.parseAdbPort
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val ADB_LOCAL_HOST = "127.0.0.1"
private const val ADB_DEFAULT_PORT = "5555"
private const val ADB_LOCAL_PORT_PREF_KEY = "adb_local_port"
private const val MAX_SCRIPT_BYTES = 256 * 1024
private const val MAX_CONSOLE_LINES = 4_000

private enum class AdbLineTone {
    HEADER,
    STDOUT,
    SUCCESS,
    ERROR,
}

private data class AdbConsoleLine(
    val text: String,
    val tone: AdbLineTone = AdbLineTone.STDOUT,
)

private enum class AdbConnectionStatus {
    IDLE,
    BUSY,
    CONNECTED,
    ERROR,
}

private fun classifyAdbOutputTone(line: String): AdbLineTone {
    val trimmed = line.trim()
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

@Composable
internal fun AdbConsoleLogsPanel(
    adbWifiState: AdbWifiState,
    onSetAdbWifiEnabled: (Boolean) -> Unit,
    onSaveCurrentWifiAsTrustedAdb: () -> Unit,
    onClearTrustedAdbWifi: () -> Unit,
    onRefreshAdbWifiState: () -> Unit,
    onStartAdbEndpointDiscovery: () -> Unit,
    onStopAdbEndpointDiscovery: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val prefs = remember { context.getSharedPreferences("launcher_settings", Context.MODE_PRIVATE) }
    val adbClient = remember(context) {
        AdbLocalClient(AdbKeyStore(File(context.applicationContext.filesDir, "adb")))
    }

    DisposableEffect(Unit) {
        onRefreshAdbWifiState()
        onStartAdbEndpointDiscovery()
        onDispose { onStopAdbEndpointDiscovery() }
    }

    val portFieldState = rememberTextFieldState(
        initialText = prefs.getString(ADB_LOCAL_PORT_PREF_KEY, ADB_DEFAULT_PORT) ?: ADB_DEFAULT_PORT,
    )
    val portText = portFieldState.text.toString()
    var status by remember { mutableStateOf(AdbConnectionStatus.IDLE) }
    var statusDetail by remember { mutableStateOf("") }
    var lastScriptLabel by remember { mutableStateOf("") }
    var notice by remember { mutableStateOf<FloatingNotification?>(null) }
    val consoleLines = remember { mutableStateListOf<AdbConsoleLine>() }
    val listState = rememberLazyListState()

    val detectedWifiPort = remember(adbWifiState.endpoint) {
        parseAdbPort(adbWifiState.endpoint?.substringAfterLast(':'))
    }

    LaunchedEffect(portFieldState) {
        snapshotFlow { portFieldState.text.toString() }.collect { current ->
            if (parseAdbPort(current) != null) {
                prefs.edit { putString(ADB_LOCAL_PORT_PREF_KEY, current) }
            }
        }
    }

    LaunchedEffect(notice) {
        if (notice != null) {
            delay(FLOATING_NOTIFICATION_VISIBLE_MS)
            notice = null
        }
    }

    LaunchedEffect(consoleLines.size) {
        if (consoleLines.isNotEmpty()) {
            listState.animateScrollToItem(consoleLines.lastIndex)
        }
    }

    fun appendLine(text: String, tone: AdbLineTone = classifyAdbOutputTone(text)) {
        if (consoleLines.size >= MAX_CONSOLE_LINES) {
            consoleLines.removeAt(0)
        }
        consoleLines.add(AdbConsoleLine(text, tone))
    }

    fun updatePort(newPort: String) {
        val filtered = newPort.filter { it.isDigit() }.take(5)
        portFieldState.setTextAndPlaceCursorAtEnd(filtered)
        if (parseAdbPort(filtered) != null) {
            prefs.edit { putString(ADB_LOCAL_PORT_PREF_KEY, filtered) }
        }
    }

    fun resolveConnectHosts(): List<String> = buildList {
        add(ADB_LOCAL_HOST)
        adbWifiState.localIpAddress?.takeIf { it.isNotBlank() && it != ADB_LOCAL_HOST }?.let(::add)
    }

    suspend fun runWithHostFallback(
        port: Int,
        action: (host: String) -> AdbShellResult,
    ): Pair<String, AdbShellResult> {
        var lastError: Exception? = null
        for (host in resolveConnectHosts()) {
            try {
                return host to action(host)
            } catch (e: Exception) {
                lastError = e
            }
        }
        throw lastError ?: IOException("No se pudo conectar con ADB en el puerto $port.")
    }

    fun queryDisplayName(uri: Uri): String = context.contentResolver
        .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
        ?: uri.lastPathSegment.orEmpty().substringAfterLast('/').ifBlank { "script.sh" }

    val scriptPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val port = parseAdbPort(portText)
        if (port == null) {
            notice = FloatingNotification(
                resources.getString(R.string.adb_console_invalid_port),
                FloatingNotificationTone.ERROR,
            )
            return@rememberLauncherForActivityResult
        }
        scope.launch {
            status = AdbConnectionStatus.BUSY
            val fileName = queryDisplayName(uri)
            lastScriptLabel = fileName
            statusDetail = resources.getString(R.string.adb_console_running_file, fileName)
            val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
            appendLine("=== [$stamp] $fileName (port $port) ===", AdbLineTone.HEADER)
            val startedMs = System.currentTimeMillis()
            val runResult = runCatching {
                val scriptText = withContext(Dispatchers.IO) {
                    val bytes = context.contentResolver.openInputStream(uri)?.use { stream ->
                        stream.readNBytes(MAX_SCRIPT_BYTES + 1)
                    } ?: throw IOException(resources.getString(R.string.adb_console_read_failed))
                    if (bytes.size > MAX_SCRIPT_BYTES) {
                        throw IOException(resources.getString(R.string.adb_console_file_too_large))
                    }
                    bytes.toString(Charsets.UTF_8)
                }
                withContext(Dispatchers.IO) {
                    runWithHostFallback(port) { host ->
                        adbClient.executeScript(
                            host = host,
                            port = port,
                            scriptContent = scriptText,
                            onOutputLine = { line ->
                                scope.launch { appendLine(line) }
                            },
                        )
                    }
                }
            }
            val elapsedMs = System.currentTimeMillis() - startedMs
            runResult.onSuccess { (host, result) ->
                val rc = result.exitCode ?: 0
                val summary = "=== Fin · $host:$port · exit=$rc · ${elapsedMs} ms ==="
                appendLine(summary, if (rc == 0) AdbLineTone.SUCCESS else AdbLineTone.ERROR)
                status = if (rc == 0) AdbConnectionStatus.CONNECTED else AdbConnectionStatus.ERROR
                statusDetail = resources.getString(R.string.adb_console_finished_code, rc)
                notice = FloatingNotification(
                    resources.getString(
                        if (rc == 0) R.string.adb_console_run_ok else R.string.adb_console_run_nonzero,
                        rc,
                    ),
                    if (rc == 0) FloatingNotificationTone.SUCCESS else FloatingNotificationTone.ERROR,
                )
            }.onFailure { error ->
                val msg = error.message?.takeIf { it.isNotBlank() } ?: error::class.java.simpleName
                appendLine("ERROR: $msg", AdbLineTone.ERROR)
                status = AdbConnectionStatus.ERROR
                statusDetail = msg
                notice = FloatingNotification(
                    resources.getString(R.string.adb_console_connect_failed),
                    FloatingNotificationTone.ERROR,
                )
            }
        }
    }

    val outputExporter = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain"),
    ) { destination ->
        if (destination == null) return@rememberLauncherForActivityResult
        scope.launch {
            val content = consoleLines.joinToString("\n") { it.text } + "\n"
            val saved = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openOutputStream(destination)?.use { out ->
                        out.write(content.toByteArray(Charsets.UTF_8))
                        out.flush()
                    } ?: error("Output stream unavailable")
                    true
                }.getOrDefault(false)
            }
            notice = FloatingNotification(
                resources.getString(
                    if (saved) R.string.adb_console_export_ok else R.string.adb_console_export_failed,
                ),
                if (saved) FloatingNotificationTone.SUCCESS else FloatingNotificationTone.ERROR,
            )
        }
    }

    fun testConnection() {
        val port = parseAdbPort(portText)
        if (port == null) {
            notice = FloatingNotification(
                resources.getString(R.string.adb_console_invalid_port),
                FloatingNotificationTone.ERROR,
            )
            return
        }
        scope.launch {
            status = AdbConnectionStatus.BUSY
            statusDetail = resources.getString(R.string.adb_console_connecting, port)
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    runWithHostFallback(port) { host ->
                        adbClient.testConnection(host, port)
                    }
                }
            }
            result.onSuccess { (host, shell) ->
                val idLine = shell.output.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty()
                val mode = if (shell.usedTls) "TLS" else "TCP"
                appendLine("=== Conexión $mode OK ($host:$port) ===", AdbLineTone.HEADER)
                if (idLine.isNotBlank()) {
                    appendLine(idLine, AdbLineTone.SUCCESS)
                }
                status = AdbConnectionStatus.CONNECTED
                statusDetail = idLine.ifBlank { "$host:$port ($mode)" }
                notice = FloatingNotification(
                    resources.getString(R.string.adb_console_connected_toast, "$host:$port"),
                    FloatingNotificationTone.SUCCESS,
                )
            }.onFailure { error ->
                val msg = error.message?.takeIf { it.isNotBlank() } ?: error::class.java.simpleName
                appendLine("ERROR ($ADB_LOCAL_HOST:$port): $msg", AdbLineTone.ERROR)
                status = AdbConnectionStatus.ERROR
                statusDetail = msg
                notice = FloatingNotification(
                    resources.getString(R.string.adb_console_connect_failed),
                    FloatingNotificationTone.ERROR,
                )
            }
        }
    }

    Box(modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(SettingsDimensions.CardGap),
        ) {
            Column(
                modifier = Modifier
                    .weight(0.41f)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(SettingsDimensions.CardGap),
            ) {
                AdbWifiSettingsCard(
                    state = adbWifiState,
                    onSetEnabled = onSetAdbWifiEnabled,
                    onSaveCurrentWifi = onSaveCurrentWifiAsTrustedAdb,
                    onClearTrustedWifi = onClearTrustedAdbWifi,
                    onOpenWirelessDebugging = { openWirelessDebuggingSettings(context) },
                    modifier = Modifier
                        .weight(0.43f)
                        .fillMaxWidth(),
                )
                SettingsCard(
                    modifier = Modifier
                        .weight(0.57f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(
                        horizontal = SettingsDimensions.CardPadding,
                        vertical = 12.dp,
                    ),
                ) {
                    SettingsSectionTitle(
                        stringResource(R.string.adb_console_runner_title),
                        SettingsIcons.Activity,
                    ) {
                        AdbStatusPill(status)
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = "$ADB_LOCAL_HOST:",
                            color = SettingsPalette.MutedText,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFamily = FontFamily.Monospace,
                        )
                        Box(
                            modifier = Modifier
                                .width(84.dp)
                                .height(34.dp)
                                .clip(SettingsControlShape)
                                .background(SettingsPalette.Raised)
                                .border(1.dp, SettingsPalette.Border, SettingsControlShape)
                                .padding(horizontal = 10.dp),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            BasicTextField(
                                state = portFieldState,
                                lineLimits = TextFieldLineLimits.SingleLine,
                                enabled = status != AdbConnectionStatus.BUSY,
                                inputTransformation = InputTransformation {
                                    val digitsOnly = asCharSequence().filter { it.isDigit() }.take(5)
                                    if (digitsOnly.toString() != asCharSequence().toString()) {
                                        replace(0, length, digitsOnly)
                                    }
                                },
                                textStyle = TextStyle(
                                    color = SettingsPalette.Text,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace,
                                ),
                                cursorBrush = SolidColor(SettingsPalette.Accent),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        AdbPortPresetChip(
                            label = ADB_DEFAULT_PORT,
                            selected = portText == ADB_DEFAULT_PORT,
                            onClick = { updatePort(ADB_DEFAULT_PORT) },
                        )
                        if (detectedWifiPort != null && detectedWifiPort.toString() != ADB_DEFAULT_PORT) {
                            AdbPortPresetChip(
                                label = detectedWifiPort.toString(),
                                selected = portText == detectedWifiPort.toString(),
                                onClick = { updatePort(detectedWifiPort.toString()) },
                            )
                        }
                    }
                    if (statusDetail.isNotBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = statusDetail,
                            color = when (status) {
                                AdbConnectionStatus.CONNECTED -> SettingsPalette.Success
                                AdbConnectionStatus.ERROR -> SettingsPalette.Danger
                                else -> SettingsPalette.MutedText
                            },
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SettingsActionButton(
                            text = stringResource(R.string.adb_console_test),
                            controlHeight = 36.dp,
                            enabled = status != AdbConnectionStatus.BUSY,
                            icon = SettingsIcons.Refresh,
                            modifier = Modifier.weight(0.42f),
                            onClick = ::testConnection,
                        )
                        SettingsActionButton(
                            text = stringResource(R.string.adb_console_run_file),
                            controlHeight = 36.dp,
                            enabled = status != AdbConnectionStatus.BUSY,
                            prominent = true,
                            icon = SettingsIcons.Upload,
                            modifier = Modifier.weight(0.58f),
                            onClick = { scriptPicker.launch(arrayOf("*/*")) },
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SettingsActionButton(
                            text = stringResource(R.string.adb_console_save_output),
                            controlHeight = 34.dp,
                            enabled = consoleLines.isNotEmpty() && status != AdbConnectionStatus.BUSY,
                            icon = SettingsIcons.Download,
                            modifier = Modifier.weight(0.62f),
                            onClick = {
                                val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
                                outputExporter.launch("a5-adb-output-$stamp.txt")
                            },
                        )
                        SettingsActionButton(
                            text = stringResource(R.string.adb_console_clear),
                            controlHeight = 34.dp,
                            enabled = consoleLines.isNotEmpty() && status != AdbConnectionStatus.BUSY,
                            destructive = true,
                            icon = SettingsIcons.Trash,
                            modifier = Modifier.weight(0.38f),
                            onClick = {
                                consoleLines.clear()
                                lastScriptLabel = ""
                                statusDetail = ""
                                if (status != AdbConnectionStatus.BUSY) {
                                    status = AdbConnectionStatus.IDLE
                                }
                            },
                        )
                    }
                }
            }

            SettingsCard(
                modifier = Modifier
                    .weight(0.59f)
                    .fillMaxHeight(),
                contentPadding = PaddingValues(
                    horizontal = SettingsDimensions.CardPadding,
                    vertical = 12.dp,
                ),
            ) {
                SettingsSectionTitle(
                    stringResource(R.string.adb_console_output_title),
                    SettingsIcons.Document,
                ) {
                    val badgeText = when {
                        lastScriptLabel.isNotBlank() -> "$lastScriptLabel · ${consoleLines.size}"
                        consoleLines.isNotEmpty() -> consoleLines.size.toString()
                        else -> null
                    }
                    if (badgeText != null) {
                        Text(
                            text = badgeText,
                            color = SettingsPalette.Accent,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(SettingsPalette.Accent.copy(alpha = 0.14f))
                                .padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(SettingsPalette.Track)
                        .border(1.dp, SettingsPalette.Border, RoundedCornerShape(10.dp))
                        .padding(12.dp),
                ) {
                    if (consoleLines.isEmpty()) {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Text(
                                text = stringResource(R.string.adb_console_empty_hint),
                                color = SettingsPalette.MutedText,
                                fontSize = 11.5.sp,
                                lineHeight = 16.sp,
                            )
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = stringResource(R.string.adb_console_setup_hint),
                                color = SettingsPalette.SubtleText,
                                fontSize = 10.sp,
                                lineHeight = 14.sp,
                                fontFamily = FontFamily.Monospace,
                            )
                        }
                    } else {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            itemsIndexed(
                                items = consoleLines,
                                key = { index, _ -> index },
                            ) { _, entry ->
                                Text(
                                    text = entry.text,
                                    color = when (entry.tone) {
                                        AdbLineTone.HEADER -> SettingsPalette.Accent
                                        AdbLineTone.SUCCESS -> SettingsPalette.Success
                                        AdbLineTone.ERROR -> SettingsPalette.Danger
                                        AdbLineTone.STDOUT -> SettingsPalette.Text
                                    },
                                    fontSize = 10.5.sp,
                                    lineHeight = 14.sp,
                                    fontFamily = FontFamily.Monospace,
                                )
                            }
                        }
                    }
                }
            }
        }

        FloatingNotificationHost(
            notification = notice,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 8.dp),
        )
    }
}

@Composable
private fun AdbStatusPill(status: AdbConnectionStatus) {
    val (label, color) = when (status) {
        AdbConnectionStatus.IDLE -> stringResource(R.string.adb_console_status_idle) to SettingsPalette.MutedText
        AdbConnectionStatus.BUSY -> stringResource(R.string.adb_console_status_busy) to SettingsPalette.Accent
        AdbConnectionStatus.CONNECTED -> stringResource(R.string.adb_console_status_ok) to SettingsPalette.Success
        AdbConnectionStatus.ERROR -> stringResource(R.string.adb_console_status_error) to SettingsPalette.Danger
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(color.copy(alpha = 0.14f))
            .padding(horizontal = 8.dp, vertical = 2.dp),
    ) {
        Box(
            Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(color),
        )
        Text(
            text = label,
            color = color,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun AdbPortPresetChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(6.dp)
    val tint = if (selected) SettingsPalette.Accent else SettingsPalette.MutedText
    Box(
        modifier = Modifier
            .height(34.dp)
            .clip(shape)
            .background(if (selected) SettingsPalette.Accent.copy(alpha = 0.16f) else SettingsPalette.Raised)
            .border(1.dp, if (selected) SettingsPalette.Accent.copy(alpha = 0.55f) else SettingsPalette.Border, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = tint,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
        )
    }
}
