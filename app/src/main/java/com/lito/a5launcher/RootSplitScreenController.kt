package com.lito.a5launcher

import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import android.view.WindowManager
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal const val OEM_EVENT_CENTER_PACKAGE = "com.szchoiceway.eventcenter"
internal const val OEM_ACTION_SPLIT_EXIT = "com.szchoiceway.systemui.Splitscreen.exit"
private val SAFE_PACKAGE_REGEX = Regex("^[A-Za-z0-9._]+$")
private val WMSHELL_SERVICE = "com.android.systemui/.SystemUIService"

internal fun isSafePackageName(packageName: String): Boolean =
    SAFE_PACKAGE_REGEX.matches(packageName)

internal fun buildWmshellSplitScript(
    sidePackageName: String,
    cockpitActivityMatch: String = "SplitCockpitActivity",
    compactTargetX: Int? = null,
): String? {
    if (!isSafePackageName(sidePackageName)) return null
    val escapedPkg = sidePackageName.replace(".", "\\.")
    val swipeBlock = if (compactTargetX != null && compactTargetX > 0) {
        """
        SNAP_MODE=${'$'}(cmd overlay lookup android android:integer/config_dockedStackDividerSnapMode 2>/dev/null | tr -d '\r\n ')
        FREE_SNAP=${'$'}(cmd overlay lookup android android:bool/config_dockedStackDividerFreeSnapMode 2>/dev/null | tr -d '\r\n ')
        if [ "${'$'}SNAP_MODE" = "0" ] || [ "${'$'}FREE_SNAP" = "true" ]; then
          sleep 0.25
          DIV_LINE=${'$'}(dumpsys activity service $WMSHELL_SERVICE WMShell 2>/dev/null | grep 'dividerBounds=' | head -n 1)
          BOUNDS=${'$'}(echo "${'$'}DIV_LINE" | sed -n 's/.*dividerBounds=\[\([0-9]*\),\([0-9]*\)\]\[\([0-9]*\),\([0-9]*\)\].*/\1 \2 \3 \4/p')
          set -- ${'$'}BOUNDS
          if [ -n "${'$'}4" ]; then
            CX=${'$'}(( (${'$'}1 + ${'$'}3) / 2 ))
            CY=${'$'}(( (${'$'}2 + ${'$'}4) / 2 ))
            DIFF=${'$'}(( CX - $compactTargetX ))
            if [ "${'$'}DIFF" -gt 72 ] || [ "${'$'}DIFF" -lt -72 ]; then
              input swipe "${'$'}CX" "${'$'}CY" "$compactTargetX" "${'$'}CY" 360
              echo "SWIPED=${'$'}CX->$compactTargetX"
            fi
          fi
        fi
        """.trimIndent()
    } else {
        ""
    }
    return """
        SIDE_ID=""
        i=0
        while [ "${'$'}i" -lt 18 ]; do
          STACK=${'$'}(am stack list 2>/dev/null)
          SIDE_ID=${'$'}(echo "${'$'}STACK" | grep -E "taskId=[0-9]+: ${escapedPkg}/" | sed -n 's/.*taskId=\([0-9][0-9]*\).*/\1/p' | head -n 1)
          COCKPIT_VIS=${'$'}(echo "${'$'}STACK" | grep -E "$cockpitActivityMatch.*visible=true")
          if [ -n "${'$'}SIDE_ID" ] && [ -n "${'$'}COCKPIT_VIS" ]; then
            break
          fi
          sleep 0.1
          i=${'$'}((i + 1))
        done
        if [ -z "${'$'}SIDE_ID" ]; then
          echo "SPLIT_ERR=NO_SIDE_TASK"
          exit 1
        fi
        WMS=${'$'}(dumpsys activity service $WMSHELL_SERVICE WMShell 2>/dev/null)
        if echo "${'$'}WMS" | grep -q "isSplitActive=true"; then
          dumpsys activity service $WMSHELL_SERVICE WMShell splitscreen removeFromSideStage "${'$'}SIDE_ID" >/dev/null 2>&1 || true
          sleep 0.15
        fi
        dumpsys activity service $WMSHELL_SERVICE WMShell splitscreen moveToSideStage "${'$'}SIDE_ID" 1 >/dev/null 2>&1
        j=0
        VISIBLE=""
        while [ "${'$'}j" -lt 15 ]; do
          if dumpsys activity service $WMSHELL_SERVICE WMShell 2>/dev/null | grep -q "isSplitVisible=true"; then
            VISIBLE="1"
            break
          fi
          sleep 0.1
          j=${'$'}((j + 1))
        done
        if [ -z "${'$'}VISIBLE" ]; then
          echo "SPLIT_ERR=NOT_VISIBLE"
          exit 1
        fi
        $swipeBlock
        echo "SPLIT_OK=${'$'}SIDE_ID"
    """.trimIndent()
}

