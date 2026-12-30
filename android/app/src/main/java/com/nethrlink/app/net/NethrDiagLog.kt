package com.nethrlink.app.net

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Local in-memory diagnostic ring buffer for user inspection and clipboard export.
 * Never written to external storage or transmitted off-device.
 */
object NethrDiagLog {
    private const val MAX_ENTRIES = 150
    private val lock = Any()
    private val buffer = ArrayList<String>(MAX_ENTRIES)
    private val _entries = MutableStateFlow<List<String>>(emptyList())
    val entries: StateFlow<List<String>> = _entries.asStateFlow()

    fun append(tag: String, message: String, timestampMs: Long = System.currentTimeMillis()) {
        val formatted = formatEntry(tag, message, timestampMs)
        synchronized(lock) {
            if (buffer.size >= MAX_ENTRIES) {
                buffer.removeAt(0)
            }
            buffer.add(formatted)
            _entries.value = buffer.toList()
        }
    }

    fun clear() {
        synchronized(lock) {
            buffer.clear()
            _entries.value = emptyList()
        }
    }

    internal fun formatEntry(tag: String, message: String, timestampMs: Long): String {
        val sdf = SimpleDateFormat("HH:mm:ss", Locale.US)
        return "[${sdf.format(Date(timestampMs))}] [$tag] $message"
    }
}
