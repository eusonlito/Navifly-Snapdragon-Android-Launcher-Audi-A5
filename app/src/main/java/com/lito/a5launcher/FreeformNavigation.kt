package com.lito.a5launcher

import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.os.Bundle
import android.provider.Settings

/**
 * Coordinates on-demand Freeform windowing for the configured navigation app
 * (such as Waze) inside the Map theme's central slot when the head unit has
 * `enable_freeform_support = 1`.
 */
internal object FreeformNavigation {
    const val WINDOWING_MODE_FREEFORM = 5
    const val KEY_WINDOWING_MODE = "android.activity.windowingMode"
    const val EXTRA_INTERNAL_SUSPEND = "com.lito.a5launcher.extra.INTERNAL_FREEFORM_SUSPEND"
    private const val ENABLE_FREEFORM_SUPPORT_KEY = "enable_freeform_support"

    fun isSupported(context: Context): Boolean = try {
        Settings.Global.getInt(context.contentResolver, ENABLE_FREEFORM_SUPPORT_KEY, 0) == 1
    } catch (_: Throwable) {
        false
    }

    fun isValidBounds(bounds: Rect?): Boolean =
        bounds != null && isValidBounds(bounds.left, bounds.top, bounds.right, bounds.bottom)

    fun isValidBounds(left: Int, top: Int, right: Int, bottom: Int): Boolean =
        right > left && bottom > top

    fun createLaunchOptionsBundle(bounds: Rect): Bundle =
        ActivityOptions.makeBasic()
            .setLaunchBounds(Rect(bounds))
            .toBundle()
            .apply {
                putInt(KEY_WINDOWING_MODE, WINDOWING_MODE_FREEFORM)
            }

    /**
     * Brings the HOME task to the front, which hides active Freeform tasks
     * without killing the navigation app or interrupting an active route.
     */
    fun createHideFreeformIntent(): Intent =
        Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            putExtra(EXTRA_INTERNAL_SUSPEND, true)
        }

    fun isExternalHomeIntent(intent: Intent?): Boolean {
        if (intent == null) return false
        return isExternalHomeAction(
            action = intent.action,
            hasHomeCategory = intent.hasCategory(Intent.CATEGORY_HOME),
            isInternalSuspend = intent.getBooleanExtra(EXTRA_INTERNAL_SUSPEND, false),
        )
    }

    fun isExternalHomeAction(
        action: String?,
        hasHomeCategory: Boolean,
        isInternalSuspend: Boolean,
    ): Boolean = action == Intent.ACTION_MAIN && hasHomeCategory && !isInternalSuspend
}
