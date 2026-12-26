package com.nethrlink.app

import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import com.nethrlink.app.ui.NethrLinks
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
}
