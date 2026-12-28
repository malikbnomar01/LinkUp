package com.example.localshare.engine

import android.content.Context
import android.net.Uri
import android.os.StatFs
import android.provider.OpenableColumns
import com.example.data.local.LinkupFolderCategory
import com.example.data.local.LinkupStorageManager
import com.example.localshare.model.LocalSelectedFile
import com.example.localshare.model.LocalShareManifest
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
 * Streaming-only storage helpers for LinkUp Share (local).
 * Never loads entire files into RAM. Saves received files & nested folders strictly inside Linkup/received.
 */
object LocalShareStorage {

    const val STREAM_BUFFER_SIZE = 256 * 1024 // 256 KB
    private const val PARTIAL_DIR_NAME = ".local_share_part"
    private const val FREE_SPACE_HEADROOM_BYTES = 5L * 1024L * 1024L // 5 MB safety margin

    fun resolveReceivedDir(context: Context): File {
        val dir = LinkupStorageManager.getSubfolder(context, LinkupFolderCategory.RECEIVED)
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun sanitizeFileName(raw: String): String =
        TransferPathUtils.sanitizeFileName(raw, "file")

    fun sanitizeRelativePath(raw: String, fallbackName: String = "file"): String =
        TransferPathUtils.sanitizeRelativePath(raw, fallbackName)

    fun sanitizeFolderRelativePath(raw: String): String =
        TransferPathUtils.sanitizeFolderRelativePath(raw)

    fun getPartialFile(receivedDir: File, transferId: String, fileId: String): File {
        val partDir = File(receivedDir, PARTIAL_DIR_NAME).apply { mkdirs() }
        val safeTid = sanitizeFileName(transferId).take(40)
        val safeFid = sanitizeFileName(fileId).take(40)
        return File(partDir, "${safeTid}_${safeFid}.part")
    }

    fun deletePartialFilesForTransfer(receivedDir: File, transferId: String) {
        val partDir = File(receivedDir, PARTIAL_DIR_NAME)
        if (!partDir.exists() || !partDir.isDirectory) return
        val prefix = "${sanitizeFileName(transferId).take(40)}_"
        partDir.listFiles()?.forEach { f ->
            if (f.name.startsWith(prefix) && f.name.endsWith(".part")) {
                runCatching { f.delete() }
            }
        }
        cleanupPartialDirIfEmpty(receivedDir)
    }

    fun createUniqueDestination(receivedDir: File, rawFileName: String): File {
        val clean = sanitizeFileName(rawFileName)
        return LinkupStorageManager.resolveUniqueFile(receivedDir, clean)
    }

    fun detectConflicts(receivedDir: File, manifest: LocalShareManifest): List<TransferConflict> {
        return TransferPathUtils.detectConflicts(
            receivedDir = receivedDir,
            relativePaths = manifest.files.map { it.effectiveRelativePath },
            emptyFolders = manifest.emptyFolders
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
            if (target.exists() || target.mkdirs()) {
                created++
            }
        }
        return created
    }

    fun notifyMediaScanner(context: Context, file: File) {
        LinkupStorageManager.notifyMediaScanner(context, file)
    }

    fun cleanupPartialDirIfEmpty(receivedDir: File) {
        val partDir = File(receivedDir, PARTIAL_DIR_NAME)
        if (partDir.exists() && partDir.isDirectory && partDir.listFiles().isNullOrEmpty()) {
            partDir.delete()
        }
    }

    fun hasEnoughSpace(directory: File, requiredBytes: Long): Boolean {
        if (requiredBytes <= 0L) return true
        val available = getAvailableBytes(directory)
        if (available < 0L) return true
        return available >= (requiredBytes + FREE_SPACE_HEADROOM_BYTES)
    }

    fun getAvailableBytes(directory: File): Long {
        return try {
            var probe: File? = directory
            while (probe != null && !probe.exists()) {
                probe = probe.parentFile
            }
            val target = probe ?: return -1L
            val stat = StatFs(target.path)
            val avail = stat.availableBytes
            if (avail > 0L) avail else target.usableSpace.takeIf { it > 0L } ?: -1L
        } catch (_: Exception) {
            -1L
        }
    }

    fun expandSelectionToFilesAndEmptyFolders(
        context: Context,
        selected: List<LocalSelectedFile>,
        isCancelled: () -> Boolean = { false }
    ): Pair<List<LocalSelectedFile>, List<String>> {
        val expandedFiles = ArrayList<LocalSelectedFile>()
        val seenKeys = HashSet<String>()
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
                        if (seenKeys.add(key)) {
                            expandedFiles.add(
                                LocalSelectedFile(
                                    id = UUID.randomUUID().toString(),
                                    name = entry.name,
                                    sizeBytes = entry.sizeBytes,
                                    mimeType = entry.mimeType,
                                    uri = entry.uri,
                                    filePath = entry.filePath,
                                    sourceKey = key,
                                    relativePath = entry.relativePath,
                                    isFolder = false
                                )
                            )
                        }
                    }
                }
            } else {
                val key = item.filePath ?: item.uri?.toString() ?: item.dedupKey
                if (seenKeys.add(key)) {
                    expandedFiles.add(
                        item.copy(
                            relativePath = sanitizeRelativePath(item.effectiveRelativePath, item.name)
                        )
                    )
                }
            }
        }
        return expandedFiles to emptyFolders.toList()
    }

    fun resolveSelectedFileFromUri(context: Context, uri: Uri): LocalSelectedFile? {
        return try {
            var displayName = ""
            var sizeBytes = -1L
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0 && !cursor.isNull(nameIdx)) {
                        displayName = cursor.getString(nameIdx).orEmpty()
                    }
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                        sizeBytes = cursor.getLong(sizeIdx)
                    }
                }
            }
            if (sizeBytes < 0L) {
                runCatching {
                    context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                        if (afd.length >= 0L) sizeBytes = afd.length
                    }
                }
            }
            if (displayName.isBlank()) {
                displayName = uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { "shared_file" } ?: "shared_file"
            }
            val mime = context.contentResolver.getType(uri)?.ifBlank { "application/octet-stream" }
                ?: "application/octet-stream"
            val clean = sanitizeFileName(displayName)
            LocalSelectedFile(
                id = UUID.randomUUID().toString(),
                name = clean,
                sizeBytes = sizeBytes.coerceAtLeast(0L),
                mimeType = mime,
                uri = uri,
                relativePath = clean
            )
        } catch (_: Exception) {
            null
        }
    }

    fun resolveSelectedFileFromPath(filePath: String, mimeType: String = "application/octet-stream"): LocalSelectedFile? {
        val file = File(filePath)
        if (!file.exists() || !file.canRead()) return null
        if (file.isDirectory) {
            val summary = FolderScanner.computeFolderSummary(file.absolutePath)
            val clean = TransferPathUtils.sanitizeFileName(file.name, "folder")
            return LocalSelectedFile(
                id = UUID.randomUUID().toString(),
                name = clean,
                sizeBytes = summary.totalBytes,
                mimeType = "inode/directory",
                filePath = file.absolutePath,
                sourceKey = file.absolutePath,
                relativePath = clean,
                isFolder = true,
                folderFileCount = summary.fileCount,
                folderEmptyCount = summary.emptyFolderCount
            )
        }
        val clean = sanitizeFileName(file.name)
        return LocalSelectedFile(
            id = UUID.randomUUID().toString(),
            name = clean,
            sizeBytes = file.length().coerceAtLeast(0L),
            mimeType = mimeType.ifBlank { LocalShareFileBrowser.guessMimeType(clean) },
            filePath = file.absolutePath,
            sourceKey = file.absolutePath,
            relativePath = clean
        )
    }

    fun openInputStream(context: Context, item: LocalSelectedFile): InputStream {
        item.uri?.let { uri ->
            val stream = context.contentResolver.openInputStream(uri)
            if (stream != null) return BufferedInputStream(stream, STREAM_BUFFER_SIZE)
        }
        val path = item.filePath
        if (!path.isNullOrBlank()) {
            val file = File(path)
            if (file.exists() && file.canRead()) {
                return BufferedInputStream(FileInputStream(file), STREAM_BUFFER_SIZE)
            }
        }
        throw IllegalStateException("Unable to read file: ${item.name}")
    }

    /**
     * Streams the file to compute both exact 64-bit byte size and SHA-256 without buffering it in memory.
     */
    fun computeSizeAndSha256(context: Context, item: LocalSelectedFile): Pair<Long, String> {
        val md = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(STREAM_BUFFER_SIZE)
        var total = 0L
        openInputStream(context, item).use { input ->
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                md.update(buffer, 0, read)
                total += read
            }
        }
        return total to toHex(md.digest())
    }

    fun computeFileSha256(file: File): String {
        if (!file.exists() || !file.canRead()) return ""
        val md = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(STREAM_BUFFER_SIZE)
        FileInputStream(file).use { fis ->
            while (true) {
                val read = fis.read(buffer)
                if (read <= 0) break
                md.update(buffer, 0, read)
            }
        }
        return toHex(md.digest())
    }

    fun feedPrefixToDigest(file: File, byteCount: Long, md: MessageDigest): Long {
        if (byteCount <= 0L || !file.exists()) return 0L
        var remaining = byteCount
        var fed = 0L
        val buffer = ByteArray(STREAM_BUFFER_SIZE)
        FileInputStream(file).use { fis ->
            while (remaining > 0L) {
                val toRead = minOf(remaining, buffer.size.toLong()).toInt()
                val read = fis.read(buffer, 0, toRead)
                if (read <= 0) break
                md.update(buffer, 0, read)
                remaining -= read
                fed += read
            }
        }
        return fed
    }

    fun toHex(bytes: ByteArray): String {
        val sb = StringBuilder(bytes.size * 2)
        for (b in bytes) {
            val v = b.toInt() and 0xFF
            if (v < 0x10) sb.append('0')
            sb.append(Integer.toHexString(v))
        }
        return sb.toString()
    }
}
