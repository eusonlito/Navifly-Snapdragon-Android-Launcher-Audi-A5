package com.lito.a5launcher.ui.components

import android.content.Context
import android.content.Intent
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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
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
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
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
import com.lito.a5launcher.MainActivity
import com.lito.a5launcher.R
import com.lito.a5launcher.model.ParkingRadarState
import com.lito.a5launcher.model.VehicleClimateState
import com.lito.a5launcher.ui.home.HomeTheme
import com.lito.a5launcher.ui.home.LocalHomeTokens
import com.lito.a5launcher.ui.home.RPM_RED_ZONE_FRACTION
import com.lito.a5launcher.ui.home.RPM_SCALE_MAX
import com.lito.a5launcher.ui.home.TightTextStyle
import com.lito.a5launcher.ui.home.homeTokensFor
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
private const val FLOATING_HUD_X_KEY = "floating_navigation_hud_x"
private const val FLOATING_HUD_Y_KEY = "floating_navigation_hud_y"
private const val UNSET_POSITION = Int.MIN_VALUE
private const val HUD_RPM_SEGMENTS = 18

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

internal fun clampOverlayPosition(
    x: Int,
    y: Int,
    viewWidth: Int,
    viewHeight: Int,
    screenWidth: Int,
    screenHeight: Int,
    marginPx: Int = 8,
): Pair<Int, Int> {
    val maxX = (screenWidth - viewWidth - marginPx).coerceAtLeast(marginPx)
    val maxY = (screenHeight - viewHeight - marginPx).coerceAtLeast(marginPx)
    return x.coerceIn(marginPx, maxX) to y.coerceIn(marginPx, maxY)
}

internal fun defaultHudPosition(
    screenWidth: Int,
    hudWidthPx: Int,
    topMarginPx: Int,
    rightMarginPx: Int,
): Pair<Int, Int> {
    val x = (screenWidth - hudWidthPx - rightMarginPx).coerceAtLeast(rightMarginPx)
    return x to topMarginPx
}

/**
 * Manages a compact draggable Audi telemetry pill and floating Climate/Parking
 * overlays over external navigation apps (such as Waze) using Android's
 * standard `TYPE_APPLICATION_OVERLAY` window type.
 */
