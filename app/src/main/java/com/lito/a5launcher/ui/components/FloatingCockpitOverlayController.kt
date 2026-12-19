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
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
import com.lito.a5launcher.ui.home.fuelSegmentColor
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
private const val FLOATING_HUD_RIGHT_INSET_KEY = "floating_navigation_hud_right_inset"
private const val FLOATING_HUD_TOP_INSET_KEY = "floating_navigation_hud_top_inset"
private const val FLOATING_HUD_SCALE_KEY = "floating_navigation_hud_scale"
internal const val FLOATING_HUD_MIN_SCALE = 0.80f
internal const val FLOATING_HUD_DEFAULT_SCALE = 1.00f
internal const val FLOATING_HUD_MAX_SCALE = 1.60f
internal const val FLOATING_HUD_DENSE_MAX_SCALE = 1.40f
internal const val FLOATING_HUD_SCALE_STEP = 0.10f
private const val UNSET_POSITION = Int.MIN_VALUE
private const val COMPACT_RPM_SEGMENTS = 12
private const val EXPANDED_RPM_SEGMENTS = 18
private const val HUD_FUEL_SEGMENTS = 12
private const val DEFAULT_TOP_MARGIN_DP = 54f
private const val DEFAULT_RIGHT_MARGIN_DP = 14f
private const val CORNER_RESIZE_HIT_DP = 36f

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

internal fun clampRightDockedOverlayPosition(
    rightInset: Int,
    topInset: Int,
    viewWidth: Int,
    viewHeight: Int,
    screenWidth: Int,
    screenHeight: Int,
    marginPx: Int = 8,
): Pair<Int, Int> {
    val maxRightInset = (screenWidth - viewWidth - marginPx).coerceAtLeast(marginPx)
    val maxTopInset = (screenHeight - viewHeight - marginPx).coerceAtLeast(marginPx)
    return rightInset.coerceIn(marginPx, maxRightInset) to topInset.coerceIn(marginPx, maxTopInset)
}

internal fun clampFloatingHudScale(
    scale: Float,
    maxScale: Float = FLOATING_HUD_MAX_SCALE,
): Float {
    if (!scale.isFinite()) return FLOATING_HUD_DEFAULT_SCALE
    val effectiveMax = maxScale.coerceAtLeast(FLOATING_HUD_MIN_SCALE)
    val clamped = scale.coerceIn(FLOATING_HUD_MIN_SCALE, effectiveMax)
    return (clamped * 100f).roundToInt() / 100f
}

internal fun stepFloatingHudScale(
    currentScale: Float,
    delta: Float,
    maxScale: Float = FLOATING_HUD_MAX_SCALE,
): Float = clampFloatingHudScale(currentScale + delta, maxScale)

internal fun computeDraggedHudScale(
    startScale: Float,
    startWidthPx: Int,
    startHeightPx: Int,
    deltaX: Float,
    deltaY: Float,
    maxScale: Float = FLOATING_HUD_MAX_SCALE,
): Float {
    if (startWidthPx <= 0 || startHeightPx <= 0) {
        return clampFloatingHudScale(startScale, maxScale)
    }
    val widthRatio = (startWidthPx - deltaX) / startWidthPx.toFloat()
    val heightRatio = (startHeightPx + deltaY) / startHeightPx.toFloat()
    val combinedRatio = (widthRatio + heightRatio) * 0.5f
    return clampFloatingHudScale(startScale * combinedRatio, maxScale)
}

internal enum class CompactAlertLevel {
    NONE,
    WARNING,
    CRITICAL,
}

internal fun resolveCompactAlertLevel(
    doors: DoorStatus,
    seatbeltAlert: Boolean,
    parkingBrake: Boolean,
    fuelLitres: Int,
): CompactAlertLevel {
    val anyDoorOpen = doors.driverOpen || doors.passengerOpen ||
        doors.rearLeftOpen || doors.rearRightOpen || doors.hoodOpen || doors.trunkOpen
    val fuelTone = fuelSegmentTone(fuelSegments(fuelLitres))
    return when {
        anyDoorOpen || seatbeltAlert || parkingBrake || fuelTone == FuelSegmentTone.RED ->
            CompactAlertLevel.CRITICAL
        fuelTone == FuelSegmentTone.YELLOW -> CompactAlertLevel.WARNING
        else -> CompactAlertLevel.NONE
    }
}

/**
 * Manages a compact, draggable, expandable/compactable and dismissible right-docked
 * Audi telemetry HUD and floating Climate/Parking overlays over external navigation
 * apps (such as Waze) using Android's standard `TYPE_APPLICATION_OVERLAY` window type.
 */
