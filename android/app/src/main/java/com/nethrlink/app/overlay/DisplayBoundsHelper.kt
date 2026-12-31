package com.nethrlink.app.overlay

import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Build
import android.util.DisplayMetrics
import android.view.Display
import android.view.Surface
import android.view.WindowManager

/**
 * Resolves full physical display bounds (including status/navigation bar insets)
 * and live display rotation (`0°`, `90°`, `180°`, `270°`) consistently across
 * [CursorOverlayController], [NethrClientManager], and [NethrAccessibilityService].
 */
object DisplayBoundsHelper {
    data class DisplayBounds(
        val widthPx: Int,
        val heightPx: Int,
        val density: Float,
        val densityDpi: Int,
        val rotationDeg: Int = 0
    )

    fun surfaceRotationToDegrees(surfaceRotation: Int): Int = when (surfaceRotation) {
        Surface.ROTATION_90 -> 90
        Surface.ROTATION_180 -> 180
        Surface.ROTATION_270 -> 270
        else -> 0
    }

    fun normalizeOrientationDegrees(deg: Int): Int {
        val mod = ((deg % 360) + 360) % 360
        return when (mod) {
            90 -> 90
            180 -> 180
            270 -> 270
            else -> 0
        }
    }

    /**
     * Converts current (display-rotated) bounds into natural `0°` physical dimensions
     * matching Desktop's `ScreenNode` contract where `oriented_width_px()` / `oriented_height_px()`
     * swap dimensions for `90°` and `270°`.
     */
    fun toNaturalDisplaySize(
        currentWidthPx: Int,
        currentHeightPx: Int,
        rotationDeg: Int
    ): Pair<Int, Int> {
        val w = currentWidthPx.coerceAtLeast(2)
        val h = currentHeightPx.coerceAtLeast(2)
        return when (normalizeOrientationDegrees(rotationDeg)) {
            90, 270 -> Pair(h, w)
            else -> Pair(w, h)
        }
    }

    fun getRealDisplayBounds(
        context: Context,
        wmOverride: WindowManager? = null
    ): DisplayBounds {
        val dm = runCatching {
            context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
        }.getOrNull()
        val defaultDisplay = runCatching { dm?.getDisplay(Display.DEFAULT_DISPLAY) }.getOrNull()
        val wm = wmOverride ?: runCatching {
            context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        }.getOrNull()

        var width = context.resources.displayMetrics.widthPixels.coerceAtLeast(2)
        var height = context.resources.displayMetrics.heightPixels.coerceAtLeast(2)
        var density = context.resources.displayMetrics.density.coerceAtLeast(1f)
        var densityDpi = context.resources.displayMetrics.densityDpi.takeIf { it > 0 } ?: 320
        var rotationDeg = 0

        val rawSurfaceRot = runCatching { defaultDisplay?.rotation }.getOrNull()
            ?: (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                runCatching { context.display?.rotation }.getOrNull()
            } else {
                null
            })
            ?: runCatching {
                @Suppress("DEPRECATION")
                wm?.defaultDisplay?.rotation
            }.getOrNull()
            ?: Surface.ROTATION_0
        rotationDeg = surfaceRotationToDegrees(rawSurfaceRot)

        // Read live display metrics for density on all API levels (avoids stale appContext density on API 30-33 & foldables)
        // and for bounds on API < 30 (e.g. Android 10 M2006C3LII).
        val displayForMetrics = defaultDisplay ?: runCatching {
            @Suppress("DEPRECATION")
            wm?.defaultDisplay
        }.getOrNull()
        var gotDisplayRealMetrics = false
        if (displayForMetrics != null) {
            runCatching {
                val realDm = DisplayMetrics()
                @Suppress("DEPRECATION")
                displayForMetrics.getRealMetrics(realDm)
                if (realDm.widthPixels > 0 && realDm.heightPixels > 0) {
                    width = realDm.widthPixels
                    height = realDm.heightPixels
                    gotDisplayRealMetrics = true
                }
                if (realDm.density > 0f && realDm.density.isFinite()) {
                    density = realDm.density
                }
                if (realDm.densityDpi > 0) {
                    densityDpi = realDm.densityDpi
                }
            }
        }

        if (wm != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching {
                val metrics = runCatching { wm.maximumWindowMetrics }.getOrElse { wm.currentWindowMetrics }
                val bounds = metrics.bounds
                if (bounds.width() > 0 && bounds.height() > 0) {
                    width = bounds.width()
                    height = bounds.height()
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    val mDensity = metrics.density
                    if (mDensity > 0f && mDensity.isFinite()) {
                        density = mDensity
                        densityDpi = kotlin.math.round(mDensity * 160f).toInt().coerceAtLeast(120)
                    }
                }
            }
        } else if (!gotDisplayRealMetrics && wm != null) {
            runCatching {
                val fallbackDm = DisplayMetrics()
                @Suppress("DEPRECATION")
                wm.defaultDisplay?.getRealMetrics(fallbackDm)
                if (fallbackDm.widthPixels > 0) width = fallbackDm.widthPixels
                if (fallbackDm.heightPixels > 0) height = fallbackDm.heightPixels
                if (fallbackDm.density > 0f && fallbackDm.density.isFinite()) density = fallbackDm.density
                if (fallbackDm.densityDpi > 0) densityDpi = fallbackDm.densityDpi
            }
        }

        return DisplayBounds(
            widthPx = width.coerceAtLeast(2),
            heightPx = height.coerceAtLeast(2),
            density = if (density.isFinite()) density.coerceAtLeast(1f) else 1f,
            densityDpi = densityDpi.takeIf { it > 0 } ?: 320,
            rotationDeg = normalizeOrientationDegrees(rotationDeg)
        )
    }
}
