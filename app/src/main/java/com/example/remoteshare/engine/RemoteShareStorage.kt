package com.example.remoteshare.engine

import android.content.Context
import android.net.Uri
import android.os.StatFs
import android.provider.OpenableColumns
import com.example.data.local.LinkupFolderCategory
import com.example.data.local.LinkupStorageManager
import com.example.localshare.engine.LocalShareFileBrowser
import com.example.remoteshare.model.RemoteSelectedFile
import com.example.remoteshare.model.RemoteShareInfo
import com.example.sharecore.ConflictResolution
import com.example.sharecore.FolderScanner
import com.example.sharecore.TransferConflict
import com.example.sharecore.TransferPathUtils
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.security.MessageDigest
import java.util.UUID

/**
 * Independent streaming file & folder helpers for Remote Share.
 * Never loads full files into memory. Saves received files and folder trees inside Linkup/received.
 */
object RemoteShareStorage {

    const val BUFFER_SIZE = 512 * 1024 // 512 KB
    private const val PART_DIR = ".remote_share_part"
    private const val FREE_SPACE_MARGIN_BYTES = 5L * 1024L * 1024L

    fun resolveReceivedDir(context: Context): File {
        val dir = LinkupStorageManager.getSubfolder(context, LinkupFolderCategory.RECEIVED)
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun sanitizeName(raw: String): String =
        TransferPathUtils.sanitizeFileName(raw, "remote_file")

    fun sanitizeRelativePath(raw: String, fallbackName: String = "remote_file"): String =
        TransferPathUtils.sanitizeRelativePath(raw, fallbackName)

    fun sanitizeFolderRelativePath(raw: String): String =
        TransferPathUtils.sanitizeFolderRelativePath(raw)

    fun getPartFile(receivedDir: File, sessionId: String, fileId: String): File {
        val dir = File(receivedDir, PART_DIR).apply { mkdirs() }
        val sid = sanitizeName(sessionId).take(36)
        val fid = sanitizeName(fileId).take(36)
        return File(dir, "${sid}_${fid}.remote_part")
    }

    fun deletePartialFilesForSession(receivedDir: File, sessionId: String) {
        val dir = File(receivedDir, PART_DIR)
        if (!dir.exists() || !dir.isDirectory) return
        val prefix = "${sanitizeName(sessionId).take(36)}_"
        dir.listFiles()?.forEach { f ->
            if (f.name.startsWith(prefix) && f.name.endsWith(".remote_part")) {
                runCatching { f.delete() }
            }
        }
        cleanupPartDirIfEmpty(receivedDir)
    }

    fun createUniqueDestination(receivedDir: File, rawName: String): File {
        return LinkupStorageManager.resolveUniqueFile(receivedDir, sanitizeName(rawName))
    }

    fun detectConflicts(receivedDir: File, info: RemoteShareInfo): List<TransferConflict> {
        return TransferPathUtils.detectConflicts(
            receivedDir = receivedDir,
            relativePaths = info.files.map { it.effectiveRelativePath },
            emptyFolders = info.emptyFolders
        )
    }

    fun resolveDestinationForRelativePath(
        receivedDir: File,
        relativePath: String,
        resolution: ConflictResolution,
        topLevelFolderRemap: MutableMap<String, String>
    ): File = TransferPathUtils.resolveDestinationFile(
        receivedDir = receivedDir,
        relativePath = relativePath,
        resolution = resolution,
        topLevelFolderRemap = topLevelFolderRemap
    )

    fun recreateEmptyFolders(
        receivedDir: File,
        emptyFolders: List<String>,
        resolution: ConflictResolution,
        topLevelFolderRemap: MutableMap<String, String>
    ): Int {
        var created = 0
        for (raw in emptyFolders) {
            val target = TransferPathUtils.resolveDestinationEmptyFolder(
                receivedDir = receivedDir,
                emptyFolderRelPath = raw,
                resolution = resolution,
                topLevelFolderRemap = topLevelFolderRemap
            ) ?: continue
            if (target.exists() || target.mkdirs()) created++
        }
        return created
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

    fun getAvailableBytes(directory: File): Long {
        return try {
            var probe: File? = directory
            while (probe != null && !probe.exists()) {
                probe = probe.parentFile
            }
            val target = probe ?: return -1L
            val stat = StatFs(target.path)
            val a = stat.availableBytes
            if (a > 0L) a else target.usableSpace.takeIf { it > 0L } ?: -1L
        } catch (_: Exception) {
            -1L
        }
    }

    fun hasEnoughSpace(directory: File, requiredBytes: Long): Boolean {
        if (requiredBytes <= 0L) return true
        val available = getAvailableBytes(directory)
        if (available < 0L) return true
        return available >= (requiredBytes + FREE_SPACE_MARGIN_BYTES)
    }

    fun expandSelectionToFilesAndEmptyFolders(
        context: Context,
        selected: List<RemoteSelectedFile>,
        isCancelled: () -> Boolean = { false }
    ): Pair<List<RemoteSelectedFile>, List<String>> {
        val expanded = ArrayList<RemoteSelectedFile>()
        val seen = HashSet<String>()
        val emptyFolders = LinkedHashSet<String>()

        for (item in selected) {
            if (isCancelled()) break
            if (item.isFolder) {
                val scanned = when {
                    !item.filePath.isNullOrBlank() && File(item.filePath).isDirectory -> {
                        FolderScanner.scanFolder(
                            rootDir = File(item.filePath),
                            mimeGuesser = { LocalShareFileBrowser.guessMimeType(it) },
                            isCancelled = isCancelled
                        )
                    }
                    item.uri != null -> {
                        FolderScanner.scanDocumentTree(
                            context = context,
                            treeUri = item.uri,
                            mimeGuesser = { LocalShareFileBrowser.guessMimeType(it) },
                            isCancelled = isCancelled
                        )
                    }
                    else -> null
                }
                if (scanned != null) {
                    emptyFolders.addAll(scanned.emptyFolders)
                    for (entry in scanned.files) {
                        val key = entry.filePath ?: entry.uri?.toString() ?: entry.relativePath
                        if (seen.add(key)) {
                            expanded.add(
                                RemoteSelectedFile(
                                    id = UUID.randomUUID().toString(),
                                    name = entry.name,
                                    sizeBytes = entry.sizeBytes,
                                    mimeType = entry.mimeType,
                                    uri = entry.uri,
                                    filePath = entry.filePath,
                                    relativePath = entry.relativePath,
                                    isFolder = false
                                )
                            )
                        }
                    }
                }
            } else {
                val key = item.filePath ?: item.uri?.toString() ?: item.id
                if (seen.add(key)) {
                    expanded.add(item.copy(relativePath = sanitizeRelativePath(item.effectiveRelativePath, item.name)))
                }
            }
        }
        return expanded to emptyFolders.toList()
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
            val clean = sanitizeName(name)
            RemoteSelectedFile(
                id = UUID.randomUUID().toString(),
                name = clean,
                sizeBytes = size.coerceAtLeast(0L),
                mimeType = mime,
                uri = uri,
                relativePath = clean
            )
        } catch (_: Exception) {
            null
        }
    }

    fun resolveFromPath(filePath: String, mimeType: String = "application/octet-stream"): RemoteSelectedFile? {
        val file = File(filePath)
        if (!file.exists() || !file.canRead()) return null
        if (file.isDirectory) {
            val summary = FolderScanner.computeFolderSummary(file.absolutePath)
            val clean = sanitizeName(file.name)
            return RemoteSelectedFile(
                id = UUID.randomUUID().toString(),
                name = clean,
                sizeBytes = summary.totalBytes,
                mimeType = "inode/directory",
                filePath = file.absolutePath,
                relativePath = clean,
                isFolder = true,
                folderFileCount = summary.fileCount,
                folderEmptyCount = summary.emptyFolderCount
            )
        }
        val clean = sanitizeName(file.name)
        return RemoteSelectedFile(
            id = UUID.randomUUID().toString(),
            name = clean,
            sizeBytes = file.length().coerceAtLeast(0L),
            mimeType = mimeType.ifBlank { LocalShareFileBrowser.guessMimeType(clean) },
            filePath = file.absolutePath,
            relativePath = clean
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

    fun openStreamAtOffset(context: Context, item: RemoteSelectedFile, offset: Long): InputStream {
        if (offset <= 0L) return openStream(context, item)
        val path = item.filePath
        if (!path.isNullOrBlank()) {
            val file = File(path)
            if (file.exists() && file.canRead()) {
                val fis = FileInputStream(file)
                try {
                    fis.channel.position(offset)
                    return BufferedInputStream(fis, BUFFER_SIZE)
                } catch (_: Exception) {
                    runCatching { fis.close() }
                }
            }
        }
        item.uri?.let { uri ->
            try {
                val pfd = context.contentResolver.openFileDescriptor(uri, "r")
                if (pfd != null) {
                    val fis = android.os.ParcelFileDescriptor.AutoCloseInputStream(pfd)
                    try {
                        fis.channel.position(offset)
                        return BufferedInputStream(fis, BUFFER_SIZE)
                    } catch (_: Exception) {
                        runCatching { fis.close() }
                    }
                }
            } catch (_: Exception) {
                // Fall back to stream skip.
            }
        }
        val stream = openStream(context, item)
        var remaining = offset
        val discard = ByteArray(64 * 1024)
        while (remaining > 0L) {
            val skipped = stream.skip(remaining)
            if (skipped > 0L) {
                remaining -= skipped
            } else {
                val read = stream.read(discard, 0, minOf(remaining, discard.size.toLong()).toInt())
                if (read <= 0) break
                remaining -= read
            }
        }
        return stream
    }

    fun fastFileSizeBytes(context: Context, item: RemoteSelectedFile): Long {
        val path = item.filePath
        if (!path.isNullOrBlank()) {
            val f = File(path)
            if (f.exists() && f.isFile) {
                val len = f.length()
                if (len >= 0L) return len
            }
        }
        item.uri?.let { uri ->
            runCatching {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
                    if (c.moveToFirst()) {
                        val idx = c.getColumnIndex(OpenableColumns.SIZE)
                        if (idx >= 0 && !c.isNull(idx)) {
                            val sz = c.getLong(idx)
                            if (sz >= 0L) return sz
                        }
                    }
                }
            }
            runCatching {
                context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                    if (afd.length >= 0L) return afd.length
                }
            }
            runCatching {
                context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                    if (pfd.statSize >= 0L) return pfd.statSize
                }
            }
        }
        return item.sizeBytes.coerceAtLeast(0L)
    }

