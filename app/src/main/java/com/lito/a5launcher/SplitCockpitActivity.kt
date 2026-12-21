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
import com.lito.a5launcher.ui.components.DashboardScreen
import com.lito.a5launcher.ui.theme.A5LauncherTheme
import java.util.UUID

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
        private const val OPEN_RECENTS_DELAY_MS = 250L

        fun createIntent(
            context: Context,
            openRecents: Boolean = false,
        ): Intent = Intent(context, SplitCockpitActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (openRecents) {
                putExtra(EXTRA_OPEN_RECENTS, true)
            }
        }
    }

    private val viewModel: LauncherViewModel by viewModels()
    private val activityId = "S-${UUID.randomUUID().toString().take(8)}"
    private val mainHandler = Handler(Looper.getMainLooper())
    private var openRecentsRunnable: Runnable? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        installMmiKeyObserver()
        AppLanguageManager.initialize(this)
        setContent {
            A5LauncherTheme {
                DashboardScreen(
                    viewModel = viewModel,
                    inMultiWindowMode = true,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        setupImmersiveFullscreen()
        handleSplitRecentsExtra(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleSplitRecentsExtra(intent)
    }

    override fun onStart() {
        super.onStart()
        TelemetryService.setLauncherVisible(activityId, true)
    }

    override fun onResume() {
        super.onResume()
        TelemetryService.refreshOverlayPermission()
    }

    override fun onStop() {
        TelemetryService.setLauncherVisible(activityId, false)
        super.onStop()
    }

    override fun onDestroy() {
        cancelPendingRecentsOpen()
        super.onDestroy()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            setupImmersiveFullscreen()
        }
    }

    private fun handleSplitRecentsExtra(intent: Intent?) {
        if (intent?.getBooleanExtra(EXTRA_OPEN_RECENTS, false) != true) return
        intent.removeExtra(EXTRA_OPEN_RECENTS)
        if (isInMultiWindowMode) return
        cancelPendingRecentsOpen()
        val task = Runnable {
            openRecentsRunnable = null
            if (!isFinishing && !isDestroyed && !isInMultiWindowMode) {
                viewModel.openRecentApps()
            }
        }
        openRecentsRunnable = task
        mainHandler.postDelayed(task, OPEN_RECENTS_DELAY_MS)
    }

    private fun cancelPendingRecentsOpen() {
        openRecentsRunnable?.let { mainHandler.removeCallbacks(it) }
        openRecentsRunnable = null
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
