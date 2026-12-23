package com.lito.a5launcher

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Path
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import androidx.core.content.ContextCompat
import java.util.Locale
import kotlin.math.abs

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

internal fun isSplitActionLabel(label: CharSequence?): Boolean {
    val normalized = label?.toString()?.trim()?.lowercase(Locale.ROOT).orEmpty()
    if (normalized.isEmpty()) return false
    return normalized.contains("split") ||
        normalized.contains("pantalla dividida") ||
        normalized.contains("dividir") ||
        normalized.contains("divideix") ||
        normalized.contains("分屏")
}

internal fun isCloseActionLabel(label: CharSequence?): Boolean {
    val normalized = label?.toString()?.trim()?.lowercase(Locale.ROOT).orEmpty()
    if (normalized.isEmpty()) return false
    return normalized == "close" ||
        normalized == "cerrar" ||
        normalized == "dismiss" ||
        normalized == "descartar" ||
        normalized.contains("close") ||
        normalized.contains("cerrar")
}

internal fun isCompactDividerActionLabel(label: CharSequence?): Boolean {
    val normalized = label?.toString()?.trim()?.lowercase(Locale.ROOT).orEmpty()
    if (normalized.isEmpty()) return false
    return normalized.contains("30%") || normalized.contains("30 %")
}

internal fun computeSplitDividerTargetX(
    displayWidthPx: Int,
    ratio: Float = DEFAULT_SPLIT_LEFT_RATIO,
): Float {
    val safeWidth = displayWidthPx.coerceAtLeast(1)
    val clampedRatio = ratio.coerceIn(0.18f, 0.50f)
    return safeWidth * clampedRatio
}

internal fun shouldDragSplitDivider(
    dividerCenterX: Int,
    targetX: Float,
    tolerancePx: Int = 72,
): Boolean = abs(dividerCenterX - targetX) > tolerancePx

internal fun canDragSplitDividerToCompactRatio(
    snapMode: Int?,
    freeSnapEnabled: Boolean?,
): Boolean = snapMode == 0 || freeSnapEnabled == true

// Safely above mFirstSplitTarget (9/16 * height = ~460–504 px on 2400×896) so even a fallback
// drag never crosses into the left dismiss zone (< mFirstSplitTarget).
internal const val DEFAULT_SPLIT_LEFT_RATIO = 0.215f

class RecentAppsAccessibilityService : AccessibilityService() {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var automationRunnable: Runnable? = null

    override fun onServiceConnected() {
        activeService = this
    }

