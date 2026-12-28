package com.example.remoteshare.engine

import android.content.Context
import android.net.Uri
import android.os.StatFs
import android.provider.OpenableColumns
import com.example.data.local.LinkupFolderCategory
import com.example.data.local.LinkupStorageManager
import com.example.remoteshare.model.RemoteSelectedFile
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.security.MessageDigest
import java.util.UUID

/**
 * Independent streaming file helpers for Remote Share.
 * Never loads full files into memory. Saves received files inside Linkup/received.
 */
object RemoteShareStorage {

    const val BUFFER_SIZE = 256 * 1024 // 256 KB
    private const val PART_DIR = ".remote_share_part"
    private const val FREE_SPACE_MARGIN_BYTES = 5L * 1024L * 1024L

    fun resolveReceivedDir(context: Context): File {
        val dir = LinkupStorageManager.getSubfolder(context, LinkupFolderCategory.RECEIVED)
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun sanitizeName(raw: String): String {
        var name = raw.trim().replace('\\', '/').substringAfterLast('/')
        name = name.replace("..", "")
        name = name.replace(Regex("[\\\\/:*?\"<>|\\u0000-\\u001F]"), "_").trim()
        if (name.isBlank() || name == ".") {
            name = "remote_file_${System.currentTimeMillis()}"
        }
        return name
    }

    fun getPartFile(receivedDir: File, sessionId: String, fileId: String): File {
        val dir = File(receivedDir, PART_DIR).apply { mkdirs() }
        val sid = sanitizeName(sessionId).take(36)
        val fid = sanitizeName(fileId).take(36)
        return File(dir, "${sid}_${fid}.remote_part")
    }

    fun createUniqueDestination(receivedDir: File, rawName: String): File {
        return LinkupStorageManager.resolveUniqueFile(receivedDir, sanitizeName(rawName))
    }

    fun cleanupPartDirIfEmpty(receivedDir: File) {
        val dir = File(receivedDir, PART_DIR)
        if (dir.exists() && dir.isDirectory && dir.listFiles().isNullOrEmpty()) {
            dir.delete()
        }
    }

    fun notifyMediaScanner(context: Context, file: File) {
        LinkupStorageManager.notifyMediaScanner(context, file)
    }

    fun hasEnoughSpace(directory: File, requiredBytes: Long): Boolean {
        if (requiredBytes <= 0L) return true
        val available = try {
            var probe: File? = directory
            while (probe != null && !probe.exists()) {
                probe = probe.parentFile
            }
            val target = probe ?: return true
            val stat = StatFs(target.path)
            val a = stat.availableBytes
            if (a > 0L) a else target.usableSpace.takeIf { it > 0L } ?: -1L
        } catch (_: Exception) {
            -1L
        }
        if (available < 0L) return true
        return available >= (requiredBytes + FREE_SPACE_MARGIN_BYTES)
    }

    fun resolveFromUri(context: Context, uri: Uri): RemoteSelectedFile? {
        return try {
            var name = ""
            var size = -1L
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val ni = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val si = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (ni >= 0 && !cursor.isNull(ni)) name = cursor.getString(ni).orEmpty()
                    if (si >= 0 && !cursor.isNull(si)) size = cursor.getLong(si)
                }
            }
            if (size < 0L) {
                runCatching {
                    context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                        if (afd.length >= 0L) size = afd.length
                    }
                }
            }
            if (name.isBlank()) {
                name = uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { "shared_file" } ?: "shared_file"
            }
            val mime = context.contentResolver.getType(uri)?.ifBlank { "application/octet-stream" }
                ?: "application/octet-stream"
            RemoteSelectedFile(
                id = UUID.randomUUID().toString(),
                name = sanitizeName(name),
                sizeBytes = size.coerceAtLeast(0L),
                mimeType = mime,
                uri = uri
            )
        } catch (_: Exception) {
            null
        }
    }

    fun resolveFromPath(filePath: String, mimeType: String = "application/octet-stream"): RemoteSelectedFile? {
        val file = File(filePath)
        if (!file.exists() || !file.isFile || !file.canRead()) return null
        return RemoteSelectedFile(
            id = UUID.randomUUID().toString(),
            name = sanitizeName(file.name),
            sizeBytes = file.length().coerceAtLeast(0L),
            mimeType = mimeType.ifBlank { "application/octet-stream" },
            filePath = file.absolutePath
        )
    }

    fun openStream(context: Context, item: RemoteSelectedFile): InputStream {
        item.uri?.let { uri ->
            val stream = context.contentResolver.openInputStream(uri)
            if (stream != null) return BufferedInputStream(stream, BUFFER_SIZE)
        }
        val path = item.filePath
        if (!path.isNullOrBlank()) {
            val file = File(path)
            if (file.exists() && file.canRead()) {
                return BufferedInputStream(FileInputStream(file), BUFFER_SIZE)
            }
        }
        throw IllegalStateException("Cannot read file: ${item.name}")
    }

    fun computeSizeAndSha256(context: Context, item: RemoteSelectedFile): Pair<Long, String> {
        val md = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(BUFFER_SIZE)
        var size = 0L
        openStream(context, item).use { input ->
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                md.update(buf, 0, read)
                size += read
            }
        }
        return size to toHex(md.digest())
    }

    fun sha256File(file: File): String {
        if (!file.exists() || !file.canRead()) return ""
        val md = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(BUFFER_SIZE)
        FileInputStream(file).use { input ->
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                md.update(buf, 0, read)
            }
        }
        return toHex(md.digest())
    }

    fun sha256Bytes(bytes: ByteArray, length: Int): String {
        val md = MessageDigest.getInstance("SHA-256")
        md.update(bytes, 0, length)
        return toHex(md.digest())
    }

    fun feedPrefixToDigest(file: File, bytesCount: Long, md: MessageDigest) {
        if (bytesCount <= 0L || !file.exists()) return
        var left = bytesCount
        val buf = ByteArray(BUFFER_SIZE)
        FileInputStream(file).use { input ->
            while (left > 0L) {
                val read = input.read(buf, 0, minOf(left, buf.size.toLong()).toInt())
                if (read <= 0) break
                md.update(buf, 0, read)
                left -= read
            }
        }
    }

    fun toHex(data: ByteArray): String {
        val sb = StringBuilder(data.size * 2)
        for (b in data) {
            val v = b.toInt() and 0xFF
            if (v < 0x10) sb.append('0')
            sb.append(Integer.toHexString(v))
        }
        return sb.toString()
    }
}
