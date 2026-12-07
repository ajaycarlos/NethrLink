package com.nethrlink.app.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Path
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.nethrlink.app.overlay.CursorOverlayController
import com.nethrlink.app.proto.NethrProto
import java.lang.ref.WeakReference

class NethrAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile
        private var instanceRef: WeakReference<NethrAccessibilityService>? = null

        fun current(): NethrAccessibilityService? = instanceRef?.get()
        fun isRunning(): Boolean = current() != null
    }

    private var dragActive = false
    private var dragPath: Path? = null
    private var dragStartX = 0f
    private var dragStartY = 0f
    private var lastX = 0f
    private var lastY = 0f

    override fun onServiceConnected() {
        super.onServiceConnected()
        instanceRef = WeakReference(this)
        CursorOverlayController.onAccessibilityHostChanged()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        if (current() === this) instanceRef = null
        dragActive = false
        dragPath = null
        CursorOverlayController.onAccessibilityHostChanged()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        if (current() === this) instanceRef = null
        dragActive = false
        dragPath = null
        CursorOverlayController.onAccessibilityHostChanged()
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit

    private fun clampScreenX(pxX: Float): Float {
        val maxW = (resources.displayMetrics.widthPixels - 1).coerceAtLeast(1).toFloat()
        return pxX.coerceIn(0f, maxW)
    }

    private fun clampScreenY(pxY: Float): Float {
        val maxH = (resources.displayMetrics.heightPixels - 1).coerceAtLeast(1).toFloat()
        return pxY.coerceIn(0f, maxH)
    }

    fun handlePointerButton(button: Int, pressed: Boolean, pxX: Float, pxY: Float) {
        if (!isRunning() || !pxX.isFinite() || !pxY.isFinite()) return
        val sx = clampScreenX(pxX)
        val sy = clampScreenY(pxY)

        if (button == 2 && pressed) {
            // Right click triggers Android Back action
            runCatching { performGlobalAction(GLOBAL_ACTION_BACK) }
            return
        }
        if (button == 3 && pressed) {
            // Middle click triggers Recents
            runCatching { performGlobalAction(GLOBAL_ACTION_RECENTS) }
            return
        }
        if (button == 4 && pressed) {
            runCatching { performGlobalAction(GLOBAL_ACTION_BACK) }
            return
        }

        if (button == 1) {
            if (pressed) {
                dragActive = true
                dragStartX = sx
                dragStartY = sy
                lastX = sx
                lastY = sy
                dragPath = Path().apply { moveTo(sx, sy) }
            } else if (dragActive) {
                dragActive = false
                val p = dragPath ?: Path().apply { moveTo(sx, sy) }
                p.lineTo(sx, sy)
                dragPath = null
                val dx = sx - dragStartX
                val dy = sy - dragStartY
                val dist = kotlin.math.hypot(dx.toDouble(), dy.toDouble())
                val durationMs = if (dist < 16.0) 45L else 180L
                dispatchStroke(p, durationMs)
            }
        }
    }

    fun handlePointerMove(pxX: Float, pxY: Float) {
        if (!isRunning() || !pxX.isFinite() || !pxY.isFinite()) return
        if (dragActive) {
            val sx = clampScreenX(pxX)
            val sy = clampScreenY(pxY)
            if (sx != lastX || sy != lastY) {
                dragPath?.lineTo(sx, sy)
                lastX = sx
                lastY = sy
            }
        }
    }

    fun handleScroll(deltaX: Int, deltaY: Int, pxX: Float, pxY: Float) {
        if (!isRunning() || !pxX.isFinite() || !pxY.isFinite()) return
        val maxW = (resources.displayMetrics.widthPixels - 10).coerceAtLeast(60).toFloat()
        val maxH = (resources.displayMetrics.heightPixels - 10).coerceAtLeast(160).toFloat()
        val sx = pxX.coerceIn(50f, maxW)
        val sy = pxY.coerceIn(150f, maxH)
        val dx = (deltaX.toFloat() / 120f) * 260f
        val dy = (deltaY.toFloat() / 120f) * 320f
        val path = Path().apply {
            moveTo(sx, sy)
            lineTo((sx + dx).coerceIn(10f, maxW), (sy + dy).coerceIn(10f, maxH))
        }
        dispatchStroke(path, 160L)
    }

    fun handleKeyEvent(ev: NethrProto.KeyEventPayload) {
        if (!isRunning() || !ev.pressed) return
        when (ev.keyCode) {
            41 -> runCatching { performGlobalAction(GLOBAL_ACTION_BACK) }     // Escape
            244 -> runCatching { performGlobalAction(GLOBAL_ACTION_BACK) }    // BrowserBack
            245 -> runCatching { performGlobalAction(GLOBAL_ACTION_HOME) }    // AppHome
            246 -> runCatching { performGlobalAction(GLOBAL_ACTION_RECENTS) } // AppSwitch
            42 -> backspaceFocusedNode()                                      // Backspace
            40 -> performEnterOnFocusedNode()                                 // Enter
            else -> {
                if (ev.unicodeCp >= 32) {
                    runCatching {
                        val ch = String(Character.toChars(ev.unicodeCp))
                        appendTextToFocusedNode(ch)
                    }
                }
            }
        }
    }

    fun releaseAll() {
        dragActive = false
        dragPath = null
    }

    private fun dispatchStroke(path: Path, durationMs: Long) {
        runCatching {
            val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs.coerceAtLeast(1L))
            val gesture = GestureDescription.Builder().addStroke(stroke).build()
            dispatchGesture(gesture, null, null)
        }
    }

    private fun findFocusedInput(): AccessibilityNodeInfo? {
        val root = runCatching { rootInActiveWindow }.getOrNull() ?: return null
        return runCatching { root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) }.getOrNull()
    }

    private fun appendTextToFocusedNode(text: String) {
        val node = findFocusedInput() ?: return
        val existing = node.text?.toString() ?: ""
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, existing + text)
        }
        if (!node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) {
            val cb = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cb?.setPrimaryClip(ClipData.newPlainText("nethrlink", text))
            node.performAction(AccessibilityNodeInfo.ACTION_PASTE)
        }
    }

    private fun backspaceFocusedNode() {
        val node = findFocusedInput() ?: return
        val existing = node.text?.toString() ?: return
        if (existing.isEmpty()) return
        val args = Bundle().apply {
            putCharSequence(
                AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                existing.dropLast(1)
            )
        }
        node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    private fun performEnterOnFocusedNode() {
        val node = findFocusedInput() ?: return
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            node.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
        } else {
            appendTextToFocusedNode("\n")
        }
    }
}
