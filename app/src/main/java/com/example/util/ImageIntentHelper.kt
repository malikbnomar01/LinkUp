package com.example.util

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.provider.Settings
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import androidx.core.content.IntentCompat
import com.example.data.gallery.GalleryImage
import com.example.data.gallery.GalleryMediaType
import com.example.data.local.StorageScannerEngine
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import java.io.File
import java.util.Locale

data class CompatibleImageApp(
    val packageName: String,
    val activityName: String,
    val label: String,
    val icon: Drawable
)

object ImageIntentHelper {

    val SUPPORTED_IMAGE_EXTENSIONS: Set<String> = setOf(
        "jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif", "avif",
        "dng", "raw", "tiff", "tif", "ico", "wbmp"
    )

    fun isSupportedImageExtensionOrMime(extension: String, mimeType: String?): Boolean {
        val ext = extension.trim().lowercase(Locale.ROOT)
        val mime = mimeType?.substringBefore(';')?.trim()?.lowercase(Locale.ROOT).orEmpty()
        if (mime.startsWith("video/") || mime.startsWith("audio/")) return false
        if (ext.isNotBlank()) {
            return ext in SUPPORTED_IMAGE_EXTENSIONS
        }
        return mime.startsWith("image/")
    }

    fun isImageFileItem(item: FileItem): Boolean {
        if (item.isDirectory) return false
        if (item.category == FileCategory.VIDEOS || item.category == FileCategory.AUDIO) return false
        val ext = item.extension.ifBlank { item.name.substringAfterLast('.', "") }
        if (ext.isNotBlank()) {
            return ext.lowercase(Locale.ROOT) in SUPPORTED_IMAGE_EXTENSIONS
        }
        return item.category == FileCategory.IMAGES || item.mimeType.startsWith("image/", ignoreCase = true)
    }

    fun resolveImageMimeType(fileName: String, existingMime: String?): String {
        val cleanExisting = existingMime?.substringBefore(';')?.trim()?.lowercase(Locale.ROOT).orEmpty()
        if (cleanExisting.startsWith("image/") && cleanExisting != "image/*") {
            return cleanExisting
        }
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        val fromMap = if (ext.isNotBlank()) {
            MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
        } else {
            null
        }
        if (!fromMap.isNullOrBlank() && fromMap.startsWith("image/", ignoreCase = true)) {
            return fromMap
        }
        return when (ext) {
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "gif" -> "image/gif"
            "webp" -> "image/webp"
            "bmp" -> "image/bmp"
            "heic" -> "image/heic"
            "heif" -> "image/heif"
            "avif" -> "image/avif"
            else -> "image/*"
        }
    }

    fun resolveShareableImageUri(
        context: Context,
        path: String?,
        contentUriString: String?
    ): Uri? {
        if (!path.isNullOrBlank()) {
            val file = File(path)
            if (file.exists() && file.isFile) {
                val fpUri = runCatching {
                    FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                }.getOrNull()
                if (fpUri != null) return fpUri
            }
        }
        if (!contentUriString.isNullOrBlank()) {
            return runCatching { Uri.parse(contentUriString) }.getOrNull()
        }
        return null
    }

    fun resolveShareableImageUri(context: Context, fileItem: FileItem): Uri? =
        resolveShareableImageUri(context, fileItem.path, fileItem.contentUriString)

    fun resolveShareableImageUri(context: Context, image: GalleryImage): Uri? =
        resolveShareableImageUri(context, image.path, image.contentUriString)

    fun queryCompatibleImageApps(
        context: Context,
        uri: Uri,
        mimeType: String
    ): List<CompatibleImageApp> {
        val pm = context.packageManager
        val normalizedMime = mimeType.takeIf { it.startsWith("image/", ignoreCase = true) } ?: "image/*"
        val queryIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, normalizedMime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val resolveInfos = queryActivitiesCompat(pm, queryIntent).ifEmpty {
            val fallbackIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "image/*")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            queryActivitiesCompat(pm, fallbackIntent)
        }

