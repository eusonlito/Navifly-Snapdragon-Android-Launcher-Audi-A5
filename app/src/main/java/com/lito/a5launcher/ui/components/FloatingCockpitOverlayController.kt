package com.lito.a5launcher.ui.components

import android.content.Context
import android.content.SharedPreferences
import android.graphics.PixelFormat
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewTreeObserver
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.OnBackPressedDispatcherOwner
import androidx.activity.setViewTreeOnBackPressedDispatcherOwner
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.edit
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.lito.a5launcher.JourneyStatisticsSnapshot
import com.lito.a5launcher.R
import com.lito.a5launcher.model.DoorStatus
import com.lito.a5launcher.model.ParkingRadarState
import com.lito.a5launcher.model.VehicleClimateState
import com.lito.a5launcher.model.VehicleLightsState
import com.lito.a5launcher.ui.home.BlockIcon
import com.lito.a5launcher.ui.home.DoorStatusWitness
import com.lito.a5launcher.ui.home.FuelPumpIcon
import com.lito.a5launcher.ui.home.HomeTheme
import com.lito.a5launcher.ui.home.LightsStatusWitness
import com.lito.a5launcher.ui.home.LocalHomeTokens
import com.lito.a5launcher.ui.home.RPM_RED_ZONE_FRACTION
import com.lito.a5launcher.ui.home.RPM_SCALE_MAX
import com.lito.a5launcher.ui.home.StatusWitness
import com.lito.a5launcher.ui.home.TightTextStyle
import com.lito.a5launcher.ui.home.WitnessType
import com.lito.a5launcher.ui.home.blockLabelRes
import com.lito.a5launcher.ui.home.blockReading
import com.lito.a5launcher.ui.home.formatOutsideTemperature
import com.lito.a5launcher.ui.home.fuelContentColor
import com.lito.a5launcher.ui.home.homeTokensFor
import java.util.Locale
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

internal const val FLOATING_HUD_PREF_KEY = "floating_navigation_hud_enabled"
private const val FLOATING_HUD_EXPANDED_KEY = "floating_navigation_hud_expanded"
private const val FLOATING_HUD_LEFT_PX_KEY = "floating_navigation_hud_left_px"
private const val FLOATING_HUD_LEGACY_RIGHT_INSET_KEY = "floating_navigation_hud_right_inset"
private const val FLOATING_HUD_TOP_INSET_KEY = "floating_navigation_hud_top_inset"
private const val FLOATING_HUD_LEGACY_SCALE_KEY = "floating_navigation_hud_scale"
private const val FLOATING_HUD_WIDTH_DP_KEY = "floating_navigation_hud_width_dp"
private const val FLOATING_HUD_HEIGHT_DP_KEY = "floating_navigation_hud_height_dp"
internal const val FLOATING_HUD_MIN_WIDTH_DP = 186f
internal const val FLOATING_HUD_DEFAULT_WIDTH_DP = 206f
internal const val FLOATING_HUD_MIN_HEIGHT_DP = 196f
internal const val FLOATING_HUD_DEFAULT_HEIGHT_DP = 224f
private const val UNSET_POSITION = Int.MIN_VALUE
private const val EXPANDED_RPM_SEGMENTS = 16
private const val DEFAULT_TOP_MARGIN_DP = 54f
private const val DEFAULT_RIGHT_MARGIN_DP = 14f
private const val EDGE_RESIZE_HIT_DP = 28f
private const val SCREEN_EDGE_MARGIN_DP = 8f

internal enum class FloatingModalKind {
    NONE,
    CLIMATE,
    PARKING,
}

internal fun shouldShowFloatingHud(
    launcherVisible: Boolean,
    enabled: Boolean,
    canDrawOverlays: Boolean,
): Boolean = !launcherVisible && enabled && canDrawOverlays

internal fun shouldShowFloatingVehicleModals(
    launcherVisible: Boolean,
    splitCockpitVisible: Boolean,
    hudEnabled: Boolean,
    canDrawOverlays: Boolean,
): Boolean = canDrawOverlays && (splitCockpitVisible || (!launcherVisible && hudEnabled))

internal fun computeFloatingModalOffsetX(
    splitCockpitVisible: Boolean,
    screenWidthPx: Int,
    modalWidthPx: Int,
    marginPx: Int,
): Int {
    if (!splitCockpitVisible) return 0
    // In 20/80 split-screen, center the modal over the right 80% pane so the left 20%
    // A5 Cockpit telemetry strip remains unobstructed.
    val desiredCenterX = (screenWidthPx * 0.60f).roundToInt()
    val rawOffset = desiredCenterX - (screenWidthPx / 2)
    val maxOffset = ((screenWidthPx - modalWidthPx) / 2 - marginPx).coerceAtLeast(0)
    return rawOffset.coerceIn(-maxOffset, maxOffset)
}

internal fun shouldShowFloatingHudDock(
    hudActive: Boolean,
    dismissedForSession: Boolean,
): Boolean = hudActive && !dismissedForSession

internal fun resolveFloatingModalKind(
    hudActive: Boolean,
    parkingActive: Boolean,
    climateActive: Boolean,
): FloatingModalKind = when {
    !hudActive -> FloatingModalKind.NONE
    parkingActive -> FloatingModalKind.PARKING
    climateActive -> FloatingModalKind.CLIMATE
    else -> FloatingModalKind.NONE
}

internal fun clampOverlayPosition(
    leftPx: Int,
    topPx: Int,
    viewWidth: Int,
    viewHeight: Int,
    screenWidth: Int,
    screenHeight: Int,
    marginPx: Int = 8,
): Pair<Int, Int> {
    val maxLeftPx = (screenWidth - viewWidth - marginPx).coerceAtLeast(marginPx)
    val maxTopPx = (screenHeight - viewHeight - marginPx).coerceAtLeast(marginPx)
    return leftPx.coerceIn(marginPx, maxLeftPx) to topPx.coerceIn(marginPx, maxTopPx)
}

internal data class HudSizeDp(
    val widthDp: Float = FLOATING_HUD_DEFAULT_WIDTH_DP,
    val heightDp: Float = FLOATING_HUD_DEFAULT_HEIGHT_DP,
)

internal data class HudResizeEdges(
    val left: Boolean = false,
    val right: Boolean = false,
    val top: Boolean = false,
    val bottom: Boolean = false,
) {
    val any: Boolean get() = left || right || top || bottom
}

internal data class HudResizeDragResult(
    val widthPx: Int,
    val heightPx: Int,
    val leftPx: Int,
    val topPx: Int,
)

internal fun clampFloatingHudSizeDp(
    widthDp: Float,
    heightDp: Float,
    maxWidthDp: Float,
    maxHeightDp: Float,
): HudSizeDp {
    val safeMaxW = maxWidthDp.coerceAtLeast(FLOATING_HUD_MIN_WIDTH_DP)
    val safeMaxH = maxHeightDp.coerceAtLeast(FLOATING_HUD_MIN_HEIGHT_DP)
    val safeW = if (widthDp.isFinite()) widthDp else FLOATING_HUD_DEFAULT_WIDTH_DP
    val safeH = if (heightDp.isFinite()) heightDp else FLOATING_HUD_DEFAULT_HEIGHT_DP
    return HudSizeDp(
        widthDp = safeW.coerceIn(FLOATING_HUD_MIN_WIDTH_DP, safeMaxW),
        heightDp = safeH.coerceIn(FLOATING_HUD_MIN_HEIGHT_DP, safeMaxH),
    )
}

internal fun computeHudContentScale(
    widthDp: Float,
    heightDp: Float,
    baseWidthDp: Float = FLOATING_HUD_DEFAULT_WIDTH_DP,
    baseHeightDp: Float = FLOATING_HUD_DEFAULT_HEIGHT_DP,
): Float {
    val wRatio = (widthDp / baseWidthDp).coerceAtLeast(0.75f)
    val hRatio = (heightDp / baseHeightDp).coerceAtLeast(0.75f)
    return minOf(wRatio, hRatio).coerceIn(0.80f, 2.20f)
}

