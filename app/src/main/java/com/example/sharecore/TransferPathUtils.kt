package com.example.sharecore

import java.io.File

/**
 * Path sanitization and hierarchy resolution helpers shared by LinkUp Share and Remote Share.
 * Preserves nested folder structure while strictly preventing path traversal attacks.
 */
object TransferPathUtils {

    private val INVALID_SEGMENT_CHARS = Regex("[\\\\/:*?\"<>|\\u0000-\\u001F\\u007F]")
    private val DRIVE_PREFIX_REGEX = Regex("^[A-Za-z]:")

    fun sanitizeFileName(raw: String, fallbackPrefix: String = "file"): String {
        var name = raw.trim().replace('\\', '/').substringAfterLast('/')
        name = name.replace("..", "")
        name = name.replace(INVALID_SEGMENT_CHARS, "_").trim()
        name = name.trimEnd('.')
        if (name.isBlank() || name == ".") {
            name = "${fallbackPrefix}_${System.currentTimeMillis()}"
        }
        return clampNameLength(name, 180)
    }

    /**
     * Sanitizes a relative file path (e.g. "Photos/2026/beach.jpg").
     * Returns a clean forward-slash relative path, or falls back to sanitized leaf filename
     * if the input attempts traversal or is blank.
     */
    fun sanitizeRelativePath(raw: String, fallbackFileName: String = "shared_file"): String {
        val cleaned = normalizePathSegments(raw)
        if (cleaned.isEmpty()) {
            return sanitizeFileName(fallbackFileName)
        }
        return cleaned.joinToString("/")
    }

    /**
     * Sanitizes a relative directory path (e.g. "Projects/EmptySubdir").
     * Returns "" if the path is empty or invalid after stripping unsafe segments.
     */
    fun sanitizeFolderRelativePath(raw: String): String {
        val cleaned = normalizePathSegments(raw)
        return cleaned.joinToString("/")
    }

    private fun normalizePathSegments(raw: String): List<String> {
        var normalized = raw.trim().replace('\\', '/')
        normalized = normalized.replace(DRIVE_PREFIX_REGEX, "")
        normalized = normalized.replace(Regex("[\\u0000-\\u001F\\u007F]"), "")
        if (normalized.isBlank()) return emptyList()
        val parts = normalized.split('/')
        val out = ArrayList<String>(parts.size)
        for (part in parts) {
            val trimmed = part.trim()
            if (trimmed.isEmpty() || trimmed == "." || trimmed == "..") continue
            val cleanSeg = trimmed.replace(INVALID_SEGMENT_CHARS, "_").trim().trimEnd('.')
            if (cleanSeg.isBlank() || cleanSeg == "." || cleanSeg == "..") continue
            out.add(clampNameLength(cleanSeg, 150))
        }
        return out
    }

    private fun clampNameLength(name: String, maxLen: Int): String {
        if (name.length <= maxLen) return name
        val dot = name.lastIndexOf('.')
        return if (dot > 0 && name.length - dot <= 16) {
            val ext = name.substring(dot)
            name.take((maxLen - ext.length).coerceAtLeast(1)) + ext
        } else {
            name.take(maxLen)
        }
    }

    fun topLevelFolderName(relativePath: String): String? {
        val clean = sanitizeFolderRelativePath(relativePath)
        val slash = clean.indexOf('/')
        return if (slash > 0) clean.substring(0, slash) else null
    }

    fun parentRelativeDir(relativePath: String): String {
        val clean = sanitizeFolderRelativePath(relativePath)
        val slash = clean.lastIndexOf('/')
        return if (slash > 0) clean.substring(0, slash) else ""
    }

    fun leafName(relativePath: String): String {
        val clean = sanitizeFolderRelativePath(relativePath)
        return clean.substringAfterLast('/')
    }

