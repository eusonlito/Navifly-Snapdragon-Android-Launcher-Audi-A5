package com.lito.a5launcher

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.Window
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
import com.lito.a5launcher.ui.components.DashboardScreen
import com.lito.a5launcher.ui.theme.A5LauncherTheme
import java.util.UUID
import kotlinx.coroutines.launch

/**
 * Dedicated non-HOME Activity (`ACTIVITY_TYPE_STANDARD`) with its own task affinity so
 * A5 Cockpit always appears in Android Recents and the split-screen app picker.
 *
 * Android 14 hides `CATEGORY_HOME` tasks from Recents and blocks them from split-screen.
 * Hosting the mapless split-screen cockpit in this Activity also avoids mounting a second
 * MapLibre surface when paired alongside navigation apps such as Waze.
 */
class SplitCockpitActivity : ComponentActivity() {
    companion object {
        private const val EXTRA_OPEN_RECENTS = "com.lito.a5launcher.extra.OPEN_RECENTS"
        private const val EXTRA_AUTO_SPLIT_TARGET_PACKAGE =
            "com.lito.a5launcher.extra.AUTO_SPLIT_TARGET_PACKAGE"
        private const val EXTRA_AUTO_SPLIT_TARGET_LABEL =
            "com.lito.a5launcher.extra.AUTO_SPLIT_TARGET_LABEL"
        private const val EXTRA_ALLOW_FALLBACK_PRELAUNCH =
            "com.lito.a5launcher.extra.ALLOW_FALLBACK_PRELAUNCH"
        private const val EXTRA_NO_ANIMATION =
            "com.lito.a5launcher.extra.NO_ANIMATION"
        private const val AUTOMATION_START_DELAY_MS = 240L

        fun createIntent(
            context: Context,
            openRecents: Boolean = false,
            autoSplitTargetPackage: String? = null,
            autoSplitTargetLabel: String? = null,
            allowFallbackPrelaunch: Boolean = true,
            noAnimation: Boolean = false,
        ): Intent = Intent(context, SplitCockpitActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val suppressAnim = noAnimation || !autoSplitTargetLabel.isNullOrBlank()
            if (suppressAnim) {
                addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION)
                putExtra(EXTRA_NO_ANIMATION, true)
            }
            if (openRecents) {
                putExtra(EXTRA_OPEN_RECENTS, true)
            }
            if (!autoSplitTargetPackage.isNullOrBlank()) {
                putExtra(EXTRA_AUTO_SPLIT_TARGET_PACKAGE, autoSplitTargetPackage)
            }
            if (!autoSplitTargetLabel.isNullOrBlank()) {
                putExtra(EXTRA_AUTO_SPLIT_TARGET_LABEL, autoSplitTargetLabel)
            }
            putExtra(EXTRA_ALLOW_FALLBACK_PRELAUNCH, allowFallbackPrelaunch)
        }
    }

    private val viewModel: LauncherViewModel by viewModels()
    private val activityId = "S-${UUID.randomUUID().toString().take(8)}"
    private val mainHandler = Handler(Looper.getMainLooper())
    private var pendingActionRunnable: Runnable? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (
            intent?.getBooleanExtra(EXTRA_NO_ANIMATION, false) == true ||
            !intent?.getStringExtra(EXTRA_AUTO_SPLIT_TARGET_LABEL).isNullOrBlank()
        ) {
            overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, 0, 0)
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        installMmiKeyObserver()
        AppLanguageManager.initialize(this)
        setContent {
            A5LauncherTheme {
                DashboardScreen(
                    viewModel = viewModel,
                    inMultiWindowMode = true,
                    onExitSplitScreen = ::exitSplitScreen,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        setupImmersiveFullscreen()
        handleSplitAutomationIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleSplitAutomationIntent(intent)
    }

    override fun onStart() {
        super.onStart()
        TelemetryService.setLauncherVisible(activityId, true, splitCockpit = true)
    }

    override fun onResume() {
        super.onResume()
        TelemetryService.refreshOverlayPermission()
    }

    override fun onStop() {
        TelemetryService.setLauncherVisible(activityId, false, splitCockpit = true)
        super.onStop()
    }

    override fun onDestroy() {
        cancelPendingAction()
        super.onDestroy()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            setupImmersiveFullscreen()
        }
    }

    private fun exitSplitScreen() {
        cancelPendingAction()
        val appContext = applicationContext
        lifecycleScope.launch {
            runCatching { RootSplitScreenController.exitNativeSplitScreen(appContext) }.let { }
            finishAndRemoveTask()
            val homeIntent = Intent(appContext, MainActivity::class.java).apply {
                action = Intent.ACTION_MAIN
                addCategory(Intent.CATEGORY_HOME)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            try {
                appContext.startActivity(homeIntent)
            } catch (_: Exception) {
                RecentAppsAccessibilityService.goHome()
            }
        }
    }

    private fun handleSplitAutomationIntent(intent: Intent?) {
        if (intent == null) return
        val targetPackage = intent.getStringExtra(EXTRA_AUTO_SPLIT_TARGET_PACKAGE)
        val targetLabel = intent.getStringExtra(EXTRA_AUTO_SPLIT_TARGET_LABEL)
        val allowFallbackPrelaunch = intent.getBooleanExtra(EXTRA_ALLOW_FALLBACK_PRELAUNCH, true)
        val openRecents = intent.getBooleanExtra(EXTRA_OPEN_RECENTS, false)
        intent.removeExtra(EXTRA_AUTO_SPLIT_TARGET_PACKAGE)
        intent.removeExtra(EXTRA_AUTO_SPLIT_TARGET_LABEL)
        intent.removeExtra(EXTRA_ALLOW_FALLBACK_PRELAUNCH)
        intent.removeExtra(EXTRA_OPEN_RECENTS)
        if (isInMultiWindowMode) {
            if (!targetLabel.isNullOrBlank() || openRecents) {
                SplitTransitionCurtainOverlay.dismiss(fadeOut = true)
            }
            return
        }

        cancelPendingAction()
        if (!targetLabel.isNullOrBlank()) {
            val cockpitLabel = getString(R.string.split_cockpit_name)
            val task = Runnable {
                pendingActionRunnable = null
                if (!isFinishing && !isDestroyed && !isInMultiWindowMode) {
                    if (
                        !RecentAppsAccessibilityService.startSplitScreenAutomation(
                            cockpitLabel = cockpitLabel,
                            targetPackage = targetPackage,
                            targetLabel = targetLabel,
                            allowFallbackPrelaunch = allowFallbackPrelaunch,
                        )
                    ) {
                        SplitTransitionCurtainOverlay.dismiss(fadeOut = false)
                        viewModel.openRecentApps()
                    }
                } else {
                    SplitTransitionCurtainOverlay.dismiss(fadeOut = true)
                }
            }
            pendingActionRunnable = task
            mainHandler.postDelayed(task, AUTOMATION_START_DELAY_MS)
        } else if (openRecents) {
            SplitTransitionCurtainOverlay.dismiss(fadeOut = false)
            val task = Runnable {
                pendingActionRunnable = null
                if (!isFinishing && !isDestroyed && !isInMultiWindowMode) {
                    viewModel.openRecentApps()
                }
            }
            pendingActionRunnable = task
            mainHandler.postDelayed(task, AUTOMATION_START_DELAY_MS)
        }
    }

    private fun cancelPendingAction() {
        pendingActionRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingActionRunnable = null
    }

    private fun installMmiKeyObserver() {
        val delegate = window.callback ?: return
        window.callback = object : Window.Callback by delegate {
            override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                if (
                    event.action == KeyEvent.ACTION_DOWN &&
                    EventCenterContracts.isTraceableHardwareKey(event.keyCode)
                ) {
                    viewModel.recordMmiKeyEvent(
                        keyCode = event.keyCode,
                        keyName = KeyEvent.keyCodeToString(event.keyCode),
                        repeatCount = event.repeatCount,
                    )
                }
                return delegate.dispatchKeyEvent(event)
            }
        }
    }

    private fun setupImmersiveFullscreen() {
        val decorView = window.peekDecorView()
        if (decorView != null) {
            WindowCompat.setDecorFitsSystemWindows(window, false)
            window.insetsController?.let { controller ->
                controller.hide(WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars())
                controller.systemBarsBehavior =
                    WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        }
    }
}
