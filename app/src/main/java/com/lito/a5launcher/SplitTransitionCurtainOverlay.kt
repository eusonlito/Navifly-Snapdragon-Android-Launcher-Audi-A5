package com.lito.a5launcher

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView

import java.lang.ref.WeakReference

/**
 * Non-interactive dark transition curtain displayed while Android pairs A5 Cockpit and the
 * chosen navigation/media app into split-screen via Recents.
 *
 * Because the window uses `FLAG_NOT_FOCUSABLE | FLAG_NOT_TOUCHABLE` and hides itself from
 * Accessibility (`IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS`), both Accessibility
 * node actions and divider drag gestures pass through unimpeded underneath.
 */
internal object SplitTransitionCurtainOverlay {
    private const val TAG = "SplitCurtain"
    private const val MAX_VISIBLE_DURATION_MS = 5_500L
    private const val FADE_OUT_DURATION_MS = 220L

    private const val COLOR_BACKDROP = 0xFF060A11.toInt()
    private const val COLOR_CARD_BG = 0xFF0E1624.toInt()
    private const val COLOR_CARD_BORDER = 0xFF263850.toInt()
    private const val COLOR_ACCENT = 0xFF00D4FF.toInt()
    private const val COLOR_TITLE = 0xFFF1F5F9.toInt()
    private const val COLOR_SUBTITLE = 0xFF94A3B8.toInt()

    private class ActiveCurtain(
        val windowManager: WindowManager,
        val root: FrameLayout,
        val titleView: TextView,
        val subtitleView: TextView,
        var dismissing: Boolean = false,
    )

    private val mainHandler = Handler(Looper.getMainLooper())
    private var activeCurtainRef: WeakReference<ActiveCurtain>? = null
    private var failsafeRunnable: Runnable? = null

    fun show(
        context: Context,
        title: String,
        subtitle: String,
    ) {
        val appContext = context.applicationContext
        runOnMain {
            if (!Settings.canDrawOverlays(appContext)) return@runOnMain
            val wm = appContext.getSystemService(WindowManager::class.java) ?: return@runOnMain
            cancelFailsafe()

            val existing = activeCurtainRef?.get()
            if (existing != null && existing.root.isAttachedToWindow) {
                existing.dismissing = false
                existing.root.animate().cancel()
                existing.root.alpha = 1f
                existing.titleView.text = title
                existing.subtitleView.text = subtitle
                scheduleFailsafe()
                return@runOnMain
            }

            val active = buildCurtain(appContext, wm, title, subtitle)
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT,
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }

            try {
                // Keep ActiveCurtain reachable while root is attached to WindowManager.
                active.root.tag = active
                wm.addView(active.root, params)
                activeCurtainRef = WeakReference(active)
                scheduleFailsafe()
            } catch (e: Exception) {
                Log.w(TAG, "Unable to show split transition curtain: ${e.message}")
                active.root.tag = null
                activeCurtainRef = null
            }
        }
    }

    fun dismiss(fadeOut: Boolean = true) {
        runOnMain {
            cancelFailsafe()
            val active = activeCurtainRef?.get() ?: run {
                activeCurtainRef = null
                return@runOnMain
            }
            val view = active.root
            if (!fadeOut) {
                view.animate().cancel()
                removeViewSafely(active.windowManager, view)
                view.tag = null
                activeCurtainRef = null
                return@runOnMain
            }
            if (active.dismissing) return@runOnMain
            active.dismissing = true
            view.animate()
                .alpha(0f)
                .setDuration(FADE_OUT_DURATION_MS)
                .setListener(
                    object : AnimatorListenerAdapter() {
                        override fun onAnimationEnd(animation: Animator) {
                            if (activeCurtainRef?.get() === active) {
                                removeViewSafely(active.windowManager, view)
                                view.tag = null
                                activeCurtainRef = null
                            }
                        }

                        override fun onAnimationCancel(animation: Animator) {
                            active.dismissing = false
                        }
                    },
                )
                .start()
        }
    }

    private fun buildCurtain(
        context: Context,
        windowManager: WindowManager,
        title: String,
        subtitle: String,
    ): ActiveCurtain {
        val dp = context.resources.displayMetrics.density
        fun dpPx(value: Int): Int = (value * dp).toInt()

        val root = FrameLayout(context).apply {
            setBackgroundColor(COLOR_BACKDROP)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        }

        val cardBackground = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 18f * dp
            setColor(COLOR_CARD_BG)
            setStroke(dpPx(1).coerceAtLeast(1), COLOR_CARD_BORDER)
        }

        val card = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = cardBackground
            setPadding(dpPx(26), dpPx(18), dpPx(28), dpPx(18))
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        }

        val spinner = ProgressBar(context).apply {
            isIndeterminate = true
            indeterminateTintList = ColorStateList.valueOf(COLOR_ACCENT)
        }
        val spinnerParams = LinearLayout.LayoutParams(dpPx(32), dpPx(32)).apply {
            marginEnd = dpPx(18)
        }
        card.addView(spinner, spinnerParams)

        val textColumn = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val titleText = TextView(context).apply {
            text = title
            setTextColor(COLOR_TITLE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            typeface = Typeface.DEFAULT_BOLD
        }
        val subtitleText = TextView(context).apply {
            text = subtitle
            setTextColor(COLOR_SUBTITLE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setPadding(0, dpPx(2), 0, 0)
        }

        textColumn.addView(titleText)
        textColumn.addView(subtitleText)
        card.addView(textColumn)

        val cardParams = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.CENTER,
        )
        root.addView(card, cardParams)
        return ActiveCurtain(
            windowManager = windowManager,
            root = root,
            titleView = titleText,
            subtitleView = subtitleText,
        )
    }

    private fun scheduleFailsafe() {
        cancelFailsafe()
        val task = Runnable {
            failsafeRunnable = null
            Log.w(TAG, "Split transition curtain hit safety timeout; dismissing.")
            dismiss(fadeOut = true)
        }
        failsafeRunnable = task
        mainHandler.postDelayed(task, MAX_VISIBLE_DURATION_MS)
    }

    private fun cancelFailsafe() {
        failsafeRunnable?.let { mainHandler.removeCallbacks(it) }
        failsafeRunnable = null
    }

    private fun removeViewSafely(wm: WindowManager, view: View) {
        try {
            if (view.isAttachedToWindow) {
                wm.removeViewImmediate(view)
            }
        } catch (_: Exception) {
            runCatching { wm.removeView(view) }.let { }
        }
    }

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }
}