internal fun detectHudResizeEdges(
    localX: Float,
    localY: Float,
    viewWidth: Int,
    viewHeight: Int,
    edgeHitPx: Float,
    allowVertical: Boolean,
): HudResizeEdges {
    if (viewWidth <= 0 || viewHeight <= 0) return HudResizeEdges()
    val horizontalHit = edgeHitPx.coerceAtMost(viewWidth / 3f)
    val verticalHit = edgeHitPx.coerceAtMost(viewHeight / 3f)
    return HudResizeEdges(
        left = localX <= horizontalHit,
        right = localX >= viewWidth - horizontalHit,
        top = allowVertical && localY <= verticalHit,
        bottom = allowVertical && localY >= viewHeight - verticalHit,
    )
}

internal fun computeFreeResizeDrag(
    edges: HudResizeEdges,
    startWidthPx: Int,
    startHeightPx: Int,
    startLeftPx: Int,
    startTopPx: Int,
    deltaX: Float,
    deltaY: Float,
    minWidthPx: Int,
    minHeightPx: Int,
    screenWidth: Int,
    screenHeight: Int,
    marginPx: Int = 8,
): HudResizeDragResult {
    var newWidthPx = startWidthPx
    var newLeftPx = startLeftPx
    if (edges.left) {
        val fixedRight = startLeftPx + startWidthPx
        val maxAllowedW = (fixedRight - marginPx).coerceAtLeast(minWidthPx)
        newWidthPx = (startWidthPx - deltaX).roundToInt().coerceIn(minWidthPx, maxAllowedW)
        newLeftPx = (fixedRight - newWidthPx).coerceAtLeast(marginPx)
    } else if (edges.right) {
        val maxAllowedW = (screenWidth - startLeftPx - marginPx).coerceAtLeast(minWidthPx)
        newWidthPx = (startWidthPx + deltaX).roundToInt().coerceIn(minWidthPx, maxAllowedW)
    }

    var newHeightPx = startHeightPx
    var newTopPx = startTopPx
    if (edges.bottom) {
        val maxAllowedH = (screenHeight - startTopPx - marginPx).coerceAtLeast(minHeightPx)
        newHeightPx = (startHeightPx + deltaY).roundToInt().coerceIn(minHeightPx, maxAllowedH)
    } else if (edges.top) {
        val fixedBottom = startTopPx + startHeightPx
        val maxAllowedH = (fixedBottom - marginPx).coerceAtLeast(minHeightPx)
        newHeightPx = (startHeightPx - deltaY).roundToInt().coerceIn(minHeightPx, maxAllowedH)
        newTopPx = (fixedBottom - newHeightPx).coerceAtLeast(marginPx)
    }

    return HudResizeDragResult(
        widthPx = newWidthPx,
        heightPx = newHeightPx,
        leftPx = newLeftPx,
        topPx = newTopPx,
    )
}

/**
 * Manages a compact, draggable, expandable/compactable and dismissible right-docked
 * Audi telemetry HUD and floating Climate/Parking overlays over external navigation
 * apps (such as Waze) using Android's standard `TYPE_APPLICATION_OVERLAY` window type.
 */
