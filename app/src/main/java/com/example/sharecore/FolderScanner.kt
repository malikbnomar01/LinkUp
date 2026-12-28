package com.example.sharecore

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import java.io.File

data class ScannedFileEntry(
    val relativePath: String,
    val name: String,
    val sizeBytes: Long,
    val filePath: String? = null,
    val uri: Uri? = null,
    val mimeType: String = "application/octet-stream"
)

data class ScannedFolderResult(
    val rootName: String,
    val files: List<ScannedFileEntry>,
    val emptyFolders: List<String>,
    val totalBytes: Long,
    val totalFolderCount: Int
) {
    val fileCount: Int get() = files.size
}

/**
 * Iterative (non-recursive) folder scanner supporting deep nested hierarchies,
 * empty folders, and thousands of files without StackOverflow or OOM.
 * Always uses 64-bit Long values for byte totals.
 */
object FolderScanner {

    fun scanFolder(
        rootDir: File,
        mimeGuesser: (String) -> String = { "application/octet-stream" },
        isCancelled: () -> Boolean = { false }
    ): ScannedFolderResult {
        if (!rootDir.exists() || !rootDir.isDirectory || !rootDir.canRead()) {
            return ScannedFolderResult(
                rootName = rootDir.name.ifBlank { "folder" },
                files = emptyList(),
                emptyFolders = emptyList(),
                totalBytes = 0L,
                totalFolderCount = 0
            )
        }

        val rootName = TransferPathUtils.sanitizeFileName(rootDir.name, "folder")
        val stack = ArrayDeque<Pair<File, String>>()
        val files = ArrayList<ScannedFileEntry>()
        val emptyFolders = ArrayList<String>()
        var totalBytes = 0L
        var folderCount = 0
        val visitedCanonical = HashSet<String>()

        stack.addLast(rootDir to rootName)

        while (stack.isNotEmpty() && !isCancelled()) {
            val (dir, relDir) = stack.removeLast()
            val canonical = runCatching { dir.canonicalPath }.getOrDefault(dir.absolutePath)
            if (!visitedCanonical.add(canonical)) continue
            folderCount++

            val children = runCatching { dir.listFiles() }.getOrNull()
            if (children == null || children.isEmpty()) {
                emptyFolders.add(relDir)
                continue
            }

            var hasVisibleChild = false
            // Push directories in reverse alpha order so popping visits alpha order cleanly
            val subDirs = ArrayList<Pair<File, String>>()
            for (child in children) {
                if (isCancelled()) break
                val childName = child.name
                if (childName.isNullOrBlank()) continue
                hasVisibleChild = true
                if (child.isDirectory) {
                    val childRel = TransferPathUtils.sanitizeFolderRelativePath("$relDir/$childName")
                    if (childRel.isNotEmpty()) {
                        subDirs.add(child to childRel)
                    }
                } else if (child.isFile && child.canRead()) {
                    val size = child.length().coerceAtLeast(0L)
                    val safeName = TransferPathUtils.sanitizeFileName(childName)
                    val fileRel = TransferPathUtils.sanitizeRelativePath("$relDir/$safeName", safeName)
                    files.add(
                        ScannedFileEntry(
                            relativePath = fileRel,
                            name = safeName,
                            sizeBytes = size,
                            filePath = child.absolutePath,
                            uri = runCatching { Uri.fromFile(child) }.getOrNull(),
                            mimeType = mimeGuesser(safeName)
                        )
                    )
                    totalBytes += size
                }
            }
            if (!hasVisibleChild) {
                emptyFolders.add(relDir)
            }
            for (i in subDirs.size - 1 downTo 0) {
                stack.addLast(subDirs[i])
            }
        }

        return ScannedFolderResult(
            rootName = rootName,
            files = files,
            emptyFolders = emptyFolders,
            totalBytes = totalBytes,
            totalFolderCount = folderCount
        )
    }

