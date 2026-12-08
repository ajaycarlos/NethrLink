package com.nethrlink.app.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Path
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PersistableBundle
import android.os.SystemClock
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.nethrlink.app.overlay.CursorOverlayController
import com.nethrlink.app.proto.NethrProto
import com.nethrlink.app.service.NethrLinkService
import java.lang.ref.WeakReference
import java.util.concurrent.atomic.AtomicLong

class NethrAccessibilityService : AccessibilityService() {

    companion object {
        private const val TAG = "NethrAccessibilitySvc"

        @Volatile
        private var instanceRef: WeakReference<NethrAccessibilityService>? = null

        fun current(): NethrAccessibilityService? = instanceRef?.get()
        fun isRunning(): Boolean = current() != null
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val undoHistory = TextEditHelper.UndoHistory()
    private val inputEpoch = AtomicLong(1L)

    private var dragActive = false
    private var dragPath: Path? = null
    private var dragStartX = 0f
    private var dragStartY = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var altTabCycleActive = false

    private var editSession: TextEditHelper.EditSessionState? = null

    private fun clearOptimisticEditState() {
        editSession = null
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instanceRef = WeakReference(this)
        CursorOverlayController.onAccessibilityHostChanged()
        AdbInputBridge.refreshAvailabilityAsync(force = true)
    }

    override fun onUnbind(intent: Intent?): Boolean {
        if (current() === this) instanceRef = null
        releaseAll()
        CursorOverlayController.onAccessibilityHostChanged()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        if (current() === this) instanceRef = null
        releaseAll()
        CursorOverlayController.onAccessibilityHostChanged()
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val ev = event ?: return
        when (ev.eventType) {
            AccessibilityEvent.TYPE_VIEW_CLICKED,
            AccessibilityEvent.TYPE_VIEW_FOCUSED,
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                val active = editSession ?: return
                if (ev.eventType == AccessibilityEvent.TYPE_VIEW_CLICKED || ev.windowId != active.windowId) {
                    clearOptimisticEditState()
                }
            }
        }
    }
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
            runCatching { performGlobalAction(GLOBAL_ACTION_BACK) }
            return
        }
        if (button == 3 && pressed) {
            runCatching { performGlobalAction(GLOBAL_ACTION_RECENTS) }
            return
        }
        if (button == 4 && pressed) {
            runCatching { performGlobalAction(GLOBAL_ACTION_BACK) }
            return
        }

        if (button == 1) {
            if (pressed) {
                clearOptimisticEditState()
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
        if (!isRunning()) return
        val seg = ScrollGestureHelper.computeSwipeSegment(
            deltaX = deltaX,
            deltaY = deltaY,
            pxX = pxX,
            pxY = pxY,
            screenWidth = resources.displayMetrics.widthPixels,
            screenHeight = resources.displayMetrics.heightPixels
        ) ?: return
        val path = Path().apply {
            moveTo(seg.startX, seg.startY)
            lineTo(seg.endX, seg.endY)
        }
        dispatchStroke(path, 160L)
    }

    fun handleKeyEvent(ev: NethrProto.KeyEventPayload) {
        if (!isRunning()) return
        if (ev.keyCode <= 0 && !KeyShortcutMapper.isPrintableCodePoint(ev.unicodeCp)) return

        val epoch = inputEpoch.get()
        if (AdbInputBridge.dispatchKeyEvent(ev) {
                mainHandler.post {
                    if (epoch == inputEpoch.get()) {
                        handleKeyEventAccessibility(ev)
                    }
                }
            }
        ) {
            return
        }

        handleKeyEventAccessibility(ev)
    }

    fun injectText(text: String) {
        if (!isRunning() || text.isEmpty()) return
        val filtered = buildString(text.length) {
            for (cp in text.codePoints().toArray()) {
                if (cp == '\n'.code || cp == '\t'.code || KeyShortcutMapper.isPrintableCodePoint(cp)) {
                    appendCodePoint(cp)
                }
            }
        }
        if (filtered.isEmpty()) return

        val epoch = inputEpoch.get()
        if (AdbInputBridge.dispatchText(filtered) {
                mainHandler.post {
                    if (epoch == inputEpoch.get()) {
                        insertTextAtCaret(filtered)
                    }
                }
            }
        ) {
            return
        }

        insertTextAtCaret(filtered)
    }

    private fun handleKeyEventAccessibility(ev: NethrProto.KeyEventPayload) {
        if (!isRunning()) return

        if (!ev.pressed) {
            if (ev.keyCode == KeyShortcutMapper.HidKey.LEFT_ALT ||
                ev.keyCode == KeyShortcutMapper.HidKey.RIGHT_ALT ||
                (ev.modifiers and KeyShortcutMapper.MOD_ALT) == 0
            ) {
                altTabCycleActive = false
            }
            return
        }

        if ((ev.modifiers and KeyShortcutMapper.MOD_ALT) == 0) {
            altTabCycleActive = false
        }

        val action = KeyShortcutMapper.resolveAccessibilityAction(ev)
        val shift = (ev.modifiers and KeyShortcutMapper.MOD_SHIFT) != 0
        val ctrl = (ev.modifiers and KeyShortcutMapper.MOD_CTRL) != 0

        when (action) {
            KeyShortcutMapper.AccessibilityAction.NONE -> Unit
            KeyShortcutMapper.AccessibilityAction.BACK -> {
                altTabCycleActive = false
                runCatching { performGlobalAction(GLOBAL_ACTION_BACK) }
            }
            KeyShortcutMapper.AccessibilityAction.HOME -> {
                altTabCycleActive = false
                runCatching { performGlobalAction(GLOBAL_ACTION_HOME) }
            }
            KeyShortcutMapper.AccessibilityAction.NOTIFICATIONS -> {
                altTabCycleActive = false
                runCatching { performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS) }
            }
            KeyShortcutMapper.AccessibilityAction.QUICK_SETTINGS -> {
                altTabCycleActive = false
                runCatching { performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS) }
            }
            KeyShortcutMapper.AccessibilityAction.RECENTS -> {
                if (!altTabCycleActive) {
                    altTabCycleActive = true
                    runCatching { performGlobalAction(GLOBAL_ACTION_RECENTS) }
                } else {
                    advanceRecentsSelection(reverse = shift)
                }
            }
            KeyShortcutMapper.AccessibilityAction.SELECT_ALL -> selectAllFocusedNode()
            KeyShortcutMapper.AccessibilityAction.COPY -> copyFocusedNode()
            KeyShortcutMapper.AccessibilityAction.CUT -> cutFocusedNode()
            KeyShortcutMapper.AccessibilityAction.PASTE -> pasteFocusedNode()
            KeyShortcutMapper.AccessibilityAction.UNDO -> undoFocusedNode()
            KeyShortcutMapper.AccessibilityAction.BACKSPACE -> backspaceFocusedNode()
            KeyShortcutMapper.AccessibilityAction.FORWARD_DELETE -> deleteForwardFocusedNode()
            KeyShortcutMapper.AccessibilityAction.ENTER -> performEnterOnFocusedNode()
            KeyShortcutMapper.AccessibilityAction.TAB -> handleTabFocusedNode(reverse = shift)
            KeyShortcutMapper.AccessibilityAction.NAV_LEFT,
            KeyShortcutMapper.AccessibilityAction.NAV_RIGHT,
            KeyShortcutMapper.AccessibilityAction.NAV_HOME,
            KeyShortcutMapper.AccessibilityAction.NAV_END -> {
                navigateCaretHorizontal(action, shift = shift, ctrl = ctrl)
            }
            KeyShortcutMapper.AccessibilityAction.NAV_UP -> {
                navigateCaretVertical(forward = false, extendSelection = shift)
            }
            KeyShortcutMapper.AccessibilityAction.NAV_DOWN -> {
                navigateCaretVertical(forward = true, extendSelection = shift)
            }
            KeyShortcutMapper.AccessibilityAction.INSERT_TEXT -> {
                val ch = when {
                    KeyShortcutMapper.isPrintableCodePoint(ev.unicodeCp) ->
                        runCatching { String(Character.toChars(ev.unicodeCp)) }.getOrNull()
                    ev.keyCode == KeyShortcutMapper.HidKey.SPACE -> " "
                    else -> null
                }
                if (!ch.isNullOrEmpty()) {
                    insertTextAtCaret(ch)
                }
            }
        }
    }

    fun releaseAll() {
        inputEpoch.incrementAndGet()
        AdbInputBridge.resetSession()
        mainHandler.removeCallbacksAndMessages(null)
        dragActive = false
        dragPath = null
        altTabCycleActive = false
        clearOptimisticEditState()
        undoHistory.clear()
    }

    private fun dispatchStroke(path: Path, durationMs: Long) {
        runCatching {
            val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs.coerceAtLeast(1L))
            val gesture = GestureDescription.Builder().addStroke(stroke).build()
            dispatchGesture(gesture, null, null)
        }
    }

    private fun supportsAction(node: AccessibilityNodeInfo, actionId: Int): Boolean =
        runCatching { node.actionList.any { it.id == actionId } }.getOrDefault(false)

    private fun isTextInputCandidate(node: AccessibilityNodeInfo): Boolean {
        if (!node.isEnabled) return false
        return node.isEditable ||
            supportsAction(node, AccessibilityNodeInfo.ACTION_SET_TEXT) ||
            (node.isFocusable && supportsAction(node, AccessibilityNodeInfo.ACTION_PASTE))
    }

    private fun findFocusedDescendantInput(
        node: AccessibilityNodeInfo,
        depth: Int = 0,
        requireFocused: Boolean = true
    ): AccessibilityNodeInfo? {
        if (depth > 18) return null
        if (node.isVisibleToUser && isTextInputCandidate(node) && (!requireFocused || node.isFocused)) {
            return node
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = findFocusedDescendantInput(child, depth + 1, requireFocused)
            if (found != null) return found
        }
        return null
    }

    private fun resolveInputFromFocus(focus: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (focus == null) return null
        runCatching { focus.refresh() }
        if (isTextInputCandidate(focus)) return focus
        findFocusedDescendantInput(focus, depth = 0, requireFocused = true)?.let { return it }
        return findFocusedDescendantInput(focus, depth = 0, requireFocused = false)
    }

    private fun findFocusedInput(): AccessibilityNodeInfo? {
        val primaryRoot = runCatching { rootInActiveWindow }.getOrNull()
        val primaryFocus = runCatching { primaryRoot?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) }.getOrNull()
        resolveInputFromFocus(primaryFocus)?.let { return it }

        val winList = runCatching { windows }.getOrNull()
        if (winList != null) {
            for (w in winList.asReversed()) {
                if (w.type == AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY) continue
                val wRoot = runCatching { w.root }.getOrNull() ?: continue
                val focus = runCatching { wRoot.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) }.getOrNull()
                resolveInputFromFocus(focus)?.let { return it }
            }
            for (w in winList.asReversed()) {
                if (w.type == AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY ||
                    w.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD
                ) {
                    continue
                }
                val wRoot = runCatching { w.root }.getOrNull() ?: continue
                findFocusedDescendantInput(wRoot, depth = 0, requireFocused = true)?.let { return it }
            }
        }

        if (primaryRoot != null) {
            findFocusedDescendantInput(primaryRoot, depth = 0, requireFocused = true)?.let { return it }
        }
        return null
    }

    private fun findBestActionTarget(): AccessibilityNodeInfo? {
        findFocusedInput()?.let { return it }
        runCatching { rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_ACCESSIBILITY) }
            .getOrNull()
            ?.let { return it }
        return runCatching { rootInActiveWindow }.getOrNull()
    }

    private fun getEditableText(node: AccessibilityNodeInfo): String {
        val hint = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) node.hintText?.toString() else null
        val isHint = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && node.isShowingHintText
        return TextEditHelper.extractEffectiveEditableText(
            rawText = node.text?.toString(),
            hintText = hint,
            isShowingHint = isHint,
            selStart = node.textSelectionStart,
            selEnd = node.textSelectionEnd,
            session = editSession,
            windowId = node.windowId,
            viewIdResourceName = node.viewIdResourceName
        )
    }

    private fun resolveLiveTextAndSelection(node: AccessibilityNodeInfo): Triple<String, Int, Int> {
        val rawStr = node.text?.toString().orEmpty()
        val liveText = getEditableText(node)
        val hintWasStripped = liveText.isEmpty() && rawStr.isNotEmpty()
        val liveStart = if (hintWasStripped) 0 else node.textSelectionStart
        val liveEnd = if (hintWasStripped) 0 else node.textSelectionEnd
        val now = SystemClock.elapsedRealtime()
        val isBrowser = TextEditHelper.isBrowserLikeInput(
            packageName = node.packageName?.toString(),
            viewIdResourceName = node.viewIdResourceName
        )
        val resolved = TextEditHelper.resolveEffectiveEditState(
            liveText = liveText,
            liveStart = liveStart,
            liveEnd = liveEnd,
            windowId = node.windowId,
            viewIdResourceName = node.viewIdResourceName,
            session = editSession,
            nowMs = now,
            isBrowserInput = isBrowser
        )
        val curSession = editSession
        if (curSession != null &&
            curSession.windowId == node.windowId &&
            resolved.first == liveText &&
            resolved.second == liveStart &&
            resolved.third == liveEnd &&
            liveText != curSession.committedText &&
            liveText != curSession.preText
        ) {
            clearOptimisticEditState()
        }
        return resolved
    }

    private fun applySetTextAndSelection(
        node: AccessibilityNodeInfo,
        currentText: String,
        newText: String,
        selStart: Int,
        selEnd: Int
    ): Boolean {
        if (currentText != newText) {
            val textArgs = Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, newText)
            }
            if (!node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, textArgs)) {
                return false
            }
        }
        val refreshed = runCatching { node.refresh() }.getOrDefault(false)
        val refreshedText = if (refreshed) getEditableText(node) else null
        val skipSel = TextEditHelper.shouldSkipPostSetSelection(
            refreshedText = refreshedText,
            intendedText = newText,
            intendedSelStart = selStart,
            intendedSelEnd = selEnd,
            refreshedSelStart = node.textSelectionStart,
            refreshedSelEnd = node.textSelectionEnd
        )
        if (!skipSel) {
            val selArgs = Bundle().apply {
                putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, selStart)
                putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, selEnd)
            }
            node.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, selArgs)
        }
        return true
    }

    private fun recordEditSession(
        node: AccessibilityNodeInfo,
        preText: String,
        committedText: String,
        caretPos: Int
    ) {
        editSession = TextEditHelper.EditSessionState(
            windowId = node.windowId,
            viewIdResourceName = node.viewIdResourceName,
            preText = preText,
            committedText = committedText,
            caretPos = caretPos,
            updatedAtMs = SystemClock.elapsedRealtime()
        )
    }

    private fun insertTextAtCaret(text: String) {
        if (text.isEmpty()) return
        val node = findFocusedInput()
        if (node == null) {
            Log.w(TAG, "insertTextAtCaret dropped len=${text.length}: no focused input node found")
            return
        }

        val supportsSetText = supportsAction(node, AccessibilityNodeInfo.ACTION_SET_TEXT)
        val supportsPaste = supportsAction(node, AccessibilityNodeInfo.ACTION_PASTE)
        val strategy = TextEditHelper.chooseTextInjectionStrategy(
            isEditable = node.isEditable,
            supportsSetText = supportsSetText,
            supportsPaste = supportsPaste,
            isFocused = node.isFocused
        )

        if (strategy == TextEditHelper.TextInjectionStrategy.SET_TEXT) {
            val (existing, rawStart, rawEnd) = resolveLiveTextAndSelection(node)
            val edit = TextEditHelper.insertAtSelection(existing, rawStart, rawEnd, text)

            undoHistory.push(
                TextEditHelper.UndoSnapshot(
                    windowId = node.windowId,
                    previousText = existing,
                    selStart = rawStart,
                    selEnd = rawEnd
                )
            )

            if (applySetTextAndSelection(node, existing, edit.newText, edit.cursorStart, edit.cursorEnd)) {
                recordEditSession(node, existing, edit.newText, edit.cursorEnd)
                return
            }
            Log.w(
                TAG,
                "ACTION_SET_TEXT rejected by pkg=${node.packageName} cls=${node.className}; falling back to paste"
            )
        }

        clearOptimisticEditState()
        if (strategy == TextEditHelper.TextInjectionStrategy.CLIPBOARD_PASTE ||
            strategy == TextEditHelper.TextInjectionStrategy.SET_TEXT
        ) {
            pasteTextFallback(node, text)
        }
    }

    private fun pasteTextFallback(node: AccessibilityNodeInfo, text: String): Boolean {
        val cb = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return false
        NethrLinkService.suppressLocalClipboardSync(900L)
        val previousClip = runCatching { cb.primaryClip }.getOrNull()

        val clip = ClipData.newPlainText("NethrLinkInput", text).apply {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                description.extras = PersistableBundle().apply {
                    putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
                }
            }
        }
        val clipSet = runCatching { cb.setPrimaryClip(clip) }.isSuccess
        if (!clipSet) {
            Log.w(TAG, "pasteTextFallback failed to set clipboard for pkg=${node.packageName}")
            return false
        }

        if (!node.isFocused) {
            runCatching { node.performAction(AccessibilityNodeInfo.ACTION_FOCUS) }
        }
        val pasted = runCatching { node.performAction(AccessibilityNodeInfo.ACTION_PASTE) }.getOrDefault(false)
        if (!pasted) {
            Log.w(
                TAG,
                "ACTION_PASTE fallback failed on pkg=${node.packageName} cls=${node.className} " +
                    "editable=${node.isEditable} focused=${node.isFocused}"
            )
        }

        if (previousClip != null) {
            mainHandler.postDelayed({
                runCatching {
                    NethrLinkService.suppressLocalClipboardSync(900L)
                    cb.setPrimaryClip(previousClip)
                }
            }, 180L)
        }
        return pasted
    }

    private fun backspaceFocusedNode() {
        val node = findFocusedInput() ?: return
        val (existing, rawStart, rawEnd) = resolveLiveTextAndSelection(node)
        val edit = TextEditHelper.backspaceAtSelection(existing, rawStart, rawEnd)
        if (!edit.changed) return

        undoHistory.push(
            TextEditHelper.UndoSnapshot(
                windowId = node.windowId,
                previousText = existing,
                selStart = rawStart,
                selEnd = rawEnd
            )
        )
        if (applySetTextAndSelection(node, existing, edit.newText, edit.cursorStart, edit.cursorEnd)) {
            recordEditSession(node, existing, edit.newText, edit.cursorEnd)
        } else {
            clearOptimisticEditState()
        }
    }

    private fun deleteForwardFocusedNode() {
        val node = findFocusedInput() ?: return
        val (existing, rawStart, rawEnd) = resolveLiveTextAndSelection(node)
        val edit = TextEditHelper.deleteForwardAtSelection(existing, rawStart, rawEnd)
        if (!edit.changed) return

        undoHistory.push(
            TextEditHelper.UndoSnapshot(
                windowId = node.windowId,
                previousText = existing,
                selStart = rawStart,
                selEnd = rawEnd
            )
        )
        if (applySetTextAndSelection(node, existing, edit.newText, edit.cursorStart, edit.cursorEnd)) {
            recordEditSession(node, existing, edit.newText, edit.cursorEnd)
        } else {
            clearOptimisticEditState()
        }
    }

    private fun selectAllFocusedNode() {
        val node = findFocusedInput() ?: return
        clearOptimisticEditState()
        val len = getEditableText(node).length
        val args = Bundle().apply {
            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, 0)
            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, len)
        }
        node.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, args)
    }

    private fun copyFocusedNode() {
        val node = findBestActionTarget() ?: return
        val fallbackSelected = TextEditHelper.extractSelectedText(
            getEditableText(node),
            node.textSelectionStart,
            node.textSelectionEnd
        )
        if (node.performAction(AccessibilityNodeInfo.ACTION_COPY)) {
            scheduleClipboardSyncToDesktop(fallbackSelected)
        }
    }

    private fun cutFocusedNode() {
        val node = findFocusedInput() ?: return
        clearOptimisticEditState()
        val existing = getEditableText(node)
        val fallbackSelected = TextEditHelper.extractSelectedText(
            existing,
            node.textSelectionStart,
            node.textSelectionEnd
        )
        undoHistory.push(
            TextEditHelper.UndoSnapshot(
                windowId = node.windowId,
                previousText = existing,
                selStart = node.textSelectionStart,
                selEnd = node.textSelectionEnd
            )
        )
        if (node.performAction(AccessibilityNodeInfo.ACTION_CUT)) {
            scheduleClipboardSyncToDesktop(fallbackSelected)
        }
    }

    private fun pasteFocusedNode() {
        val node = findFocusedInput() ?: return
        clearOptimisticEditState()
        val existing = getEditableText(node)
        undoHistory.push(
            TextEditHelper.UndoSnapshot(
                windowId = node.windowId,
                previousText = existing,
                selStart = node.textSelectionStart,
                selEnd = node.textSelectionEnd
            )
        )
        node.performAction(AccessibilityNodeInfo.ACTION_PASTE)
    }

    private fun undoFocusedNode() {
        val node = findFocusedInput() ?: return
        clearOptimisticEditState()
        val snap = undoHistory.popForWindow(node.windowId) ?: return
        val (s, e) = TextEditHelper.normalizeSelection(snap.previousText.length, snap.selStart, snap.selEnd)
        applySetTextAndSelection(node, getEditableText(node), snap.previousText, s, e)
    }

    private fun scheduleClipboardSyncToDesktop(fallbackSelected: String = "") {
        mainHandler.postDelayed({
            runCatching {
                val cb = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                val clipText = cb?.primaryClip?.takeIf { it.itemCount > 0 }
                    ?.getItemAt(0)
                    ?.coerceToText(this)
                    ?.toString()
                    .orEmpty()
                val textToSync = clipText.ifEmpty { fallbackSelected }
                if (textToSync.isNotEmpty()) {
                    NethrLinkService.syncClipboardToDesktop(textToSync)
                }
            }
        }, 60L)
    }

    private fun performEnterOnFocusedNode() {
        val node = findFocusedInput() ?: return
        clearOptimisticEditState()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (node.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)) {
                return
            }
        }
        if (node.isMultiLine) {
            insertTextAtCaret("\n")
        }
    }

    private fun handleTabFocusedNode(reverse: Boolean) {
        clearOptimisticEditState()
        val node = findFocusedInput()
        if (node != null && node.isMultiLine && !reverse) {
            insertTextAtCaret("\t")
            return
        }
        val root = runCatching { rootInActiveWindow }.getOrNull() ?: return
        val focusables = mutableListOf<AccessibilityNodeInfo>()
        collectFocusableNodes(root, focusables)
        if (focusables.isEmpty()) return
        val currentIdx = focusables.indexOfFirst { it.isFocused }
        val nextIdx = if (currentIdx < 0) {
            0
        } else if (reverse) {
            (currentIdx - 1 + focusables.size) % focusables.size
        } else {
            (currentIdx + 1) % focusables.size
        }
        focusables[nextIdx].performAction(AccessibilityNodeInfo.ACTION_FOCUS)
    }

    private fun collectFocusableNodes(node: AccessibilityNodeInfo, out: MutableList<AccessibilityNodeInfo>) {
        if (!node.isVisibleToUser) return
        if (node.isFocusable && node.isEnabled && node.isEditable) {
            out.add(node)
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            collectFocusableNodes(child, out)
        }
    }

    private fun navigateCaretHorizontal(
        action: KeyShortcutMapper.AccessibilityAction,
        shift: Boolean,
        ctrl: Boolean
    ) {
        val node = findFocusedInput() ?: return
        clearOptimisticEditState()
        val text = getEditableText(node)
        val (newStart, newEnd) = TextEditHelper.computeCaretNavigation(
            text = text,
            rawStart = node.textSelectionStart,
            rawEnd = node.textSelectionEnd,
            action = action,
            shift = shift,
            ctrl = ctrl
        )
        val args = Bundle().apply {
            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, newStart)
            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, newEnd)
        }
        node.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, args)
    }

    private fun navigateCaretVertical(forward: Boolean, extendSelection: Boolean) {
        val node = findFocusedInput() ?: return
        clearOptimisticEditState()
        val args = Bundle().apply {
            putInt(
                AccessibilityNodeInfo.ACTION_ARGUMENT_MOVEMENT_GRANULARITY_INT,
                AccessibilityNodeInfo.MOVEMENT_GRANULARITY_LINE
            )
            putBoolean(AccessibilityNodeInfo.ACTION_ARGUMENT_EXTEND_SELECTION_BOOLEAN, extendSelection)
        }
        val act = if (forward) {
            AccessibilityNodeInfo.ACTION_NEXT_AT_MOVEMENT_GRANULARITY
        } else {
            AccessibilityNodeInfo.ACTION_PREVIOUS_AT_MOVEMENT_GRANULARITY
        }
        node.performAction(act, args)
    }

    private fun advanceRecentsSelection(reverse: Boolean) {
        val root = runCatching { rootInActiveWindow }.getOrNull()
        val scrollable = root?.let { findFirstScrollable(it) }
        if (scrollable != null) {
            val act = if (reverse) {
                AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
            } else {
                AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
            }
            if (scrollable.performAction(act)) return
        }
        runCatching { performGlobalAction(GLOBAL_ACTION_RECENTS) }
    }

    private fun findFirstScrollable(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (node.isScrollable && node.isVisibleToUser) return node
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = findFirstScrollable(child)
            if (found != null) return found
        }
        return null
    }
}