internal class FloatingCockpitOverlayController(
    private val context: Context,
    private val launcherVisibleFlow: StateFlow<Boolean>,
    private val splitCockpitVisibleFlow: StateFlow<Boolean> = MutableStateFlow(false),
    private val hudEnabledFlow: StateFlow<Boolean>,
    private val permissionRefreshFlow: StateFlow<Long>,
    private val rpmFlow: StateFlow<Int>,
    private val gearFlow: StateFlow<String>,
    private val outsideTempFlow: StateFlow<Double>,
    private val fuelFlow: StateFlow<Int>,
    private val rangeFlow: StateFlow<Int>,
    private val mileageFlow: StateFlow<Int>,
    private val tripStatisticsFlow: StateFlow<JourneyStatisticsSnapshot>,
    private val partialStatisticsFlow: StateFlow<JourneyStatisticsSnapshot>,
    private val doorStatusFlow: StateFlow<DoorStatus>,
    private val seatbeltFlow: StateFlow<Boolean>,
    private val parkingBrakeFlow: StateFlow<Boolean>,
    private val lightsOnFlow: StateFlow<Boolean?>,
    private val vehicleLightsFlow: StateFlow<VehicleLightsState>,
    private val climateFlow: StateFlow<VehicleClimateState>,
    private val parkingRadarFlow: StateFlow<ParkingRadarState>,
    private val onClimateOverlayVisibility: ((
        surface: String,
        visible: Boolean,
        sequence: Long,
        powerOn: Boolean,
        reason: String,
    ) -> Unit)? = null,
) {
    private val windowManager = context.getSystemService(WindowManager::class.java)
    private val prefs: SharedPreferences =
        context.getSharedPreferences("launcher_settings", Context.MODE_PRIVATE)
    private val mainScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var hudActive = false
    private var modalsActive = false
    private var splitCockpitActive = false
    private var hudWindow: AttachedOverlayWindow? = null
    private val pendingSwapOldWindows = mutableListOf<AttachedOverlayWindow>()
    private var hudMovedSinceLastAnchor = false
    private var modalWindow: AttachedOverlayWindow? = null
    private var currentModalKind = FloatingModalKind.NONE
    private var currentModalSplitCockpit = false

    private val hudExpandedFlow = MutableStateFlow(true)
    private val hudDismissedForSessionFlow = MutableStateFlow(false)
    private val hudSizeFlow = MutableStateFlow(HudSizeDp())
    private val hudResizeModeFlow = MutableStateFlow(false)
    private val climateModalVisible = MutableStateFlow(false)
    private val parkingModalDismissed = MutableStateFlow(false)
    private var lastClimateSequenceSeen = 0L
    private var climateAutoHideJob: Job? = null

    fun start() {
        lastClimateSequenceSeen = climateFlow.value.interactionSequence
        hudExpandedFlow.value = prefs.getBoolean(FLOATING_HUD_EXPANDED_KEY, true)
        hudSizeFlow.value = restoreSavedHudSize()

        mainScope.launch {
            combine(
                launcherVisibleFlow,
                splitCockpitVisibleFlow,
                hudEnabledFlow,
                permissionRefreshFlow,
            ) { launcherVisible, splitCockpitVisible, enabled, _ ->
                val canDraw = Settings.canDrawOverlays(context)
                val dockActive = shouldShowFloatingHud(
                    launcherVisible = launcherVisible,
                    enabled = enabled,
                    canDrawOverlays = canDraw,
                )
                val vehicleModalsActive = shouldShowFloatingVehicleModals(
                    launcherVisible = launcherVisible,
                    splitCockpitVisible = splitCockpitVisible,
                    hudEnabled = enabled,
                    canDrawOverlays = canDraw,
                )
                Triple(
                    launcherVisible to splitCockpitVisible,
                    dockActive,
                    vehicleModalsActive,
                )
            }.collect { (visibility, dockActive, vehicleModalsActive) ->
                val (launcherVisible, splitCockpitVisible) = visibility
                if (launcherVisible) {
                    // Restore HUD visibility for the next time an external app is opened.
                    hudDismissedForSessionFlow.value = false
                    hudResizeModeFlow.value = false
                }
                hudActive = dockActive
                modalsActive = vehicleModalsActive
                splitCockpitActive = splitCockpitVisible
                if (dockActive) {
                    syncHudDockWindow()
                } else {
                    hudResizeModeFlow.value = false
                    detachHudDock()
                }
                if (!vehicleModalsActive) {
                    climateAutoHideJob?.cancel()
                    climateModalVisible.value = false
                    parkingModalDismissed.value = false
                    detachModalWindow()
                }
                syncModalWindow()
            }
        }

        mainScope.launch {
            hudDismissedForSessionFlow.collect {
                syncHudDockWindow()
            }
        }

        mainScope.launch {
            hudResizeModeFlow.collect { resizeMode ->
                syncHudResizeWindowFlags(resizeMode)
            }
        }

        mainScope.launch {
            climateFlow.collect { climate ->
                if (!climate.powerOn) {
                    climateAutoHideJob?.cancel()
                    if (climateModalVisible.value) {
                        climateModalVisible.value = false
                        onClimateOverlayVisibility?.invoke(
                            "floating_hud",
                            false,
                            climate.interactionSequence,
                            false,
                            "power_off",
                        )
                    }
                }
                val seq = climate.interactionSequence
                if (seq <= lastClimateSequenceSeen) return@collect
                lastClimateSequenceSeen = seq
                if (!modalsActive || !climate.available || !climate.powerOn) return@collect
                climateModalVisible.value = true
                onClimateOverlayVisibility?.invoke(
                    if (splitCockpitActive) "split_floating_hud" else "floating_hud",
                    true,
                    seq,
                    climate.powerOn,
                    "sequence_trigger",
                )
                climateAutoHideJob?.cancel()
                climateAutoHideJob = launch {
                    delay(CLIMATE_PANEL_AUTO_HIDE_MS)
                    climateModalVisible.value = false
                    onClimateOverlayVisibility?.invoke(
                        if (splitCockpitActive) "split_floating_hud" else "floating_hud",
                        false,
                        seq,
                        climateFlow.value.powerOn,
                        "auto_hide",
                    )
                }
            }
        }

        mainScope.launch {
            parkingRadarFlow.collect { radar ->
                if (!radar.shouldDisplay) {
                    parkingModalDismissed.value = false
                }
                syncModalWindow()
            }
        }

        mainScope.launch {
            combine(climateModalVisible, parkingModalDismissed) { _, _ -> Unit }
                .collect { syncModalWindow() }
        }
    }

    fun destroy() {
        climateAutoHideJob?.cancel()
        detachModalWindow()
        detachHudDock()
        mainScope.cancel()
    }

    private fun syncHudDockWindow() {
        if (shouldShowFloatingHudDock(hudActive, hudDismissedForSessionFlow.value)) {
            attachHudDockIfNeeded()
        } else {
            detachHudDock()
        }
    }

    private fun restoreSavedHudSize(): HudSizeDp {
        val bounds = windowManager.currentWindowMetrics.bounds
        val density = context.resources.displayMetrics.density
        val maxWidthDp = (bounds.width() / density) - SCREEN_EDGE_MARGIN_DP * 2f
        val maxHeightDp = (bounds.height() / density) - SCREEN_EDGE_MARGIN_DP * 2f
        val hasExplicitSize = prefs.contains(FLOATING_HUD_WIDTH_DP_KEY) &&
            prefs.contains(FLOATING_HUD_HEIGHT_DP_KEY)
        val rawWidthDp: Float
        val rawHeightDp: Float
        if (hasExplicitSize) {
            rawWidthDp = prefs.getFloat(FLOATING_HUD_WIDTH_DP_KEY, FLOATING_HUD_DEFAULT_WIDTH_DP)
            rawHeightDp = prefs.getFloat(FLOATING_HUD_HEIGHT_DP_KEY, FLOATING_HUD_DEFAULT_HEIGHT_DP)
        } else if (prefs.contains(FLOATING_HUD_LEGACY_SCALE_KEY)) {
            val legacyScale = prefs.getFloat(FLOATING_HUD_LEGACY_SCALE_KEY, 1f)
                .takeIf { it.isFinite() }
                ?.coerceIn(0.80f, 1.60f)
                ?: 1f
            rawWidthDp = FLOATING_HUD_DEFAULT_WIDTH_DP * legacyScale
            rawHeightDp = FLOATING_HUD_DEFAULT_HEIGHT_DP * legacyScale
        } else {
            rawWidthDp = FLOATING_HUD_DEFAULT_WIDTH_DP
            rawHeightDp = FLOATING_HUD_DEFAULT_HEIGHT_DP
        }
        return clampFloatingHudSizeDp(
            widthDp = rawWidthDp,
            heightDp = rawHeightDp,
            maxWidthDp = maxWidthDp,
            maxHeightDp = maxHeightDp,
        )
    }

    private fun applyOverlayWindowLayout(view: View, params: WindowManager.LayoutParams) {
        val copy = WindowManager.LayoutParams().apply { copyFrom(params) }
        runCatching {
            windowManager.updateViewLayout(view, copy)
        }.let { }
    }

    /**
     * Replaces the HUD overlay window double-buffered: attaches the replacement window
     * at the exact target coordinates first (`mLastFrame == mFrame`, preventing Android 14's
     * cross-screen `MoveAnimationSpec`) and detaches the old window only after the new
     * surface has drawn its first frame, eliminating any disappear/reappear blink.
     */
    private fun swapHudDockWindow(leftPx: Int, topPx: Int) {
        val oldWindow = hudWindow ?: return
        flushPendingSwapWindows()
        hudWindow = null
        val replacement = buildAndAttachHudDockWindow(
            explicitLeftPx = leftPx,
            explicitTopPx = topPx,
        )
        if (replacement == null) {
            hudWindow = oldWindow
            return
        }
        hudWindow = replacement
        hudMovedSinceLastAnchor = false
        pendingSwapOldWindows.add(oldWindow)
        val root = replacement.rootView
        var detached = false
        val finishDetach = {
            if (!detached) {
                detached = true
                if (pendingSwapOldWindows.remove(oldWindow)) {
                    oldWindow.detach(windowManager)
                }
            }
        }
        val listener = object : ViewTreeObserver.OnDrawListener {
            override fun onDraw() {
                root.post {
                    if (root.viewTreeObserver.isAlive) {
                        root.viewTreeObserver.removeOnDrawListener(this)
                    }
                    finishDetach()
                }
            }
        }
        root.viewTreeObserver.addOnDrawListener(listener)
        // Safety fallback in case the replacement window is detached before drawing.
        root.postDelayed({ finishDetach() }, 120L)
    }

    private fun flushPendingSwapWindows() {
        if (pendingSwapOldWindows.isEmpty()) return
        val snapshot = pendingSwapOldWindows.toList()
        pendingSwapOldWindows.clear()
        snapshot.forEach { it.detach(windowManager) }
    }

    private fun saveHudPosition(leftPx: Int, topPx: Int) {
        prefs.edit {
            putInt(FLOATING_HUD_LEFT_PX_KEY, leftPx)
            putInt(FLOATING_HUD_TOP_INSET_KEY, topPx)
        }
    }

    private fun syncHudResizeWindowFlags(resizeMode: Boolean) {
        val window = hudWindow ?: return
        val desiredFlags = if (resizeMode) {
            window.params.flags or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
        } else {
            window.params.flags and WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH.inv()
        }
        if (window.params.flags != desiredFlags) {
            window.params.flags = desiredFlags
            applyOverlayWindowLayout(window.rootView, window.params)
        }
    }

    private fun attachHudDockIfNeeded() {
        if (hudWindow != null || !Settings.canDrawOverlays(context)) return
        hudWindow = buildAndAttachHudDockWindow(explicitLeftPx = null, explicitTopPx = null)
        hudMovedSinceLastAnchor = false
    }

    private fun buildAndAttachHudDockWindow(
        explicitLeftPx: Int?,
        explicitTopPx: Int?,
    ): AttachedOverlayWindow? {
        if (!Settings.canDrawOverlays(context)) return null
        val bounds = windowManager.currentWindowMetrics.bounds
        val density = context.resources.displayMetrics.density
        val denseVertical = (bounds.height() / density) < 400f
        val marginPx = (SCREEN_EDGE_MARGIN_DP * density).roundToInt()
        val maxWidthDp = (bounds.width() / density) - SCREEN_EDGE_MARGIN_DP * 2f
        val maxHeightDp = (bounds.height() / density) - SCREEN_EDGE_MARGIN_DP * 2f
        val initialSize = clampFloatingHudSizeDp(
            widthDp = hudSizeFlow.value.widthDp,
            heightDp = hudSizeFlow.value.heightDp,
            maxWidthDp = maxWidthDp,
            maxHeightDp = maxHeightDp,
        )
        if (hudSizeFlow.value != initialSize) {
            hudSizeFlow.value = initialSize
        }
        val initialWidthPx = (initialSize.widthDp * density).roundToInt()
        val initialExpandedHeightPx = (initialSize.heightDp * density).roundToInt()
        val defaultRightMarginPx = (DEFAULT_RIGHT_MARGIN_DP * density).roundToInt()
        val defaultLeftPx = (bounds.width() - initialWidthPx - defaultRightMarginPx).coerceAtLeast(marginPx)
        val defaultTopPx = (DEFAULT_TOP_MARGIN_DP * density).roundToInt()

        val estimatedAttachHeightPx = if (hudExpandedFlow.value) {
            initialExpandedHeightPx
        } else {
            (84f * density * computeHudContentScale(initialSize.widthDp, initialSize.heightDp)).roundToInt()
        }
        val (initialLeftPx, initialTopPx) = if (explicitLeftPx != null && explicitTopPx != null) {
            clampOverlayPosition(
                leftPx = explicitLeftPx,
                topPx = explicitTopPx,
                viewWidth = initialWidthPx,
                viewHeight = estimatedAttachHeightPx,
                screenWidth = bounds.width(),
                screenHeight = bounds.height(),
                marginPx = marginPx,
            )
        } else {
            val savedLeft = prefs.getInt(FLOATING_HUD_LEFT_PX_KEY, UNSET_POSITION)
            val savedLegacyRight = prefs.getInt(FLOATING_HUD_LEGACY_RIGHT_INSET_KEY, UNSET_POSITION)
            val savedTop = prefs.getInt(FLOATING_HUD_TOP_INSET_KEY, UNSET_POSITION)
            val rawLeft = when {
                savedLeft != UNSET_POSITION -> savedLeft
                savedLegacyRight != UNSET_POSITION -> bounds.width() - savedLegacyRight - initialWidthPx
                else -> UNSET_POSITION
            }
            if (rawLeft != UNSET_POSITION && savedTop != UNSET_POSITION) {
                clampOverlayPosition(
                    leftPx = rawLeft,
                    topPx = savedTop,
                    viewWidth = initialWidthPx,
                    viewHeight = estimatedAttachHeightPx,
                    screenWidth = bounds.width(),
                    screenHeight = bounds.height(),
                    marginPx = marginPx,
                )
            } else {
                defaultLeftPx to defaultTopPx
            }
        }

        val initialFlags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            if (hudResizeModeFlow.value) WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH else 0

        val params = WindowManager.LayoutParams(
            initialWidthPx,
            if (hudExpandedFlow.value) initialExpandedHeightPx else WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            initialFlags,
            PixelFormat.TRANSLUCENT,
        ).apply {
            // Absolute top-start coordinates with zero system-bar inset shifting and
            // disabled window animations keep expand/collapse anchored without jumps.
            gravity = Gravity.TOP or Gravity.START
            x = initialLeftPx
            y = initialTopPx
            fitInsetsTypes = 0
            layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            windowAnimations = 0
        }

        val windowExpandedFlow = MutableStateFlow(hudExpandedFlow.value)
        val attached = createOverlayWindow(
            params = params,
            draggable = true,
            onPositionSaved = { leftPx, topPx ->
                saveHudPosition(leftPx, topPx)
                hudMovedSinceLastAnchor = true
            },
            isResizeMode = { hudResizeModeFlow.value },
            allowVerticalResize = { hudExpandedFlow.value },
            onSizePreview = { widthDp, heightDp ->
                updateHudSize(
                    widthDp = widthDp ?: hudSizeFlow.value.widthDp,
                    heightDp = heightDp ?: hudSizeFlow.value.heightDp,
                    persist = false,
                )
            },
            onSizeCommitted = { leftPx, topPx ->
                val current = hudSizeFlow.value
                prefs.edit {
                    putFloat(FLOATING_HUD_WIDTH_DP_KEY, current.widthDp)
                    putFloat(FLOATING_HUD_HEIGHT_DP_KEY, current.heightDp)
                    putInt(FLOATING_HUD_LEFT_PX_KEY, leftPx)
                    putInt(FLOATING_HUD_TOP_INSET_KEY, topPx)
                }
            },
            onOutsideTouchInResizeMode = {
                hudResizeModeFlow.value = false
            },
        ) {
            val tokens = homeTokensFor(HomeTheme.MAP, dark = true)
            CompositionLocalProvider(LocalHomeTokens provides tokens) {
                val expanded by windowExpandedFlow.collectAsState()
                val hudSize by hudSizeFlow.collectAsState()
                val resizeMode by hudResizeModeFlow.collectAsState()
                val rpm by rpmFlow.collectAsState()
                val gear by gearFlow.collectAsState()
                val outsideTemp by outsideTempFlow.collectAsState()
                val fuel by fuelFlow.collectAsState()
                val range by rangeFlow.collectAsState()
                val mileage by mileageFlow.collectAsState()
                val trip by tripStatisticsFlow.collectAsState()
                val partial by partialStatisticsFlow.collectAsState()
                val doors by doorStatusFlow.collectAsState()
                val seatbeltBuckled by seatbeltFlow.collectAsState()
                val parkingBrake by parkingBrakeFlow.collectAsState()
                val lightsOn by lightsOnFlow.collectAsState()
                val vehicleLights by vehicleLightsFlow.collectAsState()

                FloatingRightTelemetryDock(
                    expanded = expanded,
                    denseVertical = denseVertical,
                    sizeDp = hudSize,
                    resizeMode = resizeMode,
                    rpm = rpm,
                    gear = gear,
                    outsideTemp = outsideTemp,
                    fuelLitres = fuel,
                    rangeKm = range,
                    mileageKm = mileage,
                    trip = trip,
                    partial = partial,
                    doors = doors,
                    seatbeltAlert = !seatbeltBuckled,
                    parkingBrake = parkingBrake,
                    lightsActive = lightsOn == true,
                    vehicleLights = vehicleLights,
                    onToggleExpanded = {
                        val next = !hudExpandedFlow.value
                        val window = hudWindow
                        if (window != null) {
                            val currentBounds = windowManager.currentWindowMetrics.bounds
                            val currentDensity = context.resources.displayMetrics.density
                            val currentMarginPx = (SCREEN_EDGE_MARGIN_DP * currentDensity).roundToInt()
                            val currentSize = hudSizeFlow.value
                            val targetWidthPx = (currentSize.widthDp * currentDensity).roundToInt()
                            val targetHeightPx = (currentSize.heightDp * currentDensity).roundToInt()
                            val (clampedLeft, clampedTop) = clampOverlayPosition(
                                leftPx = window.params.x,
                                topPx = window.params.y,
                                viewWidth = targetWidthPx,
                                viewHeight = if (next) {
                                    targetHeightPx
                                } else {
                                    window.rootView.height.coerceAtLeast(1)
                                },
                                screenWidth = currentBounds.width(),
                                screenHeight = currentBounds.height(),
                                marginPx = currentMarginPx,
                            )
                            val positionChanged =
                                window.params.x != clampedLeft || window.params.y != clampedTop
                            if (positionChanged) {
                                saveHudPosition(clampedLeft, clampedTop)
                            }
                            hudExpandedFlow.value = next
                            prefs.edit { putBoolean(FLOATING_HUD_EXPANDED_KEY, next) }
                            if (hudMovedSinceLastAnchor || positionChanged) {
                                swapHudDockWindow(clampedLeft, clampedTop)
                            } else {
                                window.params.x = clampedLeft
                                window.params.y = clampedTop
                                window.params.width = targetWidthPx
                                window.params.height = if (next) {
                                    targetHeightPx
                                } else {
                                    WindowManager.LayoutParams.WRAP_CONTENT
                                }
                                applyOverlayWindowLayout(window.rootView, window.params)
                                windowExpandedFlow.value = next
                            }
                        } else {
                            hudExpandedFlow.value = next
                            prefs.edit { putBoolean(FLOATING_HUD_EXPANDED_KEY, next) }
                        }
                    },
                    onToggleResizeMode = {
                        val nextResize = !hudResizeModeFlow.value
                        hudResizeModeFlow.value = nextResize
                        val window = hudWindow
                        if (nextResize && hudMovedSinceLastAnchor && window != null) {
                            swapHudDockWindow(window.params.x, window.params.y)
                        }
                    },
                    onClose = {
                        hudResizeModeFlow.value = false
                        hudDismissedForSessionFlow.value = true
                    },
                )
            }
        }
        if (currentModalKind != FloatingModalKind.NONE) {
            attached?.rootView?.visibility = View.GONE
        }
        return attached
    }

    private fun updateHudSize(
        widthDp: Float,
        heightDp: Float,
        persist: Boolean,
    ) {
        val bounds = windowManager.currentWindowMetrics.bounds
        val density = context.resources.displayMetrics.density
        val maxWidthDp = (bounds.width() / density) - SCREEN_EDGE_MARGIN_DP * 2f
        val maxHeightDp = (bounds.height() / density) - SCREEN_EDGE_MARGIN_DP * 2f
        val clamped = clampFloatingHudSizeDp(
            widthDp = widthDp,
            heightDp = heightDp,
            maxWidthDp = maxWidthDp,
            maxHeightDp = maxHeightDp,
        )
        if (hudSizeFlow.value != clamped) {
            hudSizeFlow.value = clamped
        }
        if (persist) {
            prefs.edit {
                putFloat(FLOATING_HUD_WIDTH_DP_KEY, clamped.widthDp)
                putFloat(FLOATING_HUD_HEIGHT_DP_KEY, clamped.heightDp)
            }
        }
    }

    private fun detachHudDock() {
        flushPendingSwapWindows()
        hudWindow?.detach(windowManager)
        hudWindow = null
        hudMovedSinceLastAnchor = false
    }

    private fun syncModalWindow() {
        val parkingActive = parkingRadarFlow.value.shouldDisplay && !parkingModalDismissed.value
        val desired = resolveFloatingModalKind(
            hudActive = modalsActive,
            parkingActive = parkingActive,
            climateActive = climateModalVisible.value,
        )
        if (desired == currentModalKind && currentModalSplitCockpit == splitCockpitActive) return
        detachModalWindow()
        currentModalKind = desired
        currentModalSplitCockpit = splitCockpitActive
        hudWindow?.rootView?.visibility =
            if (desired == FloatingModalKind.NONE) View.VISIBLE else View.GONE
        if (desired == FloatingModalKind.NONE || !Settings.canDrawOverlays(context)) return

        val bounds = windowManager.currentWindowMetrics.bounds
        val density = context.resources.displayMetrics.density
        val maxWidthFraction = if (splitCockpitActive) 0.74f else 0.88f
        val targetWidth = (660f * density).roundToInt()
            .coerceAtMost((bounds.width() * maxWidthFraction).roundToInt())
        val targetHeight = (420f * density).roundToInt()
            .coerceAtMost((bounds.height() * 0.88f).roundToInt())
        val marginPx = (SCREEN_EDGE_MARGIN_DP * density).roundToInt()
        val offsetX = computeFloatingModalOffsetX(
            splitCockpitVisible = splitCockpitActive,
            screenWidthPx = bounds.width(),
            modalWidthPx = targetWidth,
            marginPx = marginPx,
        )

        val params = WindowManager.LayoutParams(
            targetWidth,
            targetHeight,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.CENTER
            x = offsetX
        }

        modalWindow = createOverlayWindow(params = params, draggable = false) {
            val tokens = homeTokensFor(HomeTheme.MAP, dark = true).copy(background = Color.Transparent)
            CompositionLocalProvider(LocalHomeTokens provides tokens) {
                when (desired) {
                    FloatingModalKind.PARKING -> {
                        val radar by parkingRadarFlow.collectAsState()
                        ParkingRadarMapPanel(
                            radar = radar,
                            onClose = {
                                parkingModalDismissed.value = true
                            },
                            contentPadding = PaddingValues(),
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    FloatingModalKind.CLIMATE -> {
                        val climate by climateFlow.collectAsState()
                        ClimateMapPanel(
                            climate = climate,
                            onClose = {
                                climateAutoHideJob?.cancel()
                                climateModalVisible.value = false
                                onClimateOverlayVisibility?.invoke(
                                    "floating_hud",
                                    false,
                                    climate.interactionSequence,
                                    climate.powerOn,
                                    "user_close",
                                )
                            },
                            contentPadding = PaddingValues(),
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    FloatingModalKind.NONE -> Unit
                }
            }
        }
    }

    private fun detachModalWindow() {
        modalWindow?.detach(windowManager)
        modalWindow = null
        currentModalKind = FloatingModalKind.NONE
        hudWindow?.rootView?.visibility = View.VISIBLE
    }

    private fun createOverlayWindow(
        params: WindowManager.LayoutParams,
        draggable: Boolean,
        onPositionSaved: ((leftPx: Int, topPx: Int) -> Unit)? = null,
        isResizeMode: () -> Boolean = { false },
        allowVerticalResize: () -> Boolean = { true },
        onSizePreview: ((widthDp: Float?, heightDp: Float?) -> Unit)? = null,
        onSizeCommitted: ((leftPx: Int, topPx: Int) -> Unit)? = null,
        onOutsideTouchInResizeMode: (() -> Unit)? = null,
        content: @Composable () -> Unit,
    ): AttachedOverlayWindow? {
        val lifecycleOwner = OverlayLifecycleOwner()
        val composeView = ComposeView(context).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setViewTreeLifecycleOwner(lifecycleOwner)
            setViewTreeSavedStateRegistryOwner(lifecycleOwner)
            setViewTreeViewModelStoreOwner(lifecycleOwner)
            setViewTreeOnBackPressedDispatcherOwner(lifecycleOwner)
            setContent(content)
        }
        val rootView: View = if (draggable) {
            DraggableOverlayContainer(
                context = context,
                windowManager = windowManager,
                params = params,
                onDragFinished = { leftPx, topPx ->
                    onPositionSaved?.invoke(leftPx, topPx)
                },
                isResizeMode = isResizeMode,
                allowVerticalResize = allowVerticalResize,
                onSizePreview = onSizePreview,
                onSizeCommitted = onSizeCommitted,
                onOutsideTouchInResizeMode = onOutsideTouchInResizeMode,
            ).apply {
                setViewTreeLifecycleOwner(lifecycleOwner)
                setViewTreeSavedStateRegistryOwner(lifecycleOwner)
                setViewTreeViewModelStoreOwner(lifecycleOwner)
                setViewTreeOnBackPressedDispatcherOwner(lifecycleOwner)
                addView(
                    composeView,
                    FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.WRAP_CONTENT,
                        FrameLayout.LayoutParams.WRAP_CONTENT,
                    ),
                )
            }
        } else {
            composeView
        }
        return try {
            lifecycleOwner.onCreate()
            val initialCopy = WindowManager.LayoutParams().apply { copyFrom(params) }
            windowManager.addView(rootView, initialCopy)
            lifecycleOwner.onResume()
            AttachedOverlayWindow(rootView, params, lifecycleOwner)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to attach floating cockpit overlay: ${e.message}")
            lifecycleOwner.onDestroy()
            null
        }
    }

    /**
     * Tracks moves and free edge/corner resizes in absolute top-left screen coordinates
     * ([MotionEvent.getRawX] / [MotionEvent.getRawY]) so moving, expanding/collapsing,
     * or resizing the `WindowManager` window never oscillates or jumps, while taps,
     * header long-presses, and outside taps (to exit resize mode) work reliably.
     */
    private class DraggableOverlayContainer(
        context: Context,
        private val windowManager: WindowManager,
        private val params: WindowManager.LayoutParams,
        private val onDragFinished: (leftPx: Int, topPx: Int) -> Unit,
        private val isResizeMode: () -> Boolean,
        private val allowVerticalResize: () -> Boolean,
        private val onSizePreview: ((widthDp: Float?, heightDp: Float?) -> Unit)?,
        private val onSizeCommitted: ((leftPx: Int, topPx: Int) -> Unit)?,
        private val onOutsideTouchInResizeMode: (() -> Unit)?,
    ) : FrameLayout(context) {
        private enum class GestureMode {
            NONE,
            MOVE,
            RESIZE_FREE,
        }

        private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
        private val density = context.resources.displayMetrics.density
        private val marginPx = (SCREEN_EDGE_MARGIN_DP * density).roundToInt()
        private var downRawX = 0f
        private var downRawY = 0f
        private var startLeftPx = 0
        private var startTopPx = 0
        private var startWidthPx = 0
        private var startHeightPx = 0
        private var pendingResizeEdges = HudResizeEdges()
        private var gestureMode = GestureMode.NONE

        private fun updateWindowLayout() {
            val copy = WindowManager.LayoutParams().apply { copyFrom(params) }
            runCatching {
                windowManager.updateViewLayout(this, copy)
            }.let { }
        }

        init {
            addOnLayoutChangeListener { _, left, top, right, bottom, _, _, _, _ ->
                if (gestureMode != GestureMode.NONE) return@addOnLayoutChangeListener
                val viewWidth = (right - left).coerceAtLeast(1)
                val viewHeight = (bottom - top).coerceAtLeast(1)
                val bounds = windowManager.currentWindowMetrics.bounds
                val (clampedLeft, clampedTop) = clampOverlayPosition(
                    leftPx = params.x,
                    topPx = params.y,
                    viewWidth = viewWidth,
                    viewHeight = viewHeight,
                    screenWidth = bounds.width(),
                    screenHeight = bounds.height(),
                    marginPx = marginPx,
                )
                if (params.x != clampedLeft || params.y != clampedTop) {
                    params.x = clampedLeft
                    params.y = clampedTop
                    post {
                        if (isAttachedToWindow) {
                            updateWindowLayout()
                        }
                    }
                }
            }
        }

        override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
            if (ev.actionMasked == MotionEvent.ACTION_OUTSIDE) {
                if (gestureMode == GestureMode.NONE && isResizeMode()) {
                    onOutsideTouchInResizeMode?.invoke()
                }
                return false
            }
            return super.dispatchTouchEvent(ev)
        }

        private fun captureDownState(ev: MotionEvent) {
            downRawX = ev.rawX
            downRawY = ev.rawY
            startLeftPx = params.x
            startTopPx = params.y
            startWidthPx = width.coerceAtLeast(1)
            startHeightPx = height.coerceAtLeast(1)
            pendingResizeEdges = if (isResizeMode()) {
                detectHudResizeEdges(
                    localX = ev.x,
                    localY = ev.y,
                    viewWidth = startWidthPx,
                    viewHeight = startHeightPx,
                    edgeHitPx = EDGE_RESIZE_HIT_DP * density,
                    allowVertical = allowVerticalResize(),
                )
            } else {
                HudResizeEdges()
            }
            gestureMode = GestureMode.NONE
        }

        override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> captureDownState(ev)
                MotionEvent.ACTION_MOVE -> {
                    val distance = hypot((ev.rawX - downRawX).toDouble(), (ev.rawY - downRawY).toDouble())
                    if (distance > touchSlop) {
                        gestureMode = if (pendingResizeEdges.any) {
                            GestureMode.RESIZE_FREE
                        } else {
                            GestureMode.MOVE
                        }
                        return true
                    }
                }
                MotionEvent.ACTION_UP,
                MotionEvent.ACTION_CANCEL,
                -> {
                    gestureMode = GestureMode.NONE
                    pendingResizeEdges = HudResizeEdges()
                }
            }
            return false
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    captureDownState(event)
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downRawX
                    val dy = event.rawY - downRawY
                    if (gestureMode == GestureMode.NONE &&
                        hypot(dx.toDouble(), dy.toDouble()) > touchSlop
                    ) {
                        gestureMode = if (pendingResizeEdges.any) {
                            GestureMode.RESIZE_FREE
                        } else {
                            GestureMode.MOVE
                        }
                    }
                    when (gestureMode) {
                        GestureMode.MOVE -> {
                            val bounds = windowManager.currentWindowMetrics.bounds
                            val (clampedLeft, clampedTop) = clampOverlayPosition(
                                leftPx = (startLeftPx + dx).roundToInt(),
                                topPx = (startTopPx + dy).roundToInt(),
                                viewWidth = width.coerceAtLeast(1),
                                viewHeight = height.coerceAtLeast(1),
                                screenWidth = bounds.width(),
                                screenHeight = bounds.height(),
                                marginPx = marginPx,
                            )
                            if (params.x != clampedLeft || params.y != clampedTop) {
                                params.x = clampedLeft
                                params.y = clampedTop
                                updateWindowLayout()
                            }
                        }
                        GestureMode.RESIZE_FREE -> {
                            val bounds = windowManager.currentWindowMetrics.bounds
                            val result = computeFreeResizeDrag(
                                edges = pendingResizeEdges,
                                startWidthPx = startWidthPx,
                                startHeightPx = startHeightPx,
                                startLeftPx = startLeftPx,
                                startTopPx = startTopPx,
                                deltaX = dx,
                                deltaY = dy,
                                minWidthPx = (FLOATING_HUD_MIN_WIDTH_DP * density).roundToInt(),
                                minHeightPx = (FLOATING_HUD_MIN_HEIGHT_DP * density).roundToInt(),
                                screenWidth = bounds.width(),
                                screenHeight = bounds.height(),
                                marginPx = marginPx,
                            )
                            val targetHeightParam = if (allowVerticalResize()) {
                                result.heightPx
                            } else {
                                WindowManager.LayoutParams.WRAP_CONTENT
                            }
                            if (
                                params.x != result.leftPx ||
                                params.y != result.topPx ||
                                params.width != result.widthPx ||
                                params.height != targetHeightParam
                            ) {
                                params.x = result.leftPx
                                params.y = result.topPx
                                params.width = result.widthPx
                                params.height = targetHeightParam
                                updateWindowLayout()
                            }
                            onSizePreview?.invoke(
                                if (pendingResizeEdges.left || pendingResizeEdges.right) {
                                    result.widthPx / density
                                } else {
                                    null
                                },
                                if (pendingResizeEdges.top || pendingResizeEdges.bottom) {
                                    result.heightPx / density
                                } else {
                                    null
                                },
                            )
                        }
                        GestureMode.NONE -> Unit
                    }
                    return true
                }
                MotionEvent.ACTION_UP,
                MotionEvent.ACTION_CANCEL,
                -> {
                    when (gestureMode) {
                        GestureMode.MOVE -> onDragFinished(params.x, params.y)
                        GestureMode.RESIZE_FREE -> onSizeCommitted?.invoke(params.x, params.y)
                        GestureMode.NONE -> {
                            if (event.actionMasked == MotionEvent.ACTION_UP) {
                                performClick()
                            }
                        }
                    }
                    gestureMode = GestureMode.NONE
                    pendingResizeEdges = HudResizeEdges()
                    return true
                }
            }
            return super.onTouchEvent(event)
        }

        override fun performClick(): Boolean = super.performClick()
    }

    private class AttachedOverlayWindow(
        val rootView: View,
        val params: WindowManager.LayoutParams,
        val lifecycleOwner: OverlayLifecycleOwner,
    ) {
        fun detach(windowManager: WindowManager) {
            try {
                windowManager.removeViewImmediate(rootView)
            } catch (_: Throwable) {
                // View may already be detached by WindowManager.
            }
            lifecycleOwner.onDestroy()
        }
    }

    private class OverlayLifecycleOwner :
        LifecycleOwner,
        SavedStateRegistryOwner,
        ViewModelStoreOwner,
        OnBackPressedDispatcherOwner {

        private val lifecycleRegistry = LifecycleRegistry(this)
        private val savedStateController = SavedStateRegistryController.create(this)
        override val viewModelStore: ViewModelStore = ViewModelStore()
        override val onBackPressedDispatcher: OnBackPressedDispatcher = OnBackPressedDispatcher()

        override val lifecycle: Lifecycle
            get() = lifecycleRegistry

        override val savedStateRegistry: SavedStateRegistry
            get() = savedStateController.savedStateRegistry

        fun onCreate() {
            savedStateController.performAttach()
            savedStateController.performRestore(null)
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        }

        fun onResume() {
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        }

        fun onDestroy() {
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
            viewModelStore.clear()
        }
    }

    private companion object {
        const val TAG = "FloatingCockpitOverlay"
    }
}

