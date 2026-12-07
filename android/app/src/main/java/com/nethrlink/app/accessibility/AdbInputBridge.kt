package com.nethrlink.app.accessibility

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.PrintWriter
import java.net.InetSocketAddress
import java.net.Socket

/**
 * Optional companion bridge for privileged ADB/Wireless Debugging input injection.
 * When a user runs the ADB helper daemon (`adb shell ...`) listening on 127.0.0.1:55129,
 * low-level InputManager / `input` commands execute outside standard Accessibility gesture limits.
 */
object AdbInputBridge {
    private const val BRIDGE_PORT = 55129

    suspend fun isBridgeAvailable(): Boolean = withContext(Dispatchers.IO) {
        try {
            Socket().use { s ->
                s.connect(InetSocketAddress("127.0.0.1", BRIDGE_PORT), 120)
                true
            }
        } catch (_: Exception) {
            false
        }
    }

    suspend fun sendCommand(cmd: String): Boolean = withContext(Dispatchers.IO) {
        try {
            Socket().use { s ->
                s.connect(InetSocketAddress("127.0.0.1", BRIDGE_PORT), 200)
                val pw = PrintWriter(s.getOutputStream(), true)
                pw.println(cmd)
                true
            }
        } catch (_: Exception) {
            false
        }
    }
}
