package com.nethrlink.app

import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import com.nethrlink.app.net.NethrDiagLog
import com.nethrlink.app.ui.NethrLinks
import com.nethrlink.app.ui.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NethrUiLinkTest {

    @Test
    fun githubReleasesQrEncodesOfficialReleasesUrl() {
        assertEquals(
            "https://github.com/ajaycarlos/NethrLink/releases",
            NethrLinks.GITHUB_RELEASES_URL
        )
        val matrix = QRCodeWriter().encode(
            NethrLinks.GITHUB_RELEASES_URL,
            BarcodeFormat.QR_CODE,
            256,
            256
        )
        assertEquals(256, matrix.width)
        assertEquals(256, matrix.height)
        var darkModules = 0
        for (y in 0 until matrix.height) {
            for (x in 0 until matrix.width) {
                if (matrix.get(x, y)) darkModules++
            }
        }
        assertTrue("Expected non-trivial QR matrix modules", darkModules > 500)
    }

    @Test
    fun githubReleasesDisplayMatchesCanonicalPath() {
        assertEquals("github.com/ajaycarlos/NethrLink/releases", NethrLinks.GITHUB_RELEASES_DISPLAY)
        assertTrue(NethrLinks.GITHUB_RELEASES_URL.endsWith(NethrLinks.GITHUB_RELEASES_DISPLAY))
    }

    @Test
    fun themeModePrefsRoundTripWithDarkDefault() {
        assertEquals(ThemeMode.DARK, ThemeMode.fromPref(null))
        assertEquals(ThemeMode.DARK, ThemeMode.fromPref("invalid"))
        assertEquals(ThemeMode.DARK, ThemeMode.fromPref("dark"))
        assertEquals(ThemeMode.LIGHT, ThemeMode.fromPref("LIGHT"))
        assertEquals(ThemeMode.SYSTEM, ThemeMode.fromPref("system"))
        assertEquals("10.0.0", NethrLinks.APP_VERSION)
        assertEquals(21, NethrLinks.VERSION_CODE)
        assertTrue(NethrLinks.PRIVACY_POLICY_URL.endsWith("/PRIVACY.md"))
    }

    @Test
    fun diagLogCapsEntriesAndClearsCleanly() {
        NethrDiagLog.clear()
        for (i in 1..175) {
            NethrDiagLog.append("Test", "msg-$i", timestampMs = 1_700_000_000_000L + i)
        }
        val entries = NethrDiagLog.entries.value
        assertEquals(150, entries.size)
        assertTrue(entries.first().endsWith("msg-26"))
        assertTrue(entries.last().endsWith("msg-175"))
        NethrDiagLog.clear()
        assertTrue(NethrDiagLog.entries.value.isEmpty())
    }
}
