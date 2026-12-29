package com.example.util

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.core.content.IntentCompat
import com.example.data.local.StorageScannerEngine
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.data.model.StorageSource
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

/**
 * Resolves incoming Android ACTION_VIEW, ACTION_SEND, and ACTION_SEND_MULTIPLE
 * intents into LinkUp FileItems safely, and expands folders into shareable files.
 */
object ExternalFileIntentHelper {

    private const val INCOMING_CACHE_DIR = "incoming_shared"
    private const val STREAM_BUFFER_BYTES = 64 * 1024
    private const val MAX_EXPANDED_FOLDER_FILES = 500

    fun isIncomingFileViewIntent(intent: Intent?): Boolean {
        if (intent == null || intent.action != Intent.ACTION_VIEW) return false
        val uri = intent.data ?: return false
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return false
        return scheme == ContentResolver.SCHEME_CONTENT || scheme == ContentResolver.SCHEME_FILE
    }

    fun isIncomingShareIntent(intent: Intent?): Boolean {
        val action = intent?.action ?: return false
        return action == Intent.ACTION_SEND || action == Intent.ACTION_SEND_MULTIPLE
    }

    fun extractIncomingShareUris(intent: Intent?): List<Uri> {
        if (intent == null) return emptyList()
        val result = ArrayList<Uri>()
        when (intent.action) {
            Intent.ACTION_SEND -> {
                IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)?.let {
                    result.add(it)
                }
                if (result.isEmpty()) {
                    intent.data?.let { result.add(it) }
                }
                if (result.isEmpty()) {
                    intent.clipData?.let { clip ->
                        for (i in 0 until clip.itemCount) {
                            clip.getItemAt(i)?.uri?.let { result.add(it) }
                        }
                    }
                }
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val extras = IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                if (!extras.isNullOrEmpty()) {
                    result.addAll(extras.filterNotNull())
                }
                if (result.isEmpty()) {
                    intent.clipData?.let { clip ->
                        for (i in 0 until clip.itemCount) {
                            clip.getItemAt(i)?.uri?.let { result.add(it) }
                        }
                    }
                }
            }
        }
        return result
            .filter { uri ->
                val scheme = uri.scheme?.lowercase(Locale.ROOT)
                scheme == ContentResolver.SCHEME_CONTENT || scheme == ContentResolver.SCHEME_FILE
            }
            .distinctBy { it.toString() }
    }

    fun tryTakePersistableReadPermission(context: Context, intent: Intent?, uri: Uri) {
        if (intent == null) return
        if ((intent.flags and Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION) != 0) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
        }
    }

    /**
     * Resolves a single URI for viewing inside LinkUp.
     * Large audio/video/image URIs stay stream-backed via contentUriString without copying to disk.
     * Document/text/archive content URIs without a direct filesystem path are streamed into cache.
     */
    fun resolveFileItemFromUri(
        context: Context,
        uri: Uri,
        hintMimeType: String? = null,
        copyNonMediaToCache: Boolean = true,
        forceCopyToCache: Boolean = false
    ): FileItem? {
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return null
        return when (scheme) {
            ContentResolver.SCHEME_FILE -> {
                val rawPath = uri.path ?: return null
                val file = File(rawPath)
                if (!file.exists() || !file.canRead()) return null
                buildFileItemFromFile(file, uri.toString(), hintMimeType)
            }
            ContentResolver.SCHEME_CONTENT -> {
                val cr = context.contentResolver
                val crMime = runCatching { cr.getType(uri) }.getOrNull()
                var displayName: String? = null
                var sizeBytes = 0L
                var resolvedPath: String? = null

                runCatching {
                    val projection = arrayOf(
                        OpenableColumns.DISPLAY_NAME,
                        OpenableColumns.SIZE,
                        @Suppress("DEPRECATION")
                        MediaStore.MediaColumns.DATA
                    )
                    cr.query(uri, projection, null, null, null)?.use { cursor ->
                        if (cursor.moveToFirst()) {
                            val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                            val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                            @Suppress("DEPRECATION")
                            val dataIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DATA)
                            if (nameIdx >= 0) displayName = cursor.getString(nameIdx)?.takeIf { it.isNotBlank() }
                            if (sizeIdx >= 0) sizeBytes = cursor.getLong(sizeIdx).coerceAtLeast(0L)
                            if (dataIdx >= 0) {
                                val candidate = cursor.getString(dataIdx)?.takeIf { it.isNotBlank() }
                                if (candidate != null) {
                                    val f = File(candidate)
                                    if (f.exists() && f.isFile && f.canRead()) {
                                        resolvedPath = StorageScannerEngine.safeCanonicalPath(f)
                                    }
                                }
                            }
                        }
                    }
                }

                val effectiveMime = resolveEffectiveMimeType(hintMimeType, crMime, displayName, uri)
                val fallbackExt = MimeTypeMap.getSingleton().getExtensionFromMimeType(effectiveMime).orEmpty()
                val safeName = sanitizeFileName(
                    displayName ?: uri.lastPathSegment?.substringAfterLast('/') ?: "shared_file",
                    fallbackExt
                )
                val ext = safeName.substringAfterLast('.', "").lowercase(Locale.ROOT)
                val category = detectCategory(safeName, ext, effectiveMime)

                if (resolvedPath != null) {
                    val directFile = File(resolvedPath!!)
                    return buildFileItemFromFile(directFile, uri.toString(), effectiveMime)
                }

                val isStreamableMedia = category == FileCategory.VIDEOS ||
                    category == FileCategory.AUDIO ||
                    category == FileCategory.IMAGES

                if (forceCopyToCache || (copyNonMediaToCache && !isStreamableMedia)) {
                    val cached = copyUriToCache(context, uri, safeName)
                    if (cached != null) {
                        return buildFileItemFromFile(cached, uri.toString(), effectiveMime)
                    }
                }

                FileItem(
                    id = uri.toString(),
                    name = safeName,
                    path = uri.toString(),
                    sizeBytes = sizeBytes,
                    modifiedTime = System.currentTimeMillis(),
                    isDirectory = false,
                    extension = ext,
                    category = category,
                    source = StorageSource.LOCAL,
                    mimeType = effectiveMime,
                    parentDirectory = "",
                    contentUriString = uri.toString()
                )
            }
            else -> null
        }
    }

    /**
     * Resolves multiple shared URIs (from ACTION_SEND / ACTION_SEND_MULTIPLE) into FileItems
     * safe to pass to LinkUp Share, Remote Share, or Android's native Sharesheet.
     */
    fun resolveShareItemsFromIntent(context: Context, intent: Intent?): List<FileItem> {
        if (!isIncomingShareIntent(intent)) return emptyList()
        val uris = extractIncomingShareUris(intent)
        val hintMime = intent?.type
        return uris.mapNotNull { uri ->
            tryTakePersistableReadPermission(context, intent, uri)
            resolveFileItemFromUri(
                context = context,
                uri = uri,
                hintMimeType = hintMime,
                copyNonMediaToCache = false,
                forceCopyToCache = false
            )
        }
    }

    /**
     * Expands any folders in [items] into readable files recursively (bounded at [maxFiles])
     * so sharing folders works across LinkUp Share, Remote Share, and Android Sharesheet.
     */
    fun expandFoldersToShareableFiles(
        items: List<FileItem>,
        maxFiles: Int = MAX_EXPANDED_FOLDER_FILES
    ): List<FileItem> {
        val output = ArrayList<FileItem>()
        val seenPaths = HashSet<String>()

        fun addFileItem(fileItem: FileItem) {
            if (output.size >= maxFiles) return
            val key = fileItem.contentUriString?.takeIf { fileItem.path == it } ?: fileItem.path
            if (seenPaths.add(key)) {
                output.add(fileItem)
            }
        }

        fun walkDir(dir: File) {
            if (output.size >= maxFiles || !dir.exists() || !dir.isDirectory || !dir.canRead()) return
            val children = dir.listFiles() ?: return
            for (child in children) {
                if (output.size >= maxFiles) break
                if (child.name.startsWith(".")) continue
                if (child.isDirectory) {
                    walkDir(child)
                } else if (child.isFile && child.canRead()) {
                    addFileItem(buildFileItemFromFile(child, null, null))
                }
            }
        }

        for (item in items) {
            if (output.size >= maxFiles) break
            if (item.isDirectory) {
                walkDir(File(item.path))
            } else {
                addFileItem(item)
            }
        }
        return output
    }

    private fun copyUriToCache(context: Context, uri: Uri, safeName: String): File? {
        return try {
            val cacheDir = File(context.cacheDir, INCOMING_CACHE_DIR).apply { mkdirs() }
            cleanupOldCacheFiles(cacheDir)
            val uniqueName = "${System.currentTimeMillis()}_${safeName}"
            val target = File(cacheDir, uniqueName)
            val input = context.contentResolver.openInputStream(uri) ?: return null
            input.use { inStream ->
                FileOutputStream(target).use { outStream ->
                    val buffer = ByteArray(STREAM_BUFFER_BYTES)
                    var read = inStream.read(buffer)
                    while (read != -1) {
                        outStream.write(buffer, 0, read)
                        read = inStream.read(buffer)
                    }
                    outStream.flush()
                }
            }
            if (target.exists() && target.length() >= 0L) target else null
        } catch (_: Exception) {
            null
        }
    }

    private fun cleanupOldCacheFiles(dir: File) {
        val cutoff = System.currentTimeMillis() - (24L * 60L * 60L * 1000L)
        dir.listFiles()?.forEach { f ->
            if (f.isFile && f.lastModified() < cutoff) {
                runCatching { f.delete() }
            }
        }
    }

    private fun buildFileItemFromFile(
        file: File,
        contentUriString: String?,
        hintMimeType: String?
    ): FileItem {
        val canonical = StorageScannerEngine.safeCanonicalPath(file)
        val ext = file.extension.lowercase(Locale.ROOT)
        val mime = StorageScannerEngine.detectMimeType(
            fileName = file.name,
            extension = ext,
            existingMime = hintMimeType?.takeIf { it.isNotBlank() && it != "*/*" }
        )
        return FileItem(
            id = canonical,
            name = file.name,
            path = canonical,
            sizeBytes = file.length(),
            modifiedTime = file.lastModified().takeIf { it > 0L } ?: System.currentTimeMillis(),
            isDirectory = file.isDirectory,
            extension = ext,
            category = detectCategory(file.name, ext, mime),
            source = StorageSource.LOCAL,
            mimeType = mime,
            parentDirectory = file.parent.orEmpty(),
            contentUriString = contentUriString
        )
    }

    private fun resolveEffectiveMimeType(
        hintMime: String?,
        crMime: String?,
        displayName: String?,
        uri: Uri
    ): String {
        val cleanCr = crMime?.lowercase(Locale.ROOT)?.takeIf { it.isNotBlank() && it != "*/*" && it != "application/octet-stream" }
        if (cleanCr != null) return cleanCr
        val cleanHint = hintMime?.lowercase(Locale.ROOT)?.takeIf { it.isNotBlank() && it != "*/*" && it != "application/octet-stream" }
        if (cleanHint != null) return cleanHint
        val probeName = displayName ?: uri.lastPathSegment.orEmpty()
        val ext = probeName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return StorageScannerEngine.detectMimeType(probeName, ext, null)
    }

    private fun sanitizeFileName(raw: String, fallbackExt: String): String {
        var clean = raw.replace('\\', '/').substringAfterLast('/').trim()
        clean = clean.replace("..", "").replace(Regex("[\\\\/:*?\"<>|\u0000-\u001F]"), "_")
        if (clean.isBlank() || clean == ".") {
            clean = "shared_file_${System.currentTimeMillis()}"
        }
        if (!clean.contains('.') && fallbackExt.isNotBlank()) {
            clean = "$clean.$fallbackExt"
        }
        return clean.take(160)
    }

    private fun detectCategory(name: String, ext: String, mime: String): FileCategory {
        val lowerMime = mime.lowercase(Locale.ROOT)
        return when {
            lowerMime.startsWith("image/") -> FileCategory.IMAGES
            lowerMime.startsWith("video/") -> FileCategory.VIDEOS
            lowerMime.startsWith("audio/") -> FileCategory.AUDIO
            lowerMime == "application/pdf" || ext == "pdf" -> FileCategory.PDF
            lowerMime == "application/vnd.android.package-archive" || ext == "apk" -> FileCategory.APK
            ext in listOf("zip", "rar", "7z", "tar", "gz", "bz2", "xz") -> FileCategory.ARCHIVES
            lowerMime.startsWith("text/") || ext in listOf(
                "doc", "docx", "odt", "rtf", "xls", "xlsx", "ppt", "pptx",
                "txt", "md", "csv", "json", "xml", "html", "htm", "log", "kt", "java", "css", "js"
            ) -> FileCategory.DOCUMENTS
            else -> FileCategory.OTHER
        }
    }
}