    override fun onDestroy() {
        cancelAutomation()
        SplitTransitionCurtainOverlay.dismiss(fadeOut = false)
        if (activeService === this) activeService = null
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() {
        cancelAutomation()
        SplitTransitionCurtainOverlay.dismiss(fadeOut = false)
    }

    private fun cancelAutomation() {
        automationRunnable?.let { mainHandler.removeCallbacks(it) }
        automationRunnable = null
    }

    private fun scheduleAutomation(delayMs: Long, block: () -> Unit) {
        cancelAutomation()
        val task = Runnable {
            automationRunnable = null
            block()
        }
        automationRunnable = task
        mainHandler.postDelayed(task, delayMs)
    }

    private fun runSplitAutomation(
        cockpitLabel: String,
        targetPackage: String?,
        targetLabel: String,
        splitRatio: Float,
        allowFallbackPrelaunch: Boolean,
    ) {
        cancelAutomation()
        if (!performGlobalAction(GLOBAL_ACTION_RECENTS)) {
            Log.w(TAG, "GLOBAL_ACTION_RECENTS failed during split automation.")
            SplitTransitionCurtainOverlay.dismiss(fadeOut = true)
            return
        }
        // Wait for Quickstep's OverviewCommandHelper enter animation (~350-450ms)
        // to complete and clear mPendingCommands before clicking Split on TaskView;
        // interrupting it early leaves mPendingCommands stuck and breaks Recents.
        scheduleAutomation(RECENTS_SETTLE_DELAY_MS) {
            val stageDeadline = SystemClock.elapsedRealtime() + STAGE_TIMEOUT_MS
            pollTriggerSplitOnCockpit(
                cockpitLabel = cockpitLabel,
                targetPackage = targetPackage,
                targetLabel = targetLabel,
                splitRatio = splitRatio,
                allowFallbackPrelaunch = allowFallbackPrelaunch,
                deadlineElapsedMs = stageDeadline,
                menuOpened = false,
            )
        }
    }

    private fun pollTriggerSplitOnCockpit(
        cockpitLabel: String,
        targetPackage: String?,
        targetLabel: String,
        splitRatio: Float,
        allowFallbackPrelaunch: Boolean,
        deadlineElapsedMs: Long,
        menuOpened: Boolean,
    ) {
        scheduleAutomation(POLL_INTERVAL_MS) {
            if (SystemClock.elapsedRealtime() > deadlineElapsedMs) {
                Log.w(TAG, "Timed out waiting to trigger split screen in Recents.")
                SplitTransitionCurtainOverlay.dismiss(fadeOut = true)
                return@scheduleAutomation
            }
            val roots = collectCandidateRoots()
            if (roots.isEmpty()) {
                pollTriggerSplitOnCockpit(
                    cockpitLabel,
                    targetPackage,
                    targetLabel,
                    splitRatio,
                    allowFallbackPrelaunch,
                    deadlineElapsedMs,
                    menuOpened,
                )
                return@scheduleAutomation
            }

            // Strategy 1: invoke the TaskView's native AccessibilityAction for Split screen directly.
            val directMatch = findTaskNodeWithSplitAction(roots, cockpitLabel)
            if (directMatch != null) {
                val (node, actionId) = directMatch
                if (node.performAction(actionId)) {
                    Log.i(TAG, "Triggered native split action on Recents TaskView.")
                    val nextDeadline = SystemClock.elapsedRealtime() +
                        if (allowFallbackPrelaunch) MISSING_TARGET_CHECK_MS else STAGE_TIMEOUT_MS
                    scheduleAutomation(SPLIT_SELECT_SETTLE_MS) {
                        pollClickSecondTask(
                            targetPackage = targetPackage,
                            targetLabel = targetLabel,
                            cockpitLabel = cockpitLabel,
                            splitRatio = splitRatio,
                            allowFallbackPrelaunch = allowFallbackPrelaunch,
                            deadlineElapsedMs = nextDeadline,
                        )
                    }
                    return@scheduleAutomation
                }
            }

            // Strategy 2: if a task menu is already open, click the Split screen item.
            val splitButton = findClickableNodeByLabel(roots) { isSplitActionLabel(it) }
            if (splitButton != null && splitButton.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                Log.i(TAG, "Clicked Split screen menu item in Recents.")
                val nextDeadline = SystemClock.elapsedRealtime() +
                    if (allowFallbackPrelaunch) MISSING_TARGET_CHECK_MS else STAGE_TIMEOUT_MS
                scheduleAutomation(SPLIT_SELECT_SETTLE_MS) {
                    pollClickSecondTask(
                        targetPackage = targetPackage,
                        targetLabel = targetLabel,
                        cockpitLabel = cockpitLabel,
                        splitRatio = splitRatio,
                        allowFallbackPrelaunch = allowFallbackPrelaunch,
                        deadlineElapsedMs = nextDeadline,
                    )
                }
                return@scheduleAutomation
            }

            // Strategy 3: click the TaskView icon once to open the task menu.
            if (!menuOpened) {
                val iconButton = findTaskIconNode(roots, cockpitLabel)
                if (iconButton != null && iconButton.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                    Log.i(TAG, "Opened Recents task menu for $cockpitLabel.")
                    pollTriggerSplitOnCockpit(
                        cockpitLabel = cockpitLabel,
                        targetPackage = targetPackage,
                        targetLabel = targetLabel,
                        splitRatio = splitRatio,
                        allowFallbackPrelaunch = allowFallbackPrelaunch,
                        deadlineElapsedMs = deadlineElapsedMs,
                        menuOpened = true,
                    )
                    return@scheduleAutomation
                }
            }

            pollTriggerSplitOnCockpit(
                cockpitLabel,
                targetPackage,
                targetLabel,
                splitRatio,
                allowFallbackPrelaunch,
                deadlineElapsedMs,
                menuOpened,
            )
        }
    }

    private fun pollClickSecondTask(
        targetPackage: String?,
        targetLabel: String,
        cockpitLabel: String,
        splitRatio: Float,
        allowFallbackPrelaunch: Boolean,
        deadlineElapsedMs: Long,
    ) {
        val roots = collectCandidateRoots()
        val targetNode = findSecondTaskNode(
            roots = roots,
            targetLabel = targetLabel,
            cockpitLabel = cockpitLabel,
            allowAnyNonCockpitFallback = !allowFallbackPrelaunch,
        )
        if (targetNode != null && targetNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            Log.i(TAG, "Selected second split task '$targetLabel'.")
            val dividerDeadline = SystemClock.elapsedRealtime() + DIVIDER_TIMEOUT_MS
            scheduleAutomation(DIVIDER_INITIAL_WAIT_MS) {
                pollDragDividerToRatio(splitRatio, dividerDeadline)
            }
            return
        }
        if (SystemClock.elapsedRealtime() > deadlineElapsedMs) {
            if (allowFallbackPrelaunch && !targetPackage.isNullOrBlank()) {
                Log.i(TAG, "'$targetLabel' not found in Recents; launching once to pair.")
                prelaunchTargetAndRetrySplit(targetPackage, targetLabel)
            } else {
                Log.w(TAG, "Timed out waiting to select second app '$targetLabel' in Recents.")
                SplitTransitionCurtainOverlay.dismiss(fadeOut = true)
            }
            return
        }
        scheduleAutomation(POLL_INTERVAL_MS) {
            pollClickSecondTask(
                targetPackage = targetPackage,
                targetLabel = targetLabel,
                cockpitLabel = cockpitLabel,
                splitRatio = splitRatio,
                allowFallbackPrelaunch = allowFallbackPrelaunch,
                deadlineElapsedMs = deadlineElapsedMs,
            )
        }
    }

    private fun prelaunchTargetAndRetrySplit(
        targetPackage: String,
        targetLabel: String,
    ) {
        val launchIntent = packageManager.getLaunchIntentForPackage(targetPackage) ?: return
        launchIntent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            startActivity(launchIntent)
        } catch (e: Exception) {
            Log.w(TAG, "Fallback prelaunch failed for $targetPackage: ${e.message}")
            return
        }
        scheduleAutomation(PRELAUNCH_SETTLE_MS) {
            try {
                startActivity(
                    SplitCockpitActivity.createIntent(
                        context = this,
                        autoSplitTargetPackage = targetPackage,
                        autoSplitTargetLabel = targetLabel,
                        allowFallbackPrelaunch = false,
                    ),
                )
            } catch (e: Exception) {
                Log.w(TAG, "Failed to reopen SplitCockpitActivity after prelaunch: ${e.message}")
            }
        }
    }