@Composable
private fun FloatingRightTelemetryDock(
    expanded: Boolean,
    denseVertical: Boolean,
    sizeDp: HudSizeDp,
    resizeMode: Boolean,
    rpm: Int,
    gear: String,
    outsideTemp: Double,
    fuelLitres: Int,
    rangeKm: Int,
    mileageKm: Int,
    trip: JourneyStatisticsSnapshot,
    partial: JourneyStatisticsSnapshot,
    doors: DoorStatus,
    seatbeltAlert: Boolean,
    parkingBrake: Boolean,
    lightsActive: Boolean,
    vehicleLights: VehicleLightsState,
    onToggleExpanded: () -> Unit,
    onToggleResizeMode: () -> Unit,
    onClose: () -> Unit,
) {
    val tokens = LocalHomeTokens.current
    val locale = LocalConfiguration.current.locales[0]
    val baseDensity = LocalDensity.current
    val contentScale = computeHudContentScale(sizeDp.widthDp, sizeDp.heightDp)
    val scaledDensity = remember(baseDensity, contentScale) {
        Density(
            density = baseDensity.density * contentScale,
            fontScale = baseDensity.fontScale,
        )
    }
    val logicalWidth = (sizeDp.widthDp / contentScale).dp
    val logicalHeight = (sizeDp.heightDp / contentScale).dp

    CompositionLocalProvider(LocalDensity provides scaledDensity) {
        val shape = RoundedCornerShape(16.dp)
        val accent = tokens.accent

        Box(
            modifier = Modifier
                .clip(shape)
                .background(Color(0xFA050B14))
                .border(
                    width = if (resizeMode) 1.8.dp else 1.2.dp,
                    brush = if (resizeMode) {
                        Brush.linearGradient(
                            colors = listOf(
                                accent,
                                accent.copy(alpha = .78f),
                                accent,
                            ),
                        )
                    } else {
                        Brush.linearGradient(
                            colors = listOf(
                                accent.copy(alpha = .72f),
                                Color.White.copy(alpha = .15f),
                                accent.copy(alpha = .45f),
                            ),
                        )
                    },
                    shape = shape,
                ),
        ) {
            TelemetryDockContent(
                expanded = expanded,
                width = logicalWidth,
                height = logicalHeight,
                rpm = rpm,
                gear = gear,
                outsideTemp = outsideTemp,
                fuelLitres = fuelLitres,
                rangeKm = rangeKm,
                mileageKm = mileageKm,
                trip = trip,
                partial = partial,
                doors = doors,
                seatbeltAlert = seatbeltAlert,
                parkingBrake = parkingBrake,
                lightsActive = lightsActive,
                vehicleLights = vehicleLights,
                locale = locale,
                dense = denseVertical,
                onToggleExpanded = onToggleExpanded,
                onToggleResizeMode = onToggleResizeMode,
                onClose = onClose,
            )

            if (resizeMode) {
                HudResizeFrameOverlay(
                    color = accent,
                    allowVertical = expanded,
                    modifier = Modifier.matchParentSize(),
                )
            }
        }
    }
}

