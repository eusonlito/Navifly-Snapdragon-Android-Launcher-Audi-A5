package com.lito.a5launcher.obd

import android.content.SharedPreferences
import androidx.core.content.edit

internal class ObdSettingsStore(
    private val preferences: SharedPreferences,
) {
    fun read(): ObdSettings {
        val transport = preferences.getString(KEY_TRANSPORT, null)
            ?.let { raw -> ObdTransportType.entries.firstOrNull { it.name == raw } }
            ?: ObdTransportType.BLE
        return ObdSettings(
            enabled = preferences.getBoolean(KEY_ENABLED, false),
            deviceAddress = preferences.getString(KEY_DEVICE_ADDRESS, null)
                ?.trim()?.takeIf { it.isNotEmpty() },
            deviceName = preferences.getString(KEY_DEVICE_NAME, null)
                ?.trim()?.takeIf { it.isNotEmpty() },
            transport = transport,
            autoConnect = preferences.getBoolean(KEY_AUTO_CONNECT, true),
        )
    }

    fun write(settings: ObdSettings) {
        preferences.edit {
            putBoolean(KEY_ENABLED, settings.enabled)
            if (settings.deviceAddress.isNullOrBlank()) {
                remove(KEY_DEVICE_ADDRESS)
            } else {
                putString(KEY_DEVICE_ADDRESS, settings.deviceAddress.trim())
            }
            if (settings.deviceName.isNullOrBlank()) {
                remove(KEY_DEVICE_NAME)
            } else {
                putString(KEY_DEVICE_NAME, settings.deviceName.trim())
            }
            putString(KEY_TRANSPORT, settings.transport.name)
            putBoolean(KEY_AUTO_CONNECT, settings.autoConnect)
        }
    }

    companion object {
        const val PREFERENCES_NAME = "obd_settings"
        private const val KEY_ENABLED = "enabled"
        private const val KEY_DEVICE_ADDRESS = "device_address"
        private const val KEY_DEVICE_NAME = "device_name"
        private const val KEY_TRANSPORT = "transport"
        private const val KEY_AUTO_CONNECT = "auto_connect"
    }
}