internal fun buildOemSplitExitCommand(): String =
    "am broadcast -a $OEM_ACTION_SPLIT_EXIT --ez mainSide true"

internal fun isRootIdentityOutput(output: String): Boolean =
    output.contains("uid=0(")

/**
 * Native Android 14 WMShell split-screen controller backed by Magisk `su`.
 *
 * Uses `dumpsys activity service com.android.systemui/.SystemUIService WMShell splitscreen
 * moveToSideStage <taskId> 1`, which runs purely through Android 14 Shell Transitions
 * (`StageCoordinator.prepareEnterSplitScreen` + `SplitScreenTransitions.startEnterTransition`).
 *
 * Unlike the Choiceway OEM `Splitscreen.startTask` broadcast—which calls the legacy Android 12/13
 * `startWithLegacyTransition` path, gets hijacked by Shell Transitions' `flingDividerToCenter()`
 * (forcing 50/50), flashes background tasks, and leaves `StageCoordinator` task state dirty—
 * `moveToSideStage` enters split-screen cleanly with `SplitCockpitActivity` on the left and the
 * chosen app on the right, ready for an instant compact divider snap.
 */
internal object RootSplitScreenController {
    private const val TAG = "RootSplitScreen"
    private const val SU_CHECK_TIMEOUT_SECONDS = 3L
    private const val SU_SPLIT_TIMEOUT_SECONDS = 8L

    @Volatile
    private var rootGrantedCached: Boolean? = null

    fun isOemSplitSupported(context: Context): Boolean = runCatching {
        context.packageManager.getPackageInfo(
            OEM_EVENT_CENTER_PACKAGE,
            PackageManager.PackageInfoFlags.of(0L),
        )
        true
    }.getOrDefault(false)

    suspend fun hasRootAccess(): Boolean = withContext(Dispatchers.IO) {
        if (rootGrantedCached == true) return@withContext true
        val granted = runSuCommand("id", SU_CHECK_TIMEOUT_SECONDS)?.let { (exitCode, output) ->
            exitCode == 0 && isRootIdentityOutput(output)
        } == true
        if (granted) {
            rootGrantedCached = true
        }
        granted
    }

    /**
     * Pairs the already-started [sidePackageName] task into WMShell's right `SideStage` while
     * `SplitCockpitActivity` is the visible fullscreen task (automatically placed in `MainStage`
     * on the left).
     *
     * When [performRootSwipeFallback] is `true` (used when `RecentAppsAccessibilityService` is
     * not connected), also slides the divider to the compact left ratio inside the same `su` call
     * whenever the custom split-snap overlay is active.
     */
    suspend fun launchNativeSplitScreen(
        context: Context,
        sidePackageName: String,
        splitRatio: Float = DEFAULT_SPLIT_LEFT_RATIO,
        performRootSwipeFallback: Boolean = false,
    ): Boolean {
        if (!hasRootAccess()) return false
        val targetX = if (performRootSwipeFallback) {
            val widthPx = context.getSystemService(WindowManager::class.java)
                ?.maximumWindowMetrics
                ?.bounds
                ?.width()
                ?: 0
            if (widthPx > 0) computeSplitDividerTargetX(widthPx, splitRatio).roundToInt() else null
        } else {
            null
        }
        val script = buildWmshellSplitScript(
            sidePackageName = sidePackageName,
            compactTargetX = targetX,
        ) ?: return false

        val result = withContext(Dispatchers.IO) {
            runSuCommand(script, SU_SPLIT_TIMEOUT_SECONDS)
        }
        val ok = result != null && result.first == 0 && result.second.contains("SPLIT_OK=")
        Log.i(
            TAG,
            "Native WMShell split launch ($sidePackageName, swipeFallback=$performRootSwipeFallback): " +
                "ok=$ok exit=${result?.first} out=${result?.second?.replace('\n', ' ')}",
        )
        return ok
    }

    suspend fun exitNativeSplitScreen(context: Context): Boolean {
        if (!isOemSplitSupported(context)) return false
        if (rootGrantedCached != true && !hasRootAccess()) return false
        val result = withContext(Dispatchers.IO) {
            runSuCommand(buildOemSplitExitCommand(), SU_CHECK_TIMEOUT_SECONDS)
        }
        val ok = result != null && result.first == 0
        Log.i(TAG, "Native root split exit: ok=$ok exit=${result?.first}")
        return ok
    }

    internal fun runSuCommand(command: String, timeoutSeconds: Long): Pair<Int, String>? {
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
            val finished = process.waitFor(timeoutSeconds, TimeUnit.SECONDS)
            if (!finished) {
                process.destroyForcibly()
                Log.w(TAG, "su command timed out after ${timeoutSeconds}s")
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
