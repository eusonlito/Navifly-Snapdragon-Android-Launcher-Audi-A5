package com.lito.a5launcher

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal const val OEM_EVENT_CENTER_PACKAGE = "com.szchoiceway.eventcenter"
internal const val OEM_ACTION_SPLIT_START_TASK = "com.szchoiceway.systemui.Splitscreen.startTask"
internal const val OEM_ACTION_SPLIT_EXIT = "com.szchoiceway.systemui.Splitscreen.exit"
private val SAFE_COMPONENT_REGEX = Regex("^[A-Za-z0-9._$]+/[A-Za-z0-9._$]+$")

internal fun isSafeFlattenedComponent(component: String): Boolean =
    SAFE_COMPONENT_REGEX.matches(component)

internal fun buildOemSplitStartCommand(
    mainComponent: String,
    sideComponent: String,
    splitRatio: Float = DEFAULT_SPLIT_LEFT_RATIO,
): String? {
    if (!isSafeFlattenedComponent(mainComponent) || !isSafeFlattenedComponent(sideComponent)) {
        return null
    }
    val clampedRatio = splitRatio.coerceIn(0.18f, 0.50f)
    val ratioStr = String.format(Locale.US, "%.3f", clampedRatio)
    return "am broadcast -a $OEM_ACTION_SPLIT_START_TASK " +
        "--es mainTask '$mainComponent' " +
        "--es sideTask '$sideComponent' " +
        "--ef splitRatio $ratioStr"
}

internal fun buildOemSplitExitCommand(): String =
    "am broadcast -a $OEM_ACTION_SPLIT_EXIT"

internal fun isRootIdentityOutput(output: String): Boolean =
    output.contains("uid=0(")

/**
 * Direct native 20/80 split-screen controller backed by Magisk `su` on Choiceway/Navifly
 * head units.
 *
 * When Magisk grants root access to A5 Cockpit and the OEM SystemUI (`com.szchoiceway`)
 * is present, split-screen is triggered directly through `StageCoordinator.startWithLegacyTransition`
 * via `com.szchoiceway.systemui.Splitscreen.startTask` with the exact `splitRatio`—avoiding
 * Quickstep Recents, Accessibility gestures, and transition curtains altogether.
 *
 * On devices without root or without OEM SystemUI (e.g. emulator), every method returns
 * `false` immediately so the caller falls back cleanly to the standard Accessibility path.
 */
internal object RootSplitScreenController {
    private const val TAG = "RootSplitScreen"
    private const val SU_TIMEOUT_SECONDS = 4L

    @Volatile
    private var rootGrantedCached: Boolean? = null

    fun resolveLaunchableComponent(context: Context, packageName: String): String? {
        val component: ComponentName = context.packageManager
            .getLaunchIntentForPackage(packageName)
            ?.component
            ?: return null
        return component.flattenToShortString().takeIf(::isSafeFlattenedComponent)
    }

    fun isOemSplitSupported(context: Context): Boolean = runCatching {
        context.packageManager.getPackageInfo(
            OEM_EVENT_CENTER_PACKAGE,
            PackageManager.PackageInfoFlags.of(0L),
        )
        true
    }.getOrDefault(false)

    suspend fun hasRootAccess(): Boolean = withContext(Dispatchers.IO) {
        if (rootGrantedCached == true) return@withContext true
        val granted = runSuCommand("id")?.let { (exitCode, output) ->
            exitCode == 0 && isRootIdentityOutput(output)
        } == true
        if (granted) {
            rootGrantedCached = true
        }
        granted
    }

    suspend fun launchNativeSplitScreen(
        context: Context,
        sidePackageName: String,
        splitRatio: Float = DEFAULT_SPLIT_LEFT_RATIO,
    ): Boolean {
        if (!isOemSplitSupported(context)) return false
        val mainComponent = ComponentName(context, SplitCockpitActivity::class.java)
            .flattenToShortString()
        val sideComponent = resolveLaunchableComponent(context, sidePackageName) ?: return false
        val command = buildOemSplitStartCommand(
            mainComponent = mainComponent,
            sideComponent = sideComponent,
            splitRatio = splitRatio,
        ) ?: return false
        if (!hasRootAccess()) return false

        val result = withContext(Dispatchers.IO) { runSuCommand(command) }
        val ok = result != null && result.first == 0 && result.second.contains("Broadcast completed")
        Log.i(
            TAG,
            "Native root split launch ($mainComponent + $sideComponent @ $splitRatio): ok=$ok exit=${result?.first}",
        )
        return ok
    }

    suspend fun exitNativeSplitScreen(context: Context): Boolean {
        if (!isOemSplitSupported(context)) return false
        if (rootGrantedCached != true && !hasRootAccess()) return false
        val result = withContext(Dispatchers.IO) { runSuCommand(buildOemSplitExitCommand()) }
        val ok = result != null && result.first == 0
        Log.i(TAG, "Native root split exit: ok=$ok exit=${result?.first}")
        return ok
    }

    private fun runSuCommand(command: String): Pair<Int, String>? {
        var process: Process? = null
        return try {
            process = ProcessBuilder("su", "-c", command)
                .redirectErrorStream(true)
                .start()
            val output = StringBuilder()
            BufferedReader(InputStreamReader(process.inputStream, Charsets.UTF_8)).use { reader ->
                var line = reader.readLine()
                while (line != null) {
                    if (output.isNotEmpty()) output.append('\n')
                    output.append(line)
                    line = reader.readLine()
                }
            }
            val finished = process.waitFor(SU_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            if (!finished) {
                process.destroyForcibly()
                Log.w(TAG, "su command timed out after ${SU_TIMEOUT_SECONDS}s")
                null
            } else {
                process.exitValue() to output.toString()
            }
        } catch (e: Exception) {
            Log.d(TAG, "su unavailable or failed: ${e.message}")
            null
        } finally {
            runCatching { process?.destroy() }.let { }
        }
    }
}
