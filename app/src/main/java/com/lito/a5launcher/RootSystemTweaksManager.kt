package com.lito.a5launcher

import android.content.Context
import android.provider.Settings
import android.util.Log
import androidx.core.content.edit
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val ROOT_TWEAKS_PREFS = "a5_root_tweaks"
private const val KEY_LAST_APPLIED_BOOT_COUNT = "last_applied_boot_count"
private const val TXZ_WEATHER_PACKAGE = "com.txznet.weather"

internal fun shouldRunBootTweaksForBootCount(
    currentBootCount: Int,
    lastAppliedBootCount: Int,
): Boolean {
    if (currentBootCount <= 0) return lastAppliedBootCount <= 0
    return currentBootCount != lastAppliedBootCount
}

internal fun parseTweaksResultMarker(output: String): Boolean =
    output.lineSequence().any { it.trim().startsWith("TWEAKS_OK ") }

internal fun buildBootTweaksScript(packageName: String): String? {
    if (!isSafePackageName(packageName)) return null
    return """
        for KEY in force_resizable_activities enable_non_resizable_multi_window enable_freeform_support; do
          CUR=${'$'}(settings get global "${'$'}KEY" 2>/dev/null | tr -d '\r\n ')
          if [ "${'$'}CUR" != "1" ]; then
            settings put global "${'$'}KEY" 1 >/dev/null 2>&1 || true
          fi
        done

        appops set "$packageName" ACCESS_RESTRICTED_SETTINGS allow >/dev/null 2>&1 || true
        appops set "$packageName" SYSTEM_ALERT_WINDOW allow >/dev/null 2>&1 || true
        pm grant "$packageName" android.permission.WRITE_SECURE_SETTINGS >/dev/null 2>&1 || true

        if pm path "$TXZ_WEATHER_PACKAGE" >/dev/null 2>&1; then
          if ! pm list packages -d "$TXZ_WEATHER_PACKAGE" 2>/dev/null | grep -q "$TXZ_WEATHER_PACKAGE"; then
            pm disable "$TXZ_WEATHER_PACKAGE" >/dev/null 2>&1 || true
          fi
          am force-stop "$TXZ_WEATHER_PACKAGE" >/dev/null 2>&1 || true
        fi

        NEED_RESTART=0

        CUR_SNAP=${'$'}(cmd overlay lookup android android:integer/config_dockedStackDividerSnapMode 2>/dev/null | tr -d '\r\n ')
        if [ "${'$'}CUR_SNAP" != "0" ]; then
          cmd overlay fabricate --target android --name SplitSnapMode --config land android:integer/config_dockedStackDividerSnapMode 0x10 0 >/dev/null 2>&1 || true
          cmd overlay enable com.android.shell:SplitSnapMode >/dev/null 2>&1 || true
          NEED_RESTART=1
        fi

        CUR_FREE=${'$'}(cmd overlay lookup android android:bool/config_dockedStackDividerFreeSnapMode 2>/dev/null | tr -d '\r\n ')
        if [ "${'$'}CUR_FREE" != "true" ]; then
          cmd overlay fabricate --target android --name SplitFreeSnap android:bool/config_dockedStackDividerFreeSnapMode 0x12 1 >/dev/null 2>&1 || true
          cmd overlay enable com.android.shell:SplitFreeSnap >/dev/null 2>&1 || true
          NEED_RESTART=1
        fi

        CUR_VOLTE=${'$'}(cmd overlay lookup com.android.systemui com.android.systemui:bool/config_display_volte 2>/dev/null | tr -d '\r\n ')
        if [ "${'$'}CUR_VOLTE" != "false" ]; then
          cmd overlay fabricate --target com.android.systemui --name HideVolte com.android.systemui:bool/config_display_volte 0x12 0 >/dev/null 2>&1 || true
          cmd overlay enable com.android.shell:HideVolte >/dev/null 2>&1 || true
          NEED_RESTART=1
        fi

        SNAP=${'$'}(cmd overlay lookup android android:integer/config_dockedStackDividerSnapMode 2>/dev/null | tr -d '\r\n ')
        FREE=${'$'}(cmd overlay lookup android android:bool/config_dockedStackDividerFreeSnapMode 2>/dev/null | tr -d '\r\n ')
        VOLTE=${'$'}(cmd overlay lookup com.android.systemui com.android.systemui:bool/config_display_volte 2>/dev/null | tr -d '\r\n ')

        if [ "${'$'}NEED_RESTART" = "1" ]; then
          killall com.android.systemui >/dev/null 2>&1 || true
        fi

        echo "TWEAKS_OK snap=${'$'}SNAP free=${'$'}FREE volte=${'$'}VOLTE restarted=${'$'}NEED_RESTART"
    """.trimIndent()
}

