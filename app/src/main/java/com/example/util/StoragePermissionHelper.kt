package com.example.util

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.core.content.ContextCompat

enum class StorageAccessMode(val label: String) {
    ALL_FILES("All Files Access"),
    FULL_MEDIA("Full Media Access"),
    PARTIAL_MEDIA("Selected Media Only"),
    LEGACY_STORAGE("Legacy Storage Access"),
    NONE("No Storage Access")
}

data class StoragePermissionStatus(
    val mode: StorageAccessMode,
    val hasAllFilesAccess: Boolean,
    val hasFullMediaAccess: Boolean,
    val hasPartialMediaAccess: Boolean,
    val hasLegacyReadAccess: Boolean,
    val hasLegacyWriteAccess: Boolean,
    val canBrowseFilesystem: Boolean,
    val canQueryMediaStore: Boolean,
    val needsAllFilesSettingsGrant: Boolean,
    val missingRuntimePermissions: List<String>,
    val hasAudioPermission: Boolean = hasFullMediaAccess || hasAllFilesAccess || hasLegacyReadAccess,
    val hasVideoPermission: Boolean = hasFullMediaAccess || hasAllFilesAccess || hasLegacyReadAccess,
    val hasImagesPermission: Boolean = hasFullMediaAccess || hasAllFilesAccess || hasLegacyReadAccess,
    val hasPartialVideoPermission: Boolean = false,
    val hasPersistedSafFolders: Boolean = false
) {
    val hasAnyAccess: Boolean get() = canBrowseFilesystem || canQueryMediaStore || hasPersistedSafFolders
}

object StoragePermissionHelper {

