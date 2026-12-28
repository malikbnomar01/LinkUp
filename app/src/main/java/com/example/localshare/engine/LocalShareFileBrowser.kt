package com.example.localshare.engine

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import com.example.data.local.StorageScannerEngine
import com.example.data.model.StorageSource
import com.example.localshare.model.LocalBrowserCategory
import com.example.localshare.model.LocalBrowserItem
import com.example.localshare.model.LocalBrowserSort
import com.example.localshare.model.LocalSelectedFile
import com.example.localshare.model.LocalShareFormatters
import com.example.localshare.model.LocalStorageVolume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.UUID

/**
 * Real Android filesystem & MediaStore discovery engine for LinkUp Share -> Send.
 * Supports internal storage and removable SD cards across all 6 categories without
 * requiring manual scanning or loading entire files into memory.
 */
object LocalShareFileBrowser {

    private val VIDEO_EXTS = setOf("mp4", "mkv", "avi", "mov", "webm", "3gp", "m4v", "wmv", "flv", "ts")
    private val AUDIO_EXTS = setOf("mp3", "wav", "aac", "flac", "m4a", "ogg", "opus", "wma", "amr", "mid")
    private val IMAGE_EXTS = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif", "dng", "raw")
    private val DOC_EXTS = setOf(
        "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "rtf", "csv",
        "odt", "ods", "odp", "epub", "md", "json", "xml", "html", "htm", "log"
    )

    private val SKIP_DIRS = setOf("Android", ".thumbnails", ".trash", "lost+found", ".cache")
    private const val MAX_FALLBACK_FILES = 600
    private const val MAX_FALLBACK_DEPTH = 4

    suspend fun discoverVolumes(context: Context): List<LocalStorageVolume> = withContext(Dispatchers.IO) {
        try {
            val devices = StorageScannerEngine(context).discoverStorageDevices()
            devices
                .filter { it.mountPath.isNotBlank() && File(it.mountPath).exists() && File(it.mountPath).canRead() }
                .distinctBy { runCatching { File(it.mountPath).canonicalPath }.getOrDefault(it.mountPath) }
                .mapIndexed { idx, dev ->
                    val label = when (dev.source) {
                        StorageSource.LOCAL -> "Internal Storage"
                        StorageSource.SD_CARD -> if (idx <= 1) "SD Card" else "SD Card $idx"
                        StorageSource.USB -> "USB Storage"
                        else -> dev.source.displayName
                    }
                    LocalStorageVolume(
                        id = dev.mountPath,
                        label = label,
                        rootPath = dev.mountPath,
                        isRemovable = dev.source == StorageSource.SD_CARD || dev.source == StorageSource.USB
                    )
                }
        } catch (_: Exception) {
            emptyList()
        }
    }

    suspend fun loadCategory(
        context: Context,
        category: LocalBrowserCategory,
        volumes: List<LocalStorageVolume> = emptyList(),
        currentFolderPath: String? = null
    ): List<LocalBrowserItem> = withContext(Dispatchers.IO) {
        when (category) {
            LocalBrowserCategory.VIDEOS -> loadVideos(context, volumes)
            LocalBrowserCategory.MUSIC -> loadMusic(context, volumes)
            LocalBrowserCategory.PICTURES -> loadPictures(context, volumes)
            LocalBrowserCategory.DOCUMENTS -> loadMediaStoreFiles(context, LocalBrowserCategory.DOCUMENTS, volumes)
            LocalBrowserCategory.OTHER -> loadMediaStoreFiles(context, LocalBrowserCategory.OTHER, volumes)
            LocalBrowserCategory.FOLDERS -> loadFolderContents(context, currentFolderPath, volumes)
        }
    }