internal class FloatingCockpitOverlayController(
    private val context: Context,
    private val launcherVisibleFlow: StateFlow<Boolean>,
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
) {
    private val windowManager = context.getSystemService(WindowManager::class.java)
    private val prefs: SharedPreferences =
        context.getSharedPreferences("launcher_settings", Context.MODE_PRIVATE)
    private val mainScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var hudActive = false
    private var hudWindow: AttachedOverlayWindow? = null
    private var modalWindow: AttachedOverlayWindow? = null
    private var currentModalKind = FloatingModalKind.NONE

    private val hudExpandedFlow = MutableStateFlow(true)
    private val hudDismissedForSessionFlow = MutableStateFlow(false)
    private val hudScaleFlow = MutableStateFlow(FLOATING_HUD_DEFAULT_SCALE)
    private val hudResizeModeFlow = MutableStateFlow(false)
    private val climateModalVisible = MutableStateFlow(false)
    private val parkingModalDismissed = MutableStateFlow(false)
    private var lastClimateSequenceSeen = 0L
    private var climateAutoHideJob: Job? = null

    fun start() {
        lastClimateSequenceSeen = climateFlow.value.interactionSequence
        hudExpandedFlow.value = prefs.getBoolean(FLOATING_HUD_EXPANDED_KEY, true)
        hudScaleFlow.value = clampFloatingHudScale(
            prefs.getFloat(FLOATING_HUD_SCALE_KEY, FLOATING_HUD_DEFAULT_SCALE),
        )

        mainScope.launch {
            combine(
                launcherVisibleFlow,
                hudEnabledFlow,
                permissionRefreshFlow,
            ) { launcherVisible, enabled, _ ->
                launcherVisible to shouldShowFloatingHud(
                    launcherVisible = launcherVisible,
                    enabled = enabled,
                    canDrawOverlays = Settings.canDrawOverlays(context),
                )
            }.collect { (launcherVisible, active) ->
                if (launcherVisible) {
                    // Restore HUD visibility for the next time an external app is opened.
                    hudDismissedForSessionFlow.value = false
                    hudResizeModeFlow.value = false
                }
                hudActive = active
                if (active) {
                    syncHudDockWindow()
                } else {
                    climateAutoHideJob?.cancel()
                    climateModalVisible.value = false
                    parkingModalDismissed.value = false
                    hudResizeModeFlow.value = false
                    detachModalWindow()
                    detachHudDock()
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
            climateFlow.collect { climate ->
                val seq = climate.interactionSequence
                if (seq <= lastClimateSequenceSeen) return@collect
                lastClimateSequenceSeen = seq
                if (!hudActive || !climate.available) return@collect
                climateModalVisible.value = true
                climateAutoHideJob?.cancel()
                climateAutoHideJob = launch {
                    delay(CLIMATE_PANEL_AUTO_HIDE_MS)
                    climateModalVisible.value = false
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

    private fun attachHudDockIfNeeded() {
        if (hudWindow != null || !Settings.canDrawOverlays(context)) return
        val bounds = windowManager.currentWindowMetrics.bounds
        val density = context.resources.displayMetrics.density
        val denseVertical = (bounds.height() / density) < 400f
        val maxScale = if (denseVertical) FLOATING_HUD_DENSE_MAX_SCALE else FLOATING_HUD_MAX_SCALE
        val initialScale = clampFloatingHudScale(hudScaleFlow.value, maxScale)
        if (hudScaleFlow.value != initialScale) {
            hudScaleFlow.value = initialScale
        }
        val defaultRightInsetPx = (DEFAULT_RIGHT_MARGIN_DP * density).roundToInt()
        val defaultTopInsetPx = (DEFAULT_TOP_MARGIN_DP * density).roundToInt()
        val estimatedWidthPx = (206f * density * initialScale).roundToInt()
        val estimatedHeightPx = (224f * density * initialScale).roundToInt()

        val savedRight = prefs.getInt(FLOATING_HUD_RIGHT_INSET_KEY, UNSET_POSITION)
        val savedTop = prefs.getInt(FLOATING_HUD_TOP_INSET_KEY, UNSET_POSITION)
        val (initialRightInset, initialTopInset) = if (
            savedRight != UNSET_POSITION && savedTop != UNSET_POSITION
        ) {
            clampRightDockedOverlayPosition(
                rightInset = savedRight,
                topInset = savedTop,
                viewWidth = estimatedWidthPx,
                viewHeight = estimatedHeightPx,
                screenWidth = bounds.width(),
                screenHeight = bounds.height(),
            )
        } else {
            defaultRightInsetPx to defaultTopInsetPx
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            // Anchoring to TOP|END keeps the right edge rock-steady when
            // expanding, compacting or resizing the HUD.
            gravity = Gravity.TOP or Gravity.END
            x = initialRightInset
            y = initialTopInset
        }

        val attached = createOverlayWindow(
            params = params,
            draggable = true,
            onPositionSaved = { rightInset, topInset ->
                prefs.edit {
                    putInt(FLOATING_HUD_RIGHT_INSET_KEY, rightInset)
                    putInt(FLOATING_HUD_TOP_INSET_KEY, topInset)
                }
            },
            isCornerResizeEnabled = { hudResizeModeFlow.value && hudExpandedFlow.value },
            currentScale = { hudScaleFlow.value },
            maxScale = maxScale,
            onScalePreview = { next ->
                val clamped = clampFloatingHudScale(next, maxScale)
                if (hudScaleFlow.value != clamped) {
                    hudScaleFlow.value = clamped
                }
            },
            onScaleCommitted = { finalScale ->
                updateHudScale(finalScale, persist = true, maxScale = maxScale)
            },
        ) {
            val tokens = homeTokensFor(HomeTheme.MAP, dark = true)
            CompositionLocalProvider(LocalHomeTokens provides tokens) {
                val expanded by hudExpandedFlow.collectAsState()
                val scale by hudScaleFlow.collectAsState()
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
                    scale = scale,
                    maxScale = maxScale,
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
                        hudExpandedFlow.value = next
                        prefs.edit { putBoolean(FLOATING_HUD_EXPANDED_KEY, next) }
                    },
                    onToggleResizeMode = {
                        hudResizeModeFlow.value = !hudResizeModeFlow.value
                    },
                    onExitResizeMode = {
                        hudResizeModeFlow.value = false
                    },
                    onStepScale = { delta ->
                        updateHudScale(
                            nextScale = stepFloatingHudScale(hudScaleFlow.value, delta, maxScale),
                            persist = true,
                            maxScale = maxScale,
                        )
                    },
                    onResetScale = {
                        updateHudScale(
                            nextScale = FLOATING_HUD_DEFAULT_SCALE,
                            persist = true,
                            maxScale = maxScale,
                        )
                    },
                    onClose = {
                        hudResizeModeFlow.value = false
                        hudDismissedForSessionFlow.value = true
                    },
                )
            }
        }
        hudWindow = attached
        if (currentModalKind != FloatingModalKind.NONE) {
            hudWindow?.rootView?.visibility = View.GONE
        }
    }

    private fun updateHudScale(
        nextScale: Float,
        persist: Boolean,
        maxScale: Float,
    ) {
        val clamped = clampFloatingHudScale(nextScale, maxScale)
        if (hudScaleFlow.value != clamped) {
            hudScaleFlow.value = clamped
        }
        if (persist) {
            prefs.edit { putFloat(FLOATING_HUD_SCALE_KEY, clamped) }
        }
    }

    private fun detachHudDock() {
        hudWindow?.detach(windowManager)
        hudWindow = null
    }

    private fun syncModalWindow() {
        val parkingActive = parkingRadarFlow.value.shouldDisplay && !parkingModalDismissed.value
        val desired = resolveFloatingModalKind(
            hudActive = hudActive,
            parkingActive = parkingActive,
            climateActive = climateModalVisible.value,
        )
        if (desired == currentModalKind) return
        detachModalWindow()
        currentModalKind = desired
        hudWindow?.rootView?.visibility =
            if (desired == FloatingModalKind.NONE) View.VISIBLE else View.GONE
        if (desired == FloatingModalKind.NONE || !Settings.canDrawOverlays(context)) return

        val bounds = windowManager.currentWindowMetrics.bounds
        val density = context.resources.displayMetrics.density
        val targetWidth = (660f * density).roundToInt().coerceAtMost((bounds.width() * 0.88f).roundToInt())
        val targetHeight = (420f * density).roundToInt().coerceAtMost((bounds.height() * 0.88f).roundToInt())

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
        onPositionSaved: ((rightInset: Int, topInset: Int) -> Unit)? = null,
        isCornerResizeEnabled: () -> Boolean = { false },
        currentScale: () -> Float = { FLOATING_HUD_DEFAULT_SCALE },
        maxScale: Float = FLOATING_HUD_MAX_SCALE,
        onScalePreview: ((Float) -> Unit)? = null,
        onScaleCommitted: ((Float) -> Unit)? = null,
        content: @Composable () -> Unit,
    ): AttachedOverlayWindow? {
        val lifecycleOwner = OverlayLifecycleOwner()
        val composeView = ComposeView(context).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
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
                onDragFinished = { rightInset, topInset ->
                    onPositionSaved?.invoke(rightInset, topInset)
                },
                isCornerResizeEnabled = isCornerResizeEnabled,
                currentScale = currentScale,
                maxScale = maxScale,
                onScalePreview = onScalePreview,
                onScaleCommitted = onScaleCommitted,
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
            windowManager.addView(rootView, params)
            lifecycleOwner.onResume()
            AttachedOverlayWindow(rootView, params, lifecycleOwner)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to attach floating cockpit overlay: ${e.message}")
            lifecycleOwner.onDestroy()
            null
        }
    }

    /**
     * Tracks moves and bottom-left corner resizes in absolute screen coordinates
     * ([MotionEvent.getRawX] / [MotionEvent.getRawY]) so moving or resizing the
     * `WindowManager` window under the user's finger never oscillates, while taps
     * and header long-presses pass directly through to Compose.
     */
    private class DraggableOverlayContainer(
        context: Context,
        private val windowManager: WindowManager,
        private val params: WindowManager.LayoutParams,
        private val onDragFinished: (rightInset: Int, topInset: Int) -> Unit,
        private val isCornerResizeEnabled: () -> Boolean,
        private val currentScale: () -> Float,
        private val maxScale: Float,
        private val onScalePreview: ((Float) -> Unit)?,
        private val onScaleCommitted: ((Float) -> Unit)?,
    ) : FrameLayout(context) {
        private enum class GestureMode {
            NONE,
            MOVE,
            RESIZE_CORNER,
        }

        private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
        private val density = context.resources.displayMetrics.density
        private var downRawX = 0f
        private var downRawY = 0f
        private var startRightInset = 0
        private var startTopInset = 0
        private var startWidthPx = 0
        private var startHeightPx = 0
        private var startScale = FLOATING_HUD_DEFAULT_SCALE
        private var pendingCornerResize = false
        private var gestureMode = GestureMode.NONE

        init {
            addOnLayoutChangeListener { _, left, top, right, bottom, _, _, _, _ ->
                if (gestureMode == GestureMode.MOVE) return@addOnLayoutChangeListener
                val viewWidth = (right - left).coerceAtLeast(1)
                val viewHeight = (bottom - top).coerceAtLeast(1)
                val bounds = windowManager.currentWindowMetrics.bounds
                val (clampedRight, clampedTop) = clampRightDockedOverlayPosition(
                    rightInset = params.x,
                    topInset = params.y,
                    viewWidth = viewWidth,
                    viewHeight = viewHeight,
                    screenWidth = bounds.width(),
                    screenHeight = bounds.height(),
                )
                if (params.x != clampedRight || params.y != clampedTop) {
                    params.x = clampedRight
                    params.y = clampedTop
                    post {
                        if (isAttachedToWindow) {
                            runCatching { windowManager.updateViewLayout(this, params) }.let { }
                        }
                    }
                }
            }
        }

        private fun isInBottomLeftCorner(localX: Float, localY: Float): Boolean {
            if (!isCornerResizeEnabled()) return false
            val hitPx = (CORNER_RESIZE_HIT_DP * density * currentScale())
                .coerceAtLeast(CORNER_RESIZE_HIT_DP * density)
            return localX <= hitPx && localY >= (height - hitPx)
        }

        private fun captureDownState(ev: MotionEvent) {
            downRawX = ev.rawX
            downRawY = ev.rawY
            startRightInset = params.x
            startTopInset = params.y
            startWidthPx = width.coerceAtLeast(1)
            startHeightPx = height.coerceAtLeast(1)
            startScale = currentScale()
            pendingCornerResize = isInBottomLeftCorner(ev.x, ev.y)
            gestureMode = GestureMode.NONE
        }

        override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> captureDownState(ev)
                MotionEvent.ACTION_MOVE -> {
                    val distance = hypot((ev.rawX - downRawX).toDouble(), (ev.rawY - downRawY).toDouble())
                    if (distance > touchSlop) {
                        gestureMode = if (pendingCornerResize) {
                            GestureMode.RESIZE_CORNER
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
                    pendingCornerResize = false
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
                        gestureMode = if (pendingCornerResize) {
                            GestureMode.RESIZE_CORNER
                        } else {
                            GestureMode.MOVE
                        }
                    }
                    when (gestureMode) {
                        GestureMode.MOVE -> {
                            val bounds = windowManager.currentWindowMetrics.bounds
                            val (clampedRight, clampedTop) = clampRightDockedOverlayPosition(
                                rightInset = (startRightInset - dx).roundToInt(),
                                topInset = (startTopInset + dy).roundToInt(),
                                viewWidth = width.coerceAtLeast(1),
                                viewHeight = height.coerceAtLeast(1),
                                screenWidth = bounds.width(),
                                screenHeight = bounds.height(),
                            )
                            if (params.x != clampedRight || params.y != clampedTop) {
                                params.x = clampedRight
                                params.y = clampedTop
                                runCatching {
                                    windowManager.updateViewLayout(this, params)
                                }.let { }
                            }
                        }
                        GestureMode.RESIZE_CORNER -> {
                            val nextScale = computeDraggedHudScale(
                                startScale = startScale,
                                startWidthPx = startWidthPx,
                                startHeightPx = startHeightPx,
                                deltaX = dx,
                                deltaY = dy,
                                maxScale = maxScale,
                            )
                            onScalePreview?.invoke(nextScale)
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
                        GestureMode.RESIZE_CORNER -> onScaleCommitted?.invoke(currentScale())
                        GestureMode.NONE -> {
                            if (event.actionMasked == MotionEvent.ACTION_UP) {
                                performClick()
                            }
                        }
                    }
                    gestureMode = GestureMode.NONE
                    pendingCornerResize = false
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
    scale: Float,
    maxScale: Float,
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
    onExitResizeMode: () -> Unit,
    onStepScale: (Float) -> Unit,
    onResetScale: () -> Unit,
    onClose: () -> Unit,
) {
    val tokens = LocalHomeTokens.current
    val locale = LocalConfiguration.current.locales[0]
    val baseDensity = LocalDensity.current
    val scaledDensity = remember(baseDensity, scale) {
        Density(
            density = baseDensity.density * scale,
            fontScale = baseDensity.fontScale,
        )
    }

    CompositionLocalProvider(LocalDensity provides scaledDensity) {
        val shape = RoundedCornerShape(16.dp)
        val accent = tokens.accent
        val alertLevel = resolveCompactAlertLevel(doors, seatbeltAlert, parkingBrake, fuelLitres)

        Box(
            modifier = Modifier
                .clip(shape)
                .background(
                    Brush.linearGradient(
                        colors = listOf(Color(0xEB07101B), Color(0xF204080F)),
                    ),
                )
                .border(
                    width = if (resizeMode) 1.8.dp else 1.2.dp,
                    brush = if (resizeMode) {
                        Brush.linearGradient(
                            colors = listOf(
                                accent,
                                accent.copy(alpha = .75f),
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
            if (expanded) {
                ExpandedTelemetryContent(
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
                    scale = scale,
                    maxScale = maxScale,
                    resizeMode = resizeMode,
                    onCollapse = onToggleExpanded,
                    onToggleResizeMode = onToggleResizeMode,
                    onExitResizeMode = onExitResizeMode,
                    onStepScale = onStepScale,
                    onResetScale = onResetScale,
                    onClose = onClose,
                )
            } else {
                CompactTelemetryContent(
                    rpm = rpm,
                    gear = gear,
                    outsideTemp = outsideTemp,
                    alertLevel = alertLevel,
                    locale = locale,
                    scale = scale,
                    maxScale = maxScale,
                    resizeMode = resizeMode,
                    onExpand = onToggleExpanded,
                    onToggleResizeMode = onToggleResizeMode,
                    onExitResizeMode = onExitResizeMode,
                    onStepScale = onStepScale,
                    onResetScale = onResetScale,
                    onClose = onClose,
                )
            }

            if (expanded && resizeMode) {
                HudCornerResizeGrip(
                    color = accent,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = 1.5.dp, bottom = 1.5.dp)
                        .size(28.dp),
                )
            }
        }
    }
}

@Composable
private fun CompactTelemetryContent(
    rpm: Int,
    gear: String,
    outsideTemp: Double,
    alertLevel: CompactAlertLevel,
    locale: Locale,
    scale: Float,
    maxScale: Float,
    resizeMode: Boolean,
    onExpand: () -> Unit,
    onToggleResizeMode: () -> Unit,
    onExitResizeMode: () -> Unit,
    onStepScale: (Float) -> Unit,
    onResetScale: () -> Unit,
    onClose: () -> Unit,
) {
    val tokens = LocalHomeTokens.current
    val accent = tokens.accent
    val haptic = LocalHapticFeedback.current
    val currentOnToggleResizeMode by rememberUpdatedState(onToggleResizeMode)
    val tempText = formatOutsideTemperature(outsideTemp, locale)

    Column(
        modifier = Modifier
            .width(IntrinsicSize.Max)
            .padding(horizontal = 8.dp, vertical = 7.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.pointerInput(Unit) {
                detectTapGestures(
                    onLongPress = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        currentOnToggleResizeMode()
                    },
                )
            },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = .14f))
                    .border(1.dp, accent.copy(alpha = .55f), CircleShape)
                    .clickable(onClick = onExpand),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = stringResource(R.string.floating_hud_expand),
                    tint = Color.White,
                    modifier = Modifier.size(16.dp),
                )
                val alertDotColor = when (alertLevel) {
                    CompactAlertLevel.CRITICAL -> tokens.witnessAlert
                    CompactAlertLevel.WARNING -> fuelContentColor(FuelSegmentTone.YELLOW, tokens)
                    CompactAlertLevel.NONE -> null
                }
                if (alertDotColor != null) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(2.dp)
                            .size(5.5.dp)
                            .clip(CircleShape)
                            .background(alertDotColor),
                    )
                }
            }

            GearBadge(gear = gear, width = 25.dp, height = 27.dp, fontSize = 15.sp)

            Column(
                modifier = Modifier.width(IntrinsicSize.Max),
                verticalArrangement = Arrangement.spacedBy(3.5.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(
                        text = rpm.toString(),
                        color = Color.White,
                        fontSize = 15.sp,
                        lineHeight = 15.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = tokens.numberFamily,
                        style = TightTextStyle,
                        maxLines = 1,
                    )
                    Text(
                        text = "rpm",
                        color = Color.White.copy(alpha = .58f),
                        fontSize = 9.sp,
                        lineHeight = 9.5.sp,
                        fontWeight = FontWeight.Medium,
                        fontFamily = tokens.labelFamily,
                        style = TightTextStyle,
                        maxLines = 1,
                        modifier = Modifier.padding(bottom = 1.dp),
                    )
                    if (tempText != "—") {
                        Spacer(Modifier.width(3.dp))
                        Text(
                            text = tempText,
                            color = Color.White.copy(alpha = .82f),
                            fontSize = 10.5.sp,
                            lineHeight = 11.sp,
                            fontWeight = FontWeight.Medium,
                            fontFamily = tokens.labelFamily,
                            style = TightTextStyle,
                            maxLines = 1,
                            modifier = Modifier.padding(bottom = 1.dp),
                        )
                    }
                }

                RpmSegmentBar(
                    rpm = rpm,
                    segments = COMPACT_RPM_SEGMENTS,
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(min = 76.dp)
                        .height(3.dp),
                )
            }

            HudCloseButton(onClick = onClose)
        }

        if (resizeMode) {
            HudResizeControlsBar(
                scale = scale,
                maxScale = maxScale,
                onDecrease = { onStepScale(-FLOATING_HUD_SCALE_STEP) },
                onReset = onResetScale,
                onIncrease = { onStepScale(FLOATING_HUD_SCALE_STEP) },
                onDone = onExitResizeMode,
            )
        }
    }
}

@Composable
private fun ExpandedTelemetryContent(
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
    scale: Float,
    maxScale: Float,
    resizeMode: Boolean,
    onCollapse: () -> Unit,
    onToggleResizeMode: () -> Unit,
    onExitResizeMode: () -> Unit,
    onStepScale: (Float) -> Unit,
    onResetScale: () -> Unit,
    onClose: () -> Unit,
) {
    val tokens = LocalHomeTokens.current
    val accent = tokens.accent
    val haptic = LocalHapticFeedback.current
    val currentOnToggleResizeMode by rememberUpdatedState(onToggleResizeMode)
    val tempText = formatOutsideTemperature(outsideTemp, locale)
    val verticalGap = if (dense) 4.dp else 5.dp
    val gridGap = if (dense) 4.dp else 4.5.dp
    val horizontalPad = 9.dp
    val verticalPad = if (dense) 6.dp else 7.5.dp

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

    Column(
        modifier = Modifier
            .width(206.dp)
            .padding(horizontal = horizontalPad, vertical = verticalPad),
        verticalArrangement = Arrangement.spacedBy(verticalGap),
    ) {
        // Header (long-press toggles resize mode): Collapse · Gear + RPM + Temp · Close + RPM bar
        Column(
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
            verticalArrangement = Arrangement.spacedBy(verticalGap),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(23.dp)
                        .clip(CircleShape)
                        .background(accent.copy(alpha = .14f))
                        .border(1.dp, accent.copy(alpha = .55f), CircleShape)
                        .clickable(onClick = onCollapse),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowUp,
                        contentDescription = stringResource(R.string.floating_hud_collapse),
                        tint = Color.White,
                        modifier = Modifier.size(15.dp),
                    )
                }

                GearBadge(gear = gear, width = 25.dp, height = 27.dp, fontSize = 15.5.sp)

                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = rpm.toString(),
                        color = Color.White,
                        fontSize = 16.5.sp,
                        lineHeight = 16.5.sp,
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
                        modifier = Modifier.padding(bottom = 1.dp),
                    )
                }

                Spacer(Modifier.weight(1f))

                if (tempText != "—") {
                    Text(
                        text = tempText,
                        color = Color.White.copy(alpha = .84f),
                        fontSize = 10.5.sp,
                        lineHeight = 11.sp,
                        fontWeight = FontWeight.Medium,
                        fontFamily = tokens.labelFamily,
                        style = TightTextStyle,
                        maxLines = 1,
                    )
                }

                HudCloseButton(onClick = onClose, size = 23.dp)
            }

            // Full-width Audi RPM segmented bar
            RpmSegmentBar(
                rpm = rpm,
                segments = EXPANDED_RPM_SEGMENTS,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.5.dp),
            )
        }

        if (resizeMode) {
            HudResizeControlsBar(
                scale = scale,
                maxScale = maxScale,
                onDecrease = { onStepScale(-FLOATING_HUD_SCALE_STEP) },
                onReset = onResetScale,
                onIncrease = { onStepScale(FLOATING_HUD_SCALE_STEP) },
                onDone = onExitResizeMode,
            )
        }

        HudDivider()

        // 3x2 Trip & Vehicle telemetry grid (all 6 A5 Cockpit value blocks)
        Column(verticalArrangement = Arrangement.spacedBy(gridGap)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                HudMetricTile(
                    item = FooterBlockItem.CONSUMPTION,
                    value = consumptionReading?.value ?: "—",
                    warning = consumptionReading?.warning == true,
                    dense = dense,
                    modifier = Modifier.weight(1f),
                )
                HudMetricTile(
                    item = FooterBlockItem.RANGE,
                    value = rangeReading?.value ?: "—",
                    warning = rangeReading?.warning == true,
                    dense = dense,
                    modifier = Modifier.weight(1f),
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                HudMetricTile(
                    item = FooterBlockItem.TIME,
                    value = timeReading?.value ?: "—",
                    warning = timeReading?.warning == true,
                    dense = dense,
                    modifier = Modifier.weight(1f),
                )
                HudMetricTile(
                    item = FooterBlockItem.TRIP,
                    value = tripReading?.value ?: "—",
                    warning = tripReading?.warning == true,
                    dense = dense,
                    modifier = Modifier.weight(1f),
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                HudMetricTile(
                    item = FooterBlockItem.REFUEL_DISTANCE,
                    value = partialReading?.value ?: "—",
                    warning = partialReading?.warning == true,
                    dense = dense,
                    modifier = Modifier.weight(1f),
                )
                HudMetricTile(
                    item = FooterBlockItem.ODOMETER,
                    value = odometerReading?.value ?: "—",
                    warning = odometerReading?.warning == true,
                    dense = dense,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        // Fuel level segmented bar + litres
        HudFuelRow(fuelLitres = fuelLitres)

        HudDivider()

        // Vehicle witnesses (doors, seatbelt, parking brake, lights)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 3.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val scale = if (dense) 0.48f else 0.54f
            DoorStatusWitness(doors = doors, scale = scale)
            StatusWitness(active = seatbeltAlert, type = WitnessType.Seatbelt, scale = scale)
            StatusWitness(active = parkingBrake, type = WitnessType.Parking, scale = scale)
            LightsStatusWitness(
                lights = vehicleLights,
                fallbackActive = lightsActive,
                scale = scale,
            )
        }
    }
}

@Composable
private fun HudResizeControlsBar(
    scale: Float,
    maxScale: Float,
    onDecrease: () -> Unit,
    onReset: () -> Unit,
    onIncrease: () -> Unit,
    onDone: () -> Unit,
) {
    val tokens = LocalHomeTokens.current
    val accent = tokens.accent
    val canDecrease = scale > FLOATING_HUD_MIN_SCALE + 0.005f
    val canIncrease = scale < maxScale - 0.005f
    val percentText = "${(scale * 100f).roundToInt()}%"
    val smallerDesc = stringResource(R.string.floating_hud_resize_smaller)
    val resetDesc = stringResource(R.string.floating_hud_resize_reset)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(accent.copy(alpha = .11f))
            .border(1.dp, accent.copy(alpha = .40f), RoundedCornerShape(8.dp))
            .padding(horizontal = 5.dp, vertical = 3.5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Box(
            modifier = Modifier
                .size(21.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = if (canDecrease) .12f else .04f))
                .border(
                    width = 1.dp,
                    color = Color.White.copy(alpha = if (canDecrease) .30f else .10f),
                    shape = CircleShape,
                )
                .semantics { contentDescription = smallerDesc }
                .clickable(enabled = canDecrease, role = Role.Button, onClick = onDecrease),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .width(9.dp)
                    .height(1.8.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = if (canDecrease) .92f else .30f)),
            )
        }

        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(5.dp))
                .clickable(role = Role.Button, onClick = onReset)
                .semantics { contentDescription = resetDesc }
                .padding(horizontal = 5.dp, vertical = 2.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = percentText,
                color = Color.White,
                fontSize = 10.5.sp,
                lineHeight = 11.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = tokens.numberFamily,
                style = TightTextStyle,
                textAlign = TextAlign.Center,
                maxLines = 1,
            )
        }

        Box(
            modifier = Modifier
                .size(21.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = if (canIncrease) .12f else .04f))
                .border(
                    width = 1.dp,
                    color = Color.White.copy(alpha = if (canIncrease) .30f else .10f),
                    shape = CircleShape,
                )
                .clickable(enabled = canIncrease, role = Role.Button, onClick = onIncrease),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = stringResource(R.string.floating_hud_resize_larger),
                tint = Color.White.copy(alpha = if (canIncrease) .92f else .30f),
                modifier = Modifier.size(13.dp),
            )
        }

        Box(
            modifier = Modifier
                .size(21.dp)
                .clip(CircleShape)
                .background(accent.copy(alpha = .24f))
                .border(1.dp, accent.copy(alpha = .78f), CircleShape)
                .clickable(role = Role.Button, onClick = onDone),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = stringResource(R.string.floating_hud_resize_done),
                tint = Color.White,
                modifier = Modifier.size(13.dp),
            )
        }
    }
}

