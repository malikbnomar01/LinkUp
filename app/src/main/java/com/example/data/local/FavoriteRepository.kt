package com.example.data.local

import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import com.example.data.gallery.GalleryImage
import com.example.data.model.FavoriteItem
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.data.model.StorageSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

class FavoriteRepository(
    private val context: Context,
    private val favoriteDao: FavoriteDao,
    private val indexedFileDao: IndexedFileDao? = null
) {
    private val mutex = Mutex()

    private val favoritesPrefs by lazy {
        context.getSharedPreferences("linkup_favorites", Context.MODE_PRIVATE)
    }

    private val galleryPrefs by lazy {
        context.getSharedPreferences("linkup_gallery_favorites", Context.MODE_PRIVATE)
    }

    fun observeFavorites(): Flow<List<FavoriteItem>> =
        favoriteDao.observeAll()
            .map { entities ->
                entities.map { it.toDomain(context = context, checkAvailability = true) }
            }
            .flowOn(Dispatchers.IO)

    suspend fun getFavoritesSnapshot(): List<FavoriteItem> = withContext(Dispatchers.IO) {
        favoriteDao.getAllSnapshot().map { it.toDomain(context = context, checkAvailability = true) }
    }

    suspend fun getFavoriteNormalizedKeys(): Set<String> = withContext(Dispatchers.IO) {
        favoriteDao.getAllSnapshot().map { it.normalizedPath }.toSet()
    }

    suspend fun isFavorite(path: String, contentUriString: String? = null): Boolean =
        withContext(Dispatchers.IO) {
            val normKey = FavoriteEntity.normalizeKey(path, contentUriString)
            if (normKey.isNotBlank() && favoriteDao.findByNormalizedPath(normKey) != null) {
                return@withContext true
            }
            if (!contentUriString.isNullOrBlank() && favoriteDao.findByContentUri(contentUriString) != null) {
                return@withContext true
            }
            false
        }

    suspend fun reconcileAndMigrateLegacyFavorites() = withContext(Dispatchers.IO) {
        mutex.withLock {
            val currentRows = favoriteDao.getAllSnapshot()
            val byKey = currentRows.associateBy { it.normalizedPath }.toMutableMap()

            // Refresh live metadata for existing rows that exist on disk
            for (entity in currentRows) {
                val diskFile = if (entity.originalPath.startsWith("/")) File(entity.originalPath) else null
                if (diskFile != null && diskFile.exists()) {
                    val refreshed = FavoriteEntity.fromFileItem(
                        FileItem(
                            id = diskFile.absolutePath,
                            name = diskFile.name,
                            path = diskFile.absolutePath,
                            sizeBytes = if (diskFile.isDirectory) calculateDirSize(diskFile) else diskFile.length(),
                            modifiedTime = diskFile.lastModified(),
                            isDirectory = diskFile.isDirectory,
                            extension = if (diskFile.isDirectory) "" else StorageScannerEngine.extractExtension(diskFile.name),
                            category = if (diskFile.isDirectory) FileCategory.ALL else StorageScannerEngine.determineCategory(
                                StorageScannerEngine.extractExtension(diskFile.name),
                                entity.mimeType,
                                diskFile.absolutePath,
                                false
                            ),
                            source = StorageSource.LOCAL,
                            isFavorite = true,
                            mimeType = entity.mimeType,
                            contentUriString = entity.contentUriString,
                            parentDirectory = diskFile.parent ?: entity.parentPath,
                            isHidden = diskFile.name.startsWith(".")
                        ),
                        addedAt = entity.addedAt
                    )
                    if (refreshed != entity) {
                        favoriteDao.upsert(refreshed)
                        byKey[refreshed.normalizedPath] = refreshed
                    }
                }
            }

            // Migrate legacy linkup_favorites SharedPreferences entries
            val legacyPrefKeys = favoritesPrefs.all
                .filterValues { it == true }
                .keys
                .map { it.trim() }
                .filter { it.isNotBlank() }

            // Migrate legacy gallery favorite keys
            val legacyGalleryKeys = galleryPrefs.getStringSet(KEY_GALLERY_FAVORITE_KEYS, emptySet())
                ?.map { it.trim() }
                ?.filter { it.isNotBlank() && it != "/" }
                .orEmpty()

            val allLegacyKeys = (legacyPrefKeys + legacyGalleryKeys).distinct()
            val indexSnapshot = indexedFileDao?.getAllSnapshot()?.associateBy {
                StorageScannerEngine.normalizePathKey(it.path)
            }.orEmpty()

            for (rawKey in allLegacyKeys) {
                val normKey = FavoriteEntity.normalizeKey(rawKey)
                if (normKey.isBlank() || byKey.containsKey(normKey)) continue

                val entity = resolveEntityFromKey(rawKey, normKey, indexSnapshot)
                if (entity != null) {
                    favoriteDao.upsert(entity)
                    byKey[normKey] = entity
                }
            }

            // Ensure SharedPreferences stays mirrored with Room favorites
            syncLegacyPrefsFromEntities(byKey.values.toList())
        }
    }

    suspend fun toggleFavorite(item: FileItem): Boolean = withContext(Dispatchers.IO) {
        mutex.withLock {
            val normKey = FavoriteEntity.normalizeKey(item.path, item.contentUriString)
            if (normKey.isBlank()) return@withLock false

            val existing = favoriteDao.findByNormalizedPath(normKey)
                ?: item.contentUriString?.let { favoriteDao.findByContentUri(it) }

            if (existing != null) {
                favoriteDao.deleteByNormalizedPath(existing.normalizedPath)
                removeLegacyFavoriteFlags(existing.originalPath, existing.contentUriString)
                return@withLock false
            } else {
                val entity = buildUpsertEntity(item)
                favoriteDao.upsert(entity)
                addLegacyFavoriteFlags(entity)
                return@withLock true
            }
        }
    }

    suspend fun setFavorite(item: FileItem, favorite: Boolean) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val normKey = FavoriteEntity.normalizeKey(item.path, item.contentUriString)
            if (normKey.isBlank()) return@withLock

            val existing = favoriteDao.findByNormalizedPath(normKey)
                ?: item.contentUriString?.let { favoriteDao.findByContentUri(it) }

            if (favorite) {
                val entity = buildUpsertEntity(item, addedAt = existing?.addedAt ?: System.currentTimeMillis())
                favoriteDao.upsert(entity)
                addLegacyFavoriteFlags(entity)
            } else if (existing != null) {
                favoriteDao.deleteByNormalizedPath(existing.normalizedPath)
                removeLegacyFavoriteFlags(existing.originalPath, existing.contentUriString)
            } else {
                removeLegacyFavoriteFlags(item.path, item.contentUriString)
            }
        }
    }

    suspend fun removeFavorite(item: FavoriteItem): Boolean = withContext(Dispatchers.IO) {
        mutex.withLock {
            favoriteDao.deleteByNormalizedPath(item.normalizedPath)
            removeLegacyFavoriteFlags(item.path, item.contentUriString)
            true
        }
    }

    suspend fun removeFavoritesBatch(items: List<FavoriteItem>): Int = withContext(Dispatchers.IO) {
        if (items.isEmpty()) return@withContext 0
        mutex.withLock {
            val keys = items.map { it.normalizedPath }.distinct()
            favoriteDao.deleteByNormalizedPaths(keys)
            items.forEach { removeLegacyFavoriteFlags(it.path, it.contentUriString) }
            keys.size
        }
    }

    suspend fun onItemRenamedOrMoved(oldPath: String, newFile: File) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val oldNorm = FavoriteEntity.normalizeKey(oldPath)
            val newPath = newFile.absolutePath
            val existing = favoriteDao.findByNormalizedPath(oldNorm)

            if (existing != null) {
                favoriteDao.deleteByNormalizedPath(oldNorm)
                removeLegacyFavoriteFlags(oldPath, existing.contentUriString)

                val isDir = newFile.isDirectory
                val ext = if (isDir) "" else StorageScannerEngine.extractExtension(newFile.name)
                val mime = if (isDir) {
                    "vnd.android.document/directory"
                } else {
                    StorageScannerEngine.detectMimeType(newFile.name, ext, null)
                }
                val cat = if (isDir) {
                    FileCategory.ALL
                } else {
                    StorageScannerEngine.determineCategory(ext, mime, newPath, false)
                }

                val updated = FavoriteEntity(
                    normalizedPath = FavoriteEntity.normalizeKey(newPath),
                    originalPath = newPath,
                    name = newFile.name,
                    parentPath = newFile.parent ?: existing.parentPath,
                    isDirectory = isDir,
                    sizeBytes = if (isDir) calculateDirSize(newFile) else newFile.length(),
                    categoryName = cat.name,
                    extension = ext,
                    mimeType = mime,
                    contentUriString = existing.contentUriString,
                    addedAt = existing.addedAt,
                    modifiedTime = newFile.lastModified().takeIf { it > 0L } ?: existing.modifiedTime
                )
                favoriteDao.upsert(updated)
                addLegacyFavoriteFlags(updated)
            }

            // Update any descendant favorites inside a moved/renamed directory
            val oldPrefix = "${oldPath.trimEnd('/')}/"
            val newPrefix = "${newPath.trimEnd('/')}/"
            val descendants = favoriteDao.findByPathPrefix(oldPrefix)
            for (child in descendants) {
                val relative = child.originalPath.removePrefix(oldPrefix)
                val updatedChildPath = newPrefix + relative
                val updatedFile = File(updatedChildPath)
                favoriteDao.deleteByNormalizedPath(child.normalizedPath)
                removeLegacyFavoriteFlags(child.originalPath, child.contentUriString)

                val updatedChild = child.copy(
                    normalizedPath = FavoriteEntity.normalizeKey(updatedChildPath),
                    originalPath = updatedChildPath,
                    parentPath = updatedFile.parent ?: newPath,
                    modifiedTime = if (updatedFile.exists()) updatedFile.lastModified() else child.modifiedTime
                )
                favoriteDao.upsert(updatedChild)
                addLegacyFavoriteFlags(updatedChild)
            }
        }
    }

    suspend fun onItemTrashedOrDeleted(
        path: String,
        contentUriString: String? = null,
        isDirectory: Boolean = false
    ) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val norm = FavoriteEntity.normalizeKey(path, contentUriString)
            if (norm.isNotBlank()) {
                favoriteDao.deleteByNormalizedPath(norm)
            }
            if (isDirectory && path.isNotBlank()) {
                val prefix = "${path.trimEnd('/')}/"
                val descendants = favoriteDao.findByPathPrefix(prefix)
                descendants.forEach { removeLegacyFavoriteFlags(it.originalPath, it.contentUriString) }
                favoriteDao.deleteByPathPrefix(prefix)
            }
            if (!contentUriString.isNullOrBlank()) {
                favoriteDao.findByContentUri(contentUriString)?.let { found ->
                    favoriteDao.deleteByNormalizedPath(found.normalizedPath)
                }
            }
            removeLegacyFavoriteFlags(path, contentUriString)
        }
    }

    private fun buildUpsertEntity(
        item: FileItem,
        addedAt: Long = System.currentTimeMillis()
    ): FavoriteEntity {
        val base = FavoriteEntity.fromFileItem(item, addedAt)
        val diskFile = if (base.originalPath.startsWith("/")) File(base.originalPath) else null
        return if (diskFile != null && diskFile.exists() && base.isDirectory) {
            base.copy(sizeBytes = calculateDirSize(diskFile))
        } else {
            base
        }
    }

    private fun resolveEntityFromKey(
        rawKey: String,
        normKey: String,
        indexSnapshot: Map<String, IndexedFileEntity>
    ): FavoriteEntity? {
        val indexed = indexSnapshot[normKey]
        if (indexed != null) {
            return FavoriteEntity.fromFileItem(indexed.toFileItem(isFavorite = true))
        }

        if (rawKey.startsWith("/")) {
            val file = File(rawKey)
            if (!file.exists()) {
                return null
            }
            val isDir = file.isDirectory
            val ext = if (isDir) "" else StorageScannerEngine.extractExtension(file.name)
            val mime = if (isDir) "vnd.android.document/directory" else StorageScannerEngine.detectMimeType(file.name, ext, null)
            val category = if (isDir) FileCategory.ALL else StorageScannerEngine.determineCategory(ext, mime, file.absolutePath, false)
            return FavoriteEntity(
                normalizedPath = normKey,
                originalPath = file.absolutePath,
                name = file.name,
                parentPath = file.parent ?: "",
                isDirectory = isDir,
                sizeBytes = if (isDir) calculateDirSize(file) else file.length(),
                categoryName = category.name,
                extension = ext,
                mimeType = mime,
                contentUriString = null,
                addedAt = System.currentTimeMillis(),
                modifiedTime = file.lastModified()
            )
        }

        if (rawKey.startsWith("content://")) {
            try {
                val uri = Uri.parse(rawKey)
                context.contentResolver.query(
                    uri,
                    arrayOf(
                        MediaStore.MediaColumns.DISPLAY_NAME,
                        MediaStore.MediaColumns.SIZE,
                        MediaStore.MediaColumns.MIME_TYPE,
                        MediaStore.MediaColumns.DATE_MODIFIED
                    ),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val name = cursor.getString(0)?.takeIf { it.isNotBlank() } ?: "Favorite"
                        val size = cursor.getLong(1).coerceAtLeast(0L)
                        val mime = cursor.getString(2) ?: "image/*"
                        val mod = cursor.getLong(3) * 1000L
                        val ext = StorageScannerEngine.extractExtension(name)
                        val cat = StorageScannerEngine.determineCategory(ext, mime, name, false)
                        return FavoriteEntity(
                            normalizedPath = normKey,
                            originalPath = rawKey,
                            name = name,
                            parentPath = "MediaStore",
                            isDirectory = false,
                            sizeBytes = size,
                            categoryName = cat.name,
                            extension = ext,
                            mimeType = mime,
                            contentUriString = rawKey,
                            addedAt = System.currentTimeMillis(),
                            modifiedTime = mod
                        )
                    }
                }
            } catch (_: Exception) {
            }
        }
        return null
    }

    private fun calculateDirSize(dir: File): Long {
        var total = 0L
        try {
            dir.listFiles()?.forEach { child ->
                total += if (child.isDirectory) 0L else child.length()
            }
        } catch (_: Exception) {
        }
        return total
    }

    private fun addLegacyFavoriteFlags(entity: FavoriteEntity) {
        val prefEditor = favoritesPrefs.edit()
        if (entity.originalPath.isNotBlank()) {
            prefEditor.putBoolean(entity.originalPath, true)
            prefEditor.putBoolean(entity.normalizedPath, true)
        }
        prefEditor.apply()

        if (!entity.isDirectory && entity.categoryName == FileCategory.IMAGES.name) {
            val keys = (galleryPrefs.getStringSet(KEY_GALLERY_FAVORITE_KEYS, emptySet()) ?: emptySet())
                .map { GalleryImage.normalizeGalleryKey(it) }
                .toMutableSet()
            if (entity.originalPath.isNotBlank()) {
                keys.add(GalleryImage.normalizeGalleryKey(entity.originalPath))
            }
            if (!entity.contentUriString.isNullOrBlank()) {
                keys.add(GalleryImage.normalizeGalleryKey(entity.contentUriString))
            }
            galleryPrefs.edit().putStringSet(KEY_GALLERY_FAVORITE_KEYS, keys).apply()
        }
    }

    private fun removeLegacyFavoriteFlags(path: String, contentUriString: String?) {
        val norm = StorageScannerEngine.normalizePathKey(path)
        favoritesPrefs.edit()
            .remove(path)
            .remove(norm)
            .apply()

        val current = (galleryPrefs.getStringSet(KEY_GALLERY_FAVORITE_KEYS, emptySet()) ?: emptySet())
            .map { GalleryImage.normalizeGalleryKey(it) }
            .toMutableSet()
        var changed = false
        if (path.isNotBlank() && current.remove(GalleryImage.normalizeGalleryKey(path))) {
            changed = true
        }
        if (!contentUriString.isNullOrBlank() &&
            current.remove(GalleryImage.normalizeGalleryKey(contentUriString))
        ) {
            changed = true
        }
        if (changed) {
            galleryPrefs.edit().putStringSet(KEY_GALLERY_FAVORITE_KEYS, current).apply()
        }
    }

    private fun syncLegacyPrefsFromEntities(entities: List<FavoriteEntity>) {
        val favEditor = favoritesPrefs.edit().clear()
        val gallerySet = HashSet<String>()
        for (entity in entities) {
            if (entity.originalPath.isNotBlank()) {
                favEditor.putBoolean(entity.originalPath, true)
                favEditor.putBoolean(entity.normalizedPath, true)
            }
            if (!entity.isDirectory && entity.categoryName == FileCategory.IMAGES.name) {
                if (entity.originalPath.isNotBlank()) {
                    gallerySet.add(GalleryImage.normalizeGalleryKey(entity.originalPath))
                }
                if (!entity.contentUriString.isNullOrBlank()) {
                    gallerySet.add(GalleryImage.normalizeGalleryKey(entity.contentUriString))
                }
            }
        }
        favEditor.apply()
        galleryPrefs.edit().putStringSet(KEY_GALLERY_FAVORITE_KEYS, gallerySet).apply()
    }

    companion object {
        private const val KEY_GALLERY_FAVORITE_KEYS = "favorite_image_keys"
    }
}
