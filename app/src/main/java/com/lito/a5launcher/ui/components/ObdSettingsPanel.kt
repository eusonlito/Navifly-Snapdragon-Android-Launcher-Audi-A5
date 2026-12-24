package com.lito.a5launcher.ui.components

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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lito.a5launcher.R
import com.lito.a5launcher.obd.ObdConnectionState
import com.lito.a5launcher.obd.ObdDiscoveredDevice
import com.lito.a5launcher.obd.ObdFuelRateSource
import com.lito.a5launcher.obd.ObdStatusSnapshot
import com.lito.a5launcher.obd.ObdTelemetryManager
import com.lito.a5launcher.obd.ObdTransportType
import java.util.Locale

@Composable
internal fun ObdSettingsPanel(
    status: ObdStatusSnapshot,
    onSetEnabled: (Boolean) -> Unit,
    onSetAutoConnect: (Boolean) -> Unit,
    onSelectDevice: (ObdDiscoveredDevice) -> Unit,
    onClearDevice: () -> Unit,
    onStartScan: () -> Unit,
    onStopScan: () -> Unit,
    onConnectNow: () -> Unit,
    onDisconnectNow: () -> Unit,
    onRunProbe: () -> Unit,
    onRefreshState: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val locale = LocalConfiguration.current.locales[0]
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        onRefreshState()
    }

    LaunchedEffect(Unit) {
        onRefreshState()
    }

    val stateLabel = obdStateLabel(status.connectionState)
    val stateColor = obdStateColor(status.connectionState)
    val toggleLabels = mapOf(
        false to stringResource(R.string.obd_toggle_off),
        true to stringResource(R.string.obd_toggle_on),
    )

    Row(
        modifier.fillMaxSize(),
        horizontalArrangement = Arrangement.spacedBy(SettingsDimensions.CardGap),
    ) {
        // Card 1: Connection, enablement & BLE adapter discovery
        SettingsCard(Modifier.weight(1.1f).fillMaxHeight()) {
            SettingsSectionTitle(stringResource(R.string.obd_adapter_section), SettingsIcons.Chip) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(stateColor),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        stateLabel,
                        color = stateColor,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                    )
                }
            }
            Spacer(Modifier.height(10.dp))

            SettingsLabel(stringResource(R.string.obd_enable_label))
            SettingsSegmentedSelector(
                options = listOf(false, true),
                selected = status.enabled,
                label = { toggleLabels.getValue(it) },
                controlHeight = SettingsDimensions.SelectorHeight,
                onSelected = { enable ->
                    if (enable && !status.permissionsGranted) {
                        permissionLauncher.launch(ObdTelemetryManager.REQUIRED_PERMISSIONS)
                    }
                    onSetEnabled(enable)
                },
            )

            Spacer(Modifier.height(10.dp))

            SettingsValueRow(
                label = stringResource(R.string.obd_configured_device),
                value = status.configuredDeviceName
                    ?: status.configuredDeviceAddress
                    ?: stringResource(R.string.obd_no_device),
                icon = SettingsIcons.Activity,
            )
            SettingsValueRow(
                label = stringResource(R.string.obd_transport_label),
                value = when (status.activeTransport ?: status.preferredTransport) {
                    ObdTransportType.BLE -> stringResource(R.string.obd_transport_ble)
                    ObdTransportType.CLASSIC_SPP -> stringResource(R.string.obd_transport_classic)
                },
                icon = SettingsIcons.Wifi,
                divider = status.adapterInfo.elmVersion != null,
            )
            status.adapterInfo.elmVersion?.let { elm ->
                SettingsValueRow(
                    label = stringResource(R.string.obd_adapter_firmware),
                    value = elm,
                    icon = SettingsIcons.Info,
                    divider = false,
                )
            }

            if (!status.permissionsGranted) {
                Spacer(Modifier.height(8.dp))
                SettingsActionButton(
                    text = stringResource(R.string.obd_grant_permissions),
                    controlHeight = SettingsDimensions.ActionHeight,
                    modifier = Modifier.fillMaxWidth(),
                    prominent = true,
                    icon = SettingsIcons.Lock,
                    onClick = { permissionLauncher.launch(ObdTelemetryManager.REQUIRED_PERMISSIONS) },
                )
            }

            Spacer(Modifier.height(10.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SettingsActionButton(
                    text = stringResource(
                        if (status.scanning) R.string.obd_stop_scan else R.string.obd_scan_button,
                    ),
                    controlHeight = SettingsDimensions.ActionHeight,
                    modifier = Modifier.weight(1f),
                    prominent = !status.isConfigured && !status.scanning,
                    icon = SettingsIcons.Refresh,
                    onClick = {
                        if (!status.permissionsGranted) {
                            permissionLauncher.launch(ObdTelemetryManager.REQUIRED_PERMISSIONS)
                        } else if (status.scanning) {
                            onStopScan()
                        } else {
                            onStartScan()
                        }
                    },
                )
                val isConnectedOrBusy = status.connectionState == ObdConnectionState.CONNECTED ||
                    status.connectionState == ObdConnectionState.CONNECTING ||
                    status.connectionState == ObdConnectionState.INITIALIZING
                SettingsActionButton(
                    text = stringResource(
                        if (isConnectedOrBusy) R.string.obd_disconnect_button else R.string.obd_connect_button,
                    ),
                    controlHeight = SettingsDimensions.ActionHeight,
                    modifier = Modifier.weight(1f),
                    enabled = status.isConfigured,
                    destructive = isConnectedOrBusy,
                    icon = SettingsIcons.Power,
                    onClick = {
                        if (isConnectedOrBusy) onDisconnectNow() else onConnectNow()
                    },
                )
            }

            if (status.isConfigured) {
                Spacer(Modifier.height(8.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SettingsActionButton(
                        text = stringResource(
                            if (status.autoConnect) R.string.obd_autoconnect_on else R.string.obd_autoconnect_off,
                        ),
                        controlHeight = 34.dp,
                        modifier = Modifier.weight(1f),
                        fontSize = 10.sp,
                        onClick = { onSetAutoConnect(!status.autoConnect) },
                    )
                    SettingsActionButton(
                        text = stringResource(R.string.obd_forget_device),
                        controlHeight = 34.dp,
                        modifier = Modifier.weight(0.75f),
                        fontSize = 10.sp,
                        destructive = true,
                        icon = SettingsIcons.Trash,
                        onClick = onClearDevice,
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
            SettingsDivider()
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(R.string.obd_discovered_title),
                color = SettingsPalette.MutedText,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(6.dp))

            if (status.discoveredDevices.isEmpty()) {
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clip(SettingsControlShape)
                        .background(SettingsPalette.Track)
                        .padding(10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        stringResource(
                            if (status.scanning) R.string.obd_scanning_hint else R.string.obd_scan_empty_hint,
                        ),
                        color = SettingsPalette.SubtleText,
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                    )
                }
            } else {
                LazyColumn(
                    Modifier.weight(1f).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(status.discoveredDevices, key = { it.address }) { device ->
                        ObdDeviceRow(
                            device = device,
                            selected = device.address.equals(status.configuredDeviceAddress, ignoreCase = true),
                            onClick = { onSelectDevice(device) },
                        )
                    }
                }
            }
        }

        // Card 2: Live ECU Telemetry & active consumption source
        SettingsCard(Modifier.weight(0.95f).fillMaxHeight()) {
            SettingsSectionTitle(stringResource(R.string.obd_live_section), SettingsIcons.Activity)
            Spacer(Modifier.height(6.dp))

            val live = status.liveTelemetry
            val activeSource = obdFuelSourceLabel(
                connected = status.connectionState == ObdConnectionState.CONNECTED,
                source = live.fuelRateSource,
            )
            val usingEcuFuel = status.connectionState == ObdConnectionState.CONNECTED &&
                live.fuelFlowLitresPerHour != null &&
                live.fuelRateSource != ObdFuelRateSource.NONE

            SettingsStackedValueRow(
                label = stringResource(R.string.obd_consumption_source),
                value = activeSource,
                icon = SettingsIcons.Route,
                statusColor = if (usingEcuFuel) SettingsPalette.Success else SettingsPalette.Accent,
            )
            SettingsValueRow(
                label = stringResource(R.string.obd_fuel_flow),
                value = live.fuelFlowLitresPerHour?.let {
                    String.format(locale, "%.2f L/h", it)
                } ?: "—",
                icon = SettingsIcons.Chart,
            )
            SettingsValueRow(
                label = stringResource(R.string.obd_coolant_temp),
                value = live.coolantTempCelsius?.let {
                    String.format(locale, "%.0f °C", it)
                } ?: "—",
                icon = SettingsIcons.Activity,
            )
            SettingsValueRow(
                label = stringResource(R.string.obd_engine_load),
                value = live.engineLoadPercent?.let {
                    String.format(locale, "%.0f %%", it)
                } ?: "—",
                icon = SettingsIcons.Chip,
            )
            SettingsValueRow(
                label = stringResource(R.string.obd_maf),
                value = live.mafGramsPerSec?.let {
                    String.format(locale, "%.1f g/s", it)
                } ?: "—",
                icon = SettingsIcons.Layers,
            )
            SettingsValueRow(
                label = stringResource(R.string.obd_intake_map),
                value = live.intakeManifoldPressureKpa?.let { "$it kPa" } ?: "—",
                icon = SettingsIcons.Database,
            )
            SettingsValueRow(
                label = stringResource(R.string.obd_battery_voltage),
                value = live.batteryVoltageVolts?.let {
                    String.format(locale, "%.1f V", it)
                } ?: "—",
                icon = SettingsIcons.Power,
                divider = false,
            )

            Spacer(Modifier.weight(1f))
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(SettingsControlShape)
                    .background(SettingsPalette.Raised)
                    .border(1.dp, SettingsPalette.Border, SettingsControlShape)
                    .padding(10.dp),
            ) {
                Text(
                    stringResource(R.string.obd_optional_fallback_note),
                    color = SettingsPalette.MutedText,
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                )
            }
        }

        // Card 3: ECU diagnostic probe & live command log
        SettingsCard(Modifier.weight(1.05f).fillMaxHeight()) {
            SettingsSectionTitle(stringResource(R.string.obd_diagnostics_section), SettingsIcons.Document) {
                if (status.pollCount > 0L) {
                    Text(
                        "#${status.pollCount}",
                        color = SettingsPalette.MutedText,
                        fontSize = 11.sp,
                    )
                }
            }
            Spacer(Modifier.height(8.dp))

            SettingsActionButton(
                text = stringResource(
                    if (status.probing) R.string.obd_probing_ecu else R.string.obd_probe_ecu_button,
                ),
                controlHeight = SettingsDimensions.ActionHeight,
                modifier = Modifier.fillMaxWidth(),
                enabled = status.isConfigured && !status.probing,
                prominent = status.isConfigured && !status.probing,
                icon = SettingsIcons.Sparkles,
                onClick = onRunProbe,
            )

            status.lastError?.takeIf { it.isNotBlank() }?.let { err ->
                Spacer(Modifier.height(8.dp))
                Text(
                    err,
                    color = SettingsPalette.Danger,
                    fontSize = 11.sp,
                    lineHeight = 14.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Spacer(Modifier.height(10.dp))
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clip(SettingsControlShape)
                    .background(SettingsPalette.Track)
                    .border(1.dp, SettingsPalette.Border, SettingsControlShape)
                    .padding(10.dp),
            ) {
                if (status.recentLogLines.isEmpty()) {
                    Text(
                        stringResource(R.string.obd_log_empty_hint),
                        color = SettingsPalette.SubtleText,
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                    )
                } else {
                    LazyColumn(
                        Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        items(status.recentLogLines.asReversed()) { line ->
                            Text(
                                line,
                                color = SettingsPalette.Text.copy(alpha = 0.88f),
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
}

@Composable
private fun ObdDeviceRow(
    device: ObdDiscoveredDevice,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val borderColor = when {
        selected -> SettingsPalette.Accent
        device.recommended -> SettingsPalette.Success.copy(alpha = 0.55f)
        else -> SettingsPalette.Border
    }
    Row(
        Modifier
            .fillMaxWidth()
            .clip(SettingsControlShape)
            .background(if (selected) SettingsPalette.Accent.copy(alpha = 0.14f) else SettingsPalette.Raised)
            .border(1.dp, borderColor, SettingsControlShape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    device.name,
                    color = SettingsPalette.Text,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (device.recommended) {
                    Spacer(Modifier.width(6.dp))
                    Text(
                        stringResource(R.string.obd_recommended_badge),
                        color = SettingsPalette.Success,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(SettingsPalette.Success.copy(alpha = 0.14f))
                            .padding(horizontal = 5.dp, vertical = 1.dp),
                    )
                }
            }
            Text(
                buildString {
                    append(device.address)
                    append(" · ")
                    append(if (device.transport == ObdTransportType.BLE) "BLE" else "BT")
                    device.rssi?.let { append(" · ${it} dBm") }
                },
                color = SettingsPalette.MutedText,
                fontSize = 10.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (selected) {
            Text(
                stringResource(R.string.obd_selected_badge),
                color = SettingsPalette.Accent,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
private fun obdStateLabel(state: ObdConnectionState): String = stringResource(
    when (state) {
        ObdConnectionState.DISABLED -> R.string.obd_state_disabled
        ObdConnectionState.PERMISSIONS_REQUIRED -> R.string.obd_state_permissions
        ObdConnectionState.BLUETOOTH_UNAVAILABLE -> R.string.obd_state_bt_unavailable
        ObdConnectionState.DISCONNECTED -> R.string.obd_state_disconnected
        ObdConnectionState.SCANNING -> R.string.obd_state_scanning
        ObdConnectionState.CONNECTING -> R.string.obd_state_connecting
        ObdConnectionState.INITIALIZING -> R.string.obd_state_initializing
        ObdConnectionState.CONNECTED -> R.string.obd_state_connected
        ObdConnectionState.SLEEPING -> R.string.obd_state_sleeping
        ObdConnectionState.ERROR -> R.string.obd_state_error
    },
)

private fun obdStateColor(state: ObdConnectionState): Color = when (state) {
    ObdConnectionState.CONNECTED -> SettingsPalette.Success
    ObdConnectionState.SCANNING,
    ObdConnectionState.CONNECTING,
    ObdConnectionState.INITIALIZING,
    ObdConnectionState.SLEEPING -> SettingsPalette.Warning
    ObdConnectionState.PERMISSIONS_REQUIRED,
    ObdConnectionState.BLUETOOTH_UNAVAILABLE,
    ObdConnectionState.ERROR -> SettingsPalette.Danger
    ObdConnectionState.DISABLED,
    ObdConnectionState.DISCONNECTED -> SettingsPalette.MutedText
}

@Composable
private fun obdFuelSourceLabel(
    connected: Boolean,
    source: ObdFuelRateSource,
): String = if (!connected) {
    stringResource(R.string.obd_source_estimated_can)
} else {
    when (source) {
        ObdFuelRateSource.PID_5E_FUEL_RATE -> stringResource(R.string.obd_source_ecu_5e)
        ObdFuelRateSource.PID_9D_FUEL_RATE -> stringResource(R.string.obd_source_ecu_9d)
        ObdFuelRateSource.VAG_UDS_FUEL_RATE -> stringResource(R.string.obd_source_ecu_uds)
        ObdFuelRateSource.MAF_WIDEBAND_LAMBDA -> stringResource(R.string.obd_source_ecu_maf_lambda)
        ObdFuelRateSource.NONE -> stringResource(R.string.obd_source_estimated_can_coolant)
    }
}