@Composable
private fun HudCornerResizeGrip(
    color: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val stroke = 2.6.dp.toPx()
        val inset = stroke * 0.5f
        val diameter = (size.minDimension - stroke).coerceAtLeast(1f)
        drawArc(
            color = color,
            startAngle = 90f,
            sweepAngle = 90f,
            useCenter = false,
            topLeft = Offset(inset, size.height - diameter - inset),
            size = Size(diameter, diameter),
            style = Stroke(width = stroke, cap = StrokeCap.Round),
        )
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
        verticalArrangement = Arrangement.spacedBy(2.dp),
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
private fun HudFuelRow(fuelLitres: Int) {
    val tokens = LocalHomeTokens.current
    val tone = fuelSegmentTone(fuelSegments(fuelLitres))
    val lit = (fuelFraction(fuelLitres) * HUD_FUEL_SEGMENTS)
        .roundToInt()
        .coerceIn(if (fuelLitres > 0) 1 else 0, HUD_FUEL_SEGMENTS)
    val contentColor = fuelContentColor(tone, tokens)

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        FuelPumpIcon(
            color = if (tone == FuelSegmentTone.NORMAL) tokens.accent else contentColor,
            modifier = Modifier.size(13.dp),
        )
        Canvas(
            modifier = Modifier
                .weight(1f)
                .height(4.dp),
        ) {
            val gap = 1.8.dp.toPx()
            val segW = (size.width - gap * (HUD_FUEL_SEGMENTS - 1)) / HUD_FUEL_SEGMENTS
            val radius = CornerRadius(1.dp.toPx())
            for (i in 0 until HUD_FUEL_SEGMENTS) {
                drawRoundRect(
                    color = fuelSegmentColor(i < lit, tone, tokens),
                    topLeft = Offset(i * (segW + gap), 0f),
                    size = Size(segW, size.height),
                    cornerRadius = radius,
                )
            }
        }
        Box(modifier = Modifier.widthIn(min = 20.dp), contentAlignment = Alignment.CenterEnd) {
            Text(
                text = fuelLitres.toString(),
                color = contentColor,
                fontSize = 13.sp,
                lineHeight = 13.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = tokens.numberFamily,
                style = TightTextStyle,
                maxLines = 1,
            )
        }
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