/**
 * Applies the persistent Choiceway head-unit system tweaks directly from A5 Cockpit via
 * Magisk `su`—eliminating any need for a boot-time Magisk module (`service.sh`) that could
 * race with initial display bringup.
 *
 * Runs at most once per cold boot (`Settings.Global.BOOT_COUNT`), only after `MainActivity`
 * has unlocked and rendered the dashboard, and only restarts `com.android.systemui` when one
 * or more overlays actually needed to be fabricated or re-enabled.
 */
internal object RootSystemTweaksManager {
    private const val TAG = "RootSystemTweaks"
    private const val BOOT_SETTLE_DELAY_MS = 4_000L
    private const val SU_TWEAKS_TIMEOUT_SECONDS = 12L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val inFlightOrDoneInProcess = AtomicBoolean(false)

    fun scheduleBootTweaksIfNeeded(context: Context) {
        val appContext = context.applicationContext
        if (!RootSplitScreenController.isOemSplitSupported(appContext)) return
        if (!inFlightOrDoneInProcess.compareAndSet(false, true)) return

        scope.launch {
            try {
                val prefs = appContext.getSharedPreferences(ROOT_TWEAKS_PREFS, Context.MODE_PRIVATE)
                val currentBootCount = runCatching {
                    Settings.Global.getInt(
                        appContext.contentResolver,
                        Settings.Global.BOOT_COUNT,
                        -1,
                    )
                }.getOrDefault(-1)
                val lastAppliedBootCount = prefs.getInt(KEY_LAST_APPLIED_BOOT_COUNT, -1)
                if (!shouldRunBootTweaksForBootCount(currentBootCount, lastAppliedBootCount)) {
                    Log.d(TAG, "Boot tweaks already applied for bootCount=$currentBootCount.")
                    return@launch
                }

                delay(BOOT_SETTLE_DELAY_MS)
                if (!RootSplitScreenController.hasRootAccess()) {
                    Log.d(TAG, "Skipping native root boot tweaks: su not granted.")
                    inFlightOrDoneInProcess.set(false)
                    return@launch
                }

                val script = buildBootTweaksScript(appContext.packageName) ?: return@launch
                val result = RootSplitScreenController.runSuCommand(
                    command = script,
                    timeoutSeconds = SU_TWEAKS_TIMEOUT_SECONDS,
                )
                val ok = result != null &&
                    result.first == 0 &&
                    parseTweaksResultMarker(result.second)
                if (ok) {
                    if (currentBootCount > 0) {
                        prefs.edit { putInt(KEY_LAST_APPLIED_BOOT_COUNT, currentBootCount) }
                    }
                    RecentAppsAccessibilityService.tryEnsureEnabledWithSecureSettings(appContext)
                    Log.i(
                        TAG,
                        "Applied native boot tweaks (bootCount=$currentBootCount): " +
                            result.second.trim(),
                    )
                } else {
                    inFlightOrDoneInProcess.set(false)
                    Log.w(
                        TAG,
                        "Native boot tweaks did not confirm success (exit=${result?.first}): " +
                            "${result?.second}",
                    )
                }
            } catch (e: Exception) {
                inFlightOrDoneInProcess.set(false)
                Log.w(TAG, "Native boot tweaks failed: ${e.message}")
            }
        }
    }
}
