package com.lito.a5launcher.ui.components

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.view.WindowManager
import java.util.Locale
import kotlin.math.roundToInt

internal data class ByteCapacitySnapshot(
    val totalBytes: Long,
    val availableBytes: Long,
) {
    val usedBytes: Long
        get() = (totalBytes - availableBytes).coerceAtLeast(0L)

    val usedFraction: Float
        get() = if (totalBytes > 0L) {
            (usedBytes.toDouble() / totalBytes.toDouble()).toFloat().coerceIn(0f, 1f)
        } else {
            0f
        }
}

internal data class DeviceHardwareSnapshot(
    val model: String,
    val androidVersion: String,
    val cpuSummary: String,
    val ram: ByteCapacitySnapshot,
    val storage: ByteCapacitySnapshot,
    val displaySummary: String,
)

internal fun formatDeviceCapacityBytes(bytes: Long, locale: Locale): String {
    val safe = bytes.coerceAtLeast(0L)
    val gib = safe / (1024.0 * 1024.0 * 1024.0)
    return when {
        gib >= 100.0 -> String.format(locale, "%.0f GB", gib)
        gib >= 1.0 -> String.format(locale, "%.1f GB", gib)
        else -> {
            val mib = safe / (1024.0 * 1024.0)
            String.format(locale, "%.0f MB", mib)
        }
    }
}

internal fun formatDeviceUsageLine(
    capacity: ByteCapacitySnapshot,
    freeLabel: String,
    locale: Locale,
): String {
    if (capacity.totalBytes <= 0L) return "—"
    val used = formatDeviceCapacityBytes(capacity.usedBytes, locale)
    val total = formatDeviceCapacityBytes(capacity.totalBytes, locale)
    val free = formatDeviceCapacityBytes(capacity.availableBytes, locale)
    return "$used / $total · $free $freeLabel"
}

internal fun buildCpuSummary(
    socModel: String?,
    hardware: String?,
    coreCount: Int,
    primaryAbi: String?,
    coresLabel: String,
): String {
    val chip = socModel
        ?.trim()
        ?.takeIf { it.isNotEmpty() && !it.equals("unknown", ignoreCase = true) }
        ?: hardware
            ?.trim()
            ?.takeIf { it.isNotEmpty() && !it.equals("unknown", ignoreCase = true) }
    val parts = buildList {
        if (chip != null) add(chip)
        if (coreCount > 0) add("$coreCount $coresLabel")
        primaryAbi?.trim()?.takeIf { it.isNotEmpty() }?.let { add(it) }
    }
    return parts.joinToString(" · ").ifEmpty { "—" }
}

internal fun readDeviceHardwareSnapshot(
    context: Context,
    coresLabel: String,
): DeviceHardwareSnapshot {
    val model = listOf(Build.MANUFACTURER, Build.MODEL)
        .filter { it.isNotBlank() }
        .distinct()
        .joinToString(" ")
    val androidVersion = "${Build.VERSION.RELEASE} · API ${Build.VERSION.SDK_INT}"
    val cpuSummary = buildCpuSummary(
        socModel = Build.SOC_MODEL,
        hardware = Build.HARDWARE,
        coreCount = Runtime.getRuntime().availableProcessors(),
        primaryAbi = Build.SUPPORTED_ABIS.firstOrNull(),
        coresLabel = coresLabel,
    )

    val ram = runCatching {
        val activityManager = context.getSystemService(ActivityManager::class.java)
        val info = ActivityManager.MemoryInfo()
        activityManager?.getMemoryInfo(info)
        ByteCapacitySnapshot(
            totalBytes = info.totalMem.coerceAtLeast(0L),
            availableBytes = info.availMem.coerceAtLeast(0L),
        )
    }.getOrDefault(ByteCapacitySnapshot(0L, 0L))

    val storage = runCatching {
        val statFs = StatFs(Environment.getDataDirectory().path)
        ByteCapacitySnapshot(
            totalBytes = statFs.totalBytes.coerceAtLeast(0L),
            availableBytes = statFs.availableBytes.coerceAtLeast(0L),
        )
    }.getOrDefault(ByteCapacitySnapshot(0L, 0L))

    val displaySummary = runCatching {
        val windowManager = context.getSystemService(WindowManager::class.java)
        val bounds = windowManager?.currentWindowMetrics?.bounds
        val dpi = context.resources.displayMetrics.densityDpi
        val refreshHz = runCatching { context.display.refreshRate.roundToInt() }.getOrDefault(0)
        buildList {
            if (bounds != null && bounds.width() > 0 && bounds.height() > 0) {
                add("${bounds.width()}×${bounds.height()}")
            }
            if (dpi > 0) add("$dpi dpi")
            if (refreshHz > 0) add("$refreshHz Hz")
        }.joinToString(" · ").ifEmpty { "—" }
    }.getOrDefault("—")

    return DeviceHardwareSnapshot(
        model = model,
        androidVersion = androidVersion,
        cpuSummary = cpuSummary,
        ram = ram,
        storage = storage,
        displaySummary = displaySummary,
    )
}