    fun computeFolderSummary(
        folderPath: String,
        isCancelled: () -> Boolean = { false }
    ): FolderSummary {
        val rootDir = File(folderPath)
        if (!rootDir.exists() || !rootDir.isDirectory || !rootDir.canRead()) {
            return FolderSummary(folderPath = folderPath, fileCount = 0, emptyFolderCount = 0, totalBytes = 0L)
        }
        val stack = ArrayDeque<File>()
        val visited = HashSet<String>()
        var fileCount = 0
        var emptyFolderCount = 0
        var totalBytes = 0L
        stack.addLast(rootDir)

        while (stack.isNotEmpty() && !isCancelled()) {
            val dir = stack.removeLast()
            val canonical = runCatching { dir.canonicalPath }.getOrDefault(dir.absolutePath)
            if (!visited.add(canonical)) continue
            val children = runCatching { dir.listFiles() }.getOrNull()
            if (children == null || children.isEmpty()) {
                emptyFolderCount++
                continue
            }
            var anyChild = false
            for (child in children) {
                anyChild = true
                if (child.isDirectory) {
                    stack.addLast(child)
                } else if (child.isFile) {
                    fileCount++
                    totalBytes += child.length().coerceAtLeast(0L)
                }
            }
            if (!anyChild) emptyFolderCount++
        }

        return FolderSummary(
            folderPath = folderPath,
            fileCount = fileCount,
            emptyFolderCount = emptyFolderCount,
            totalBytes = totalBytes
        )
    }

    /**
     * Iteratively traverses a SAF OpenDocumentTree Uri preserving nested relative paths and empty folders.
     */
    fun scanDocumentTree(
        context: Context,
        treeUri: Uri,
        mimeGuesser: (String) -> String = { "application/octet-stream" },
        isCancelled: () -> Boolean = { false }
    ): ScannedFolderResult {
        val resolver = context.contentResolver
        val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
            ?: return ScannedFolderResult("folder", emptyList(), emptyList(), 0L, 0)

        var rootName = "folder"
        runCatching {
            val rootDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, rootDocId)
            resolver.query(rootDocUri, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst() && !c.isNull(0)) {
                    rootName = TransferPathUtils.sanitizeFileName(c.getString(0), "folder")
                }
            }
        }

        val stack = ArrayDeque<Pair<String, String>>()
        val files = ArrayList<ScannedFileEntry>()
        val emptyFolders = ArrayList<String>()
        var totalBytes = 0L
        var folderCount = 0
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE
        )

        stack.addLast(rootDocId to rootName)
        while (stack.isNotEmpty() && !isCancelled()) {
            val (docId, relDir) = stack.removeLast()
            folderCount++
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
            var hadChild = false
            runCatching {
                resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                    val idIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                    val nameIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    val mimeIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)
                    val sizeIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_SIZE)
                    while (cursor.moveToNext() && !isCancelled()) {
                        hadChild = true
                        val childId = cursor.getString(idIdx).orEmpty()
                        val rawName = cursor.getString(nameIdx).orEmpty().ifBlank { "item" }
                        val mime = cursor.getString(mimeIdx).orEmpty()
                        val size = if (!cursor.isNull(sizeIdx)) cursor.getLong(sizeIdx).coerceAtLeast(0L) else 0L
                        if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                            val childRel = TransferPathUtils.sanitizeFolderRelativePath("$relDir/$rawName")
                            if (childRel.isNotEmpty()) stack.addLast(childId to childRel)
                        } else {
                            val safeName = TransferPathUtils.sanitizeFileName(rawName)
                            val childUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, childId)
                            val relPath = TransferPathUtils.sanitizeRelativePath("$relDir/$safeName", safeName)
                            files.add(
                                ScannedFileEntry(
                                    relativePath = relPath,
                                    name = safeName,
                                    sizeBytes = size,
                                    uri = childUri,
                                    mimeType = mime.ifBlank { mimeGuesser(safeName) }
                                )
                            )
                            totalBytes += size
                        }
                    }
                }
            }
            if (!hadChild) {
                emptyFolders.add(relDir)
            }
        }

        return ScannedFolderResult(
            rootName = rootName,
            files = files,
            emptyFolders = emptyFolders,
            totalBytes = totalBytes,
            totalFolderCount = folderCount
        )
    }

    /**
     * Checks whether [candidateFilePath] resides strictly inside [folderPath].
     */
    fun isPathInsideFolder(candidateFilePath: String?, folderPath: String?): Boolean {
        if (candidateFilePath.isNullOrBlank() || folderPath.isNullOrBlank()) return false
        return try {
            val fileCanon = File(candidateFilePath).canonicalPath
            val folderCanon = File(folderPath).canonicalPath
            val prefix = if (folderCanon.endsWith(File.separator)) folderCanon else folderCanon + File.separator
            fileCanon == folderCanon || fileCanon.startsWith(prefix)
        } catch (_: Exception) {
            false
        }
    }
}