    private fun pollDragDividerToRatio(
        splitRatio: Float,
        deadlineElapsedMs: Long,
    ) {
        if (SystemClock.elapsedRealtime() > deadlineElapsedMs) {
            Log.w(TAG, "Timed out waiting for split-screen divider window.")
            SplitTransitionCurtainOverlay.dismiss(fadeOut = true)
            return
        }
        val dividerBounds = findSplitDividerBounds()
        if (dividerBounds == null || dividerBounds.isEmpty) {
            scheduleAutomation(DIVIDER_POLL_INTERVAL_MS) {
                pollDragDividerToRatio(splitRatio, deadlineElapsedMs)
            }
            return
        }
        if (!isSystemCustomSplitSnapActive()) {
            Log.i(TAG, "Custom split snap overlay not active (50/50 mode); skipping divider drag to avoid dismissing left pane.")
            scheduleAutomation(CURTAIN_POST_SETTLE_MS) {
                SplitTransitionCurtainOverlay.dismiss(fadeOut = true)
            }
            return
        }
        val displayBounds = getSystemService(WindowManager::class.java)
            ?.maximumWindowMetrics
            ?.bounds
            ?: run {
                SplitTransitionCurtainOverlay.dismiss(fadeOut = true)
                return
            }
        val targetX = computeSplitDividerTargetX(displayBounds.width(), splitRatio)
        val centerX = dividerBounds.centerX()
        val centerY = dividerBounds.centerY().toFloat().coerceIn(
            displayBounds.height() * 0.25f,
            displayBounds.height() * 0.75f,
        )
        if (!shouldDragSplitDivider(centerX, targetX)) {
            Log.i(TAG, "Split divider already near target x=$targetX (current=$centerX).")
            scheduleAutomation(CURTAIN_POST_SETTLE_MS) {
                SplitTransitionCurtainOverlay.dismiss(fadeOut = true)
            }
            return
        }
        // Preferred path: invoke DividerView's native AccessibilityAction (`action_move_tl_30`),
        // which calls `SplitLayout.snapToTarget(mDividePosition, mDividerSnapAlgorithm.getFirstSplitTarget())`
        // directly in SystemUI—landing cleanly on ~20% without synthetic touch swipes, dismiss-zone
        // risk, or the stock SystemUI `SplitDecorManager.onResized(tx, null)` NPE.
        if (performCompactDividerSnapAction()) {
            scheduleAutomation(CURTAIN_POST_SETTLE_MS) {
                SplitTransitionCurtainOverlay.dismiss(fadeOut = true)
            }
            return
        }
        val path = Path().apply {
            moveTo(centerX.toFloat(), centerY)
            lineTo(targetX, centerY)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, DIVIDER_DRAG_DURATION_MS)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        val callback = object : GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) {
                scheduleAutomation(CURTAIN_POST_SETTLE_MS) {
                    SplitTransitionCurtainOverlay.dismiss(fadeOut = true)
                }
            }