    fun filterAndSort(
        items: List<LocalBrowserItem>,
        query: String,
        sort: LocalBrowserSort
    ): List<LocalBrowserItem> {
        val cleanQuery = query.trim().lowercase(Locale.ROOT)
        val filtered = if (cleanQuery.isEmpty()) {
            items
        } else {
            items.filter {
                it.name.lowercase(Locale.ROOT).contains(cleanQuery) ||
                    it.subtitle.lowercase(Locale.ROOT).contains(cleanQuery)
            }
        }

        val comparator = when (sort) {
            LocalBrowserSort.DATE_DESC -> compareByDescending<LocalBrowserItem> { it.modifiedTimeMs }.thenBy { it.name.lowercase(Locale.ROOT) }
            LocalBrowserSort.DATE_ASC -> compareBy<LocalBrowserItem> { it.modifiedTimeMs }.thenBy { it.name.lowercase(Locale.ROOT) }
            LocalBrowserSort.NAME_ASC -> compareBy<LocalBrowserItem> { it.name.lowercase(Locale.ROOT) }
            LocalBrowserSort.NAME_DESC -> compareByDescending<LocalBrowserItem> { it.name.lowercase(Locale.ROOT) }
            LocalBrowserSort.SIZE_DESC -> compareByDescending<LocalBrowserItem> { it.sizeBytes }.thenBy { it.name.lowercase(Locale.ROOT) }
            LocalBrowserSort.SIZE_ASC -> compareBy<LocalBrowserItem> { it.sizeBytes }.thenBy { it.name.lowercase(Locale.ROOT) }
        }

        // Always keep directories before files when browsing folders
        return filtered.sortedWith(compareByDescending<LocalBrowserItem> { it.isDirectory }.then(comparator))
    }

    fun toSelectedFile(item: LocalBrowserItem): LocalSelectedFile {
        val mime = item.mimeType.ifBlank { guessMimeType(item.name) }
        val filePath = item.path.takeIf { it.isNotBlank() && File(it).let { f -> f.exists() && f.isFile && f.canRead() } }
        return LocalSelectedFile(
            id = UUID.randomUUID().toString(),
            name = LocalShareStorage.sanitizeFileName(item.name),
            sizeBytes = item.sizeBytes.coerceAtLeast(0L),
            mimeType = mime,
            uri = item.uri,
            filePath = filePath,
            sourceKey = item.key
        )
    }

    fun classifyExtension(fileName: String): LocalBrowserCategory {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return when {
            ext in VIDEO_EXTS -> LocalBrowserCategory.VIDEOS
            ext in AUDIO_EXTS -> LocalBrowserCategory.MUSIC
            ext in IMAGE_EXTS -> LocalBrowserCategory.PICTURES
            ext in DOC_EXTS -> LocalBrowserCategory.DOCUMENTS
            else -> LocalBrowserCategory.OTHER
        }
    }

    fun guessMimeType(fileName: String): String {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        if (ext.isBlank()) return "application/octet-stream"
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
            ?: when (ext) {
                "apk" -> "application/vnd.android.package-archive"
                "mkv" -> "video/x-matroska"
                "md" -> "text/markdown"
                "json" -> "application/json"
                "7z" -> "application/x-7z-compressed"
                "rar" -> "application/vnd.rar"
                else -> "application/octet-stream"
            }
    }