@Composable
private fun TelemetryDockContent(
    expanded: Boolean,
    width: Dp,
    height: Dp,
    rpm: Int,
    gear: String,
    outsideTemp: Double,
    fuelLitres: Int,
    rangeKm: Int,
    mileageKm: Int,
    trip: JourneyStatisticsSnapshot,
    partial: JourneyStatisticsSnapshot,
    doors: DoorStatus,
    seatbeltAlert: Boolean,
    parkingBrake: Boolean,
    lightsActive: Boolean,
    vehicleLights: VehicleLightsState,
    locale: Locale,
    dense: Boolean,
    onToggleExpanded: () -> Unit,
    onToggleResizeMode: () -> Unit,
    onClose: () -> Unit,
) {
    val tokens = LocalHomeTokens.current
    val accent = tokens.accent
    val haptic = LocalHapticFeedback.current
    val currentOnToggleResizeMode by rememberUpdatedState(onToggleResizeMode)
    val tempText = formatOutsideTemperature(outsideTemp, locale)
    val fuelTone = fuelSegmentTone(fuelSegments(fuelLitres))
    val fuelColor = fuelContentColor(fuelTone, tokens)
    val verticalGap = if (dense) 4.5.dp else 5.5.dp
    val gridGap = if (dense) 4.dp else 4.5.dp
    val verticalPad = if (dense) 6.dp else 7.5.dp

    Column(
        modifier = Modifier
            .width(width)
            .then(if (expanded) Modifier.height(height) else Modifier)
            .padding(horizontal = 9.dp, vertical = verticalPad),
        verticalArrangement = Arrangement.spacedBy(verticalGap),
    ) {
        // Bar 1 (always visible, identical in compact and expanded):
        // Expand/Collapse · Gear · Fuel · Outside temp · Close (long-press toggles resize)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .pointerInput(Unit) {
                    detectTapGestures(
                        onLongPress = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            currentOnToggleResizeMode()
                        },
                    )
                },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = .14f))
                    .border(1.dp, accent.copy(alpha = .55f), CircleShape)
                    .clickable(onClick = onToggleExpanded),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (expanded) {
                        Icons.Rounded.KeyboardArrowUp
                    } else {
                        Icons.Rounded.KeyboardArrowDown
                    },
                    contentDescription = stringResource(
                        if (expanded) R.string.floating_hud_collapse else R.string.floating_hud_expand,
                    ),
                    tint = Color.White,
                    modifier = Modifier.size(15.dp),
                )
            }

            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                GearBadge(gear = gear, width = 22.dp, height = 22.dp, fontSize = 13.sp)

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    FuelPumpIcon(
                        color = if (fuelTone == FuelSegmentTone.NORMAL) accent else fuelColor,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = "${fuelLitres}L",
                        color = fuelColor,
                        fontSize = 13.5.sp,
                        lineHeight = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = tokens.numberFamily,
                        style = TightTextStyle,
                        maxLines = 1,
                    )
                }

                Text(
                    text = tempText,
                    color = Color.White.copy(alpha = .90f),
                    fontSize = 13.5.sp,
                    lineHeight = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = tokens.numberFamily,
                    style = TightTextStyle,
                    maxLines = 1,
                )
            }

            HudCloseButton(onClick = onClose, size = 22.dp)
        }

        HudDivider()

        // Bar 2 (always visible, identical in compact and expanded):
        // Vehicle witnesses (doors, seatbelt, parking brake, lights)
        HudWitnessRow(
            doors = doors,
            seatbeltAlert = seatbeltAlert,
            parkingBrake = parkingBrake,
            lightsActive = lightsActive,
            vehicleLights = vehicleLights,
            dense = dense,
        )

        // Expanded-only section appended below the two permanent bars
        if (expanded) {
            val consumptionReading = blockReading(
                FooterBlockItem.CONSUMPTION,
                trip,
                partial,
                rangeKm,
                mileage = mileageKm,
                locale = locale,
            )
            val rangeReading = blockReading(
                FooterBlockItem.RANGE,
                trip,
                partial,
                rangeKm,
                mileage = mileageKm,
                locale = locale,
            )
            val timeReading = blockReading(
                FooterBlockItem.TIME,
                trip,
                partial,
                rangeKm,
                mileage = mileageKm,
                locale = locale,
            )
            val tripReading = blockReading(
                FooterBlockItem.TRIP,
                trip,
                partial,
                rangeKm,
                mileage = mileageKm,
                locale = locale,
            )
            val partialReading = blockReading(
                FooterBlockItem.REFUEL_DISTANCE,
                trip,
                partial,
                rangeKm,
                mileage = mileageKm,
                locale = locale,
            )
            val odometerReading = blockReading(
                FooterBlockItem.ODOMETER,
                trip,
                partial,
                rangeKm,
                mileage = mileageKm,
                locale = locale,
            )

            HudDivider()

            HudRpmBarRow(rpm = rpm)

            // 3x2 Trip & Vehicle telemetry grid (all 6 A5 Cockpit value blocks)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalArrangement = Arrangement.spacedBy(gridGap),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    HudMetricTile(
                        item = FooterBlockItem.CONSUMPTION,
                        value = consumptionReading?.value ?: "—",
                        warning = consumptionReading?.warning == true,
                        dense = dense,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    )
                    HudMetricTile(
                        item = FooterBlockItem.RANGE,
                        value = rangeReading?.value ?: "—",
                        warning = rangeReading?.warning == true,
                        dense = dense,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    HudMetricTile(
                        item = FooterBlockItem.TIME,
                        value = timeReading?.value ?: "—",
                        warning = timeReading?.warning == true,
                        dense = dense,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    )
                    HudMetricTile(
                        item = FooterBlockItem.TRIP,
                        value = tripReading?.value ?: "—",
                        warning = tripReading?.warning == true,
                        dense = dense,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    HudMetricTile(
                        item = FooterBlockItem.REFUEL_DISTANCE,
                        value = partialReading?.value ?: "—",
                        warning = partialReading?.warning == true,
                        dense = dense,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    )
                    HudMetricTile(
                        item = FooterBlockItem.ODOMETER,
                        value = odometerReading?.value ?: "—",
                        warning = odometerReading?.warning == true,
                        dense = dense,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    )
                }
            }
        }
    }
}