internal class FloatingCockpitOverlayController(
    private val context: Context,
    private val launcherVisibleFlow: StateFlow<Boolean>,
    private val hudEnabledFlow: StateFlow<Boolean>,
    private val permissionRefreshFlow: StateFlow<Long>,
    private val speedFlow: StateFlow<Int>,
    private val rpmFlow: StateFlow<Int>,
    private val gearFlow: StateFlow<String>,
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

    private val climateModalVisible = MutableStateFlow(false)
    private val parkingModalDismissed = MutableStateFlow(false)
    private var lastClimateSequenceSeen = 0L
    private var climateAutoHideJob: Job? = null

    fun start() {
        lastClimateSequenceSeen = climateFlow.value.interactionSequence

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
                    attachHudPillIfNeeded()
                } else {
                    climateAutoHideJob?.cancel()
                    climateModalVisible.value = false
                    parkingModalDismissed.value = false
                    detachModalWindow()
                    detachHudPill()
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
        detachHudPill()
        mainScope.cancel()
    }

    private fun attachHudPillIfNeeded() {
        if (hudWindow != null || !Settings.canDrawOverlays(context)) return
        val metrics = windowManager.currentWindowMetrics.bounds
        val density = context.resources.displayMetrics.density
        val estimatedWidthPx = (232f * density).roundToInt()
        val topMarginPx = (38f * density).roundToInt()
        val rightMarginPx = (18f * density).roundToInt()

        val savedX = prefs.getInt(FLOATING_HUD_X_KEY, UNSET_POSITION)
        val savedY = prefs.getInt(FLOATING_HUD_Y_KEY, UNSET_POSITION)
        val (initialX, initialY) = if (savedX != UNSET_POSITION && savedY != UNSET_POSITION) {
            clampOverlayPosition(
                x = savedX,
                y = savedY,
                viewWidth = estimatedWidthPx,
                viewHeight = (74f * density).roundToInt(),
                screenWidth = metrics.width(),
                screenHeight = metrics.height(),
            )
        } else {
            defaultHudPosition(
                screenWidth = metrics.width(),
                hudWidthPx = estimatedWidthPx,
                topMarginPx = topMarginPx,
                rightMarginPx = rightMarginPx,
            )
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
            gravity = Gravity.TOP or Gravity.START
            x = initialX
            y = initialY
        }

        var dragOffsetX = initialX.toFloat()
        var dragOffsetY = initialY.toFloat()

        val attached = createOverlayWindow(params) {
            val tokens = homeTokensFor(HomeTheme.MAP, dark = true)
            CompositionLocalProvider(LocalHomeTokens provides tokens) {
                val speed by speedFlow.collectAsState()
                val rpm by rpmFlow.collectAsState()
                val gear by gearFlow.collectAsState()
                FloatingNavigationHudPill(
                    speed = speed,
                    rpm = rpm,
                    gear = gear,
                    onReturnHome = ::returnToLauncher,
                    onDrag = { dx, dy ->
                        val window = hudWindow ?: return@FloatingNavigationHudPill
                        val bounds = windowManager.currentWindowMetrics.bounds
                        dragOffsetX += dx
                        dragOffsetY += dy
                        val (clampedX, clampedY) = clampOverlayPosition(
                            x = dragOffsetX.roundToInt(),
                            y = dragOffsetY.roundToInt(),
                            viewWidth = window.view.width.coerceAtLeast(estimatedWidthPx),
                            viewHeight = window.view.height.coerceAtLeast(1),
                            screenWidth = bounds.width(),
                            screenHeight = bounds.height(),
                        )
                        dragOffsetX = clampedX.toFloat()
                        dragOffsetY = clampedY.toFloat()
                        if (window.params.x != clampedX || window.params.y != clampedY) {
                            window.params.x = clampedX
                            window.params.y = clampedY
                            runCatching {
                                windowManager.updateViewLayout(window.view, window.params)
                            }.let { }
                        }
                    },
                    onDragEnd = {
                        val window = hudWindow ?: return@FloatingNavigationHudPill
                        prefs.edit {
                            putInt(FLOATING_HUD_X_KEY, window.params.x)
                            putInt(FLOATING_HUD_Y_KEY, window.params.y)
                        }
                    },
                )
            }
        }
        hudWindow = attached
    }

    private fun detachHudPill() {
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

    private fun returnToLauncher() {
        try {
            val intent = Intent(context, MainActivity::class.java).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP or
                        Intent.FLAG_ACTIVITY_REORDER_TO_FRONT,
                )
            }
            context.startActivity(intent)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to return to A5 Cockpit: ${e.message}")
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
private fun FloatingNavigationHudPill(
    speed: Int,
    rpm: Int,
    gear: String,
    onReturnHome: () -> Unit,
    onDrag: (dx: Float, dy: Float) -> Unit,
    onDragEnd: () -> Unit,
) {
    val tokens = LocalHomeTokens.current
    val shape = RoundedCornerShape(18.dp)
    val accent = tokens.accent
    val gearBorderColor = if (gear == "R") tokens.redZone else accent
    val rpmFraction = (rpm.toFloat() / RPM_SCALE_MAX.toFloat()).coerceIn(0f, 1f)
    val redFrom = (HUD_RPM_SEGMENTS * RPM_RED_ZONE_FRACTION).roundToInt()

    Row(
        modifier = Modifier
            .clip(shape)
            .background(
                Brush.linearGradient(
                    colors = listOf(Color(0xEE071019), Color(0xF004070D)),
                ),
            )
            .border(
                width = 1.2.dp,
                brush = Brush.linearGradient(
                    colors = listOf(
                        accent.copy(alpha = .68f),
                        Color.White.copy(alpha = .16f),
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
            }
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = speed.toString(),
                        color = Color.White,
                        fontSize = 34.sp,
                        lineHeight = 34.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = tokens.numberFamily,
                        style = TightTextStyle,
                        maxLines = 1,
                    )
                    Text(
                        text = "km/h",
                        color = Color.White.copy(alpha = .62f),
                        fontSize = 11.sp,
                        lineHeight = 12.sp,
                        fontWeight = FontWeight.Medium,
                        fontFamily = tokens.labelFamily,
                        style = TightTextStyle,
                        maxLines = 1,
                        modifier = Modifier.padding(bottom = 3.dp),
                    )
                }

                Box(
                    modifier = Modifier
                        .size(width = 32.dp, height = 34.dp)
                        .border(1.5.dp, gearBorderColor, RoundedCornerShape(6.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = gear,
                        color = Color.White,
                        fontSize = 19.sp,
                        lineHeight = 19.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = tokens.numberFamily,
                        style = TightTextStyle,
                        maxLines = 1,
                    )
                }
            }

            // Compact RPM segment bar matching the cockpit aesthetic
            Canvas(
                modifier = Modifier
                    .width(136.dp)
                    .height(4.dp),
            ) {
                val gap = 2.dp.toPx()
                val segW = (size.width - gap * (HUD_RPM_SEGMENTS - 1)) / HUD_RPM_SEGMENTS
                val litCount = (rpmFraction * HUD_RPM_SEGMENTS).roundToInt().coerceIn(0, HUD_RPM_SEGMENTS)
                val radius = CornerRadius(1.dp.toPx())
                for (i in 0 until HUD_RPM_SEGMENTS) {
                    val active = i < litCount
                    val color = when {
                        i >= redFrom -> tokens.redZone.copy(alpha = if (active) 1f else .32f)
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

        Box(
            modifier = Modifier
                .width(1.dp)
                .height(44.dp)
                .background(Color.White.copy(alpha = .14f)),
        )

        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(CircleShape)
                .background(accent.copy(alpha = .14f))
                .border(1.2.dp, accent.copy(alpha = .68f), CircleShape)
                .clickable(onClick = onReturnHome),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Default.Home,
                contentDescription = stringResource(R.string.floating_hud_return_home),
                tint = Color.White,
                modifier = Modifier.size(21.dp),
            )
        }
    }
}