        val ownPkg = context.packageName
        val seen = HashSet<String>()
        val results = mutableListOf<CompatibleImageApp>()
        for (info in resolveInfos) {
            val actInfo = info.activityInfo ?: continue
            val pkg = actInfo.packageName ?: continue
            val cls = actInfo.name ?: continue
            if (pkg == ownPkg) continue
            val key = "$pkg/$cls"
            if (!seen.add(key)) continue
            val label = runCatching { info.loadLabel(pm).toString() }.getOrElse { pkg }
            val icon = runCatching { info.loadIcon(pm) }.getOrNull() ?: continue
            results.add(
                CompatibleImageApp(
                    packageName = pkg,
                    activityName = cls,
                    label = label.ifBlank { pkg },
                    icon = icon
                )
            )
        }
        return results.sortedBy { it.label.lowercase(Locale.ROOT) }
    }

    private fun queryActivitiesCompat(
        pm: PackageManager,
        intent: Intent
    ): List<android.content.pm.ResolveInfo> {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(
                    intent,
                    PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong())
                )
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
            }
        }.getOrDefault(emptyList())
    }

    fun launchImageWithApp(
        context: Context,
        uri: Uri,
        mimeType: String,
        app: CompatibleImageApp
    ): ShareActionResult {
        val normalizedMime = mimeType.takeIf { it.startsWith("image/", ignoreCase = true) } ?: "image/*"
        val launchIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, normalizedMime)
            component = ComponentName(app.packageName, app.activityName)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (context !is android.app.Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        runCatching {
            context.grantUriPermission(
                app.packageName,
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }
        return try {
            context.startActivity(launchIntent)
            ShareActionResult.Launched("Opened in ${app.label}")
        } catch (_: ActivityNotFoundException) {
            ShareActionResult.Failure("${app.label} cannot open this image.")
        } catch (e: SecurityException) {
            ShareActionResult.Failure("Permission denied opening image in ${app.label}.")
        } catch (e: Exception) {
            ShareActionResult.Failure("Unable to open image in ${app.label}: ${e.message ?: "Unknown error"}")
        }
    }

    fun openDefaultAppSettings(context: Context): ShareActionResult {
        val candidates = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                add(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))
            }
            add(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.fromParts("package", context.packageName, null)
                }
            )
            add(Intent(Settings.ACTION_SETTINGS))
        }
        for (candidate in candidates) {
            if (context !is android.app.Activity) {
                candidate.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val started = runCatching {
                context.startActivity(candidate)
                true
            }.getOrDefault(false)
            if (started) {
                return ShareActionResult.Launched("Opened Android default app settings")
            }
        }
        return ShareActionResult.Failure("Unable to open Android default app settings")
    }

    fun isIncomingImageIntent(context: Context, intent: Intent?): Boolean {
        if (intent == null) return false
        val action = intent.action ?: return false
        if (action != Intent.ACTION_VIEW && action != Intent.ACTION_SEND) return false
        val uri = extractIncomingImageUri(intent) ?: return false
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return false
        if (scheme != ContentResolver.SCHEME_CONTENT && scheme != ContentResolver.SCHEME_FILE) {
            return false
        }
        val intentMime = intent.type?.lowercase(Locale.ROOT).orEmpty()
        if (intentMime.startsWith("image/")) return true
        val resolvedMime = runCatching { context.contentResolver.getType(uri) }.getOrNull()
            ?.lowercase(Locale.ROOT)
            .orEmpty()
        if (resolvedMime.startsWith("image/")) return true
        val ext = (uri.lastPathSegment ?: "").substringAfterLast('.', "").lowercase(Locale.ROOT)
        return ext in SUPPORTED_IMAGE_EXTENSIONS
    }

    fun extractIncomingImageUri(intent: Intent?): Uri? {
        if (intent == null) return null
        return when (intent.action) {
            Intent.ACTION_VIEW -> intent.data
            Intent.ACTION_SEND -> IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                ?: intent.data
            else -> null
        }
    }

    fun resolveGalleryImageFromIntent(context: Context, intent: Intent?): GalleryImage? {
        if (!isIncomingImageIntent(context, intent)) return null
        val uri = extractIncomingImageUri(intent) ?: return null
        val hintMime = intent?.type
        if (intent?.action == Intent.ACTION_VIEW &&
            (intent.flags and Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION) != 0
        ) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
        }
        return resolveGalleryImageFromUri(context, uri, hintMime)
    }

    fun resolveGalleryImageFromUri(
        context: Context,
        uri: Uri,
        hintMimeType: String? = null
    ): GalleryImage? {
        val scheme = uri.scheme?.lowercase(Locale.ROOT).orEmpty()
        return when (scheme) {
            ContentResolver.SCHEME_FILE -> {
                val rawPath = uri.path ?: return null
                val file = File(rawPath)
                if (!file.exists() || !file.isFile) return null
                val ext = file.extension.lowercase(Locale.ROOT)
                val mime = resolveImageMimeType(file.name, hintMimeType)
                if (!isSupportedImageExtensionOrMime(ext, mime)) return null
                val (width, height) = readFileDimensions(file)
                val canonical = StorageScannerEngine.safeCanonicalPath(file)
                GalleryImage(
                    id = canonical,
                    name = file.name,
                    path = canonical,
                    contentUriString = uri.toString(),
                    sizeBytes = file.length(),
                    dateModifiedMs = file.lastModified().takeIf { it > 0L } ?: System.currentTimeMillis(),
                    width = width,
                    height = height,
                    mimeType = mime,
                    bucketName = file.parentFile?.name ?: "Images",
                    parentPath = file.parent ?: "",
                    isFavorite = false,
                    mediaType = GalleryMediaType.IMAGE
                )
            }
            ContentResolver.SCHEME_CONTENT -> {
                val cr = context.contentResolver
                val crMime = runCatching { cr.getType(uri) }.getOrNull()
                var displayName: String? = null
                var sizeBytes = 0L
                var resolvedPath = ""
                runCatching {
                    val projection = arrayOf(
                        OpenableColumns.DISPLAY_NAME,
                        OpenableColumns.SIZE,
                        @Suppress("DEPRECATION")
                        MediaStore.Images.Media.DATA
                    )
                    cr.query(uri, projection, null, null, null)?.use { cursor ->
                        if (cursor.moveToFirst()) {
                            val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                            val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                            @Suppress("DEPRECATION")
                            val dataIdx = cursor.getColumnIndex(MediaStore.Images.Media.DATA)
                            if (nameIdx >= 0) displayName = cursor.getString(nameIdx)?.takeIf { it.isNotBlank() }
                            if (sizeIdx >= 0) sizeBytes = cursor.getLong(sizeIdx).coerceAtLeast(0L)
                            if (dataIdx >= 0) {
                                val candidatePath = cursor.getString(dataIdx)?.takeIf { it.isNotBlank() }.orEmpty()
                                if (candidatePath.isNotBlank() && File(candidatePath).exists()) {
                                    resolvedPath = candidatePath
                                }
                            }
                        }
                    }
                }
                if (displayName == null) {
                    runCatching {
                        cr.query(
                            uri,
                            arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                            null,
                            null,
                            null
                        )?.use { cursor ->
                            if (cursor.moveToFirst()) {
                                val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                                val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                                if (nameIdx >= 0) displayName = cursor.getString(nameIdx)?.takeIf { it.isNotBlank() }
                                if (sizeIdx >= 0 && sizeBytes == 0L) sizeBytes = cursor.getLong(sizeIdx).coerceAtLeast(0L)
                            }
                        }
                    }
                }

                val name = displayName
                    ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
                    ?: "Image_${System.currentTimeMillis()}.jpg"
                val mime = resolveImageMimeType(name, crMime ?: hintMimeType)
                val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
                if (!isSupportedImageExtensionOrMime(ext, mime)) return null

                // Verify stream is readable and inspect dimensions without modifying the source image
                var readable = false
                var width = 0
                var height = 0
                runCatching {
                    cr.openInputStream(uri)?.use { stream ->
                        readable = true
                        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeStream(stream, null, opts)
                        if (opts.outWidth > 0 && opts.outHeight > 0) {
                            width = opts.outWidth
                            height = opts.outHeight
                        }
                    }
                }
                if (!readable && resolvedPath.isNotBlank()) {
                    val f = File(resolvedPath)
                    readable = f.exists() && f.isFile && f.canRead()
                    if (sizeBytes == 0L) sizeBytes = f.length()
                    if (width == 0 && height == 0) {
                        val (w, h) = readFileDimensions(f)
                        width = w
                        height = h
                    }
                }
                if (!readable) return null

                val parentPath = if (resolvedPath.isNotBlank()) File(resolvedPath).parent.orEmpty() else ""
                val modTime = if (resolvedPath.isNotBlank()) {
                    File(resolvedPath).lastModified().takeIf { it > 0L } ?: System.currentTimeMillis()
                } else {
                    System.currentTimeMillis()
                }
                GalleryImage(
                    id = resolvedPath.ifBlank { uri.toString() },
                    name = name,
                    path = resolvedPath,
                    contentUriString = uri.toString(),
                    sizeBytes = sizeBytes,
                    dateModifiedMs = modTime,
                    width = width,
                    height = height,
                    mimeType = mime,
                    bucketName = File(parentPath).name.ifBlank { "External" },
                    parentPath = parentPath,
                    isFavorite = false,
                    mediaType = GalleryMediaType.IMAGE
                )
            }
            else -> null
        }
    }

    fun buildViewerListForFile(
        clickedFile: FileItem,
        siblingCandidates: List<FileItem>,
        galleryImages: List<GalleryImage>,
        favoritePaths: Set<String>
    ): Pair<List<GalleryImage>, Int> {
        val galleryByKey = galleryImages.associateBy { it.selectionKey }
        val clickedParentNorm = normalizeDirKey(
            clickedFile.parentDirectory.ifBlank { File(clickedFile.path).parent.orEmpty() }
        )
        val orderedByKey = LinkedHashMap<String, GalleryImage>()

        fun addCandidate(fileItem: FileItem) {
            if (!isImageFileItem(fileItem)) return
            val key = GalleryImage.normalizeGalleryKey(
                fileItem.path.ifBlank { fileItem.contentUriString ?: fileItem.id }
            )
            if (orderedByKey.containsKey(key)) return
            val existingGallery = galleryByKey[key]
            val isFav = favoritePaths.contains(fileItem.path) ||
                favoritePaths.contains(GalleryImage.normalizeGalleryKey(fileItem.path)) ||
                (existingGallery?.isFavorite == true)
            orderedByKey[key] = existingGallery?.copy(isFavorite = isFav) ?: fileItemToGalleryImage(fileItem, isFav)
        }

        val matchingDirectorySiblings = siblingCandidates.filter { cand ->
            isImageFileItem(cand) && (
                clickedParentNorm.isBlank() ||
                    normalizeDirKey(cand.parentDirectory.ifBlank { File(cand.path).parent.orEmpty() }) == clickedParentNorm
                )
        }
        matchingDirectorySiblings.forEach(::addCandidate)

        // Also include direct filesystem siblings in the same folder when readable so navigation
        // across images inside any directory works even before background indexing finishes.
        val parentFile = if (clickedFile.path.isNotBlank()) File(clickedFile.path).parentFile else null
        if (parentFile != null && parentFile.exists() && parentFile.isDirectory && parentFile.canRead()) {
            runCatching { parentFile.listFiles() }
                .getOrNull()
                ?.filter { it.isFile && isSupportedImageExtensionOrMime(it.extension, null) }
                ?.sortedBy { it.name.lowercase(Locale.ROOT) }
                ?.forEach { child ->
                    val ext = child.extension.lowercase(Locale.ROOT)
                    addCandidate(
                        FileItem(
                            id = child.absolutePath,
                            name = child.name,
                            path = child.absolutePath,
                            sizeBytes = child.length(),
                            modifiedTime = child.lastModified(),
                            isDirectory = false,
                            extension = ext,
                            category = FileCategory.IMAGES,
                            mimeType = resolveImageMimeType(child.name, null),
                            parentDirectory = child.parent.orEmpty(),
                            isHidden = child.name.startsWith(".")
                        )
                    )
                }
        }

        // Always guarantee the clicked image itself is present
        val clickedKey = GalleryImage.normalizeGalleryKey(
            clickedFile.path.ifBlank { clickedFile.contentUriString ?: clickedFile.id }
        )
        if (!orderedByKey.containsKey(clickedKey)) {
            val existingGallery = galleryByKey[clickedKey]
            val isFav = favoritePaths.contains(clickedFile.path) ||
                favoritePaths.contains(clickedKey) ||
                (existingGallery?.isFavorite == true)
            orderedByKey[clickedKey] = existingGallery?.copy(isFavorite = isFav)
                ?: fileItemToGalleryImage(clickedFile, isFav)
        }

        val list = orderedByKey.values.toList()
        val initialIndex = list.indexOfFirst {
            it.selectionKey == clickedKey ||
                (clickedFile.path.isNotBlank() && it.path == clickedFile.path)
        }.coerceAtLeast(0)
        return list to initialIndex
    }

    fun fileItemToGalleryImage(item: FileItem, isFavorite: Boolean = item.isFavorite): GalleryImage {
        val parent = item.parentDirectory.ifBlank { File(item.path).parent.orEmpty() }
        return GalleryImage(
            id = item.path.ifBlank { item.contentUriString ?: item.id },
            name = item.name,
            path = item.path,
            contentUriString = item.contentUriString,
            sizeBytes = item.sizeBytes,
            dateModifiedMs = item.modifiedTime,
            mimeType = resolveImageMimeType(item.name, item.mimeType),
            bucketName = File(parent).name.ifBlank { "Images" },
            parentPath = parent,
            isFavorite = isFavorite,
            mediaType = GalleryMediaType.IMAGE
        )
    }

    private fun normalizeDirKey(raw: String): String =
        raw.trim().trimEnd('/').lowercase(Locale.ROOT)

    private fun readFileDimensions(file: File): Pair<Int, Int> {
        return runCatching {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, opts)
            opts.outWidth.coerceAtLeast(0) to opts.outHeight.coerceAtLeast(0)
        }.getOrDefault(0 to 0)
    }
}
