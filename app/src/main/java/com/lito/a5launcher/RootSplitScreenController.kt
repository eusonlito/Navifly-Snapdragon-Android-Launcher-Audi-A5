package com.lito.a5launcher

import android.content.ComponentName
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
private val SAFE_COMPONENT_REGEX = Regex("^[A-Za-z0-9._$]+/[A-Za-z0-9._$]+$")
private const val WMSHELL_SERVICE = "com.android.systemui/.SystemUIService"

internal fun isSafePackageName(packageName: String): Boolean =
    SAFE_PACKAGE_REGEX.matches(packageName)

internal fun isSafeFlattenedComponent(component: String): Boolean =
    SAFE_COMPONENT_REGEX.matches(component)

internal fun buildWmshellSplitScript(
    sidePackageName: String,
    sideComponent: String,
    cockpitComponent: String = "com.lito.a5launcher/.SplitCockpitActivity",
    cockpitActivityMatch: String = "SplitCockpitActivity",
    compactTargetX: Int? = null,
): String? {
    if (
        !isSafePackageName(sidePackageName) ||
        !isSafeFlattenedComponent(sideComponent) ||
        !isSafeFlattenedComponent(cockpitComponent)
    ) {
        return null
    }
    val escapedPkg = sidePackageName.replace(".", "\\.")
    val swipeBlock = if (compactTargetX != null && compactTargetX > 0) {
        """
        SNAP_MODE=${'$'}(cmd overlay lookup android android:integer/config_dockedStackDividerSnapMode 2>/dev/null | tr -d '\r\n ')
        FREE_SNAP=${'$'}(cmd overlay lookup android android:bool/config_dockedStackDividerFreeSnapMode 2>/dev/null | tr -d '\r\n ')
        if [ "${'$'}SNAP_MODE" = "0" ] || [ "${'$'}FREE_SNAP" = "true" ]; then
          DIV_LINE=${'$'}(dumpsys activity service $WMSHELL_SERVICE WMShell 2>/dev/null | grep 'dividerBounds=' | head -n 1)
          BOUNDS=${'$'}(echo "${'$'}DIV_LINE" | sed -n 's/.*dividerBounds=\[\([0-9]*\),\([0-9]*\)\]\[\([0-9]*\),\([0-9]*\)\].*/\1 \2 \3 \4/p')
          set -- ${'$'}BOUNDS
          if [ -n "${'$'}4" ]; then
            CX=${'$'}(( (${'$'}1 + ${'$'}3) / 2 ))
            CY=${'$'}(( (${'$'}2 + ${'$'}4) / 2 ))
            DIFF=${'$'}(( CX - $compactTargetX ))
            if [ "${'$'}DIFF" -gt 72 ] || [ "${'$'}DIFF" -lt -72 ]; then
              sleep 0.2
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
        find_running_side_id() {
          am stack list 2>/dev/null | grep -E "taskId=[0-9]+: ${escapedPkg}/.*topActivity=" | sed -n 's/.*taskId=\([0-9][0-9]*\).*/\1/p' | head -n 1
        }

        cockpit_is_visible() {
          am stack list 2>/dev/null | grep -qE "$cockpitActivityMatch.*visible=true.*topActivity="
        }

        side_is_visible() {
          am stack list 2>/dev/null | grep -qE "taskId=${'$'}{1}: .*visible=true.*topActivity="
        }

        SIDE_ID=${'$'}(find_running_side_id)
        COLD_STARTED=0
        if [ -z "${'$'}SIDE_ID" ]; then
          COLD_STARTED=1
          am start -W --activity-no-animation -f 0x10010000 -n "$sideComponent" >/dev/null 2>&1 || true
          i=0
          while [ "${'$'}i" -lt 15 ]; do
            SIDE_ID=${'$'}(find_running_side_id)
            if [ -n "${'$'}SIDE_ID" ]; then
              break
            fi
            sleep 0.1
            i=${'$'}((i + 1))
          done
          if [ -z "${'$'}SIDE_ID" ]; then
            echo "SPLIT_ERR=NO_SIDE_TASK"
            exit 1
          fi
          # Let trampoline/splash activities (such as Waze) finish redirecting before
          # bringing SplitCockpitActivity to front so it does not get covered.
          sleep 0.25
        fi

        am start -W --activity-no-animation -f 0x10010000 -n "$cockpitComponent" >/dev/null 2>&1 || true
        k=0
        while [ "${'$'}k" -lt 12 ]; do
          if cockpit_is_visible; then
            break
          fi
          if [ "${'$'}k" -eq 4 ] || [ "${'$'}k" -eq 8 ]; then
            am start -W --activity-no-animation -f 0x10010000 -n "$cockpitComponent" >/dev/null 2>&1 || true
          fi
          sleep 0.08
          k=${'$'}((k + 1))
        done
        if ! cockpit_is_visible; then
          echo "SPLIT_ERR=NO_COCKPIT_VISIBLE"
          exit 1
        fi

        WMS=${'$'}(dumpsys activity service $WMSHELL_SERVICE WMShell 2>/dev/null)
        ALREADY_PAIRED=0
        if echo "${'$'}WMS" | grep -q "isSplitVisible=true" && side_is_visible "${'$'}SIDE_ID"; then
          ALREADY_PAIRED=1
        else
          if echo "${'$'}WMS" | grep -q "taskId=${'$'}{SIDE_ID} " || echo "${'$'}WMS" | grep -q "task=${'$'}{SIDE_ID} "; then
            dumpsys activity service $WMSHELL_SERVICE WMShell splitscreen removeFromSideStage "${'$'}SIDE_ID" >/dev/null 2>&1 || true
            sleep 0.12
          fi
          dumpsys activity service $WMSHELL_SERVICE WMShell splitscreen moveToSideStage "${'$'}SIDE_ID" 1 >/dev/null 2>&1
          j=0
          VISIBLE=""
          while [ "${'$'}j" -lt 15 ]; do
            if dumpsys activity service $WMSHELL_SERVICE WMShell 2>/dev/null | grep -q "isSplitVisible=true"; then
              VISIBLE="1"
              break
            fi
            sleep 0.08
            j=${'$'}((j + 1))
          done
          if [ -z "${'$'}VISIBLE" ]; then
            echo "SPLIT_ERR=NOT_VISIBLE"
            exit 1
          fi
        fi
        $swipeBlock
        echo "SPLIT_OK=${'$'}SIDE_ID cold=${'$'}COLD_STARTED paired=${'$'}ALREADY_PAIRED"
    """.trimIndent()
}

internal fun buildOemSplitExitCommand(): String =
    "am broadcast -a $OEM_ACTION_SPLIT_EXIT --ez mainSide true"

internal fun isRootIdentityOutput(output: String): Boolean =
    output.contains("uid=0(")

/**
 * Native Android 14 WMShell split-screen controller backed by Magisk `su`.
 *
 * Orchestrates the entire split entry inside one atomic `su` invocation:
 * 1. If [sidePackageName] already has a running task, reuses its `taskId` directly without
 *    flashing it fullscreen first; only cold-starts it when no task exists yet.
 * 2. Brings `SplitCockpitActivity` to front without animation and verifies it is visible
 *    (re-asserting focus if a cold-starting app's splash trampoline stole focus).
 * 3. Pairs both tasks cleanly via `WMShell splitscreen moveToSideStage <taskId> 1` using pure
 *    Android 14 Shell Transitions—never touching Choiceway's legacy `Splitscreen.startTask` or
 *    Quickstep Recents.
 */
internal object RootSplitScreenController {
    private const val TAG = "RootSplitScreen"
    private const val SU_CHECK_TIMEOUT_SECONDS = 3L
    private const val SU_SPLIT_TIMEOUT_SECONDS = 10L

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
        val granted = runSuCommand("id", SU_CHECK_TIMEOUT_SECONDS)?.let { (exitCode, output) ->
            exitCode == 0 && isRootIdentityOutput(output)
        } == true
        if (granted) {
            rootGrantedCached = true
        }
        granted
    }

    /**
     * Pairs [sidePackageName] into WMShell's right `SideStage` with `SplitCockpitActivity` on
     * the left (`MainStage`) in a single atomic `su` command.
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
        val sideComponent = resolveLaunchableComponent(context, sidePackageName) ?: return false
        val cockpitComponent = ComponentName(context, SplitCockpitActivity::class.java)
            .flattenToShortString()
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
            sideComponent = sideComponent,
            cockpitComponent = cockpitComponent,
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
