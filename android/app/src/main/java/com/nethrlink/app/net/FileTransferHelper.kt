package com.nethrlink.app.net

import android.app.DownloadManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import com.nethrlink.app.proto.NethrProto
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files
import java.security.MessageDigest
import java.util.Locale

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
    val savedUriString: String = "",
    val timestampMs: Long = System.currentTimeMillis(),
    val peerName: String = ""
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

    const val MAX_FILE_BYTES: Long = NethrProto.MAX_TRANSFER_FILE_BYTES

    enum class FileSafetyLevel { SAFE, WARNING, BLOCKED }
    enum class FileCollisionPolicy { RENAME, SKIP }
    data class FileSafetyCheck(val level: FileSafetyLevel, val reason: String)

    private val WARN_EXTENSIONS = setOf(
        ".exe", ".msi", ".bat", ".cmd", ".ps1", ".sh", ".vbs", ".js",
        ".jar", ".apk", ".scr", ".com", ".dmg", ".deb", ".rpm", ".appimage"
    )
    private val RESERVED_WIN_NAMES = setOf(
        "CON", "PRN", "AUX", "NUL",
        "COM1", "COM2", "COM3", "COM4", "COM5", "COM6", "COM7", "COM8", "COM9",
        "LPT1", "LPT2", "LPT3", "LPT4", "LPT5", "LPT6", "LPT7", "LPT8", "LPT9"
    )

    fun classifyFile(fileName: String, mimeType: String): FileSafetyCheck {
        if (fileName.isBlank()) return FileSafetyCheck(FileSafetyLevel.BLOCKED, "Empty file name")
        if (fileName.indexOf('\u0000') >= 0) return FileSafetyCheck(FileSafetyLevel.BLOCKED, "Invalid character in file name")
        val dot = fileName.lastIndexOf('.')
        val ext = if (dot >= 0) fileName.substring(dot).lowercase(Locale.US) else ""
        val mime = mimeType.lowercase(Locale.US)
        if (ext in WARN_EXTENSIONS) {
            return FileSafetyCheck(FileSafetyLevel.WARNING, "Warning: executable/script file ($ext)")
        }
        if (mime.contains("executable") || mime.contains("x-msdownload") ||
            mime.contains("android.package-archive") || mime.contains("x-sh")
        ) {
            return FileSafetyCheck(FileSafetyLevel.WARNING, "Warning: executable MIME type ($mime)")
        }
        return FileSafetyCheck(FileSafetyLevel.SAFE, "")
    }

    fun sanitizeFileName(raw: String): String {
        val base = raw.substringAfterLast('/').substringAfterLast('\\')
        val clean = buildString(base.length) {
            for (ch in base) {
                if (ch.code < 0x20 || ch.code == 0x7F || ch in charArrayOf('/', '\\', ':', '*', '?', '"', '<', '>', '|')) {
                    append('_')
                } else {
                    append(ch)
                }
            }
        }.trimEnd(' ', '.')
        var out = if (clean.isBlank() || clean == "." || clean == "..") "nethrlink_file" else clean
        val stem = out.substringBefore('.').uppercase(Locale.US)
        if (stem in RESERVED_WIN_NAMES) {
            out = "_$out"
        }
        if (out.length > 180) {
            val dot = out.lastIndexOf('.')
            out = if (dot > 0 && out.length - dot <= 16) {
                val ext = out.substring(dot)
                out.substring(0, 180 - ext.length) + ext
            } else {
                out.substring(0, 180)
            }
        }
        return out
    }

    internal fun guessMimeTypeFromName(fileName: String): String {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.US)
        if (ext.isEmpty()) return "*/*"
        val known = when (ext) {
            "png" -> "image/png"
            "jpg", "jpeg" -> "image/jpeg"
            "webp" -> "image/webp"
            "gif" -> "image/gif"
            "bmp" -> "image/bmp"
            "svg" -> "image/svg+xml"
            "mp4" -> "video/mp4"
            "mkv" -> "video/x-matroska"
            "webm" -> "video/webm"
            "mov" -> "video/quicktime"
            "avi" -> "video/x-msvideo"
            "mp3" -> "audio/mpeg"
            "wav" -> "audio/wav"
            "ogg" -> "audio/ogg"
            "flac" -> "audio/flac"
            "m4a" -> "audio/mp4"
            "pdf" -> "application/pdf"
            "txt", "log", "md", "csv" -> "text/plain"
            "json" -> "application/json"
            "zip" -> "application/zip"
            "doc" -> "application/msword"
            "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
            "xls" -> "application/vnd.ms-excel"
            "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
            "ppt" -> "application/vnd.ms-powerpoint"
            "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
            else -> null
        }
        return known ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "*/*"
    }

    fun openReceivedFile(context: Context, savedUriString: String, fileName: String): Boolean {
        if (savedUriString.isBlank()) {
            return revealReceivedFile(context, savedUriString, fileName)
        }
        val parsed = runCatching { Uri.parse(savedUriString) }.getOrNull() ?: return false
        val openUri: Uri = if ("file".equals(parsed.scheme, ignoreCase = true)) {
            val rawPath = parsed.path ?: return false
            val blockedRoots = listOfNotNull(
                context.dataDir?.absolutePath,
                context.filesDir?.absolutePath,
                context.cacheDir?.absolutePath
            )
            if (isPathInsideRoots(rawPath, blockedRoots)) return false
            val f = File(rawPath)
            if (!f.exists() || !f.isFile || runCatching { Files.isSymbolicLink(f.toPath()) }.getOrDefault(false)) {
                return false
            }
            runCatching {
                FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", f)
            }.getOrNull() ?: return false
        } else if ("content".equals(parsed.scheme, ignoreCase = true)) {
            parsed
        } else {
            return false
        }

        val resolverMime = runCatching { context.contentResolver.getType(openUri) }.getOrNull()
        val mimeType = if (!resolverMime.isNullOrBlank() && resolverMime != "application/octet-stream") {
            resolverMime
        } else {
            guessMimeTypeFromName(fileName)
        }

        val viewIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(openUri, mimeType)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooserTitle = when {
            mimeType.startsWith("image/") -> "Open image"
            mimeType.startsWith("video/") -> "Open video"
            mimeType.startsWith("audio/") -> "Play audio"
            else -> "Open with"
        }
        val launched = runCatching {
            val chooser = Intent.createChooser(viewIntent, chooserTitle).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(chooser)
            true
        }.getOrDefault(false)
        if (launched) return true

        // Fallback to wildcard chooser for unknown MIME types
        return runCatching {
            val fallback = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(openUri, "*/*")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(fallback, "Open with").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(chooser)
            true
        }.getOrDefault(false)
    }

    fun revealReceivedFile(context: Context, savedUriString: String, fileName: String): Boolean {
        val safeName = sanitizeFileName(fileName)
        // 1. Try opening Downloads/NethrLink folder targeted at the specific file via DocumentsUI
        runCatching {
            val docId = "primary:${Environment.DIRECTORY_DOWNLOADS}/NethrLink"
            val dirDocUri = DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", docId)
            val fileDocUri = DocumentsContract.buildDocumentUri(
                "com.android.externalstorage.documents",
                "$docId/$safeName"
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(dirDocUri, DocumentsContract.Document.MIME_TYPE_DIR)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    putExtra(
                        DocumentsContract.EXTRA_INITIAL_URI,
                        if (savedUriString.startsWith("content://")) Uri.parse(savedUriString) else fileDocUri
                    )
                }
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            if (intent.resolveActivity(context.packageManager) != null) {
                context.startActivity(intent)
                return true
            }
        }
        // 2. Try system Downloads app directly
        runCatching {
            val dlIntent = Intent(DownloadManager.ACTION_VIEW_DOWNLOADS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (dlIntent.resolveActivity(context.packageManager) != null) {
                context.startActivity(dlIntent)
                return true
            }
        }
        // 3. Fallback: open saved content URI directly
        if (savedUriString.isNotBlank()) {
            return runCatching {
                val viewIntent = Intent(Intent.ACTION_VIEW, Uri.parse(savedUriString)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(viewIntent)
                true
            }.getOrDefault(false)
        }
        return false
    }

    sealed class DeleteFileResult {
        data object Deleted : DeleteFileResult()
        data object Missing : DeleteFileResult()
        data class Failed(val reason: String) : DeleteFileResult()
    }

    fun deleteReceivedFile(context: Context, savedUriString: String, fileName: String): DeleteFileResult {
        if (savedUriString.isBlank()) {
            return DeleteFileResult.Missing
        }
        val uri = runCatching { Uri.parse(savedUriString) }.getOrNull()
            ?: return DeleteFileResult.Failed("Invalid file reference")

        if ("content".equals(uri.scheme, ignoreCase = true)) {
            return try {
                val deletedRows = context.contentResolver.delete(uri, null, null)
                if (deletedRows > 0) {
                    DeleteFileResult.Deleted
                } else {
                    val stillExists = runCatching {
                        context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { true } ?: false
                    }.getOrDefault(false)
                    if (!stillExists) {
                        DeleteFileResult.Missing
                    } else {
                        DeleteFileResult.Failed("File is locked or read-only")
                    }
                }
            } catch (se: SecurityException) {
                DeleteFileResult.Failed(se.message ?: "Permission denied")
            } catch (t: Throwable) {
                val msg = t.message.orEmpty()
                if (msg.contains("No such file", ignoreCase = true) ||
                    msg.contains("does not exist", ignoreCase = true) ||
                    msg.contains("ENOENT", ignoreCase = true)
                ) {
                    DeleteFileResult.Missing
                } else {
                    DeleteFileResult.Failed(msg.ifBlank { "Unable to delete $fileName" })
                }
            }
        }

        if ("file".equals(uri.scheme, ignoreCase = true)) {
            val rawPath = uri.path
            if (rawPath.isNullOrBlank()) return DeleteFileResult.Missing
            val blockedRoots = listOfNotNull(
                context.dataDir?.absolutePath,
                context.filesDir?.absolutePath,
                context.cacheDir?.absolutePath
            )
            if (isPathInsideRoots(rawPath, blockedRoots)) {
                return DeleteFileResult.Failed("Refused to delete internal app file")
            }
            val target = File(rawPath)
            if (!target.exists()) return DeleteFileResult.Missing
            if (runCatching { Files.isSymbolicLink(target.toPath()) }.getOrDefault(false) || !target.isFile) {
                return DeleteFileResult.Failed("Target is not a regular file")
            }
            return try {
                if (target.delete()) {
                    DeleteFileResult.Deleted
                } else {
                    DeleteFileResult.Failed("File is locked or permission denied")
                }
            } catch (t: Throwable) {
                DeleteFileResult.Failed(t.message ?: "Unable to delete $fileName")
            }
        }

        return DeleteFileResult.Failed("Unsupported file URI scheme")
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
            if (runCatching { Files.isSymbolicLink(File(rawPath).toPath()) }.getOrDefault(false)) return null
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
        if (size < 0L || size > MAX_FILE_BYTES) return null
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