    /**
     * Strictly resolves a relative path inside [rootDir].
     * Returns null if canonical resolution escapes [rootDir].
     */
    fun safeResolveChild(rootDir: File, relativePath: String): File? {
        val clean = sanitizeFolderRelativePath(relativePath)
        if (clean.isEmpty()) return null
        return try {
            val rootCanonical = rootDir.canonicalFile
            val candidate = File(rootCanonical, clean).canonicalFile
            val rootPath = rootCanonical.path
            val prefix = if (rootPath.endsWith(File.separator)) rootPath else rootPath + File.separator
            if (candidate.path == rootPath || candidate.path.startsWith(prefix)) {
                candidate
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Detects existing file or top-level folder conflicts inside [receivedDir] before overwriting.
     */
    fun detectConflicts(
        receivedDir: File,
        relativePaths: List<String>,
        emptyFolders: List<String> = emptyList()
    ): List<TransferConflict> {
        val conflicts = LinkedHashMap<String, TransferConflict>()
        val checkedTopFolders = HashSet<String>()

        for (raw in relativePaths) {
            val rel = sanitizeFolderRelativePath(raw)
            if (rel.isEmpty()) continue
            val top = topLevelFolderName(rel)
            if (top != null) {
                if (checkedTopFolders.add(top)) {
                    val folder = safeResolveChild(receivedDir, top)
                    if (folder != null && folder.exists()) {
                        conflicts[top] = TransferConflict(
                            relativePath = top,
                            displayName = top,
                            isFolder = folder.isDirectory,
                            existingSizeBytes = if (folder.isFile) folder.length() else 0L
                        )
                    }
                }
            } else {
                val target = safeResolveChild(receivedDir, rel)
                if (target != null && target.exists()) {
                    conflicts[rel] = TransferConflict(
                        relativePath = rel,
                        displayName = target.name,
                        isFolder = target.isDirectory,
                        existingSizeBytes = if (target.isFile) target.length() else 0L
                    )
                }
            }
        }

        for (rawDir in emptyFolders) {
            val relDir = sanitizeFolderRelativePath(rawDir)
            if (relDir.isEmpty()) continue
            val top = topLevelFolderName(relDir) ?: relDir
            if (checkedTopFolders.add(top)) {
                val folder = safeResolveChild(receivedDir, top)
                if (folder != null && folder.exists()) {
                    conflicts.putIfAbsent(
                        top,
                        TransferConflict(
                            relativePath = top,
                            displayName = top,
                            isFolder = folder.isDirectory,
                            existingSizeBytes = 0L
                        )
                    )
                }
            }
        }

        return conflicts.values.toList()
    }

    /**
     * Resolves destination file obeying [ConflictResolution] while keeping nested folder names coherent.
     * When KEEP_BOTH is selected and a top-level folder conflicts, remaps that folder once in [topLevelFolderRemap]
     * (e.g. "Photos" -> "Photos (1)") so every file inside stays grouped in the same folder.
     */
    fun resolveDestinationFile(
        receivedDir: File,
        relativePath: String,
        resolution: ConflictResolution,
        topLevelFolderRemap: MutableMap<String, String> = mutableMapOf()
    ): File {
        val cleanRel = sanitizeRelativePath(relativePath)
        val top = topLevelFolderName(cleanRel)
        val mappedRel = if (top != null) {
            val mappedTop = if (resolution == ConflictResolution.KEEP_BOTH) {
                topLevelFolderRemap.getOrPut(top) {
                    uniqueEntryName(receivedDir, top)
                }
            } else {
                top
            }
            mappedTop + cleanRel.substring(top.length)
        } else {
            cleanRel
        }

        val candidate = safeResolveChild(receivedDir, mappedRel)
            ?: File(receivedDir, sanitizeFileName(cleanRel))
        candidate.parentFile?.mkdirs()

        return when {
            resolution == ConflictResolution.OVERWRITE -> candidate
            top != null -> {
                // Inside a remapped folder; if leaf still somehow collides (duplicate path in manifest), uniquify
                if (candidate.exists()) uniqueFileInDir(candidate.parentFile ?: receivedDir, candidate.name)
                else candidate
            }
            candidate.exists() -> uniqueFileInDir(receivedDir, candidate.name)
            else -> candidate
        }
    }

    fun resolveDestinationEmptyFolder(
        receivedDir: File,
        emptyFolderRelPath: String,
        resolution: ConflictResolution,
        topLevelFolderRemap: MutableMap<String, String> = mutableMapOf()
    ): File? {
        val cleanRel = sanitizeFolderRelativePath(emptyFolderRelPath)
        if (cleanRel.isEmpty()) return null
        val top = topLevelFolderName(cleanRel) ?: cleanRel
        val mappedTop = if (resolution == ConflictResolution.KEEP_BOTH) {
            topLevelFolderRemap.getOrPut(top) {
                uniqueEntryName(receivedDir, top)
            }
        } else {
            top
        }
        val mappedRel = if (cleanRel.length > top.length) {
            mappedTop + cleanRel.substring(top.length)
        } else {
            mappedTop
        }
        return safeResolveChild(receivedDir, mappedRel)
    }

    fun uniqueEntryName(parentDir: File, baseName: String): String {
        val existing = File(parentDir, baseName)
        if (!existing.exists()) return baseName
        var idx = 1
        while (idx < 10_000) {
            val candidate = "$baseName ($idx)"
            if (!File(parentDir, candidate).exists()) return candidate
            idx++
        }
        return "${baseName}_${System.currentTimeMillis()}"
    }

    fun uniqueFileInDir(parentDir: File, fileName: String): File {
        val safe = sanitizeFileName(fileName)
        val initial = File(parentDir, safe)
        if (!initial.exists()) return initial
        val dot = safe.lastIndexOf('.')
        val stem = if (dot > 0) safe.substring(0, dot) else safe
        val ext = if (dot > 0) safe.substring(dot) else ""
        var idx = 1
        while (idx < 10_000) {
            val candidate = File(parentDir, "$stem ($idx)$ext")
            if (!candidate.exists()) return candidate
            idx++
        }
        return File(parentDir, "${stem}_${System.currentTimeMillis()}$ext")
    }
}
