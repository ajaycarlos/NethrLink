package com.nethrlink.app

import android.view.Surface
import com.nethrlink.app.overlay.DisplayBoundsHelper
import org.junit.Assert.assertEquals
import org.junit.Test

class DisplayBoundsHelperTest {

    @Test
    fun surfaceRotationMapsAllFourAngles() {
        assertEquals(0, DisplayBoundsHelper.surfaceRotationToDegrees(Surface.ROTATION_0))
        assertEquals(90, DisplayBoundsHelper.surfaceRotationToDegrees(Surface.ROTATION_90))
        assertEquals(180, DisplayBoundsHelper.surfaceRotationToDegrees(Surface.ROTATION_180))
        assertEquals(270, DisplayBoundsHelper.surfaceRotationToDegrees(Surface.ROTATION_270))
        assertEquals(0, DisplayBoundsHelper.surfaceRotationToDegrees(-1))
    }

    @Test
    fun normalizeOrientationHandlesWraparoundAndInvalidValues() {
        assertEquals(0, DisplayBoundsHelper.normalizeOrientationDegrees(0))
        assertEquals(90, DisplayBoundsHelper.normalizeOrientationDegrees(90))
        assertEquals(180, DisplayBoundsHelper.normalizeOrientationDegrees(180))
        assertEquals(270, DisplayBoundsHelper.normalizeOrientationDegrees(270))
        assertEquals(0, DisplayBoundsHelper.normalizeOrientationDegrees(360))
        assertEquals(90, DisplayBoundsHelper.normalizeOrientationDegrees(450))
        assertEquals(270, DisplayBoundsHelper.normalizeOrientationDegrees(-90))
        assertEquals(0, DisplayBoundsHelper.normalizeOrientationDegrees(45))
    }

    @Test
    fun toNaturalDisplaySizeWorksForPortraitNaturalDevicesAcrossAllRotations() {
        // Xiaomi M2006C3LII (720x1600 natural portrait)
        assertEquals(Pair(720, 1600), DisplayBoundsHelper.toNaturalDisplaySize(720, 1600, 0))
        assertEquals(Pair(720, 1600), DisplayBoundsHelper.toNaturalDisplaySize(1600, 720, 90))
        assertEquals(Pair(720, 1600), DisplayBoundsHelper.toNaturalDisplaySize(720, 1600, 180))
        assertEquals(Pair(720, 1600), DisplayBoundsHelper.toNaturalDisplaySize(1600, 720, 270))

        // Samsung SM-X115 (800x1340 natural portrait)
        assertEquals(Pair(800, 1340), DisplayBoundsHelper.toNaturalDisplaySize(800, 1340, 0))
        assertEquals(Pair(800, 1340), DisplayBoundsHelper.toNaturalDisplaySize(1340, 800, 90))
        assertEquals(Pair(800, 1340), DisplayBoundsHelper.toNaturalDisplaySize(800, 1340, 180))
        assertEquals(Pair(800, 1340), DisplayBoundsHelper.toNaturalDisplaySize(1340, 800, 270))
    }

    @Test
    fun toNaturalDisplaySizeWorksForLandscapeNaturalTabletsAcrossAllRotations() {
        // Landscape-natural tablet (1600x1000 at 0 deg)
        assertEquals(Pair(1600, 1000), DisplayBoundsHelper.toNaturalDisplaySize(1600, 1000, 0))
        assertEquals(Pair(1600, 1000), DisplayBoundsHelper.toNaturalDisplaySize(1000, 1600, 90))
        assertEquals(Pair(1600, 1000), DisplayBoundsHelper.toNaturalDisplaySize(1600, 1000, 180))
        assertEquals(Pair(1600, 1000), DisplayBoundsHelper.toNaturalDisplaySize(1000, 1600, 270))
    }
}
