package com.lito.a5launcher.ui.components

import android.content.Context
import android.content.SharedPreferences
import android.graphics.PixelFormat
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.OnBackPressedDispatcherOwner
import androidx.activity.setViewTreeOnBackPressedDispatcherOwner
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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
private const val UNSET_POSITION = Int.MIN_VALUE
private const val COMPACT_RPM_SEGMENTS = 14
private const val EXPANDED_RPM_SEGMENTS = 20
private const val HUD_FUEL_SEGMENTS = 12
private const val DEFAULT_TOP_MARGIN_DP = 54f
private const val DEFAULT_RIGHT_MARGIN_DP = 14f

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
 * Manages a right-docked expandable/compactable Audi telemetry HUD and floating
 * Climate/Parking overlays over external navigation apps (such as Waze) using
 * Android's standard `TYPE_APPLICATION_OVERLAY` window type.
 *
 * Designed around Waze + Navifly's permanent system top bar: omits redundant
 * Home and speed readouts and stays in the unused right-hand corridor below the
 * status bar and above Waze's bottom ETA bar and report button.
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
    private val climateModalVisible = MutableStateFlow(false)
    private val parkingModalDismissed = MutableStateFlow(false)
    private var lastClimateSequenceSeen = 0L
    private var climateAutoHideJob: Job? = null

    fun start() {
        lastClimateSequenceSeen = climateFlow.value.interactionSequence
        hudExpandedFlow.value = prefs.getBoolean(FLOATING_HUD_EXPANDED_KEY, true)

        mainScope.launch {
            combine(
                launcherVisibleFlow,
                hudEnabledFlow,
                permissionRefreshFlow,
            ) { launcherVisible, enabled, _ ->
                shouldShowFloatingHud(
                    launcherVisible = launcherVisible,
                    enabled = enabled,
                    canDrawOverlays = Settings.canDrawOverlays(context),
                )
            }.collect { active ->
                hudActive = active
                if (active) {
                    attachHudDockIfNeeded()
                } else {
                    climateAutoHideJob?.cancel()
                    climateModalVisible.value = false
                    parkingModalDismissed.value = false
                    detachModalWindow()
                    detachHudDock()
                }
                syncModalWindow()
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

    private fun attachHudDockIfNeeded() {
        if (hudWindow != null || !Settings.canDrawOverlays(context)) return
        val bounds = windowManager.currentWindowMetrics.bounds
        val density = context.resources.displayMetrics.density
        val defaultRightInsetPx = (DEFAULT_RIGHT_MARGIN_DP * density).roundToInt()
        val defaultTopInsetPx = (DEFAULT_TOP_MARGIN_DP * density).roundToInt()
        val estimatedWidthPx = (252f * density).roundToInt()
        val estimatedHeightPx = (232f * density).roundToInt()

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
            // expanding or compacting the HUD along the right corridor.
            gravity = Gravity.TOP or Gravity.END
            x = initialRightInset
            y = initialTopInset
        }

        var dragRightInset = initialRightInset.toFloat()
        var dragTopInset = initialTopInset.toFloat()

        val denseVertical = (bounds.height() / density) < 400f
        val attached = createOverlayWindow(params) {
            val tokens = homeTokensFor(HomeTheme.MAP, dark = true)
            CompositionLocalProvider(LocalHomeTokens provides tokens) {
                val expanded by hudExpandedFlow.collectAsState()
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
                        // Re-clamp vertical position after expanding so the card
                        // never spills off the bottom edge on low-height screens.
                        hudWindow?.let { window ->
                            val currentBounds = windowManager.currentWindowMetrics.bounds
                            val (clampedRight, clampedTop) = clampRightDockedOverlayPosition(
                                rightInset = window.params.x,
                                topInset = window.params.y,
                                viewWidth = window.view.width.coerceAtLeast(1),
                                viewHeight = window.view.height.coerceAtLeast(1),
                                screenWidth = currentBounds.width(),
                                screenHeight = currentBounds.height(),
                            )
                            if (window.params.x != clampedRight || window.params.y != clampedTop) {
                                window.params.x = clampedRight
                                window.params.y = clampedTop
                                dragRightInset = clampedRight.toFloat()
                                dragTopInset = clampedTop.toFloat()
                                runCatching {
                                    windowManager.updateViewLayout(window.view, window.params)
                                }.let { }
                            }
                        }
                    },
                    onDrag = { dx, dy ->
                        val window = hudWindow ?: return@FloatingRightTelemetryDock
                        val currentBounds = windowManager.currentWindowMetrics.bounds
                        dragRightInset -= dx
                        dragTopInset += dy
                        val (clampedRight, clampedTop) = clampRightDockedOverlayPosition(
                            rightInset = dragRightInset.roundToInt(),
                            topInset = dragTopInset.roundToInt(),
                            viewWidth = window.view.width.coerceAtLeast(1),
                            viewHeight = window.view.height.coerceAtLeast(1),
                            screenWidth = currentBounds.width(),
                            screenHeight = currentBounds.height(),
                        )
                        dragRightInset = clampedRight.toFloat()
                        dragTopInset = clampedTop.toFloat()
                        if (window.params.x != clampedRight || window.params.y != clampedTop) {
                            window.params.x = clampedRight
                            window.params.y = clampedTop
                            runCatching {
                                windowManager.updateViewLayout(window.view, window.params)
                            }.let { }
                        }
                    },
                    onDragEnd = {
                        val window = hudWindow ?: return@FloatingRightTelemetryDock
                        prefs.edit {
                            putInt(FLOATING_HUD_RIGHT_INSET_KEY, window.params.x)
                            putInt(FLOATING_HUD_TOP_INSET_KEY, window.params.y)
                        }
                    },
                )
            }
        }
        hudWindow = attached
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
        hudWindow?.view?.visibility =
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

        modalWindow = createOverlayWindow(params) {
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
        hudWindow?.view?.visibility = View.VISIBLE
    }

    private fun createOverlayWindow(
        params: WindowManager.LayoutParams,
        content: @Composable () -> Unit,
    ): AttachedOverlayWindow? {
        val lifecycleOwner = OverlayLifecycleOwner()
        val view = ComposeView(context).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            setViewTreeLifecycleOwner(lifecycleOwner)
            setViewTreeSavedStateRegistryOwner(lifecycleOwner)
            setViewTreeViewModelStoreOwner(lifecycleOwner)
            setViewTreeOnBackPressedDispatcherOwner(lifecycleOwner)
            setContent(content)
        }
        return try {
            lifecycleOwner.onCreate()
            windowManager.addView(view, params)
            lifecycleOwner.onResume()
            AttachedOverlayWindow(view, params, lifecycleOwner)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to attach floating cockpit overlay: ${e.message}")
            lifecycleOwner.onDestroy()
            null
        }
    }

    private class AttachedOverlayWindow(
        val view: ComposeView,
        val params: WindowManager.LayoutParams,
        val lifecycleOwner: OverlayLifecycleOwner,
    ) {
        fun detach(windowManager: WindowManager) {
            try {
                windowManager.removeViewImmediate(view)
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
    onDrag: (dx: Float, dy: Float) -> Unit,
    onDragEnd: () -> Unit,
) {
    val tokens = LocalHomeTokens.current
    val locale = LocalConfiguration.current.locales[0]
    val shape = RoundedCornerShape(18.dp)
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
                width = 1.2.dp,
                brush = Brush.linearGradient(
                    colors = listOf(
                        accent.copy(alpha = .72f),
                        Color.White.copy(alpha = .15f),
                        accent.copy(alpha = .45f),
                    ),
                ),
                shape = shape,
            )
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragEnd = onDragEnd,
                    onDragCancel = onDragEnd,
                ) { change, dragAmount ->
                    change.consume()
                    onDrag(dragAmount.x, dragAmount.y)
                }
            },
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
                onCollapse = onToggleExpanded,
            )
        } else {
            CompactTelemetryContent(
                rpm = rpm,
                gear = gear,
                outsideTemp = outsideTemp,
                alertLevel = alertLevel,
                locale = locale,
                onExpand = onToggleExpanded,
            )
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
    onExpand: () -> Unit,
) {
    val tokens = LocalHomeTokens.current
    val accent = tokens.accent
    val tempText = formatOutsideTemperature(outsideTemp, locale)

    Row(
        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        GearBadge(gear = gear, width = 28.dp, height = 30.dp, fontSize = 17.sp)

        Column(
            modifier = Modifier.width(IntrinsicSize.Max),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = rpm.toString(),
                    color = Color.White,
                    fontSize = 16.sp,
                    lineHeight = 16.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = tokens.numberFamily,
                    style = TightTextStyle,
                    maxLines = 1,
                )
                Text(
                    text = "rpm",
                    color = Color.White.copy(alpha = .58f),
                    fontSize = 9.5.sp,
                    lineHeight = 10.sp,
                    fontWeight = FontWeight.Medium,
                    fontFamily = tokens.labelFamily,
                    style = TightTextStyle,
                    maxLines = 1,
                    modifier = Modifier.padding(bottom = 1.dp),
                )
                if (tempText != "—") {
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = tempText,
                        color = Color.White.copy(alpha = .82f),
                        fontSize = 11.5.sp,
                        lineHeight = 12.sp,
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
                    .widthIn(min = 96.dp)
                    .height(3.5.dp),
            )
        }

        Box(
            modifier = Modifier
                .size(28.dp)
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
                modifier = Modifier.size(18.dp),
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
                        .padding(3.dp)
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(alertDotColor),
                )
            }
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
    onCollapse: () -> Unit,
) {
    val tokens = LocalHomeTokens.current
    val accent = tokens.accent
    val tempText = formatOutsideTemperature(outsideTemp, locale)
    val verticalGap = if (dense) 4.dp else 5.5.dp
    val gridGap = if (dense) 4.dp else 5.dp
    val horizontalPad = 11.dp
    val verticalPad = if (dense) 6.dp else 8.dp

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
            .width(252.dp)
            .padding(horizontal = horizontalPad, vertical = verticalPad),
        verticalArrangement = Arrangement.spacedBy(verticalGap),
    ) {
        // Header: Gear + RPM + Outside temp + Collapse toggle
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            GearBadge(gear = gear, width = 28.dp, height = 29.dp, fontSize = 17.sp)

            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = rpm.toString(),
                    color = Color.White,
                    fontSize = 19.sp,
                    lineHeight = 19.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = tokens.numberFamily,
                    style = TightTextStyle,
                    maxLines = 1,
                )
                Text(
                    text = "rpm",
                    color = Color.White.copy(alpha = .58f),
                    fontSize = 9.5.sp,
                    lineHeight = 10.sp,
                    fontWeight = FontWeight.Medium,
                    fontFamily = tokens.labelFamily,
                    style = TightTextStyle,
                    maxLines = 1,
                    modifier = Modifier.padding(bottom = 1.5.dp),
                )
            }

            Spacer(Modifier.weight(1f))

            if (tempText != "—") {
                Text(
                    text = tempText,
                    color = Color.White.copy(alpha = .85f),
                    fontSize = 12.sp,
                    lineHeight = 12.sp,
                    fontWeight = FontWeight.Medium,
                    fontFamily = tokens.labelFamily,
                    style = TightTextStyle,
                    maxLines = 1,
                )
            }

            Box(
                modifier = Modifier
                    .size(26.dp)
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
                    modifier = Modifier.size(17.dp),
                )
            }
        }

        // Full-width Audi RPM segmented bar
        RpmSegmentBar(
            rpm = rpm,
            segments = EXPANDED_RPM_SEGMENTS,
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp),
        )

        HudDivider()

        // 3x2 Trip & Vehicle telemetry grid (all 6 A5 Cockpit value blocks)
        Column(verticalArrangement = Arrangement.spacedBy(gridGap)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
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
                horizontalArrangement = Arrangement.spacedBy(6.dp),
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
                horizontalArrangement = Arrangement.spacedBy(6.dp),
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
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val scale = if (dense) 0.50f else 0.56f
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
            .border(1.5.dp, borderColor, RoundedCornerShape(6.dp)),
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
        val gap = 2.dp.toPx()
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
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(7.dp))
            .background(Color.White.copy(alpha = .045f))
            .padding(horizontal = 6.dp, vertical = if (dense) 3.dp else 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        BlockIcon(item, tokens.accent, Modifier.size(11.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                text = label,
                color = Color.White.copy(alpha = .56f),
                fontSize = 7.5.sp,
                lineHeight = 8.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = tokens.labelFamily,
                style = TightTextStyle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = value,
                color = if (warning) tokens.warning else Color.White,
                fontSize = if (dense) 12.5.sp else 13.5.sp,
                lineHeight = if (dense) 13.sp else 14.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = tokens.numberFamily,
                style = TightTextStyle,
                maxLines = 1,
            )
        }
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
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        FuelPumpIcon(
            color = if (tone == FuelSegmentTone.NORMAL) tokens.accent else contentColor,
            modifier = Modifier.size(14.dp),
        )
        Canvas(
            modifier = Modifier
                .weight(1f)
                .height(4.5.dp),
        ) {
            val gap = 2.dp.toPx()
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
        Box(modifier = Modifier.widthIn(min = 24.dp), contentAlignment = Alignment.CenterEnd) {
            Text(
                text = fuelLitres.toString(),
                color = contentColor,
                fontSize = 14.sp,
                lineHeight = 14.sp,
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
