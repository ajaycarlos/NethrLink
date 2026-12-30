package com.nethrlink.app

import android.view.KeyEvent
import com.nethrlink.app.accessibility.AdbInputBridge
import com.nethrlink.app.accessibility.KeyShortcutMapper
import com.nethrlink.app.proto.NethrProto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AdbInputBridgeTest {

    @Test
    fun buildsNativeKeyCommandsAndUnicodeFallbacksCleanly() {
        val keyDown = AdbInputBridge.buildKeyEventCommands(
            NethrProto.KeyEventPayload(
                keyCode = KeyShortcutMapper.HidKey.A,
                pressed = true,
                modifiers = KeyShortcutMapper.MOD_CTRL,
                unicodeCp = 0
            )
        )
        assertEquals(1, keyDown.size)
        assertTrue(keyDown[0].startsWith("KEY DOWN ${KeyEvent.KEYCODE_A} "))

        val unicodeCmds = AdbInputBridge.buildKeyEventCommands(
            NethrProto.KeyEventPayload(
                keyCode = 0,
                pressed = true,
                modifiers = 0,
                unicodeCp = 'é'.code
            )
        )
        assertEquals(listOf("TEXT é"), unicodeCmds)
    }

    @Test
    fun buildsMixedAsciiKeyStrokesAndEscapedUnicodeTextCommands() {
        val cmds = AdbInputBridge.buildTextCommands("hi é\n")
        assertEquals(9, cmds.size)
        assertEquals("KEY DOWN ${KeyEvent.KEYCODE_H} 0", cmds[0])
        assertEquals("KEY UP ${KeyEvent.KEYCODE_H} 0", cmds[1])
        assertEquals("KEY DOWN ${KeyEvent.KEYCODE_I} 0", cmds[2])
        assertEquals("KEY UP ${KeyEvent.KEYCODE_I} 0", cmds[3])
        assertEquals("KEY DOWN ${KeyEvent.KEYCODE_SPACE} 0", cmds[4])
        assertEquals("KEY UP ${KeyEvent.KEYCODE_SPACE} 0", cmds[5])
        assertEquals("TEXT é", cmds[6])
        assertEquals("KEY DOWN ${KeyEvent.KEYCODE_ENTER} 0", cmds[7])
        assertEquals("KEY UP ${KeyEvent.KEYCODE_ENTER} 0", cmds[8])
        val cmdsWithNewline = AdbInputBridge.buildTextCommands("a\n\t\\b")
        assertTrue(cmdsWithNewline.any { it.startsWith("KEY DOWN ${KeyEvent.KEYCODE_ENTER}") })
        assertTrue(cmdsWithNewline.any { it.startsWith("KEY DOWN ${KeyEvent.KEYCODE_TAB}") })
        assertEquals("a\\nb\\tc\\\\", AdbInputBridge.encodeBridgeText("a\nb\tc\\"))
    }

    @Test
    fun handlesEmptyTextModifierReleaseAndNonPrintableFiltering() {
        assertTrue(AdbInputBridge.buildTextCommands("").isEmpty())
        assertTrue(AdbInputBridge.buildTextCommands("\u0007\u007F").isEmpty())

        val shiftEnterUp = AdbInputBridge.buildKeyEventCommands(
            NethrProto.KeyEventPayload(
                keyCode = KeyShortcutMapper.HidKey.ENTER,
                pressed = false,
                modifiers = KeyShortcutMapper.MOD_SHIFT,
                unicodeCp = 0
            )
        )
        assertEquals(1, shiftEnterUp.size)
        assertTrue(shiftEnterUp[0].startsWith("KEY UP ${KeyEvent.KEYCODE_ENTER} "))
    }

    @Test
    fun buildsScrollCommandsAndFiltersZeroOrNonFiniteDeltas() {
        val scrollCmd = AdbInputBridge.buildScrollCommand(400f, 670f, -0.5f, 1.25f)
        assertEquals("SCROLL 400.0 670.0 -0.5000 1.2500", scrollCmd)

        assertEquals(null, AdbInputBridge.buildScrollCommand(400f, 670f, 0f, 0f))
        assertEquals(null, AdbInputBridge.buildScrollCommand(Float.NaN, 670f, 0f, 1f))
        assertEquals(null, AdbInputBridge.buildScrollCommand(400f, 670f, 0f, Float.POSITIVE_INFINITY))
    }

    @Test
    fun encodesCtrlAndShiftCombinationCommandsAccurately() {
        val copyCmds = AdbInputBridge.buildKeyEventCommands(
            NethrProto.KeyEventPayload(
                keyCode = KeyShortcutMapper.HidKey.C,
                pressed = true,
                modifiers = KeyShortcutMapper.MOD_CTRL,
                unicodeCp = 'c'.code
            )
        )
        assertEquals(1, copyCmds.size)
        val expectedMeta = KeyShortcutMapper.toAndroidMetaState(KeyShortcutMapper.MOD_CTRL)
        assertEquals("KEY DOWN ${KeyEvent.KEYCODE_C} $expectedMeta", copyCmds[0])

        val shiftEnterDown = AdbInputBridge.buildKeyEventCommands(
            NethrProto.KeyEventPayload(
                keyCode = KeyShortcutMapper.HidKey.ENTER,
                pressed = true,
                modifiers = KeyShortcutMapper.MOD_SHIFT,
                unicodeCp = '\n'.code
            )
        )
        assertEquals(1, shiftEnterDown.size)
        val shiftMeta = KeyShortcutMapper.toAndroidMetaState(KeyShortcutMapper.MOD_SHIFT)
        assertEquals("KEY DOWN ${KeyEvent.KEYCODE_ENTER} $shiftMeta", shiftEnterDown[0])
    }

    @Test
    fun buildsAltTabAndEscapeCommandsWithoutDroppingModifiers() {
        val altTab = AdbInputBridge.buildKeyEventCommands(
            NethrProto.KeyEventPayload(
                keyCode = KeyShortcutMapper.HidKey.TAB,
                pressed = true,
                modifiers = KeyShortcutMapper.MOD_ALT,
                unicodeCp = 0
            )
        )
        assertEquals(1, altTab.size)
        val altMeta = KeyShortcutMapper.toAndroidMetaState(KeyShortcutMapper.MOD_ALT)
        assertEquals("KEY DOWN ${KeyEvent.KEYCODE_TAB} $altMeta", altTab[0])

        val escUp = AdbInputBridge.buildKeyEventCommands(
            NethrProto.KeyEventPayload(
                keyCode = KeyShortcutMapper.HidKey.ESCAPE,
                pressed = false,
                modifiers = 0,
                unicodeCp = 0
            )
        )
        assertEquals(listOf("KEY UP ${KeyEvent.KEYCODE_ESCAPE} 0"), escUp)
    }

    @Test
    fun encodeBridgeTextEscapesNewlinesTabsAndBackslashesDeterministically() {
        assertEquals("line1\\nline2\\t\\\\end", AdbInputBridge.encodeBridgeText("line1\nline2\t\\end"))
    }

    @Test
    fun filterNonFiniteCoordinatesFromDispatchSwipe() {
        assertEquals(null, AdbInputBridge.buildScrollCommand(Float.NaN, 100f, 1f, 0f))
        assertEquals(null, AdbInputBridge.buildScrollCommand(100f, Float.NEGATIVE_INFINITY, 0f, 1f))
    }

    @Test
    fun stripsC0ControlCharactersInTextBridgeCommands() {
        assertTrue(AdbInputBridge.buildTextCommands("\u0001\u0002\u001B").isEmpty())
        val mixed = AdbInputBridge.buildTextCommands("a\u0003b")
        assertEquals(4, mixed.size)
        assertEquals("KEY DOWN ${KeyEvent.KEYCODE_A} 0", mixed[0])
        assertEquals("KEY UP ${KeyEvent.KEYCODE_A} 0", mixed[1])
        assertEquals("KEY DOWN ${KeyEvent.KEYCODE_B} 0", mixed[2])
        assertEquals("KEY UP ${KeyEvent.KEYCODE_B} 0", mixed[3])
    }

    @Test
    fun buildsPointerCommandsAndRejectsInvalidActionsOrNonFiniteCoords() {
        assertEquals("PTR DOWN 412.5 680.0", AdbInputBridge.buildPointerCommand("DOWN", 412.5f, 680f))
        assertEquals("PTR MOVE 420.0 690.5", AdbInputBridge.buildPointerCommand("MOVE", 420f, 690.5f))
        assertEquals("PTR UP 420.0 690.5", AdbInputBridge.buildPointerCommand("UP", 420f, 690.5f))
        assertEquals("PTR CANCEL 420.0 690.5", AdbInputBridge.buildPointerCommand("CANCEL", 420f, 690.5f))

        assertEquals(null, AdbInputBridge.buildPointerCommand("HOVER", 100f, 100f))
        assertEquals(null, AdbInputBridge.buildPointerCommand("DOWN", Float.NaN, 100f))
        assertEquals(null, AdbInputBridge.buildPointerCommand("UP", 100f, Float.POSITIVE_INFINITY))
    }

    @Test
    fun buildsHorizontalScrollCommandsWithSignedNotches() {
        val cmdPos = AdbInputBridge.buildScrollCommand(400f, 670f, 1.25f, 0f)
        assertEquals("SCROLL 400.0 670.0 1.2500 0.0000", cmdPos)
        val cmdNeg = AdbInputBridge.buildScrollCommand(400f, 670f, -1.25f, 0f)
        assertEquals("SCROLL 400.0 670.0 -1.2500 0.0000", cmdNeg)
    }

    @Test
    fun rejectsSubThresholdMicroScrollCommands() {
        assertEquals(null, AdbInputBridge.buildScrollCommand(400f, 670f, 0.00001f, -0.00001f))
    }

    @Test
    fun buildsPointerCancelAndRejectsBlankAction() {
        assertEquals("PTR CANCEL 10.0 20.0", AdbInputBridge.buildPointerCommand("CANCEL", 10f, 20f))
        assertEquals(null, AdbInputBridge.buildPointerCommand("", 10f, 20f))
    }

    @Test
    fun encodesCarriageReturnsAndTabsInBridgeText() {
        assertEquals("a\\rb\\tc", AdbInputBridge.encodeBridgeText("a\rb\tc"))
    }

    @Test
    fun buildsFunctionKeyCommandsForSystemShortcuts() {
        val homeCmd = AdbInputBridge.buildKeyEventCommands(
            NethrProto.KeyEventPayload(
                keyCode = KeyShortcutMapper.HidKey.HOME,
                pressed = true,
                modifiers = 0,
                unicodeCp = 0
            )
        )
        assertEquals(listOf("KEY DOWN ${KeyEvent.KEYCODE_MOVE_HOME} 0"), homeCmd)
    }

    @Test
    fun ignoresUnknownKeyReleaseWithoutUnicodeFallback() {
        val unknownUp = AdbInputBridge.buildKeyEventCommands(
            NethrProto.KeyEventPayload(
                keyCode = 0,
                pressed = false,
                modifiers = 0,
                unicodeCp = 'z'.code
            )
        )
        assertTrue(unknownUp.isEmpty())
    }

    @Test
    fun buildsTextCommandsForMixedAsciiAndEmoji() {
        val cmds = AdbInputBridge.buildTextCommands("ok🚀")
        assertEquals(5, cmds.size)
        assertEquals("TEXT 🚀", cmds[4])
    }

    @Test
    fun buildsArrowKeyDownAndUpCommands() {
        val leftDown = AdbInputBridge.buildKeyEventCommands(
            NethrProto.KeyEventPayload(KeyShortcutMapper.HidKey.LEFT, true, 0, 0)
        )
        val rightUp = AdbInputBridge.buildKeyEventCommands(
            NethrProto.KeyEventPayload(KeyShortcutMapper.HidKey.RIGHT, false, 0, 0)
        )
        assertEquals(listOf("KEY DOWN ${KeyEvent.KEYCODE_DPAD_LEFT} 0"), leftDown)
        assertEquals(listOf("KEY UP ${KeyEvent.KEYCODE_DPAD_RIGHT} 0"), rightUp)
    }

    @Test
    fun dampsRapidVerticalScrollNotchesWhileKeepingMicroTicksOneToOne() {
        assertEquals(-0.20f, AdbInputBridge.dampVerticalScrollNotches(-0.20f), 0.001f)
        assertEquals(0.35f, AdbInputBridge.dampVerticalScrollNotches(0.35f), 0.001f)

        val dampedBurst = AdbInputBridge.dampVerticalScrollNotches(-1.8f, isHighVelocitySpike = true)
        assertTrue("High-velocity vertical notch ($dampedBurst) should damp smoothly into -0.95..-0.45", dampedBurst in -0.95f..-0.45f)
    }

    @Test
    fun clearsVerticalScrollBacklogEpochOnDirectionFlip() {
        val before = AdbInputBridge.currentVerticalScrollEpoch()
        AdbInputBridge.clearVerticalScrollBacklog()
        val after = AdbInputBridge.currentVerticalScrollEpoch()
        assertTrue("Expected vertical scroll epoch to advance ($after > $before)", after > before)
    }
}
