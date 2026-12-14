package com.nethrlink.app.overlay

import android.content.Context
import android.os.Build
import android.util.DisplayMetrics
import android.view.WindowManager

/**
 * Resolves full physical display bounds (including status/navigation bar insets)
 * consistently across [CursorOverlayController], [NethrClientManager], and [NethrAccessibilityService].
 */
object DisplayBoundsHelper {
    data class DisplayBounds(
        val widthPx: Int,
        val heightPx: Int,
        val density: Float,
        val densityDpi: Int
    )

    fun getRealDisplayBounds(
        context: Context,
        wmOverride: WindowManager? = null
    ): DisplayBounds {
        val wm = wmOverride ?: (context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager)
        var width = context.resources.displayMetrics.widthPixels.coerceAtLeast(2)
        var height = context.resources.displayMetrics.heightPixels.coerceAtLeast(2)
        var density = context.resources.displayMetrics.density.coerceAtLeast(1f)
        var densityDpi = context.resources.displayMetrics.densityDpi.takeIf { it > 0 } ?: 320

        if (wm != null) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                runCatching {
                    val bounds = wm.currentWindowMetrics.bounds
                    if (bounds.width() > 0) width = bounds.width()
                    if (bounds.height() > 0) height = bounds.height()
                }
            } else {
                runCatching {
                    val dm = DisplayMetrics()
                    @Suppress("DEPRECATION")
                    wm.defaultDisplay?.getRealMetrics(dm)
                    if (dm.widthPixels > 0) width = dm.widthPixels
                    if (dm.heightPixels > 0) height = dm.heightPixels
                    if (dm.density > 0f) density = dm.density
                    if (dm.densityDpi > 0) densityDpi = dm.densityDpi
                }
            }
        }
        return DisplayBounds(width, height, density, densityDpi)
    }
}
