package com.lito.a5launcher.ui.components

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.edit
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lito.a5launcher.AdbWifiState
import com.lito.a5launcher.R
import com.lito.a5launcher.functional.FunctionalEventLogAccess
import com.lito.a5launcher.functional.RawEventStreamSnapshot
import com.lito.a5launcher.functional.RawStreamEventKind
import com.lito.a5launcher.functional.RawStreamPreviewEntry
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val LOGS_SUBPANEL_PREF_KEY = "logs_subpanel"

internal enum class LogsSubPanel {
    FUNCTIONAL,
    RAW_STREAM,
    ADB,
}

internal fun parseLogsSubPanel(name: String?): LogsSubPanel =
    LogsSubPanel.entries.firstOrNull { it.name == name } ?: LogsSubPanel.FUNCTIONAL

/**
 * Multi-subpanel container for the Settings -> Logs tab.
 * Houses the functional event journal, raw telemetry stream capture,
 * and local ADB Wi-Fi / script runner console.
 */
@Composable
internal fun LogsSettingsPanel(
    access: FunctionalEventLogAccess?,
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
    val prefs = remember { context.getSharedPreferences("launcher_settings", Context.MODE_PRIVATE) }
    val rawSnapshot = access?.rawStream?.snapshot?.collectAsStateWithLifecycle()?.value
    var selectedSubPanel by remember {
        mutableStateOf(
            if (access?.rawStream?.isRecording == true) {
                LogsSubPanel.RAW_STREAM
            } else {
                parseLogsSubPanel(prefs.getString(LOGS_SUBPANEL_PREF_KEY, null))
            },
        )
    }

    LaunchedEffect(selectedSubPanel) {
        prefs.edit { putString(LOGS_SUBPANEL_PREF_KEY, selectedSubPanel.name) }
    }

    val functionalLabel = stringResource(R.string.logs_subpanel_functional)
    val rawStreamLabel = stringResource(R.string.logs_subpanel_raw_stream)
    val adbLabel = stringResource(R.string.logs_subpanel_adb)

    Column(modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SettingsSegmentedSelector(
                options = LogsSubPanel.entries,
                selected = selectedSubPanel,
                label = { panel ->
                    when (panel) {
                        LogsSubPanel.FUNCTIONAL -> functionalLabel
                        LogsSubPanel.RAW_STREAM -> rawStreamLabel
                        LogsSubPanel.ADB -> adbLabel
                    }
                },
                controlHeight = SettingsDimensions.SelectorHeight,
                modifier = Modifier.width(540.dp),
                onSelected = { selectedSubPanel = it },
            )
            if (rawSnapshot?.recording == true) {
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(SettingsPalette.Danger.copy(alpha = 0.16f))
                        .border(1.dp, SettingsPalette.Danger.copy(alpha = 0.55f), CircleShape)
                        .clickable { selectedSubPanel = LogsSubPanel.RAW_STREAM }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    Box(
                        Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(SettingsPalette.Danger),
                    )
                    Text(
                        text = stringResource(R.string.logs_raw_recording_indicator),
                        color = SettingsPalette.Text,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = rawSnapshot.totalEvents.toString(),
                        color = SettingsPalette.Danger,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }

        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (selectedSubPanel) {
                LogsSubPanel.FUNCTIONAL -> FunctionalLogsPanel(
                    access = access,
                    modifier = Modifier.fillMaxSize(),
                )
                LogsSubPanel.RAW_STREAM -> RawStreamLogsPanel(
                    access = access,
                    modifier = Modifier.fillMaxSize(),
                )
                LogsSubPanel.ADB -> AdbConsoleLogsPanel(
                    adbWifiState = adbWifiState,
                    onSetAdbWifiEnabled = onSetAdbWifiEnabled,
                    onSaveCurrentWifiAsTrustedAdb = onSaveCurrentWifiAsTrustedAdb,
                    onClearTrustedAdbWifi = onClearTrustedAdbWifi,
                    onRefreshAdbWifiState = onRefreshAdbWifiState,
                    onStartAdbEndpointDiscovery = onStartAdbEndpointDiscovery,
                    onStopAdbEndpointDiscovery = onStopAdbEndpointDiscovery,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

@Composable
private fun RawStreamLogsPanel(
    access: FunctionalEventLogAccess?,
    modifier: Modifier = Modifier,
) {
    if (access == null) {
        Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                stringResource(R.string.functional_logs_loading),
                color = SettingsPalette.MutedText,
                fontSize = 11.sp,
            )
        }
        return
    }

    val context = LocalContext.current
    val resources = LocalResources.current
    val locale = LocalConfiguration.current.locales[0]
    val scope = rememberCoroutineScope()
    val snapshot by access.rawStream.snapshot.collectAsStateWithLifecycle()

    var exporting by remember { mutableStateOf(false) }
    var clearing by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<FloatingNotification?>(null) }
    var showClearConfirmation by remember { mutableStateOf(false) }
    var showAllEvents by remember { mutableStateOf(false) }
    var expandedEntryId by remember { mutableStateOf<Long?>(null) }

    LaunchedEffect(notice) {
        if (notice != null) {
            delay(FLOATING_NOTIFICATION_VISIBLE_MS)
            notice = null
        }
    }

    val exportDestination = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { destination ->
        if (destination != null) {
            scope.launch {
                exporting = true
                val exported = withContext(Dispatchers.IO) {
                    val output = runCatching {
                        context.contentResolver.openOutputStream(destination, "w")
                    }.getOrNull() ?: return@withContext false
                    output.use { stream ->
                        access.rawStream.exportTo(stream)
                    }
                }
                exporting = false
                notice = FloatingNotification(
                    resources.getString(
                        if (exported) R.string.raw_stream_exported else R.string.raw_stream_export_failed,
                    ),
                    if (exported) FloatingNotificationTone.SUCCESS else FloatingNotificationTone.ERROR,
                )
            }
        }
    }

    if (showClearConfirmation) {
        AlertDialog(
            onDismissRequest = { showClearConfirmation = false },
            title = { Text(stringResource(R.string.raw_stream_clear_confirm_title)) },
            text = { Text(stringResource(R.string.raw_stream_clear_confirm_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearConfirmation = false
                        scope.launch {
                            clearing = true
                            val cleared = access.rawStream.clear()
                            clearing = false
                            notice = FloatingNotification(
                                resources.getString(
                                    if (cleared) R.string.raw_stream_cleared else R.string.raw_stream_clear_failed,
                                ),
                                if (cleared) FloatingNotificationTone.SUCCESS else FloatingNotificationTone.ERROR,
                            )
                        }
                    },
                ) {
                    Text(
                        stringResource(R.string.raw_stream_clear),
                        color = SettingsPalette.Danger,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirmation = false }) {
                    Text(stringResource(R.string.functional_logs_delete_cancel))
                }
            },
        )
    }

    val busy = exporting || clearing
    val displayedEntries = remember(snapshot.recentEntries, showAllEvents) {
        if (showAllEvents) snapshot.recentEntries else snapshot.recentEntries.filter { it.important }
    }

    Box(modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(SettingsDimensions.CardGap),
        ) {
            RawStreamControlsCard(
                snapshot = snapshot,
                locale = locale,
                busy = busy,
                onToggleRecording = { record ->
                    if (record) access.startRawStream() else access.stopRawStream()
                },
                onExport = {
                    if (!busy && snapshot.fileSizeBytes > 0L) {
                        exportDestination.launch(access.rawStream.exportFileName())
                    }
                },
                onRequestClear = {
                    if (!busy && !snapshot.recording && snapshot.fileSizeBytes > 0L) {
                        showClearConfirmation = true
                    }
                },
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
            RawStreamFeedCard(
                snapshot = snapshot,
                entries = displayedEntries,
                showAllEvents = showAllEvents,
                expandedEntryId = expandedEntryId,
                onSelectShowAll = { showAllEvents = it },
                onToggleExpanded = { id ->
                    expandedEntryId = if (expandedEntryId == id) null else id
                },
                modifier = Modifier.weight(2f).fillMaxHeight(),
            )
        }

        val activeNotice = if (exporting) {
            FloatingNotification(
                stringResource(R.string.raw_stream_exporting),
                FloatingNotificationTone.PROGRESS,
            )
        } else {
            notice
        }
        FloatingNotificationHost(
            notification = activeNotice,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 14.dp),
        )
    }
}

@Composable
private fun RawStreamControlsCard(
    snapshot: RawEventStreamSnapshot,
    locale: Locale,
    busy: Boolean,
    onToggleRecording: (Boolean) -> Unit,
    onExport: () -> Unit,
    onRequestClear: () -> Unit,
    modifier: Modifier,
) {
    val stoppedLabel = stringResource(R.string.raw_stream_stopped)
    val recordingLabel = stringResource(R.string.raw_stream_recording)
    val statusText = when {
        snapshot.recording -> recordingLabel
        snapshot.capReached -> stringResource(R.string.raw_stream_status_cap_reached)
        else -> stoppedLabel
    }
    val statusColor = when {
        snapshot.recording -> SettingsPalette.Danger
        snapshot.capReached -> SettingsPalette.Warning
        else -> SettingsPalette.SubtleText
    }

    SettingsCard(modifier) {
        SettingsSectionTitle(stringResource(R.string.raw_stream_title), SettingsIcons.Activity)
        Spacer(Modifier.height(10.dp))
        SettingsSegmentedSelector(
            options = listOf(false, true),
            selected = snapshot.recording,
            label = { active -> if (active) recordingLabel else stoppedLabel },
            controlHeight = SettingsDimensions.SelectorHeight,
            enabled = !busy,
            onSelected = onToggleRecording,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = stringResource(R.string.raw_stream_hint),
            color = SettingsPalette.MutedText,
            fontSize = 11.sp,
            lineHeight = 15.sp,
        )
        Spacer(Modifier.height(10.dp))
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
        ) {
            SettingsValueRow(
                label = stringResource(R.string.raw_stream_status),
                value = statusText,
                statusColor = statusColor,
            )
            SettingsValueRow(
                label = stringResource(R.string.raw_stream_total_events),
                value = snapshot.totalEvents.toString(),
            )
            SettingsValueRow(
                label = stringResource(R.string.raw_stream_climate_decisions),
                value = snapshot.climateDecisionEvents.toString(),
            )
            SettingsValueRow(
                label = stringResource(R.string.raw_stream_broadcasts),
                value = snapshot.broadcastEvents.toString(),
            )
            SettingsValueRow(
                label = stringResource(R.string.raw_stream_aidl_events),
                value = snapshot.aidlEvents.toString(),
            )
            SettingsValueRow(
                label = stringResource(R.string.raw_stream_file_size),
                value = formatStorageSize(snapshot.fileSizeBytes, locale),
                divider = false,
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SettingsActionButton(
                text = stringResource(R.string.raw_stream_export),
                controlHeight = SettingsDimensions.ActionHeight,
                modifier = Modifier.weight(1f),
                enabled = !busy && snapshot.fileSizeBytes > 0L,
                prominent = !snapshot.recording && snapshot.fileSizeBytes > 0L,
                icon = SettingsIcons.Download,
                onClick = onExport,
            )
            SettingsActionButton(
                text = stringResource(R.string.raw_stream_clear),
                controlHeight = SettingsDimensions.ActionHeight,
                modifier = Modifier.weight(1f),
                enabled = !busy && !snapshot.recording && snapshot.fileSizeBytes > 0L,
                destructive = true,
                icon = SettingsIcons.Trash,
                onClick = onRequestClear,
            )
        }
    }
}

@Composable
private fun RawStreamFeedCard(
    snapshot: RawEventStreamSnapshot,
    entries: List<RawStreamPreviewEntry>,
    showAllEvents: Boolean,
    expandedEntryId: Long?,
    onSelectShowAll: (Boolean) -> Unit,
    onToggleExpanded: (Long) -> Unit,
    modifier: Modifier,
) {
    SettingsCard(modifier) {
        SettingsSectionTitle(stringResource(R.string.raw_stream_live_feed), SettingsIcons.Document) {
            SettingsCountBadge(entries.size.toString())
        }
        Spacer(Modifier.height(10.dp))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RawStreamFilterChip(
                label = stringResource(R.string.raw_stream_filter_important),
                selected = !showAllEvents,
                onClick = { onSelectShowAll(false) },
            )
            RawStreamFilterChip(
                label = stringResource(R.string.raw_stream_filter_all),
                selected = showAllEvents,
                onClick = { onSelectShowAll(true) },
            )
        }
        Spacer(Modifier.height(10.dp))
        if (entries.isEmpty()) {
            SettingsEmptyState(
                icon = SettingsIcons.Activity,
                text = stringResource(
                    if (snapshot.recording) R.string.raw_stream_waiting else R.string.raw_stream_empty,
                ),
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(entries, key = RawStreamPreviewEntry::id) { entry ->
                    RawStreamEntryRow(
                        entry = entry,
                        expanded = entry.id == expandedEntryId,
                        onClick = { onToggleExpanded(entry.id) },
                    )
                }
            }
        }
    }
}