@Composable
private fun HudRpmBarRow(rpm: Int) {
    val tokens = LocalHomeTokens.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.widthIn(min = 50.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = rpm.toString(),
                color = Color.White,
                fontSize = 13.sp,
                lineHeight = 13.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = tokens.numberFamily,
                style = TightTextStyle,
                maxLines = 1,
            )
            Text(
                text = "rpm",
                color = Color.White.copy(alpha = .58f),
                fontSize = 8.5.sp,
                lineHeight = 9.sp,
                fontWeight = FontWeight.Medium,
                fontFamily = tokens.labelFamily,
                style = TightTextStyle,
                maxLines = 1,
                modifier = Modifier.padding(bottom = 0.5.dp),
            )
        }
        RpmSegmentBar(
            rpm = rpm,
            segments = EXPANDED_RPM_SEGMENTS,
            modifier = Modifier
                .weight(1f)
                .height(4.dp),
        )
    }
}

@Composable
private fun HudWitnessRow(
    doors: DoorStatus,
    seatbeltAlert: Boolean,
    parkingBrake: Boolean,
    lightsActive: Boolean,
    vehicleLights: VehicleLightsState,
    dense: Boolean,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val scale = if (dense) 0.48f else 0.54f
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
            DoorStatusWitness(doors = doors, scale = scale)
        }
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
            StatusWitness(active = seatbeltAlert, type = WitnessType.Seatbelt, scale = scale)
        }
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
            StatusWitness(active = parkingBrake, type = WitnessType.Parking, scale = scale)
        }
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
            LightsStatusWitness(
                lights = vehicleLights,
                fallbackActive = lightsActive,
                scale = scale,
            )
        }
    }
}

