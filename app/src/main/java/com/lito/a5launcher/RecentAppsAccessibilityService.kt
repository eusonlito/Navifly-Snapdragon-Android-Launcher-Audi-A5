package com.lito.a5launcher

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Settings
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import androidx.core.content.ContextCompat

internal fun containsAccessibilityService(
    enabledServices: String?,
    componentName: String,
    shortComponentName: String,
): Boolean = enabledServices
    .orEmpty()
    .split(':')
    .map { it.trim() }
    .any { it == componentName || it == shortComponentName }

internal fun appendAccessibilityService(
    enabledServices: String?,
    componentName: String,
    shortComponentName: String,
): String {
    val entries = enabledServices
        .orEmpty()
        .split(':')
        .map { it.trim() }
        .filter { it.isNotEmpty() }
    if (entries.any { it == componentName || it == shortComponentName }) {
        return entries.joinToString(":")
    }
    return (entries + componentName).joinToString(":")
}

class RecentAppsAccessibilityService : AccessibilityService() {
    override fun onServiceConnected() {
        activeService = this
    }

    override fun onDestroy() {
        if (activeService === this) activeService = null
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    companion object {
        private const val TAG = "RecentAppsA11y"

        @Volatile
        private var activeService: RecentAppsAccessibilityService? = null

        fun isConnected(): Boolean = activeService != null

        fun openNativeRecentApps(): Boolean =
            activeService?.performGlobalAction(GLOBAL_ACTION_RECENTS) == true

        /**
         * When `WRITE_SECURE_SETTINGS` has been granted via ADB, ensures this
         * AccessibilityService remains registered in `Settings.Secure` (recovering
         * automatically if an APK update temporarily drops it).
         *
         * Returns `true` if the service is now listed in `ENABLED_ACCESSIBILITY_SERVICES`.
         */
        fun tryEnsureEnabledWithSecureSettings(context: Context): Boolean {
            val component = ComponentName(context, RecentAppsAccessibilityService::class.java)
            val fullName = component.flattenToString()
            val shortName = component.flattenToShortString()
            val current = runCatching {
                Settings.Secure.getString(
                    context.contentResolver,
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
                )
            }.getOrNull()
            val alreadyListed = containsAccessibilityService(current, fullName, shortName)
            val a11yEnabled = runCatching {
                Settings.Secure.getInt(
                    context.contentResolver,
                    Settings.Secure.ACCESSIBILITY_ENABLED,
                    0,
                ) == 1
            }.getOrDefault(false)
            if (alreadyListed && a11yEnabled) return true

            val hasPerm = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.WRITE_SECURE_SETTINGS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!hasPerm) return false

            return runCatching {
                val updated = appendAccessibilityService(current, fullName, shortName)
                Settings.Secure.putString(
                    context.contentResolver,
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
                    updated,
                )
                Settings.Secure.putInt(
                    context.contentResolver,
                    Settings.Secure.ACCESSIBILITY_ENABLED,
                    1,
                )
                Log.i(TAG, "Restored RecentAppsAccessibilityService via WRITE_SECURE_SETTINGS.")
                true
            }.onFailure {
                Log.w(TAG, "Could not restore RecentAppsAccessibilityService: ${it.message}")
            }.getOrDefault(false)
        }
    }
}
