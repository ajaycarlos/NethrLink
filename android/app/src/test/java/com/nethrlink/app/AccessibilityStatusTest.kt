package com.nethrlink.app

import com.nethrlink.app.accessibility.NethrAccessibilityService
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AccessibilityStatusTest {

    private val pkg = "com.nethrlink.app"
    private val svc = "com.nethrlink.app.accessibility.NethrAccessibilityService"

    @Test
    fun `matches full component name in colon-separated list`() {
        val setting = "com.other.pkg/.OtherService:$pkg/$svc:com.third/com.third.Svc"
        assertTrue(NethrAccessibilityService.isEnabledInSettingsString(setting, pkg, svc))
    }

    @Test
    fun `matches shorthand component name`() {
        val setting = "$pkg/.accessibility.NethrAccessibilityService"
        assertTrue(NethrAccessibilityService.isEnabledInSettingsString(setting, pkg, svc))
    }

    @Test
    fun `rejects null blank or unrelated services`() {
        assertFalse(NethrAccessibilityService.isEnabledInSettingsString(null, pkg, svc))
        assertFalse(NethrAccessibilityService.isEnabledInSettingsString("   ", pkg, svc))
        assertFalse(
            NethrAccessibilityService.isEnabledInSettingsString(
                "com.nethrlink.app.debug/$svc:com.other/.accessibility.NethrAccessibilityService",
                pkg,
                svc
            )
        )
    }

    @Test
    fun `matches service entry regardless of position in colon delimited setting`() {
        val single = "$pkg/$svc"
        val end = "com.a/.Svc:$pkg/.accessibility.NethrAccessibilityService"
        assertTrue(NethrAccessibilityService.isEnabledInSettingsString(single, pkg, svc))
        assertTrue(NethrAccessibilityService.isEnabledInSettingsString(end, pkg, svc))
    }

    @Test
    fun `rejects partial prefix lookalike package names`() {
        val tricky = "com.nethrlink.app2/$svc:my.$pkg/.accessibility.NethrAccessibilityService"
        assertFalse(NethrAccessibilityService.isEnabledInSettingsString(tricky, pkg, svc))
    }
}