@Composable
private fun RawStreamFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val background = if (selected) SettingsPalette.Accent else SettingsPalette.Raised
    val borderColor = if (selected) SettingsPalette.Accent else SettingsPalette.Border
    val textColor = if (selected) SettingsPalette.OnAccent else SettingsPalette.Text
    Box(
        Modifier
            .clip(SettingsControlShape)
            .background(background)
            .border(1.dp, borderColor, SettingsControlShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Text(
            text = label,
            color = textColor,
            fontSize = 10.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
        )
    }
}

@Composable
private fun RawStreamEntryRow(
    entry: RawStreamPreviewEntry,
    expanded: Boolean,
    onClick: () -> Unit,
) {
    val badgeColor = when (entry.kind) {
        RawStreamEventKind.CLIMATE_DECISION -> SettingsPalette.Accent
        RawStreamEventKind.CLIMATE_OVERLAY -> SettingsPalette.Warning
        RawStreamEventKind.ENGINE -> SettingsPalette.Success
        RawStreamEventKind.BROADCAST -> Color(0xFF6BB8FF)
        RawStreamEventKind.SESSION -> SettingsPalette.Text
        RawStreamEventKind.AIDL -> SettingsPalette.MutedText
    }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(SettingsControlShape)
            .background(SettingsPalette.Raised)
            .border(1.dp, SettingsPalette.Border, SettingsControlShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = entry.badge,
                color = badgeColor,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(badgeColor.copy(alpha = 0.14f))
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = entry.summary,
                color = SettingsPalette.Text,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = if (expanded) 4 else 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = formatRawStreamDelta(entry.deltaMs),
                color = SettingsPalette.MutedText,
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
            )
        }
        if (entry.detail.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = entry.detail,
                color = SettingsPalette.MutedText,
                fontSize = 10.sp,
                lineHeight = 14.sp,
                fontFamily = FontFamily.Monospace,
                maxLines = if (expanded) 12 else 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

internal fun formatRawStreamDelta(deltaMs: Long): String {
    val safe = deltaMs.coerceAtLeast(0L)
    val minutes = safe / 60_000L
    val seconds = (safe % 60_000L) / 1_000L
    val millis = safe % 1_000L
    return String.format(Locale.US, "+%02d:%02d.%03d", minutes, seconds, millis)
}
