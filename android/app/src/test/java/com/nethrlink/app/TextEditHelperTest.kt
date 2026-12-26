package com.nethrlink.app

import com.nethrlink.app.accessibility.KeyShortcutMapper
import com.nethrlink.app.accessibility.TextEditHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TextEditHelperTest {

    @Test
    fun typingIntoBrowserAutocompleteReplacesSelectedTail() {
        // Simulate typing "type" into Chrome/Samsung Internet Omnibox with inline autocomplete:
        // After "t", browser autocompletes "twitter.com" with selection [1, 11)
        val r1 = TextEditHelper.insertAtSelection("", 0, 0, "t")
        assertEquals("t", r1.newText)
        assertEquals(1, r1.cursorStart)

        // Browser sets "twitter.com" with "witter.com" selected [1, 11)
        val r2 = TextEditHelper.insertAtSelection("twitter.com", 1, 11, "y")
        assertEquals("ty", r2.newText)
        assertEquals(2, r2.cursorStart)
        assertEquals(2, r2.cursorEnd)

        // Browser updates autocomplete to "type.com" with "pe.com" selected [2, 8)
        val r3 = TextEditHelper.insertAtSelection("type.com", 2, 8, "p")
        assertEquals("typ", r3.newText)
        assertEquals(3, r3.cursorStart)

        // Even with reversed selection bounds (8, 3), it still replaces [3, 8) cleanly
        val r4 = TextEditHelper.insertAtSelection("type.com", 8, 3, "e")
        assertEquals("type", r4.newText)
        assertEquals(4, r4.cursorStart)
    }

    @Test
    fun midStringInsertionAndUnknownSelectionBehaveCorrectly() {
        val mid = TextEditHelper.insertAtSelection("helo", 2, 2, "l")
        assertEquals("hello", mid.newText)
        assertEquals(3, mid.cursorStart)

        val fallbackEnd = TextEditHelper.insertAtSelection("abc", -1, -1, "d")
        assertEquals("abcd", fallbackEnd.newText)
        assertEquals(4, fallbackEnd.cursorStart)
    }

    @Test
    fun backspaceAndDeleteRespectSelectionAndCaret() {
        // Backspace on inline autocomplete selection clears only the autocomplete tail
        val bsSel = TextEditHelper.backspaceAtSelection("type.com", 2, 8)
        assertTrue(bsSel.changed)
        assertEquals("ty", bsSel.newText)
        assertEquals(2, bsSel.cursorStart)

        // Backspace at caret deletes 1 char before caret
        val bsCaret = TextEditHelper.backspaceAtSelection("hello", 3, 3)
        assertTrue(bsCaret.changed)
        assertEquals("helo", bsCaret.newText)
        assertEquals(2, bsCaret.cursorStart)

        // Backspace at 0 is a no-op
        val bsZero = TextEditHelper.backspaceAtSelection("hello", 0, 0)
        assertFalse(bsZero.changed)

        // Forward Delete at caret deletes char after caret
        val delCaret = TextEditHelper.deleteForwardAtSelection("hello", 1, 1)
        assertTrue(delCaret.changed)
        assertEquals("hllo", delCaret.newText)
        assertEquals(1, delCaret.cursorStart)
    }

    @Test
    fun undoHistoryAndCaretNavigationWork() {
        val history = TextEditHelper.UndoHistory(maxEntries = 4)
        history.push(TextEditHelper.UndoSnapshot(windowId = 10, previousText = "t", selStart = 1, selEnd = 1))
        history.push(TextEditHelper.UndoSnapshot(windowId = 10, previousText = "ty", selStart = 2, selEnd = 2))

        val snap1 = history.popForWindow(10)
        assertNotNull(snap1)
        assertEquals("ty", snap1!!.previousText)

        val snap2 = history.popForWindow(10)
        assertNotNull(snap2)
        assertEquals("t", snap2!!.previousText)

        val home = TextEditHelper.computeCaretNavigation(
            "hello world", 5, 5, KeyShortcutMapper.AccessibilityAction.NAV_HOME, shift = false, ctrl = false
        )
        assertEquals(Pair(0, 0), home)

        val shiftEnd = TextEditHelper.computeCaretNavigation(
            "hello world", 6, 6, KeyShortcutMapper.AccessibilityAction.NAV_END, shift = true, ctrl = false
        )
        assertEquals(Pair(6, 11), shiftEnd)

        val ctrlLeft = TextEditHelper.computeCaretNavigation(
            "hello world", 11, 11, KeyShortcutMapper.AccessibilityAction.NAV_LEFT, shift = false, ctrl = true
        )
        assertEquals(Pair(6, 6), ctrlLeft)
    }

    @Test
    fun extractsHintAndSelectionSafelyForBrowserOmnibox() {
        assertEquals(
            "",
            TextEditHelper.extractEffectiveEditableText(
                rawText = "Search or type web address",
                hintText = "Search or type web address",
                isShowingHint = false,
                selStart = -1,
                selEnd = -1
            )
        )
        assertEquals(
            "",
            TextEditHelper.extractEffectiveEditableText(
                rawText = "Search",
                hintText = null,
                isShowingHint = true,
                selStart = 0,
                selEnd = 0
            )
        )
        assertEquals(
            "hello",
            TextEditHelper.extractSelectedText("say hello world", 4, 9)
        )
    }

    @Test
    fun typingWordInBrowserWithUnselectedAutocompleteSpanDoesNotCorruptSecondLetter() {
        val pkg = "com.android.chrome"
        val viewId = "com.android.chrome:id/url_bar"
        val isBrowser = TextEditHelper.isBrowserLikeInput(pkg, viewId)
        assertTrue(isBrowser)

        // 1) User types 't' into empty Omnibox
        var session = TextEditHelper.EditSessionState(
            windowId = 42,
            viewIdResourceName = viewId,
            preText = "",
            committedText = "t",
            caretPos = 1,
            updatedAtMs = 1000L
        )

        // 2) Chrome autocompletes "twitter.com" using an AutocompleteSpan where
        // AccessibilityNodeInfo reports selection (1, 1) instead of (1, 11).
        val stateBeforeY = TextEditHelper.resolveEffectiveEditState(
            liveText = "twitter.com",
            liveStart = 1,
            liveEnd = 1,
            windowId = 42,
            viewIdResourceName = viewId,
            session = session,
            nowMs = 1180L,
            isBrowserInput = isBrowser
        )
        assertEquals(Triple("t", 1, 1), stateBeforeY)
        val step2 = TextEditHelper.insertAtSelection(stateBeforeY.first, stateBeforeY.second, stateBeforeY.third, "y")
        assertEquals("ty", step2.newText)
        assertEquals(2, step2.cursorStart)

        // 3) Browser updates to "type.com" and moves accessibility selection to end (8, 8) or (-1, -1)
        session = TextEditHelper.EditSessionState(42, viewId, "t", "ty", 2, 1180L)
        val stateBeforeP = TextEditHelper.resolveEffectiveEditState(
            liveText = "type.com",
            liveStart = 8,
            liveEnd = 8,
            windowId = 42,
            viewIdResourceName = viewId,
            session = session,
            nowMs = 1350L,
            isBrowserInput = isBrowser
        )
        assertEquals(Triple("ty", 2, 2), stateBeforeP)
        val step3 = TextEditHelper.insertAtSelection(stateBeforeP.first, stateBeforeP.second, stateBeforeP.third, "p")
        assertEquals("typ", step3.newText)

        // 4) Stale cache within 450ms still returns committed "typ" and appends 'e' -> "type"
        session = TextEditHelper.EditSessionState(42, viewId, "ty", "typ", 3, 1350L)
        val stateBeforeE = TextEditHelper.resolveEffectiveEditState(
            liveText = "ty",
            liveStart = 2,
            liveEnd = 2,
            windowId = 42,
            viewIdResourceName = viewId,
            session = session,
            nowMs = 1520L,
            isBrowserInput = isBrowser
        )
        assertEquals(Triple("typ", 3, 3), stateBeforeE)
        val step4 = TextEditHelper.insertAtSelection(stateBeforeE.first, stateBeforeE.second, stateBeforeE.third, "e")
        assertEquals("type", step4.newText)
        assertEquals(4, step4.cursorStart)
        assertEquals(4, step4.cursorEnd)
    }

    @Test
    fun backspaceAndPostSetSelectionAvoidClobberingBrowserAutocomplete() {
        val session = TextEditHelper.EditSessionState(
            windowId = 9,
            viewIdResourceName = "com.sec.android.app.sbrowser:id/location_bar_edit_text",
            preText = "",
            committedText = "t",
            caretPos = 1,
            updatedAtMs = 5000L
        )

        // Backspace on "twitter.com" with unselected span at (1, 1) deletes 't' cleanly -> ""
        val resolved = TextEditHelper.resolveEffectiveEditState(
            liveText = "twitter.com",
            liveStart = 1,
            liveEnd = 1,
            windowId = 9,
            viewIdResourceName = session.viewIdResourceName,
            session = session,
            nowMs = 5200L,
            isBrowserInput = true
        )
        val bs = TextEditHelper.backspaceAtSelection(resolved.first, resolved.second, resolved.third)
        assertTrue(bs.changed)
        assertEquals("", bs.newText)
        assertEquals(0, bs.cursorStart)

        // Skip post-ACTION_SET_SELECTION if browser immediately autocompleted or caret is already set
        assertTrue(
            TextEditHelper.shouldSkipPostSetSelection(
                refreshedText = "twitter.com",
                intendedText = "t",
                intendedSelStart = 1,
                intendedSelEnd = 1,
                refreshedSelStart = 1,
                refreshedSelEnd = 11
            )
        )
        assertTrue(
            TextEditHelper.shouldSkipPostSetSelection(
                refreshedText = "hello",
                intendedText = "hello",
                intendedSelStart = 5,
                intendedSelEnd = 5,
                refreshedSelStart = 5,
                refreshedSelEnd = 5
            )
        )
        assertFalse(
            TextEditHelper.shouldSkipPostSetSelection(
                refreshedText = "hello",
                intendedText = "hello",
                intendedSelStart = 2,
                intendedSelEnd = 2,
                refreshedSelStart = 5,
                refreshedSelEnd = 5
            )
        )
    }

    @Test
    fun isolatesWhatsAppPlaceholderHintEvenWithEndSelectionAndAfterBackspace() {
        val viewId = "com.whatsapp:id/entry"

        // Empty WhatsApp field showing "Message" placeholder with isShowingHint=false and end selection (7, 7)
        val initialText = TextEditHelper.extractEffectiveEditableText(
            rawText = "Message",
            hintText = "Message",
            isShowingHint = false,
            selStart = 7,
            selEnd = 7,
            session = null,
            windowId = 15,
            viewIdResourceName = viewId
        )
        assertEquals("", initialText)

        // Backspacing empty placeholder field is a no-op (never deletes into "Messag")
        val bsEmpty = TextEditHelper.backspaceAtSelection(initialText, 0, 0)
        assertFalse(bsEmpty.changed)
        assertEquals("", bsEmpty.newText)

        // Typing "hello" yields "hello" (never "Messagehello")
        val typed = TextEditHelper.insertAtSelection(initialText, 0, 0, "hello")
        assertEquals("hello", typed.newText)

        // After backspacing user's text back to "", WhatsApp re-renders "Message" placeholder
        val clearedSession = TextEditHelper.EditSessionState(
            windowId = 15,
            viewIdResourceName = viewId,
            preText = "h",
            committedText = "",
            caretPos = 0,
            updatedAtMs = 2000L
        )
        val afterClear = TextEditHelper.extractEffectiveEditableText(
            rawText = "Message",
            hintText = "Message",
            isShowingHint = false,
            selStart = 7,
            selEnd = 7,
            session = clearedSession,
            windowId = 15,
            viewIdResourceName = viewId
        )
        assertEquals("", afterClear)

        // If user actually typed "Message" in this session, keep it editable
        val typedHintSession = TextEditHelper.EditSessionState(
            windowId = 15,
            viewIdResourceName = viewId,
            preText = "Messag",
            committedText = "Message",
            caretPos = 7,
            updatedAtMs = 2100L
        )
        val genuineText = TextEditHelper.extractEffectiveEditableText(
            rawText = "Message",
            hintText = "Message",
            isShowingHint = false,
            selStart = 7,
            selEnd = 7,
            session = typedHintSession,
            windowId = 15,
            viewIdResourceName = viewId
        )
        assertEquals("Message", genuineText)
    }

    @Test
    fun selectsProperTextInjectionStrategyAcrossStandardAndCustomInputs() {
        // Standard EditText / Compose field with ACTION_SET_TEXT support
        assertEquals(
            TextEditHelper.TextInjectionStrategy.SET_TEXT,
            TextEditHelper.chooseTextInjectionStrategy(
                isEditable = true,
                supportsSetText = true,
                supportsPaste = true,
                isFocused = true
            )
        )

        // Custom / WebView / Flutter / Compose node that rejects SET_TEXT but supports PASTE
        assertEquals(
            TextEditHelper.TextInjectionStrategy.CLIPBOARD_PASTE,
            TextEditHelper.chooseTextInjectionStrategy(
                isEditable = false,
                supportsSetText = false,
                supportsPaste = true,
                isFocused = true
            )
        )

        // Editable focused node that doesn't advertise explicit actions still tries SET_TEXT (+ paste fallback)
        assertEquals(
            TextEditHelper.TextInjectionStrategy.SET_TEXT,
            TextEditHelper.chooseTextInjectionStrategy(
                isEditable = true,
                supportsSetText = false,
                supportsPaste = false,
                isFocused = true
            )
        )

        // Non-editable unfocused view with no text or paste actions
        assertEquals(
            TextEditHelper.TextInjectionStrategy.NONE,
            TextEditHelper.chooseTextInjectionStrategy(
                isEditable = false,
                supportsSetText = false,
                supportsPaste = false,
                isFocused = false
            )
        )

        // When SET_TEXT was observed to be silently ignored, switch directly to CLIPBOARD_PASTE
        assertEquals(
            TextEditHelper.TextInjectionStrategy.CLIPBOARD_PASTE,
            TextEditHelper.chooseTextInjectionStrategy(
                isEditable = true,
                supportsSetText = true,
                supportsPaste = true,
                isFocused = true,
                setTextKnownIgnored = true
            )
        )

        // Focused custom input hint without advertised actions still attempts SET_TEXT (+ paste fallback)
        assertEquals(
            TextEditHelper.TextInjectionStrategy.SET_TEXT,
            TextEditHelper.chooseTextInjectionStrategy(
                isEditable = false,
                supportsSetText = false,
                supportsPaste = false,
                isFocused = true,
                hasInputHint = true
            )
        )
    }

    @Test
    fun composeNodeSignaturePreventsSessionLeakageAcrossFields() {
        val session = TextEditHelper.EditSessionState(
            windowId = 77,
            viewIdResourceName = null,
            preText = "",
            committedText = "hello",
            caretPos = 5,
            updatedAtMs = 1000L,
            nodeSignature = "EditText@0,100,800,180"
        )

        val sameField = TextEditHelper.resolveEffectiveEditState(
            liveText = "",
            liveStart = 0,
            liveEnd = 0,
            windowId = 77,
            viewIdResourceName = null,
            session = session,
            nowMs = 1100L,
            isBrowserInput = false,
            nodeSignature = "EditText@0,100,800,180"
        )
        assertEquals(Triple("hello", 5, 5), sameField)

        val differentComposeField = TextEditHelper.resolveEffectiveEditState(
            liveText = "",
            liveStart = 0,
            liveEnd = 0,
            windowId = 77,
            viewIdResourceName = null,
            session = session,
            nowMs = 1100L,
            isBrowserInput = false,
            nodeSignature = "EditText@81,708,784,772"
        )
        assertEquals(Triple("", 0, 0), differentComposeField)
    }

    @Test
    fun detectsSilentSetTextRejectionAndResolvesShiftEnterCorrectly() {
        assertTrue(
            TextEditHelper.shouldVerifySetTextAsync(
                performReturned = true,
                refreshed = true,
                refreshedText = "",
                preText = "",
                intendedText = "h",
                supportsPaste = true
            )
        )
        assertFalse(
            TextEditHelper.shouldVerifySetTextAsync(
                performReturned = true,
                refreshed = true,
                refreshedText = "h",
                preText = "",
                intendedText = "h",
                supportsPaste = true
            )
        )
        assertFalse(
            TextEditHelper.shouldVerifySetTextAsync(
                performReturned = false,
                refreshed = true,
                refreshedText = "",
                preText = "",
                intendedText = "h",
                supportsPaste = true
            )
        )

        assertEquals(
            TextEditHelper.EnterResolution.INSERT_NEWLINE,
            TextEditHelper.resolveEnterAction(shift = true, isMultiLine = true, supportsImeEnter = true)
        )
        assertEquals(
            TextEditHelper.EnterResolution.INSERT_NEWLINE,
            TextEditHelper.resolveEnterAction(shift = true, isMultiLine = false, supportsImeEnter = true)
        )
        assertEquals(
            TextEditHelper.EnterResolution.IME_ENTER,
            TextEditHelper.resolveEnterAction(shift = false, isMultiLine = true, supportsImeEnter = true)
        )
        assertEquals(
            TextEditHelper.EnterResolution.INSERT_NEWLINE,
            TextEditHelper.resolveEnterAction(shift = false, isMultiLine = true, supportsImeEnter = false)
        )
    }

    @Test
    fun stripsPlaceholderExposedInTextWhenHintIsNullAndShowingHintFalse() {
        val sig = "android.widget.EditText@com.whatsapp:id/entry"
        val viewId = "com.whatsapp:id/entry"

        // Exact live WhatsApp empty field state: text="Message", hintText=null, isShowingHint=false,
        // sel=(-1,-1), supportsSetSelection=false
        val initial = TextEditHelper.extractEffectiveEditableText(
            rawText = "Message",
            hintText = null,
            isShowingHint = false,
            selStart = -1,
            selEnd = -1,
            session = null,
            windowId = 31,
            viewIdResourceName = viewId,
            nodeSignature = sig,
            isEditable = true,
            isFocused = true,
            supportsSetSelection = false
        )
        assertEquals("", initial)
        assertEquals(
            "Message",
            TextEditHelper.detectPlaceholderText(
                rawText = "Message",
                hintText = null,
                isShowingHint = false,
                selStart = -1,
                selEnd = -1,
                session = null,
                windowId = 31,
                viewIdResourceName = viewId,
                nodeSignature = sig,
                isEditable = true,
                isFocused = true,
                supportsSetSelection = false
            )
        )

        // First keystroke 'h' produces "h" (never "Messageh")
        val firstEdit = TextEditHelper.insertAtSelection(initial, 0, 0, "h")
        assertEquals("h", firstEdit.newText)

        // Rapid second keystroke 'e' when node snapshot is briefly stale and still shows placeholder
        val sessionAfterH = TextEditHelper.EditSessionState(
            windowId = 31,
            viewIdResourceName = viewId,
            preText = "",
            committedText = "h",
            caretPos = 1,
            updatedAtMs = 1000L,
            nodeSignature = sig,
            placeholderText = "Message"
        )
        val staleLive = TextEditHelper.extractEffectiveEditableText(
            rawText = "Message",
            hintText = null,
            isShowingHint = false,
            selStart = -1,
            selEnd = -1,
            session = sessionAfterH,
            windowId = 31,
            viewIdResourceName = viewId,
            nodeSignature = sig,
            isEditable = true,
            isFocused = true,
            supportsSetSelection = false
        )
        val resolvedSecond = TextEditHelper.resolveEffectiveEditState(
            liveText = staleLive,
            liveStart = 0,
            liveEnd = 0,
            windowId = 31,
            viewIdResourceName = viewId,
            session = sessionAfterH,
            nowMs = 1080L,
            isBrowserInput = false,
            nodeSignature = sig
        )
        assertEquals(Triple("h", 1, 1), resolvedSecond)
        assertEquals(
            "he",
            TextEditHelper.insertAtSelection(resolvedSecond.first, resolvedSecond.second, resolvedSecond.third, "e").newText
        )

        // Custom field reporting sel=(0,0) with no ACTION_SET_SELECTION and null hint
        assertEquals(
            "",
            TextEditHelper.extractEffectiveEditableText(
                rawText = "Type a message",
                hintText = null,
                isShowingHint = false,
                selStart = 0,
                selEnd = 0,
                session = null,
                windowId = 32,
                viewIdResourceName = null,
                nodeSignature = "EditText@0,100",
                isEditable = true,
                isFocused = true,
                supportsSetSelection = false
            )
        )
    }

    @Test
    fun preservesExistingUserMessageWhenCaretAtStartOrEndAndHandlesClearToPlaceholder() {
        val sig = "android.widget.EditText@com.whatsapp:id/entry"
        val viewId = "com.whatsapp:id/entry"

        // Populated WhatsApp draft with caret at start (0,0) must NOT be treated as placeholder
        assertEquals(
            "hello",
            TextEditHelper.extractEffectiveEditableText(
                rawText = "hello",
                hintText = "Message",
                isShowingHint = false,
                selStart = 0,
                selEnd = 0,
                session = null,
                windowId = 31,
                viewIdResourceName = viewId,
                nodeSignature = sig,
                isEditable = true,
                isFocused = true,
                supportsSetSelection = true
            )
        )

        // Populated field in an app with hintText=null and caret at (0,0) + ACTION_SET_SELECTION
        assertEquals(
            "existing text",
            TextEditHelper.extractEffectiveEditableText(
                rawText = "existing text",
                hintText = null,
                isShowingHint = false,
                selStart = 0,
                selEnd = 0,
                session = null,
                windowId = 35,
                viewIdResourceName = null,
                nodeSignature = "EditText@10,20",
                isEditable = true,
                isFocused = true,
                supportsSetSelection = true
            )
        )

        // After user deletes all text back to "", WhatsApp re-renders "Message" with null hint & (-1,-1)
        val cleared = TextEditHelper.EditSessionState(
            windowId = 31,
            viewIdResourceName = viewId,
            preText = "h",
            committedText = "",
            caretPos = 0,
            updatedAtMs = 2000L,
            nodeSignature = sig,
            placeholderText = "Message"
        )
        assertEquals(
            "",
            TextEditHelper.extractEffectiveEditableText(
                rawText = "Message",
                hintText = null,
                isShowingHint = false,
                selStart = -1,
                selEnd = -1,
                session = cleared,
                windowId = 31,
                viewIdResourceName = viewId,
                nodeSignature = sig,
                isEditable = true,
                isFocused = true,
                supportsSetSelection = false
            )
        )
    }

    @Test
    fun preservesSurrogatePairsDuringEmojiInsertionAndBackspace() {
        val inserted = TextEditHelper.insertAtSelection("hi ", 3, 3, "🚀")
        assertEquals("hi 🚀", inserted.newText)
        assertEquals(5, inserted.cursorStart)

        val deleted = TextEditHelper.backspaceAtSelection(inserted.newText, inserted.cursorStart, inserted.cursorEnd)
        assertTrue(deleted.changed)
        assertEquals("hi ", deleted.newText)
        assertEquals(3, deleted.cursorStart)
    }

    @Test
    fun undoHistoryIsolatesWindowsAndEnforcesCapacityLimit() {
        val history = TextEditHelper.UndoHistory(maxEntries = 3)
        history.push(TextEditHelper.UndoSnapshot(windowId = 1, previousText = "one", selStart = 3, selEnd = 3))
        history.push(TextEditHelper.UndoSnapshot(windowId = 1, previousText = "two", selStart = 3, selEnd = 3))
        history.push(TextEditHelper.UndoSnapshot(windowId = 1, previousText = "three", selStart = 5, selEnd = 5))
        history.push(TextEditHelper.UndoSnapshot(windowId = 2, previousText = "other", selStart = 5, selEnd = 5))

        assertEquals("other", history.popForWindow(2)?.previousText)
        assertEquals("three", history.popForWindow(1)?.previousText)
        assertEquals("two", history.popForWindow(1)?.previousText)
        assertEquals(null, history.popForWindow(1))
    }

    @Test
    fun computesWordByWordCtrlArrowNavigationCleanly() {
        val text = "alpha beta gamma"
        val left = TextEditHelper.computeCaretNavigation(
            text, 10, 10, KeyShortcutMapper.AccessibilityAction.NAV_LEFT, shift = false, ctrl = true
        )
        assertEquals(Pair(6, 6), left)

        val rightSel = TextEditHelper.computeCaretNavigation(
            text, 0, 0, KeyShortcutMapper.AccessibilityAction.NAV_RIGHT, shift = true, ctrl = true
        )
        assertEquals(Pair(0, 6), rightSel)
    }

    @Test
    fun backspaceAndDeleteHandleSelectedRangesCleanly() {
        val bsRange = TextEditHelper.backspaceAtSelection("hello world", 5, 11)
        assertTrue(bsRange.changed)
        assertEquals("hello", bsRange.newText)
        assertEquals(5, bsRange.cursorStart)

        val delRange = TextEditHelper.deleteForwardAtSelection("hello world", 0, 6)
        assertTrue(delRange.changed)
        assertEquals("world", delRange.newText)
        assertEquals(0, delRange.cursorStart)
    }

    @Test
    fun lineHomeAndLineEndNavigationStayWithinBounds() {
        val navHome = TextEditHelper.computeCaretNavigation(
            "abc", 2, 2, KeyShortcutMapper.AccessibilityAction.NAV_HOME, shift = true, ctrl = false
        )
        assertEquals(Pair(0, 2), navHome)

        val navEnd = TextEditHelper.computeCaretNavigation(
            "abc", 1, 1, KeyShortcutMapper.AccessibilityAction.NAV_END, shift = false, ctrl = false
        )
        assertEquals(Pair(3, 3), navEnd)
    }

    @Test
    fun insertAtSelectionReplacesReversedSelectionBoundsSafely() {
        val r = TextEditHelper.insertAtSelection("abcdef", 5, 2, "Z")
        assertEquals("abZf", r.newText)
        assertEquals(3, r.cursorStart)
        assertEquals(3, r.cursorEnd)
    }

    @Test
    fun normalizeSelectionClampsNegativeAndInvertedIndices() {
        assertEquals(Pair(5, 5), TextEditHelper.normalizeSelection(5, -1, 3))
        assertEquals(Pair(2, 5), TextEditHelper.normalizeSelection(5, 99, 2))
        assertEquals(Pair(0, 0), TextEditHelper.normalizeSelection(-3, 0, 1))
    }

    @Test
    fun undoHistoryRespectsMaxEntriesLimit() {
        val history = TextEditHelper.UndoHistory(maxEntries = 2)
        history.push(TextEditHelper.UndoSnapshot(1, "a", 1, 1))
        history.push(TextEditHelper.UndoSnapshot(1, "ab", 2, 2))
        history.push(TextEditHelper.UndoSnapshot(1, "abc", 3, 3))
        assertEquals("abc", history.popForWindow(1)!!.previousText)
        assertEquals("ab", history.popForWindow(1)!!.previousText)
        assertEquals(null, history.popForWindow(1))
    }

    @Test
    fun undoHistoryPrioritizesMatchingWindowIdBeforeFallback() {
        val history = TextEditHelper.UndoHistory(maxEntries = 4)
        history.push(TextEditHelper.UndoSnapshot(10, "win10", 5, 5))
        history.push(TextEditHelper.UndoSnapshot(20, "win20", 5, 5))
        assertEquals("win10", history.popForWindow(10)!!.previousText)
        assertEquals("win20", history.popForWindow(10)!!.previousText)
        assertEquals(null, history.popForWindow(10))
    }

    @Test
    fun deleteForwardAtEndOfTextIsNoOp() {
        val res = TextEditHelper.deleteForwardAtSelection("hello", 5, 5)
        assertFalse(res.changed)
        assertEquals("hello", res.newText)
    }

    @Test
    fun insertAtSelectionHandlesEmptyInsertionGracefully() {
        val res = TextEditHelper.insertAtSelection("hello", 2, 2, "")
        assertEquals("hello", res.newText)
        assertEquals(2, res.cursorStart)
    }

    @Test
    fun ctrlRightAtEndOfTextStaysClampedAtLength() {
        val nav = TextEditHelper.computeCaretNavigation(
            "hello", 5, 5, KeyShortcutMapper.AccessibilityAction.NAV_RIGHT, shift = false, ctrl = true
        )
        assertEquals(Pair(5, 5), nav)
    }

    @Test
    fun ctrlLeftAtStartOfTextStaysClampedAtZero() {
        val nav = TextEditHelper.computeCaretNavigation(
            "hello", 0, 0, KeyShortcutMapper.AccessibilityAction.NAV_LEFT, shift = false, ctrl = true
        )
        assertEquals(Pair(0, 0), nav)
    }

    @Test
    fun extractEffectiveEditableTextPreservesRealUserTextWhenHintDiffers() {
        val eff = TextEditHelper.extractEffectiveEditableText(
            rawText = "nethrlink.dev",
            hintText = "Search or type web address",
            isShowingHint = false,
            selStart = 13,
            selEnd = 13
        )
        assertEquals("nethrlink.dev", eff)
    }

    @Test
    fun backspaceWithSelectedRangeDeletesEntireSelection() {
        val res = TextEditHelper.backspaceAtSelection("abcdef", 1, 4)
        assertTrue(res.changed)
        assertEquals("aef", res.newText)
        assertEquals(1, res.cursorStart)
    }
}