    private fun loadVideos(context: Context, volumes: List<LocalStorageVolume>): List<LocalBrowserItem> {
        val results = linkedMapOf<String, LocalBrowserItem>()
        runCatching {
            val uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
            } else {
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            }
            val projection = arrayOf(
                MediaStore.Video.Media._ID,
                MediaStore.Video.Media.DISPLAY_NAME,
                MediaStore.Video.Media.SIZE,
                MediaStore.Video.Media.DATE_MODIFIED,
                MediaStore.Video.Media.MIME_TYPE,
                MediaStore.Video.Media.DURATION,
                MediaStore.Video.Media.DATA
            )
            context.contentResolver.query(
                uri, projection, "${MediaStore.Video.Media.SIZE} > 0", null,
                "${MediaStore.Video.Media.DATE_MODIFIED} DESC"
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
                val nameIdx = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
                val sizeIdx = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE)
                val dateIdx = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_MODIFIED)
                val mimeIdx = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.MIME_TYPE)
                val durIdx = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION)
                val dataIdx = cursor.getColumnIndex(MediaStore.Video.Media.DATA)
                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idIdx)
                    val contentUri = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id)
                    val name = cursor.getString(nameIdx).orEmpty().ifBlank { "video_$id.mp4" }
                    val size = cursor.getLong(sizeIdx).coerceAtLeast(0L)
                    val modMs = cursor.getLong(dateIdx) * 1000L
                    val mime = cursor.getString(mimeIdx).orEmpty().ifBlank { guessMimeType(name) }
                    val durMs = cursor.getLong(durIdx).coerceAtLeast(0L)
                    val path = if (dataIdx >= 0) cursor.getString(dataIdx).orEmpty() else ""
                    val key = path.ifBlank { contentUri.toString() }
                    val durText = LocalShareFormatters.formatDuration(durMs)
                    results[key] = LocalBrowserItem(
                        key = key,
                        name = name,
                        path = path,
                        uri = contentUri,
                        sizeBytes = size,
                        modifiedTimeMs = modMs,
                        mimeType = mime,
                        category = LocalBrowserCategory.VIDEOS,
                        durationMs = durMs,
                        subtitle = if (durText.isNotBlank()) durText else "Video"
                    )
                }
            }
        }
        if (results.isEmpty()) {
            scanFilesystemFallback(context, volumes, LocalBrowserCategory.VIDEOS, results)
        }
        return results.values.toList()
    }

    private fun loadMusic(context: Context, volumes: List<LocalStorageVolume>): List<LocalBrowserItem> {
        val results = linkedMapOf<String, LocalBrowserItem>()
        runCatching {
            val uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
            } else {
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
            }
            val projection = arrayOf(
                MediaStore.Audio.Media._ID,
                MediaStore.Audio.Media.DISPLAY_NAME,
                MediaStore.Audio.Media.ARTIST,
                MediaStore.Audio.Media.SIZE,
                MediaStore.Audio.Media.DATE_MODIFIED,
                MediaStore.Audio.Media.MIME_TYPE,
                MediaStore.Audio.Media.DURATION,
                MediaStore.Audio.Media.DATA
            )
            context.contentResolver.query(
                uri, projection, "${MediaStore.Audio.Media.SIZE} > 0", null,
                "${MediaStore.Audio.Media.DATE_MODIFIED} DESC"
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val nameIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
                val artistIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                val sizeIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
                val dateIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_MODIFIED)
                val mimeIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.MIME_TYPE)
                val durIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                val dataIdx = cursor.getColumnIndex(MediaStore.Audio.Media.DATA)
                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idIdx)
                    val contentUri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
                    val name = cursor.getString(nameIdx).orEmpty().ifBlank { "audio_$id.mp3" }
                    val artist = cursor.getString(artistIdx).orEmpty()
                        .takeIf { it.isNotBlank() && it != "<unknown>" }.orEmpty()
                    val size = cursor.getLong(sizeIdx).coerceAtLeast(0L)
                    val modMs = cursor.getLong(dateIdx) * 1000L
                    val mime = cursor.getString(mimeIdx).orEmpty().ifBlank { guessMimeType(name) }
                    val durMs = cursor.getLong(durIdx).coerceAtLeast(0L)
                    val path = if (dataIdx >= 0) cursor.getString(dataIdx).orEmpty() else ""
                    val key = path.ifBlank { contentUri.toString() }
                    val durText = LocalShareFormatters.formatDuration(durMs)
                    val subtitle = listOf(artist, durText).filter { it.isNotBlank() }.joinToString(" • ")
                    results[key] = LocalBrowserItem(
                        key = key,
                        name = name,
                        path = path,
                        uri = contentUri,
                        sizeBytes = size,
                        modifiedTimeMs = modMs,
                        mimeType = mime,
                        category = LocalBrowserCategory.MUSIC,
                        durationMs = durMs,
                        subtitle = subtitle.ifBlank { "Audio" }
                    )
                }
            }
        }
        if (results.isEmpty()) {
            scanFilesystemFallback(context, volumes, LocalBrowserCategory.MUSIC, results)
        }
        return results.values.toList()
    }

    private fun loadPictures(context: Context, volumes: List<LocalStorageVolume>): List<LocalBrowserItem> {
        val results = linkedMapOf<String, LocalBrowserItem>()
        runCatching {
            val uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
            } else {
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            }
            val projection = arrayOf(
                MediaStore.Images.Media._ID,
                MediaStore.Images.Media.DISPLAY_NAME,
                MediaStore.Images.Media.SIZE,
                MediaStore.Images.Media.DATE_MODIFIED,
                MediaStore.Images.Media.MIME_TYPE,
                MediaStore.Images.Media.DATA
            )
            context.contentResolver.query(
                uri, projection, "${MediaStore.Images.Media.SIZE} > 0", null,
                "${MediaStore.Images.Media.DATE_MODIFIED} DESC"
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                val nameIdx = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
                val sizeIdx = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.SIZE)
                val dateIdx = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_MODIFIED)
                val mimeIdx = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.MIME_TYPE)
                val dataIdx = cursor.getColumnIndex(MediaStore.Images.Media.DATA)
                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idIdx)
                    val contentUri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)
                    val name = cursor.getString(nameIdx).orEmpty().ifBlank { "image_$id.jpg" }
                    val size = cursor.getLong(sizeIdx).coerceAtLeast(0L)
                    val modMs = cursor.getLong(dateIdx) * 1000L
                    val mime = cursor.getString(mimeIdx).orEmpty().ifBlank { guessMimeType(name) }
                    val path = if (dataIdx >= 0) cursor.getString(dataIdx).orEmpty() else ""
                    val key = path.ifBlank { contentUri.toString() }
                    results[key] = LocalBrowserItem(
                        key = key,
                        name = name,
                        path = path,
                        uri = contentUri,
                        sizeBytes = size,
                        modifiedTimeMs = modMs,
                        mimeType = mime,
                        category = LocalBrowserCategory.PICTURES,
                        subtitle = name.substringAfterLast('.', "").uppercase(Locale.ROOT).ifBlank { "Image" }
                    )
                }
            }
        }
        if (results.isEmpty()) {
            scanFilesystemFallback(context, volumes, LocalBrowserCategory.PICTURES, results)
        }
        return results.values.toList()
    }

    private fun loadMediaStoreFiles(
        context: Context,
        targetCategory: LocalBrowserCategory,
        volumes: List<LocalStorageVolume>
    ): List<LocalBrowserItem> {
        val results = linkedMapOf<String, LocalBrowserItem>()
        // Scan accessible files directly first so Documents & Other include SD card files too
        scanFilesystemFallback(context, volumes, targetCategory, results)

        runCatching {
            val uri = MediaStore.Files.getContentUri("external")
            val projection = arrayOf(
                MediaStore.Files.FileColumns._ID,
                MediaStore.Files.FileColumns.DISPLAY_NAME,
                MediaStore.Files.FileColumns.SIZE,
                MediaStore.Files.FileColumns.DATE_MODIFIED,
                MediaStore.Files.FileColumns.MIME_TYPE,
                MediaStore.Files.FileColumns.DATA
            )
            context.contentResolver.query(
                uri, projection, "${MediaStore.Files.FileColumns.SIZE} > 0", null,
                "${MediaStore.Files.FileColumns.DATE_MODIFIED} DESC"
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns._ID)
                val nameIdx = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DISPLAY_NAME)
                val sizeIdx = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.SIZE)
                val dateIdx = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DATE_MODIFIED)
                val mimeIdx = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.MIME_TYPE)
                val dataIdx = cursor.getColumnIndex(MediaStore.Files.FileColumns.DATA)
                while (cursor.moveToNext() && results.size < MAX_FALLBACK_FILES * 2) {
                    val path = if (dataIdx >= 0) cursor.getString(dataIdx).orEmpty() else ""
                    if (path.isNotBlank() && File(path).isDirectory) continue
                    val id = cursor.getLong(idIdx)
                    val name = cursor.getString(nameIdx).orEmpty()
                        .ifBlank { path.substringAfterLast('/').ifBlank { "file_$id" } }
                    val classified = classifyExtension(name)
                    if (classified != targetCategory) continue
                    val contentUri = ContentUris.withAppendedId(uri, id)
                    val key = path.ifBlank { contentUri.toString() }
                    if (results.containsKey(key)) continue
                    val size = cursor.getLong(sizeIdx).coerceAtLeast(0L)
                    val modMs = cursor.getLong(dateIdx) * 1000L
                    val mime = cursor.getString(mimeIdx).orEmpty().ifBlank { guessMimeType(name) }
                    results[key] = LocalBrowserItem(
                        key = key,
                        name = name,
                        path = path,
                        uri = contentUri,
                        sizeBytes = size,
                        modifiedTimeMs = modMs,
                        mimeType = mime,
                        category = targetCategory,
                        subtitle = name.substringAfterLast('.', "").uppercase(Locale.ROOT).ifBlank { "File" }
                    )
                }
            }
        }
        return results.values.toList()
    }

    private fun loadFolderContents(
        context: Context,
        folderPath: String?,
        volumes: List<LocalStorageVolume>
    ): List<LocalBrowserItem> {
        val activeVolumes = if (volumes.isNotEmpty()) volumes else runCatching {
            StorageScannerEngine(context).discoverStorageDevices().map {
                LocalStorageVolume(it.mountPath, it.source.displayName, it.mountPath, it.source == StorageSource.SD_CARD)
            }
        }.getOrDefault(emptyList())

        if (folderPath.isNullOrBlank()) {
            // Show all mounted storage roots (Internal Storage + SD card + USB)
            return activeVolumes.mapNotNull { vol ->
                val dir = File(vol.rootPath)
                if (!dir.exists() || !dir.isDirectory) return@mapNotNull null
                val count = runCatching { dir.listFiles()?.count { !it.name.startsWith('.') } ?: 0 }.getOrDefault(0)
                LocalBrowserItem(
                    key = dir.absolutePath,
                    name = vol.label,
                    path = dir.absolutePath,
                    isDirectory = true,
                    modifiedTimeMs = dir.lastModified(),
                    category = LocalBrowserCategory.FOLDERS,
                    childCount = count,
                    subtitle = "$count items"
                )
            }
        }

        val dir = File(folderPath)
        if (!dir.exists() || !dir.isDirectory || !dir.canRead()) return emptyList()
        val children = runCatching { dir.listFiles()?.toList().orEmpty() }.getOrDefault(emptyList())
        return children
            .filter { !it.name.startsWith('.') }
            .map { child ->
                if (child.isDirectory) {
                    val count = runCatching { child.listFiles()?.count { !it.name.startsWith('.') } ?: 0 }.getOrDefault(0)
                    LocalBrowserItem(
                        key = child.absolutePath,
                        name = child.name,
                        path = child.absolutePath,
                        isDirectory = true,
                        modifiedTimeMs = child.lastModified(),
                        category = LocalBrowserCategory.FOLDERS,
                        childCount = count,
                        subtitle = "$count item${if (count == 1) "" else "s"}"
                    )
                } else {
                    val cat = classifyExtension(child.name)
                    LocalBrowserItem(
                        key = child.absolutePath,
                        name = child.name,
                        path = child.absolutePath,
                        uri = Uri.fromFile(child),
                        isDirectory = false,
                        sizeBytes = child.length().coerceAtLeast(0L),
                        modifiedTimeMs = child.lastModified(),
                        mimeType = guessMimeType(child.name),
                        category = cat,
                        subtitle = child.extension.uppercase(Locale.ROOT).ifBlank { "File" }
                    )
                }
            }
    }

    private fun scanFilesystemFallback(
        context: Context,
        volumes: List<LocalStorageVolume>,
        targetCategory: LocalBrowserCategory,
        out: MutableMap<String, LocalBrowserItem>
    ) {
        val roots = if (volumes.isNotEmpty()) {
            volumes.map { File(it.rootPath) }
        } else {
            runCatching { listOf(StorageScannerEngine(context).getPrimaryStorageRoot()) }.getOrDefault(emptyList())
        }

        fun walk(dir: File, depth: Int) {
            if (depth > MAX_FALLBACK_DEPTH || out.size >= MAX_FALLBACK_FILES) return
            val files = runCatching { dir.listFiles() }.getOrNull() ?: return
            for (f in files) {
                if (out.size >= MAX_FALLBACK_FILES) return
                val name = f.name
                if (name.startsWith('.') || name in SKIP_DIRS) continue
                if (f.isDirectory) {
                    walk(f, depth + 1)
                } else if (f.isFile && f.canRead() && f.length() > 0L) {
                    val cat = classifyExtension(name)
                    if (cat == targetCategory) {
                        val key = f.absolutePath
                        if (!out.containsKey(key)) {
                            out[key] = LocalBrowserItem(
                                key = key,
                                name = name,
                                path = key,
                                uri = Uri.fromFile(f),
                                isDirectory = false,
                                sizeBytes = f.length(),
                                modifiedTimeMs = f.lastModified(),
                                mimeType = guessMimeType(name),
                                category = cat,
                                subtitle = f.extension.uppercase(Locale.ROOT).ifBlank { "File" }
                            )
                        }
                    }
                }
            }
        }

        roots.forEach { root ->
            if (root.exists() && root.isDirectory && root.canRead()) {
                walk(root, 0)
            }
        }
    }
}
