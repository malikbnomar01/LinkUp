package com.example.data.local

import android.content.Context
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import com.example.data.model.FileCategory
import com.example.util.StorageAccessMode
import com.example.util.StoragePermissionHelper
import java.io.File
import java.util.Locale

enum class LinkupFolderCategory(
    val folderName: String,
    val displayName: String
) {
    DOCUMENTS("Documents", "Documents"),
    IMAGES("Images", "Images"),
    VIDEOS("Videos", "Videos"),
    MUSIC("Music", "Music"),
    DOWNLOADS("Downloads", "Downloads"),
    ARCHIVES("Archives", "Archives"),
    OTHER("Other", "Other");

    companion object {
        fun fromSubdirName(rawName: String?): LinkupFolderCategory? {
            if (rawName.isNullOrBlank()) return null
            val cleaned = rawName.trim()
                .removePrefix("Linkup/")
                .removePrefix("linkup/")
                .trim('/')
                .lowercase(Locale.ROOT)
            return when (cleaned) {
                "documents", "document", "docs", "pdf" -> DOCUMENTS
                "images", "image", "pictures", "picture", "photos" -> IMAGES
                "videos", "video", "movies", "movie" -> VIDEOS
                "music", "audio", "songs" -> MUSIC
                "downloads", "download" -> DOWNLOADS
                "archives", "archive", "zip" -> ARCHIVES
                "other", "others", "misc" -> OTHER
                else -> null
            }
        }
    }
}

enum class FileConflictAction {
    RENAME,
    REPLACE,
    CANCEL
}

data class LinkupStorageStatus(
    val rootDir: File,
    val displayPath: String,
    val isPrimaryRootLocation: Boolean,
    val isAppSandboxFallback: Boolean,
    val subfoldersReady: Boolean,
    val needsStoragePermission: Boolean,
    val permissionMessage: String?
)

object LinkupStorageManager {

    const val ROOT_FOLDER_NAME = "Linkup"

    val REQUIRED_SUBFOLDERS: List<LinkupFolderCategory> = listOf(
        LinkupFolderCategory.DOCUMENTS,
        LinkupFolderCategory.IMAGES,
        LinkupFolderCategory.VIDEOS,
        LinkupFolderCategory.MUSIC,
        LinkupFolderCategory.DOWNLOADS,
        LinkupFolderCategory.ARCHIVES,
        LinkupFolderCategory.OTHER
    )

    fun ensureLinkupStructure(context: Context): LinkupStorageStatus {
        val resolution = resolveWritableLinkupRoot(context)
        val rootDir = resolution.rootDir
        var allReady = rootDir.exists() || rootDir.mkdirs()

        for (category in REQUIRED_SUBFOLDERS) {
            val sub = File(rootDir, category.folderName)
            if (!sub.exists()) {
                val created = try {
                    sub.mkdirs()
                } catch (_: Exception) {
                    false
                }
                if (!created && !sub.exists()) {
                    allReady = false
                }
            }
        }

        val permStatus = StoragePermissionHelper.getPermissionStatus(context)
        val needsPermission = when {
            resolution.isAppSandboxFallback -> true
            !resolution.isPrimaryRootLocation && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !permStatus.hasAllFilesAccess -> true
            permStatus.mode == StorageAccessMode.NONE -> true
            else -> false
        }

        val permissionMessage = when {
            resolution.isAppSandboxFallback ->
                "Storage access is restricted. Grant storage permission so Linkup can create and organize folders in your shared device storage."
            !resolution.isPrimaryRootLocation && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !permStatus.hasAllFilesAccess ->
                "Using scoped Documents/Linkup storage. Grant All Files Access if you want Linkup directly in internal storage root."
            permStatus.mode == StorageAccessMode.NONE ->
                "Storage permission was denied. Grant access to browse and organize all device files in Linkup."
            else -> null
        }

        val displayPath = buildDisplayPath(resolution.rootDir, resolution.isPrimaryRootLocation, resolution.isAppSandboxFallback)

        return LinkupStorageStatus(
            rootDir = rootDir,
            displayPath = displayPath,
            isPrimaryRootLocation = resolution.isPrimaryRootLocation,
            isAppSandboxFallback = resolution.isAppSandboxFallback,
            subfoldersReady = allReady,
            needsStoragePermission = needsPermission,
            permissionMessage = permissionMessage
        )
    }

    fun getLinkupRootDirectory(context: Context): File {
        return ensureLinkupStructure(context).rootDir
    }

    fun getSubfolder(context: Context, category: LinkupFolderCategory): File {
        val root = getLinkupRootDirectory(context)
        val folder = File(root, category.folderName)
        if (!folder.exists()) {
            folder.mkdirs()
        }
        return folder
    }

