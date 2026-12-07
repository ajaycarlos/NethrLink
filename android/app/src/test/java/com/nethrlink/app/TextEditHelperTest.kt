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
}