            override fun onCancelled(gestureDescription: GestureDescription?) {
                SplitTransitionCurtainOverlay.dismiss(fadeOut = true)
            }
        }
        val dispatched = dispatchGesture(gesture, callback, null)
        Log.i(
            TAG,
            "Dispatched split divider drag from x=$centerX to x=${targetX.toInt()} (ok=$dispatched).",
        )
        if (!dispatched) {
            SplitTransitionCurtainOverlay.dismiss(fadeOut = true)
        }
    }

    @SuppressLint("DiscouragedApi")
    private fun resolveSystemUiCompactDividerActionId(): Int = runCatching {
        val sysUiRes = packageManager.getResourcesForApplication("com.android.systemui")
        sysUiRes.getIdentifier("action_move_tl_30", "id", "com.android.systemui")
    }.getOrDefault(0)

    private fun performCompactDividerSnapAction(): Boolean {
        val dividerRoot = runCatching {
            windows.orEmpty()
                .firstOrNull { it.type == AccessibilityWindowInfo.TYPE_SPLIT_SCREEN_DIVIDER }
                ?.root
        }.getOrNull() ?: return false
        val expectedActionId = resolveSystemUiCompactDividerActionId()
        var matchedNode: AccessibilityNodeInfo? = null
        var matchedActionId = 0
        traverse(dividerRoot) { node ->
            if (matchedNode != null) return@traverse
            val action = node.actionList.firstOrNull { candidate ->
                (expectedActionId != 0 && candidate.id == expectedActionId) ||
                    isCompactDividerActionLabel(candidate.label)
            }
            if (action != null) {
                matchedNode = node
                matchedActionId = action.id
            }
        }
        val target = matchedNode ?: return false
        val ok = target.performAction(matchedActionId)
        Log.i(TAG, "Snapped split divider via AccessibilityAction id=$matchedActionId (ok=$ok).")
        return ok
    }

    @SuppressLint("DiscouragedApi")
    private fun isSystemCustomSplitSnapActive(): Boolean {
        val liveRes = resources
        val snapId = liveRes.getIdentifier("config_dockedStackDividerSnapMode", "integer", "android")
        val freeId = liveRes.getIdentifier("config_dockedStackDividerFreeSnapMode", "bool", "android")
        val snapMode = if (snapId != 0) runCatching { liveRes.getInteger(snapId) }.getOrNull() else null
        val freeSnap = if (freeId != 0) runCatching { liveRes.getBoolean(freeId) }.getOrNull() else null
        Log.i(TAG, "Live split snap config: snapMode=$snapMode, freeSnap=$freeSnap")
        return canDragSplitDividerToCompactRatio(snapMode, freeSnap)
    }

    private fun collectCandidateRoots(): List<AccessibilityNodeInfo> {
        val result = mutableListOf<AccessibilityNodeInfo>()
        try {
            windows.orEmpty().forEach { window ->
                if (window.type == AccessibilityWindowInfo.TYPE_APPLICATION ||
                    window.type == AccessibilityWindowInfo.TYPE_SYSTEM
                ) {
                    window.root?.let { result.add(it) }
                }
            }
        } catch (_: Exception) {
            // Fall back to active window root below.
        }
        if (result.isEmpty()) {
            rootInActiveWindow?.let { result.add(it) }
        }
        return result
    }

    private fun findSplitDividerBounds(): Rect? {
        val divider = runCatching {
            windows.orEmpty().firstOrNull {
                it.type == AccessibilityWindowInfo.TYPE_SPLIT_SCREEN_DIVIDER
            }
        }.getOrNull() ?: return null
        return Rect().also { divider.getBoundsInScreen(it) }
    }

    private fun findTaskNodeWithSplitAction(
        roots: List<AccessibilityNodeInfo>,
        cockpitLabel: String,
    ): Pair<AccessibilityNodeInfo, Int>? {
        var fallback: Pair<AccessibilityNodeInfo, Int>? = null
        val needle = cockpitLabel.lowercase(Locale.ROOT)
        for (root in roots) {
            traverse(root) { node ->
                val splitAction = node.actionList.firstOrNull { isSplitActionLabel(it.label) }
                if (splitAction != null) {
                    val desc = nodeSummaryText(node).lowercase(Locale.ROOT)
                    if (desc.contains(needle) || desc.contains("a5 cockpit")) {
                        return node to splitAction.id
                    }
                    if (fallback == null) {
                        fallback = node to splitAction.id
                    }
                }
            }
        }
        return fallback
    }

    private fun findTaskIconNode(
        roots: List<AccessibilityNodeInfo>,
        cockpitLabel: String,
    ): AccessibilityNodeInfo? {
        val needle = cockpitLabel.lowercase(Locale.ROOT)
        var fallback: AccessibilityNodeInfo? = null
        for (root in roots) {
            traverse(root) { node ->
                val resId = node.viewIdResourceName.orEmpty()
                if (node.isClickable && resId.endsWith(":id/icon")) {
                    val desc = nodeSummaryText(node).lowercase(Locale.ROOT)
                    if (desc.contains(needle) || desc.contains("a5 cockpit")) {
                        return node
                    }
                    if (fallback == null) {
                        fallback = node
                    }
                }
            }
        }
        return fallback
    }

    private fun findClickableNodeByLabel(
        roots: List<AccessibilityNodeInfo>,
        predicate: (CharSequence?) -> Boolean,
    ): AccessibilityNodeInfo? {
        for (root in roots) {
            traverse(root) { node ->
                if (predicate(node.text) || predicate(node.contentDescription)) {
                    val target = nearestClickable(node)
                    if (target != null) return target
                }
            }
        }
        return null
    }

    private fun findSecondTaskNode(
        roots: List<AccessibilityNodeInfo>,
        targetLabel: String,
        cockpitLabel: String,
        allowAnyNonCockpitFallback: Boolean,
    ): AccessibilityNodeInfo? {
        val targetNeedle = targetLabel.trim().lowercase(Locale.ROOT)
        val cockpitNeedle = cockpitLabel.trim().lowercase(Locale.ROOT)
        var fallbackTask: AccessibilityNodeInfo? = null
        for (root in roots) {
            traverse(root) { node ->
                val isTaskCard = isRecentsTaskCard(node)
                if (!isTaskCard || !node.isClickable) return@traverse
                val summary = nodeSummaryText(node).lowercase(Locale.ROOT)
                if (summary.contains(cockpitNeedle) || summary.contains("a5 cockpit")) {
                    return@traverse
                }
                if (targetNeedle.isNotEmpty() && summary.contains(targetNeedle)) {
                    return node
                }
                if (allowAnyNonCockpitFallback && fallbackTask == null) {
                    fallbackTask = node
                }
            }
        }
        return fallbackTask
    }

    private fun isRecentsTaskCard(node: AccessibilityNodeInfo): Boolean {
        val hasClose = node.actionList.any { isCloseActionLabel(it.label) }
        if (hasClose) return true
        val cls = node.className?.toString().orEmpty()
        return cls.contains("TaskView", ignoreCase = true)
    }

    private fun nearestClickable(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var current: AccessibilityNodeInfo? = node
        repeat(4) {
            val candidate = current ?: return null
            if (candidate.isClickable) return candidate
            current = candidate.parent
        }
        return null
    }

    private fun nodeSummaryText(node: AccessibilityNodeInfo): String {
        val parts = mutableListOf<String>()
        node.contentDescription?.toString()?.takeIf { it.isNotBlank() }?.let(parts::add)
        node.text?.toString()?.takeIf { it.isNotBlank() }?.let(parts::add)
        val childCount = node.childCount.coerceAtMost(8)
        for (i in 0 until childCount) {
            val child = node.getChild(i) ?: continue
            child.contentDescription?.toString()?.takeIf { it.isNotBlank() }?.let(parts::add)
            child.text?.toString()?.takeIf { it.isNotBlank() }?.let(parts::add)
        }
        return parts.joinToString(" ")
    }

    private inline fun traverse(
        root: AccessibilityNodeInfo,
        visitor: (AccessibilityNodeInfo) -> Unit,
    ) {
        val stack = ArrayDeque<AccessibilityNodeInfo>()
        stack.add(root)
        var visited = 0
        while (stack.isNotEmpty() && visited < MAX_TRAVERSAL_NODES) {
            val current = stack.removeFirst()
            visited++
            visitor(current)
            val count = current.childCount
            for (i in count - 1 downTo 0) {
                current.getChild(i)?.let { stack.addFirst(it) }
            }
        }
    }

    companion object {
        private const val TAG = "RecentAppsA11y"
        private const val POLL_INTERVAL_MS = 150L
        private const val DIVIDER_POLL_INTERVAL_MS = 80L
        private const val RECENTS_SETTLE_DELAY_MS = 650L
        private const val SPLIT_SELECT_SETTLE_MS = 500L
        private const val MISSING_TARGET_CHECK_MS = 750L
        private const val PRELAUNCH_SETTLE_MS = 550L
        private const val DIVIDER_INITIAL_WAIT_MS = 550L
        private const val STAGE_TIMEOUT_MS = 3_000L
        private const val DIVIDER_TIMEOUT_MS = 3_500L
        private const val DIVIDER_DRAG_DURATION_MS = 380L
        private const val CURTAIN_POST_SETTLE_MS = 650L
        private const val MAX_TRAVERSAL_NODES = 250

        @Volatile
        private var activeService: RecentAppsAccessibilityService? = null

        fun isConnected(): Boolean = activeService != null

        internal fun activeWindowContext(): Context? = activeService

        fun openNativeRecentApps(): Boolean =
            activeService?.performGlobalAction(GLOBAL_ACTION_RECENTS) == true

        fun goHome(): Boolean =
            activeService?.performGlobalAction(GLOBAL_ACTION_HOME) == true

        fun startSplitScreenAutomation(
            cockpitLabel: String,
            targetPackage: String? = null,
            targetLabel: String,
            splitRatio: Float = DEFAULT_SPLIT_LEFT_RATIO,
            allowFallbackPrelaunch: Boolean = true,
        ): Boolean {
            val service = activeService ?: return false
            service.mainHandler.post {
                service.runSplitAutomation(
                    cockpitLabel = cockpitLabel,
                    targetPackage = targetPackage,
                    targetLabel = targetLabel,
                    splitRatio = splitRatio,
                    allowFallbackPrelaunch = allowFallbackPrelaunch,
                )
            }
            return true
        }

        fun snapSplitDividerToRatio(splitRatio: Float = DEFAULT_SPLIT_LEFT_RATIO): Boolean {
            val service = activeService ?: return false
            service.mainHandler.post {
                val deadline = SystemClock.elapsedRealtime() + DIVIDER_TIMEOUT_MS
                service.pollDragDividerToRatio(splitRatio, deadline)
            }
            return true
        }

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