    fun getSubfolder(context: Context, subfolderName: String?): File {
        val matched = LinkupFolderCategory.fromSubdirName(subfolderName)
        return if (matched != null) {
            getSubfolder(context, matched)
        } else {
            val root = getLinkupRootDirectory(context)
            val cleaned = subfolderName.orEmpty().trim().trim('/')
                .removePrefix("Linkup/")
                .removePrefix("linkup/")
                .replace("..", "")
            if (cleaned.isBlank() || cleaned.equals(ROOT_FOLDER_NAME, ignoreCase = true)) {
                root
            } else {
                File(root, cleaned).apply { if (!exists()) mkdirs() }
            }
        }
    }

    fun resolveCategoryForFile(
        fileName: String,
        mimeType: String? = null,
        isDownload: Boolean = false
    ): LinkupFolderCategory {
        val ext = StorageScannerEngine.extractExtension(fileName)
        val detectedMime = StorageScannerEngine.detectMimeType(fileName, ext, mimeType)
        val fileCategory = StorageScannerEngine.determineCategory(
            extension = ext,
            mimeType = detectedMime,
            path = fileName,
            isDirectory = false
        )
        return when (fileCategory) {
            FileCategory.PDF,
            FileCategory.DOCUMENTS,
            FileCategory.NOTES -> LinkupFolderCategory.DOCUMENTS
            FileCategory.IMAGES -> LinkupFolderCategory.IMAGES
            FileCategory.VIDEOS -> LinkupFolderCategory.VIDEOS
            FileCategory.AUDIO -> LinkupFolderCategory.MUSIC
            FileCategory.ARCHIVES -> LinkupFolderCategory.ARCHIVES
            FileCategory.DOWNLOADS -> LinkupFolderCategory.DOWNLOADS
            FileCategory.APK,
            FileCategory.APPLICATIONS,
            FileCategory.OTHER,
            FileCategory.ALL -> if (isDownload) LinkupFolderCategory.DOWNLOADS else LinkupFolderCategory.OTHER
        }
    }

    fun getDestinationDirectoryForFile(
        context: Context,
        fileName: String,
        mimeType: String? = null,
        isDownload: Boolean = false
    ): File {
        val category = resolveCategoryForFile(fileName, mimeType, isDownload)
        return getSubfolder(context, category)
    }

    fun sanitizeFileName(rawName: String, fallbackExt: String = ""): String {
        var clean = rawName.trim()
            .replace("\\", "/")
            .substringAfterLast("/")
            .replace("..", "")
            .replace(Regex("[\\\\/:*?\"<>|\u0000-\u001F]"), "_")
            .trim()
        if (clean.isBlank()) {
            clean = "Linkup_File_${System.currentTimeMillis()}"
        }
        val cleanExt = fallbackExt.trim().trimStart('.')
        return if (cleanExt.isNotBlank() && !clean.contains('.')) {
            "$clean.$cleanExt"
        } else {
            clean
        }
    }

    fun hasConflict(targetDir: File, rawFileName: String, fallbackExt: String = ""): Boolean {
        val cleanName = sanitizeFileName(rawFileName, fallbackExt)
        return File(targetDir, cleanName).exists()
    }

    fun resolveUniqueFile(targetDir: File, rawFileName: String, fallbackExt: String = ""): File {
        if (!targetDir.exists()) targetDir.mkdirs()
        val cleanName = sanitizeFileName(rawFileName, fallbackExt)
        var candidate = File(targetDir, cleanName)
        if (!candidate.exists()) return candidate

        val dotIdx = cleanName.lastIndexOf('.')
        val base = if (dotIdx > 0) cleanName.substring(0, dotIdx) else cleanName
        val ext = if (dotIdx > 0) cleanName.substring(dotIdx) else ""
        var counter = 1
        while (candidate.exists()) {
            candidate = File(targetDir, "$base ($counter)$ext")
            counter++
        }
        return candidate
    }

    fun resolveDestinationWithPolicy(
        targetDir: File,
        rawFileName: String,
        action: FileConflictAction,
        fallbackExt: String = ""
    ): File? {
        if (!targetDir.exists()) targetDir.mkdirs()
        val cleanName = sanitizeFileName(rawFileName, fallbackExt)
        val exact = File(targetDir, cleanName)
        return when (action) {
            FileConflictAction.CANCEL -> null
            FileConflictAction.REPLACE -> exact
            FileConflictAction.RENAME -> resolveUniqueFile(targetDir, cleanName, fallbackExt)
        }
    }