    fun getPermissionStatus(context: Context): StoragePermissionStatus {
        val sdk = Build.VERSION.SDK_INT
        val hasPersistedSaf = try {
            context.contentResolver.persistedUriPermissions.any { it.isReadPermission }
        } catch (_: Exception) {
            false
        }

        if (sdk >= Build.VERSION_CODES.R) {
            val isAllFiles = try {
                Environment.isExternalStorageManager()
            } catch (_: Exception) {
                false
            }

            val hasImages: Boolean
            val hasVideo: Boolean
            val hasAudio: Boolean
            val hasVisualSelected: Boolean

            if (sdk >= Build.VERSION_CODES.TIRAMISU) {
                hasImages = isGranted(context, Manifest.permission.READ_MEDIA_IMAGES)
                hasVideo = isGranted(context, Manifest.permission.READ_MEDIA_VIDEO)
                hasAudio = isGranted(context, Manifest.permission.READ_MEDIA_AUDIO)
                hasVisualSelected = sdk >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
                    isGranted(context, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
            } else {
                val legacyRead = isGranted(context, Manifest.permission.READ_EXTERNAL_STORAGE)
                hasImages = legacyRead
                hasVideo = legacyRead
                hasAudio = legacyRead
                hasVisualSelected = false
            }

            val hasFullMedia = hasImages && hasVideo && hasAudio
            val hasAnyMedia = hasImages || hasVideo || hasAudio || hasVisualSelected

            val mode = when {
                isAllFiles -> StorageAccessMode.ALL_FILES
                hasFullMedia -> StorageAccessMode.FULL_MEDIA
                hasAnyMedia || hasPersistedSaf -> StorageAccessMode.PARTIAL_MEDIA
                else -> StorageAccessMode.NONE
            }

            val missing = getMissingRuntimePermissions(context).toList()

            return StoragePermissionStatus(
                mode = mode,
                hasAllFilesAccess = isAllFiles,
                hasFullMediaAccess = hasFullMedia,
                hasPartialMediaAccess = hasVisualSelected || hasPersistedSaf || (!hasFullMedia && hasAnyMedia),
                hasLegacyReadAccess = sdk < Build.VERSION_CODES.TIRAMISU && hasImages,
                hasLegacyWriteAccess = isAllFiles,
                canBrowseFilesystem = isAllFiles,
                canQueryMediaStore = isAllFiles || hasAnyMedia,
                needsAllFilesSettingsGrant = !isAllFiles,
                missingRuntimePermissions = missing,
                hasAudioPermission = isAllFiles || hasAudio,
                hasVideoPermission = isAllFiles || hasVideo || hasVisualSelected,
                hasImagesPermission = isAllFiles || hasImages || hasVisualSelected,
                hasPartialVideoPermission = !isAllFiles && !hasVideo && hasVisualSelected,
                hasPersistedSafFolders = hasPersistedSaf
            )
        } else {
            val hasRead = isGranted(context, Manifest.permission.READ_EXTERNAL_STORAGE)
            val hasWrite = isGranted(context, Manifest.permission.WRITE_EXTERNAL_STORAGE)
            val mode = when {
                hasRead -> StorageAccessMode.LEGACY_STORAGE
                hasPersistedSaf -> StorageAccessMode.PARTIAL_MEDIA
                else -> StorageAccessMode.NONE
            }
            val missing = getMissingRuntimePermissions(context).toList()

            return StoragePermissionStatus(
                mode = mode,
                hasAllFilesAccess = hasRead && hasWrite,
                hasFullMediaAccess = hasRead,
                hasPartialMediaAccess = hasPersistedSaf && !hasRead,
                hasLegacyReadAccess = hasRead,
                hasLegacyWriteAccess = hasWrite,
                canBrowseFilesystem = hasRead,
                canQueryMediaStore = hasRead,
                needsAllFilesSettingsGrant = false,
                missingRuntimePermissions = missing,
                hasAudioPermission = hasRead,
                hasVideoPermission = hasRead,
                hasImagesPermission = hasRead,
                hasPartialVideoPermission = false,
                hasPersistedSafFolders = hasPersistedSaf
            )
        }
    }

    private fun isGranted(context: Context, permission: String): Boolean {
        return try {
            ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
        } catch (_: Exception) {
            false
        }
    }

    fun hasStoragePermission(context: Context): Boolean {
        return getPermissionStatus(context).hasAnyAccess
    }

    fun hasFullFilesystemAccess(context: Context): Boolean {
        return getPermissionStatus(context).canBrowseFilesystem
    }

    fun hasAllFilesAccess(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                Environment.isExternalStorageManager()
            } catch (_: Exception) {
                false
            }
        } else {
            false
        }
    }

    fun hasMediaPermissions(context: Context): Boolean {
        return getPermissionStatus(context).canQueryMediaStore
    }

    fun hasAudioMediaPermission(context: Context): Boolean {
        return getPermissionStatus(context).hasAudioPermission
    }

    fun hasVideoMediaPermission(context: Context): Boolean {
        return getPermissionStatus(context).hasVideoPermission
    }

    fun hasFullVideoMediaPermission(context: Context): Boolean {
        val status = getPermissionStatus(context)
        return status.hasVideoPermission && !status.hasPartialVideoPermission
    }

    fun getRequiredAudioPermissions(): Array<String> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            arrayOf(Manifest.permission.READ_MEDIA_AUDIO)
        } else {
            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
    }

    fun getRequiredVideoPermissions(): Array<String> {
        return when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> arrayOf(
                Manifest.permission.READ_MEDIA_VIDEO,
                Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
            )
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> arrayOf(
                Manifest.permission.READ_MEDIA_VIDEO
            )
            else -> arrayOf(
                Manifest.permission.READ_EXTERNAL_STORAGE
            )
        }
    }

    fun getRequiredMediaPermissions(): Array<String> {
        return when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> arrayOf(
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VIDEO,
                Manifest.permission.READ_MEDIA_AUDIO,
                Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
            )
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> arrayOf(
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VIDEO,
                Manifest.permission.READ_MEDIA_AUDIO
            )
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> arrayOf(
                Manifest.permission.READ_EXTERNAL_STORAGE
            )
            else -> arrayOf(
                Manifest.permission.READ_EXTERNAL_STORAGE,
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            )
        }
    }

    fun needsAllFilesAccess(): Boolean {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !hasAllFilesAccess()
    }

    fun getRequiredRuntimePermissions(): Array<String> {
        return getRequiredMediaPermissions()
    }

    fun getMissingRuntimePermissions(context: Context): Array<String> {
        val required = getRequiredRuntimePermissions()
        return required.filter { perm ->
            // On Android 14+, READ_MEDIA_VISUAL_USER_SELECTED is only granted if user chooses "Select photos".
            // If full READ_MEDIA_IMAGES & VIDEO are already granted, don't treat VISUAL_USER_SELECTED as missing.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
                perm == Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED &&
                isGranted(context, Manifest.permission.READ_MEDIA_IMAGES) &&
                isGranted(context, Manifest.permission.READ_MEDIA_VIDEO)
            ) {
                false
            } else {
                !isGranted(context, perm)
            }
        }.toTypedArray()
    }

    fun createAllFilesAccessIntent(context: Context): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                    data = Uri.parse("package:${context.packageName}")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            } catch (_: Exception) {
                Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
        } else {
            createAppDetailsSettingsIntent(context)
        }
    }

    fun createAppDetailsSettingsIntent(context: Context): Intent {
        return Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.parse("package:${context.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }
}
