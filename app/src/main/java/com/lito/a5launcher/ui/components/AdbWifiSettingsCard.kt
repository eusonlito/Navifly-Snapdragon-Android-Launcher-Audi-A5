package com.lito.a5launcher.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lito.a5launcher.AdbWifiState
import com.lito.a5launcher.R

@Composable
internal fun AdbWifiSettingsCard(
    state: AdbWifiState,
    onSetEnabled: (Boolean) -> Unit,
    onSaveCurrentWifi: () -> Unit,
    onClearTrustedWifi: () -> Unit,
    onOpenWirelessDebugging: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val offLabel = stringResource(R.string.system_adb_wifi_off)
    val onLabel = stringResource(R.string.system_adb_wifi_on)

    SettingsCard(
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = SettingsDimensions.CardPadding, vertical = 12.dp),
    ) {
        SettingsSectionTitle(stringResource(R.string.system_adb_wifi), SettingsIcons.Wifi) {
            AdbWifiEndpointBadge(state, onClick = onOpenWirelessDebugging)
        }
        Spacer(Modifier.height(8.dp))

        if (state.hasPermission) {
            SettingsSegmentedSelector(
                options = listOf(false, true),
                selected = state.adbWifiEnabled,
                label = { enabled -> if (enabled) onLabel else offLabel },
                controlHeight = 32.dp,
                onSelected = onSetEnabled,
            )
        } else {
            Text(
                text = stringResource(R.string.system_adb_wifi_permission_needed),
                color = SettingsPalette.Warning,
                fontSize = 10.sp,
                lineHeight = 13.sp,
                fontFamily = FontFamily.Monospace,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Spacer(Modifier.weight(1f))

        val trustedSsid = state.trustedSsid
        val connectedSsid = state.connectedSsid
        when {
            trustedSsid != null -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .height(36.dp)
                            .clip(SettingsControlShape)
                            .background(SettingsPalette.Raised)
                            .border(
                                1.dp,
                                if (state.connectedToTrustedWifi) {
                                    SettingsPalette.Success.copy(alpha = 0.55f)
                                } else {
                                    SettingsPalette.Border
                                },
                                SettingsControlShape,
                            )
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(
                                    if (state.connectedToTrustedWifi) {
                                        SettingsPalette.Success
                                    } else {
                                        SettingsPalette.SubtleText
                                    },
                                ),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.system_adb_wifi_auto_active, trustedSsid),
                            color = SettingsPalette.Text,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    SettingsDeleteIconButton(
                        contentDescription = stringResource(R.string.system_adb_wifi_auto_clear),
                        onClick = onClearTrustedWifi,
                    )
                }
            }
            connectedSsid != null -> {
                SettingsActionButton(
                    text = stringResource(R.string.system_adb_wifi_auto_save, connectedSsid),
                    controlHeight = 36.dp,
                    modifier = Modifier.fillMaxWidth(),
                    icon = SettingsIcons.Wifi,
                    onClick = onSaveCurrentWifi,
                )
            }
            else -> {
                Text(
                    text = stringResource(R.string.system_adb_wifi_connect_wifi),
                    color = SettingsPalette.MutedText,
                    fontSize = 11.sp,
                    lineHeight = 14.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun AdbWifiEndpointBadge(
    state: AdbWifiState,
    onClick: () -> Unit,
) {
    val label = when {
        state.adbWifiEnabled && !state.endpoint.isNullOrBlank() -> state.endpoint
        state.adbWifiEnabled && !state.localIpAddress.isNullOrBlank() && state.portLookupTimedOut ->
            state.localIpAddress
        state.adbWifiEnabled && !state.localIpAddress.isNullOrBlank() ->
            stringResource(R.string.system_adb_wifi_waiting_port)
        state.adbWifiEnabled -> stringResource(R.string.system_adb_wifi_view_port)
        else -> stringResource(R.string.system_adb_wifi_open_settings)
    }

    val accent = when {
        state.adbWifiEnabled && !state.endpoint.isNullOrBlank() -> SettingsPalette.Success
        state.adbWifiEnabled -> SettingsPalette.Accent
        else -> SettingsPalette.MutedText
    }
    val shape = RoundedCornerShape(6.dp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        modifier = Modifier
            .clip(shape)
            .background(accent.copy(alpha = 0.14f))
            .border(1.dp, accent.copy(alpha = 0.35f), shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 3.dp),
    ) {
        Icon(
            imageVector = SettingsIcons.Gear,
            contentDescription = stringResource(R.string.system_adb_wifi_open_settings),
            tint = accent,
            modifier = Modifier.size(11.dp),
        )
        Text(
            text = label,
            color = accent,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