@Composable
private fun HudResizeFrameOverlay(
    color: Color,
    allowVertical: Boolean,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val stroke = 2.6.dp.toPx()
        val inset = 2.5.dp.toPx()
        val edgeBarLen = 18.dp.toPx().coerceAtMost(size.minDimension * 0.28f)
        val halfBar = edgeBarLen * 0.5f

        // Left & right mid-edge grip bars (always resizable horizontally)
        drawLine(
            color = color,
            start = Offset(inset, size.height * 0.5f - halfBar),
            end = Offset(inset, size.height * 0.5f + halfBar),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = color,
            start = Offset(size.width - inset, size.height * 0.5f - halfBar),
            end = Offset(size.width - inset, size.height * 0.5f + halfBar),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )

        if (allowVertical) {
            // Top & bottom mid-edge grip bars
            drawLine(
                color = color,
                start = Offset(size.width * 0.5f - halfBar, inset),
                end = Offset(size.width * 0.5f + halfBar, inset),
                strokeWidth = stroke,
                cap = StrokeCap.Round,
            )
            drawLine(
                color = color,
                start = Offset(size.width * 0.5f - halfBar, size.height - inset),
                end = Offset(size.width * 0.5f + halfBar, size.height - inset),
                strokeWidth = stroke,
                cap = StrokeCap.Round,
            )

            // 4 curved corner arcs hugging the 16.dp card radius
            val arcDiameter = 27.dp.toPx().coerceAtMost(size.minDimension * 0.35f)
            val arcStyle = Stroke(width = stroke, cap = StrokeCap.Round)
            // Bottom-left
            drawArc(
                color = color,
                startAngle = 90f,
                sweepAngle = 90f,
                useCenter = false,
                topLeft = Offset(inset, size.height - arcDiameter - inset),
                size = Size(arcDiameter, arcDiameter),
                style = arcStyle,
            )
            // Bottom-right
            drawArc(
                color = color,
                startAngle = 0f,
                sweepAngle = 90f,
                useCenter = false,
                topLeft = Offset(size.width - arcDiameter - inset, size.height - arcDiameter - inset),
                size = Size(arcDiameter, arcDiameter),
                style = arcStyle,
            )
            // Top-left
            drawArc(
                color = color,
                startAngle = 180f,
                sweepAngle = 90f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = Size(arcDiameter, arcDiameter),
                style = arcStyle,
            )
            // Top-right
            drawArc(
                color = color,
                startAngle = 270f,
                sweepAngle = 90f,
                useCenter = false,
                topLeft = Offset(size.width - arcDiameter - inset, inset),
                size = Size(arcDiameter, arcDiameter),
                style = arcStyle,
            )
        }
    }
}