    fun formatReadableLocation(context: Context, file: File): String {
        val root = getLinkupRootDirectory(context)
        val rootPath = root.absolutePath.trimEnd('/')
        val filePath = file.absolutePath
        if (filePath.startsWith("$rootPath/")) {
            val relative = filePath.removePrefix("$rootPath/")
            return "$ROOT_FOLDER_NAME/$relative"
        }
        val primaryRoot = try {
            StorageScannerEngine(context).getPrimaryStorageRoot().absolutePath.trimEnd('/')
        } catch (_: Exception) {
            ""
        }
        if (primaryRoot.isNotBlank() && filePath.startsWith("$primaryRoot/")) {
            return filePath.removePrefix("$primaryRoot/")
        }
        return filePath
    }

    fun notifyMediaScanner(context: Context, file: File) {
        if (!file.exists() || !file.isFile) return
        try {
            val mime = StorageScannerEngine.detectMimeType(
                file.name,
                StorageScannerEngine.extractExtension(file.name),
                null
            )
            MediaScannerConnection.scanFile(
                context.applicationContext,
                arrayOf(file.absolutePath),
                arrayOf(mime),
                null
            )
        } catch (_: Exception) {
        }
    }

    suspend fun notifyFileCreated(
        context: Context,
        file: File,
        fileRepository: FileManagerRepository? = null
    ) {
        if (!file.exists()) return
        notifyMediaScanner(context, file)
        fileRepository?.registerOutputFile(file)
    }

    private data class RootResolution(
        val rootDir: File,
        val isPrimaryRootLocation: Boolean,
        val isAppSandboxFallback: Boolean
    )

    private fun resolveWritableLinkupRoot(context: Context): RootResolution {
        val primaryRoot = StorageScannerEngine(context).getPrimaryStorageRoot()
        val primaryCandidate = File(primaryRoot, ROOT_FOLDER_NAME)
        val canTryPrimary = Build.VERSION.SDK_INT < Build.VERSION_CODES.R ||
            StoragePermissionHelper.hasAllFilesAccess() ||
            canCreateAndWriteDir(primaryCandidate)

        if (canTryPrimary && canCreateAndWriteDir(primaryCandidate)) {
            return RootResolution(
                rootDir = primaryCandidate,
                isPrimaryRootLocation = true,
                isAppSandboxFallback = false
            )
        }

        val publicDocs = try {
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)
        } catch (_: Exception) {
            null
        }
        if (publicDocs != null) {
            val docsCandidate = File(publicDocs, ROOT_FOLDER_NAME)
            if (canCreateAndWriteDir(docsCandidate)) {
                return RootResolution(
                    rootDir = docsCandidate,
                    isPrimaryRootLocation = false,
                    isAppSandboxFallback = false
                )
            }
        }

        val publicDownloads = try {
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        } catch (_: Exception) {
            null
        }
        if (publicDownloads != null) {
            val downloadsCandidate = File(publicDownloads, ROOT_FOLDER_NAME)
            if (canCreateAndWriteDir(downloadsCandidate)) {
                return RootResolution(
                    rootDir = downloadsCandidate,
                    isPrimaryRootLocation = false,
                    isAppSandboxFallback = false
                )
            }
        }

        val appExternal = try {
            context.getExternalFilesDir(null)
        } catch (_: Exception) {
            null
        }
        if (appExternal != null) {
            val extCandidate = File(appExternal, ROOT_FOLDER_NAME)
            if (canCreateAndWriteDir(extCandidate)) {
                return RootResolution(
                    rootDir = extCandidate,
                    isPrimaryRootLocation = false,
                    isAppSandboxFallback = true
                )
            }
        }

        val internalFallback = File(context.filesDir, ROOT_FOLDER_NAME)
        if (!internalFallback.exists()) {
            internalFallback.mkdirs()
        }
        return RootResolution(
            rootDir = internalFallback,
            isPrimaryRootLocation = false,
            isAppSandboxFallback = true
        )
    }

    private fun canCreateAndWriteDir(dir: File): Boolean {
        return try {
            if (!dir.exists() && !dir.mkdirs()) {
                return false
            }
            if (!dir.isDirectory || !dir.canWrite()) {
                return false
            }
            val probe = File(dir, ".linkup_write_probe")
            val created = probe.createNewFile()
            if (created) {
                probe.delete()
                true
            } else {
                probe.exists() && probe.delete()
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun buildDisplayPath(
        rootDir: File,
        isPrimaryRootLocation: Boolean,
        isAppSandboxFallback: Boolean
    ): String {
        return when {
            isPrimaryRootLocation -> "Internal Storage/$ROOT_FOLDER_NAME (${rootDir.absolutePath})"
            isAppSandboxFallback -> "App Storage/$ROOT_FOLDER_NAME (${rootDir.absolutePath})"
            else -> "${rootDir.parentFile?.name ?: "Storage"}/$ROOT_FOLDER_NAME (${rootDir.absolutePath})"
        }
    }
}
