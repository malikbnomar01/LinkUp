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
    RECEIVED("Received", "Received"),
    CONVERTED("Converted", "Converted"),
    COMPRESSED("Compressed", "Compressed"),
    EXTRACTED("Extracted", "Extracted"),
    EDITED("Edited", "Edited"),
    CREATED("Created", "Created"),
    DOWNLOADED("Downloaded", "Downloaded"),
    OTHER("Other", "Other");

    companion object {
        fun fromSubdirName(rawName: String?): LinkupFolderCategory? {
            if (rawName.isNullOrBlank()) return null
            val cleaned = rawName.trim()
                .removePrefix("Linkup/")
                .removePrefix("linkup/")
                .removePrefix("LinkUp/")
                .trim('/')
                .lowercase(Locale.ROOT)
            return when (cleaned) {
                "received", "receive", "shared" -> RECEIVED
                "converted", "convert" -> CONVERTED
                "compressed", "compress", "archives", "archive", "zip" -> COMPRESSED
                "extracted", "extract" -> EXTRACTED
                "edited", "edit" -> EDITED
                "created", "create" -> CREATED
                "downloaded", "downloads", "download" -> DOWNLOADED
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
        LinkupFolderCategory.RECEIVED,
        LinkupFolderCategory.CONVERTED,
        LinkupFolderCategory.COMPRESSED,
        LinkupFolderCategory.EXTRACTED,
        LinkupFolderCategory.EDITED,
        LinkupFolderCategory.CREATED,
        LinkupFolderCategory.DOWNLOADED,
        LinkupFolderCategory.OTHER
    )

    @Volatile
    private var cachedStatus: LinkupStorageStatus? = null
    @Volatile
    private var cachedPermMode: StorageAccessMode? = null
    @Volatile
    private var cachedAppDirKey: String? = null
    @Volatile
    private var cachedStatusAtMs: Long = 0L

    fun invalidateCache() {
        cachedStatus = null
        cachedPermMode = null
        cachedAppDirKey = null
        cachedStatusAtMs = 0L
    }

    fun isLegacyDownloadLinkupPath(path: String?): Boolean {
        if (path.isNullOrBlank()) return false
        val normalized = path.trim().replace("\\", "/").trimEnd('/').lowercase(Locale.ROOT)
        return normalized.endsWith("/download/linkup") || normalized.endsWith("/downloads/linkup")
    }

    fun ensureLinkupStructure(context: Context, forceRefresh: Boolean = false): LinkupStorageStatus {
        val permStatus = StoragePermissionHelper.getPermissionStatus(context)
        val appDirKey = context.filesDir.absolutePath
        val now = System.currentTimeMillis()
        val cached = cachedStatus
        if (!forceRefresh &&
            cached != null &&
            cachedPermMode == permStatus.mode &&
            cachedAppDirKey == appDirKey &&
            cached.rootDir.exists() &&
            (now - cachedStatusAtMs) < 30_000L
        ) {
            return cached
        }

        val resolution = resolveWritableLinkupRoot(context)
        val rootDir = resolution.rootDir
        var allReady = rootDir.exists() || rootDir.mkdirs()

        for (category in REQUIRED_SUBFOLDERS) {
            val sub = resolveExistingOrCreateSubfolder(rootDir, category.folderName)
            if (!sub.exists() || !sub.isDirectory) {
                allReady = false
            }
        }

        val needsPermission = when {
            !resolution.isPrimaryRootLocation && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !permStatus.hasAllFilesAccess -> true
            resolution.isAppSandboxFallback -> true
            permStatus.mode == StorageAccessMode.NONE -> true
            else -> false
        }

        val permissionMessage = when {
            !resolution.isPrimaryRootLocation && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !permStatus.hasAllFilesAccess ->
                "Grant All Files Access so Linkup can create Internal Storage/Linkup/ directly in internal storage and organize your files."
            resolution.isAppSandboxFallback ->
                "Storage permission is required so Linkup can create Internal Storage/Linkup/ in your shared device storage."
            permStatus.mode == StorageAccessMode.NONE ->
                "Storage permission was denied. Grant access so Linkup can organize and save files in Internal Storage/Linkup/."
            else -> null
        }

        val displayPath = buildDisplayPath(resolution.rootDir, resolution.isPrimaryRootLocation, resolution.isAppSandboxFallback)

        val status = LinkupStorageStatus(
            rootDir = rootDir,
            displayPath = displayPath,
            isPrimaryRootLocation = resolution.isPrimaryRootLocation,
            isAppSandboxFallback = resolution.isAppSandboxFallback,
            subfoldersReady = allReady,
            needsStoragePermission = needsPermission,
            permissionMessage = permissionMessage
        )
        cachedStatus = status
        cachedPermMode = permStatus.mode
        cachedAppDirKey = appDirKey
        cachedStatusAtMs = now
        return status
    }

    fun getLinkupRootDirectory(context: Context): File {
        return ensureLinkupStructure(context).rootDir
    }

    fun getSubfolder(context: Context, category: LinkupFolderCategory): File {
        val root = getLinkupRootDirectory(context)
        return resolveExistingOrCreateSubfolder(root, category.folderName)
    }

    fun getOperationDirectory(context: Context, category: LinkupFolderCategory): File {
        return getSubfolder(context, category)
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
                .removePrefix("LinkUp/")
                .replace("..", "")
            if (cleaned.isBlank() || cleaned.equals(ROOT_FOLDER_NAME, ignoreCase = true)) {
                root
            } else {
                resolveExistingOrCreateSubfolder(root, cleaned)
            }
        }
    }

    fun resolveCategoryForFile(
        fileName: String,
        mimeType: String? = null,
        isDownload: Boolean = false
    ): LinkupFolderCategory {
        if (isDownload) return LinkupFolderCategory.DOWNLOADED
        val ext = StorageScannerEngine.extractExtension(fileName)
        val detectedMime = StorageScannerEngine.detectMimeType(fileName, ext, mimeType)
        val fileCategory = StorageScannerEngine.determineCategory(
            extension = ext,
            mimeType = detectedMime,
            path = fileName,
            isDirectory = false
        )
        return when (fileCategory) {
            FileCategory.DOWNLOADS -> LinkupFolderCategory.DOWNLOADED
            else -> LinkupFolderCategory.OTHER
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

    fun resolveUniqueDirectory(parentDir: File, rawDirName: String): File {
        if (!parentDir.exists()) parentDir.mkdirs()
        val cleanName = sanitizeFileName(rawDirName).ifBlank { "Extracted_${System.currentTimeMillis()}" }
        var candidate = File(parentDir, cleanName)
        if (!candidate.exists()) return candidate
        var counter = 1
        while (candidate.exists()) {
            candidate = File(parentDir, "$cleanName ($counter)")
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
        if (!file.exists()) return
        try {
            if (file.isFile) {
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
            } else if (file.isDirectory) {
                MediaScannerConnection.scanFile(
                    context.applicationContext,
                    arrayOf(file.absolutePath),
                    null,
                    null
                )
            }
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

    private fun resolveExistingOrCreateSubfolder(rootDir: File, folderName: String): File {
        val direct = File(rootDir, folderName)
        if (direct.exists() && direct.isDirectory) return direct
        val existingMatch = try {
            rootDir.listFiles()?.firstOrNull {
                it.isDirectory && it.name.equals(folderName, ignoreCase = true)
            }
        } catch (_: Exception) {
            null
        }
        val target = existingMatch ?: direct
        if (!target.exists()) {
            try {
                target.mkdirs()
            } catch (_: Exception) {
            }
        }
        return target
    }

    private data class RootResolution(
        val rootDir: File,
        val isPrimaryRootLocation: Boolean,
        val isAppSandboxFallback: Boolean
    )

    private fun resolveWritableLinkupRoot(context: Context): RootResolution {
        val primaryRoot = StorageScannerEngine(context).getPrimaryStorageRoot()
        val existingPrimary = try {
            primaryRoot.listFiles()?.firstOrNull {
                it.isDirectory && it.name.equals(ROOT_FOLDER_NAME, ignoreCase = true)
            }
        } catch (_: Exception) {
            null
        }
        val primaryCandidate = existingPrimary ?: File(primaryRoot, ROOT_FOLDER_NAME)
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
            isPrimaryRootLocation -> "Internal Storage/${rootDir.name} (${rootDir.absolutePath})"
            isAppSandboxFallback -> "App Storage/${rootDir.name} (${rootDir.absolutePath})"
            else -> "${rootDir.parentFile?.name ?: "Storage"}/${rootDir.name} (${rootDir.absolutePath})"
        }
    }
}