    fun validateReadable(context: Context, item: RemoteSelectedFile): String? {
        item.uri?.let { uri ->
            return try {
                val stream = context.contentResolver.openInputStream(uri)
                    ?: return "Permission expired or file unavailable: ${item.name}"
                stream.close()
                null
            } catch (_: SecurityException) {
                "Access permission missing for ${item.name}. Please re-select it."
            } catch (_: Exception) {
                "Cannot open ${item.name}. The file may have been moved or deleted."
            }
        }
        val path = item.filePath
        if (!path.isNullOrBlank()) {
            val file = File(path)
            if (!file.exists()) return "File not found: ${item.name}"
            if (!file.canRead()) return "Storage permission denied for ${item.name}."
            return null
        }
        return "No valid source found for ${item.name}."
    }

    fun computeSizeAndSha256(
        context: Context,
        item: RemoteSelectedFile,
        onBytesRead: ((Long) -> Unit)? = null
    ): Pair<Long, String> {
        val md = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(BUFFER_SIZE)
        var size = 0L
        var lastReported = 0L
        openStream(context, item).use { input ->
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                md.update(buf, 0, read)
                size += read
                if (onBytesRead != null && (size - lastReported) >= 4L * 1024L * 1024L) {
                    lastReported = size
                    onBytesRead(size)
                }
            }
        }
        onBytesRead?.invoke(size)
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
