package com.nethrlink.app.net

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest

enum class TransferDirection {
    OUTGOING,
    INCOMING
}

data class FileTransferProgress(
    val transferId: Long,
    val fileName: String,
    val direction: TransferDirection,
    val bytesTransferred: Long,
    val totalBytes: Long,
    val completed: Boolean = false,
    val failed: Boolean = false,
    val message: String = "",
    val savedUriString: String = ""
)

data class OutgoingFileSource(
    val fileName: String,
    val mimeType: String,
    val fileSize: Long,
    val openStream: () -> InputStream?
)

interface IncomingFileSink {
    fun write(bytes: ByteArray, length: Int)
    fun commit(): String
    fun abort()
}

object FileTransferHelper {

    fun sanitizeFileName(raw: String): String {
        val base = raw.substringAfterLast('/').substringAfterLast('\\')
        val clean = buildString(base.length) {
            for (ch in base) {
                if (ch.code < 0x20 || ch in charArrayOf('/', '\\', ':', '*', '?', '"', '<', '>', '|')) {
                    append('_')
                } else {
                    append(ch)
                }
            }
        }
        return if (clean.isBlank() || clean == "." || clean == "..") "nethrlink_file" else clean
    }

    internal fun isPathInsideRoots(candidatePath: String, blockedRoots: Iterable<String>): Boolean {
        val resolved = runCatching { File(candidatePath).canonicalPath }.getOrNull() ?: return true
        return blockedRoots.any { root ->
            val cleanRoot = runCatching { File(root).canonicalPath }.getOrNull() ?: return@any false
            val prefix = if (cleanRoot.endsWith(File.separator)) cleanRoot else cleanRoot + File.separator
            resolved == cleanRoot || resolved.startsWith(prefix)
        }
    }

    fun readOutgoingFileSource(context: Context, uri: Uri): OutgoingFileSource? {
        if ("file".equals(uri.scheme, ignoreCase = true)) {
            val rawPath = uri.path
            if (rawPath.isNullOrBlank()) return null
            val blockedRoots = listOfNotNull(
                context.dataDir?.absolutePath,
                context.filesDir?.absolutePath,
                context.cacheDir?.absolutePath
            )
            if (isPathInsideRoots(rawPath, blockedRoots)) return null
        }
        val resolver = context.contentResolver
        var displayName: String? = null
        var size = -1L
        runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val nameIdx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = c.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0) displayName = c.getString(nameIdx)
                    if (sizeIdx >= 0 && !c.isNull(sizeIdx)) size = c.getLong(sizeIdx)
                }
            }
        }
        val name = sanitizeFileName(displayName ?: uri.lastPathSegment ?: "shared_file")
        val mime = resolver.getType(uri) ?: "application/octet-stream"
        if (size < 0L) {
            size = runCatching {
                resolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L
            }.getOrDefault(-1L)
        }
        if (size < 0L) {
            size = runCatching {
                resolver.openInputStream(uri)?.use { inp ->
                    val buf = ByteArray(8192)
                    var total = 0L
                    while (true) {
                        val n = inp.read(buf)
                        if (n <= 0) break
                        total += n
                    }
                    total
                } ?: -1L
            }.getOrDefault(-1L)
        }
        if (size < 0L) return null
        return OutgoingFileSource(
            fileName = name,
            mimeType = mime,
            fileSize = size,
            openStream = { resolver.openInputStream(uri) }
        )
    }

    fun openIncomingSink(context: Context, rawFileName: String, mimeType: String): IncomingFileSink? {
        val safeName = sanitizeFileName(rawFileName)
        val effectiveMime = mimeType.ifBlank { "application/octet-stream" }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, safeName)
                put(MediaStore.Downloads.MIME_TYPE, effectiveMime)
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/NethrLink")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val itemUri = runCatching {
                resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            }.getOrNull()
            if (itemUri != null) {
                val out = runCatching { resolver.openOutputStream(itemUri, "w") }.getOrNull()
                if (out != null) {
                    return object : IncomingFileSink {
                        override fun write(bytes: ByteArray, length: Int) {
                            out.write(bytes, 0, length)
                        }

                        override fun commit(): String {
                            runCatching { out.flush() }
                            runCatching { out.close() }
                            val doneValues = ContentValues().apply {
                                put(MediaStore.Downloads.IS_PENDING, 0)
                            }
                            runCatching { resolver.update(itemUri, doneValues, null, null) }
                            return itemUri.toString()
                        }

                        override fun abort() {
                            runCatching { out.close() }
                            runCatching { resolver.delete(itemUri, null, null) }
                        }
                    }
                } else {
                    runCatching { resolver.delete(itemUri, null, null) }
                }
            }
        }

        // Legacy API 26-28 or fallback
        val baseDir = runCatching {
            val pub = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            File(pub, "NethrLink").apply { mkdirs() }
        }.getOrNull()?.takeIf { it.exists() && it.canWrite() }
            ?: File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "NethrLink").apply { mkdirs() }

        val target = resolveUniqueFile(baseDir, safeName)
        val part = File(baseDir, "${target.name}.part")
        val fos = runCatching { FileOutputStream(part) }.getOrNull() ?: return null
        return object : IncomingFileSink {
            override fun write(bytes: ByteArray, length: Int) {
                fos.write(bytes, 0, length)
            }

            override fun commit(): String {
                runCatching { fos.flush() }
                runCatching { fos.close() }
                if (!part.renameTo(target)) {
                    part.copyTo(target, overwrite = true)
                    part.delete()
                }
                MediaScannerConnection.scanFile(context, arrayOf(target.absolutePath), arrayOf(effectiveMime), null)
                return Uri.fromFile(target).toString()
            }

            override fun abort() {
                runCatching { fos.close() }
                runCatching { part.delete() }
            }
        }
    }

    private fun resolveUniqueFile(dir: File, name: String): File {
        val initial = File(dir, name)
        if (!initial.exists()) return initial
        val dot = name.lastIndexOf('.')
        val stem = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        for (i in 1..9999) {
            val candidate = File(dir, "$stem ($i)$ext")
            if (!candidate.exists()) return candidate
        }
        return File(dir, "${stem}_${System.currentTimeMillis()}$ext")
    }

    fun newSha256(): MessageDigest = MessageDigest.getInstance("SHA-256")
}
