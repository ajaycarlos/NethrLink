package com.nethrlink.app.net

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

data class TransferHistoryEntry(
    val timestampMs: Long,
    val direction: TransferDirection,
    val deviceName: String,
    val fileName: String,
    val totalBytes: Long,
    val completed: Boolean,
    val savedUriString: String = ""
)

object TransferHistoryStore {
    private const val PREFS_NAME = "nethrlink_transfer_history"
    private const val KEY_ENTRIES = "entries_json"
    private const val MAX_ENTRIES = 200

    private val lock = Any()
    private var loaded = false
    private val _entries = MutableStateFlow<List<TransferHistoryEntry>>(emptyList())
    val entries: StateFlow<List<TransferHistoryEntry>> = _entries.asStateFlow()

    fun ensureLoaded(context: Context) {
        synchronized(lock) {
            if (loaded) return
            loaded = true
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val raw = prefs.getString(KEY_ENTRIES, null).orEmpty()
            _entries.value = decode(raw)
        }
    }

    fun record(context: Context, progress: FileTransferProgress) {
        if (!progress.completed && !progress.failed) return
        val appCtx = context.applicationContext
        synchronized(lock) {
            if (!loaded) {
                loaded = true
                val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                _entries.value = decode(prefs.getString(KEY_ENTRIES, null).orEmpty())
            }
            val entry = TransferHistoryEntry(
                timestampMs = if (progress.timestampMs > 0L) progress.timestampMs else System.currentTimeMillis(),
                direction = progress.direction,
                deviceName = progress.peerName.ifBlank { "PC" },
                fileName = progress.fileName,
                totalBytes = maxOf(progress.totalBytes, progress.bytesTransferred),
                completed = progress.completed,
                savedUriString = progress.savedUriString
            )
            val updated = (listOf(entry) + _entries.value).take(MAX_ENTRIES)
            _entries.value = updated
            persist(appCtx, updated)
        }
    }

    fun clear(context: Context) {
        val appCtx = context.applicationContext
        synchronized(lock) {
            loaded = true
            _entries.value = emptyList()
            appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .remove(KEY_ENTRIES)
                .apply()
        }
    }

    private fun persist(context: Context, list: List<TransferHistoryEntry>) {
        val arr = JSONArray()
        for (e in list) {
            val obj = JSONObject()
                .put("t", e.timestampMs)
                .put("d", if (e.direction == TransferDirection.OUTGOING) "S" else "R")
                .put("dev", e.deviceName)
                .put("f", e.fileName)
                .put("b", e.totalBytes)
                .put("ok", e.completed)
                .put("u", e.savedUriString)
            arr.put(obj)
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_ENTRIES, arr.toString())
            .apply()
    }

    internal fun decode(raw: String): List<TransferHistoryEntry> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            val out = ArrayList<TransferHistoryEntry>(minOf(arr.length(), MAX_ENTRIES))
            for (i in 0 until minOf(arr.length(), MAX_ENTRIES)) {
                val obj = arr.optJSONObject(i) ?: continue
                out.add(
                    TransferHistoryEntry(
                        timestampMs = obj.optLong("t", 0L),
                        direction = if (obj.optString("d") == "R") TransferDirection.INCOMING else TransferDirection.OUTGOING,
                        deviceName = obj.optString("dev", "PC"),
                        fileName = obj.optString("f", "file"),
                        totalBytes = obj.optLong("b", 0L),
                        completed = obj.optBoolean("ok", true),
                        savedUriString = obj.optString("u", "")
                    )
                )
            }
            out
        }.getOrDefault(emptyList())
    }
}