@Composable
private fun HudCloseButton(
    onClick: () -> Unit,
    size: Dp = 24.dp,
) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = .08f))
            .border(1.dp, Color.White.copy(alpha = .24f), CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Rounded.Close,
            contentDescription = stringResource(R.string.floating_hud_close),
            tint = Color.White.copy(alpha = .86f),
            modifier = Modifier.size(size * 0.58f),
        )
    }
}

@Composable
private fun GearBadge(
    gear: String,
    width: Dp,
    height: Dp,
    fontSize: androidx.compose.ui.unit.TextUnit,
) {
    val tokens = LocalHomeTokens.current
    val borderColor = if (gear == "R") tokens.redZone else tokens.accent
    Box(
        modifier = Modifier
            .size(width = width, height = height)
            .border(1.4.dp, borderColor, RoundedCornerShape(5.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = gear,
            color = Color.White,
            fontSize = fontSize,
            lineHeight = fontSize,
            fontWeight = FontWeight.Bold,
            fontFamily = tokens.numberFamily,
            style = TightTextStyle,
            maxLines = 1,
        )
    }
}

@Composable
private fun RpmSegmentBar(
    rpm: Int,
    segments: Int,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalHomeTokens.current
    val accent = tokens.accent
    val rpmFraction = (rpm.toFloat() / RPM_SCALE_MAX.toFloat()).coerceIn(0f, 1f)
    val redFrom = (segments * RPM_RED_ZONE_FRACTION).roundToInt()

    Canvas(modifier = modifier) {
        val gap = 1.8.dp.toPx()
        val segW = (size.width - gap * (segments - 1)) / segments
        val litCount = (rpmFraction * segments).roundToInt().coerceIn(0, segments)
        val radius = CornerRadius(1.dp.toPx())
        for (i in 0 until segments) {
            val active = i < litCount
            val color = when {
                i >= redFrom -> tokens.redZone.copy(alpha = if (active) 1f else .34f)
                active -> accent
                else -> Color.White.copy(alpha = .14f)
            }
            drawRoundRect(
                color = color,
                topLeft = Offset(i * (segW + gap), 0f),
                size = Size(segW, size.height),
                cornerRadius = radius,
            )
        }
    }
}

@Composable
private fun HudMetricTile(
    item: FooterBlockItem,
    value: String,
    warning: Boolean,
    dense: Boolean,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalHomeTokens.current
    val label = stringResource(blockLabelRes(item)).uppercase(LocalConfiguration.current.locales[0])
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(Color.White.copy(alpha = .045f))
            .padding(horizontal = 4.dp, vertical = if (dense) 3.dp else 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterHorizontally),
        ) {
            BlockIcon(item, tokens.accent, Modifier.size(9.dp))
            Text(
                text = label,
                color = Color.White.copy(alpha = .56f),
                fontSize = 6.8.sp,
                lineHeight = 7.2.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = tokens.labelFamily,
                style = TightTextStyle,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = value,
            color = if (warning) tokens.warning else Color.White,
            fontSize = if (dense) 12.sp else 13.sp,
            lineHeight = if (dense) 12.5.sp else 13.5.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = tokens.numberFamily,
            style = TightTextStyle,
            textAlign = TextAlign.Center,
            maxLines = 1,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun HudDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(Color.White.copy(alpha = .10f)),
    )
}
