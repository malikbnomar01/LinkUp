package com.example.data.cloud

import com.example.BuildConfig
import com.example.data.model.StorageDevice
import java.util.Locale

enum class CloudProvider(
    val id: String,
    val displayName: String,
    val shortName: String,
    val brandColorHex: Long,
    val supportsConnection: Boolean,
    val requiresServerUrl: Boolean,
    val supportsPkce: Boolean,
    val supportsMove: Boolean,
    val supportsCopy: Boolean,
    val permissionSummary: String,
    val authEndpoint: String = "",
    val tokenEndpoint: String = "",
    val revokeEndpoint: String = "",
    val scopes: List<String> = emptyList(),
    val redirectUri: String = "",
    val secretKeyName: String = ""
) {
    GOOGLE_DRIVE(
        id = "google_drive",
        displayName = "Google Drive",
        shortName = "Google Drive",
        brandColorHex = 0xFF1A73E8,
        supportsConnection = true,
        requiresServerUrl = false,
        supportsPkce = true,
        supportsMove = true,
        supportsCopy = true,
        permissionSummary = "Access your Gmail address and view, upload, download, organize, and manage files in your Google Drive.",
        authEndpoint = "https://accounts.google.com/o/oauth2/v2/auth",
        tokenEndpoint = "https://oauth2.googleapis.com/token",
        revokeEndpoint = "https://oauth2.googleapis.com/revoke",
        scopes = listOf(
            "https://www.googleapis.com/auth/drive",
            "https://www.googleapis.com/auth/userinfo.email",
            "https://www.googleapis.com/auth/userinfo.profile"
        ),
        redirectUri = "${BuildConfig.APPLICATION_ID}:/oauth2redirect/google",
        secretKeyName = "GOOGLE_DRIVE_CLIENT_ID"
    );

    fun configuredClientId(): String {
        val raw = BuildConfig.GOOGLE_DRIVE_CLIENT_ID
        return raw.trim().takeIf {
            it.isNotEmpty() &&
                !it.startsWith("YOUR_", ignoreCase = true) &&
                it != "null"
        }.orEmpty()
    }

    val isConfiguredForLaunch: Boolean
        get() = configuredClientId().isNotBlank()

    fun rootFolderId(): String = "root"

    companion object {
        fun fromId(id: String?): CloudProvider? = entries.firstOrNull {
            it.id.equals(id, ignoreCase = true)
        }
    }
}

enum class CloudConnectionStatus(val label: String) {
    CONNECTED("Connected"),
    REFRESHING("Syncing"),
    EXPIRED("Session Expired"),
    REVOKED("Access Revoked"),
    OFFLINE("Offline"),
    ERROR("Connection Error")
}

data class CloudAccount(
    val id: String,
    val provider: CloudProvider = CloudProvider.GOOGLE_DRIVE,
    val displayName: String,
    val emailOrUsername: String,
    val storageName: String = "My Drive",
    val serverUrl: String = "",
    val quotaTotalBytes: Long = 0L,
    val quotaUsedBytes: Long = 0L,
    val status: CloudConnectionStatus = CloudConnectionStatus.CONNECTED,
    val lastSyncedAtMs: Long = System.currentTimeMillis(),
    val statusDetail: String? = null
) {
    val usedRatio: Float
        get() = if (quotaTotalBytes > 0L) {
            (quotaUsedBytes.toFloat() / quotaTotalBytes.toFloat()).coerceIn(0f, 1f)
        } else 0f

    val quotaSummary: String
        get() = when {
            quotaTotalBytes > 0L ->
                "${StorageDevice.formatBytes(quotaUsedBytes)} of ${StorageDevice.formatBytes(quotaTotalBytes)}"
            quotaUsedBytes > 0L ->
                "${StorageDevice.formatBytes(quotaUsedBytes)} used"
            else -> provider.displayName
        }

    val needsReauthentication: Boolean
        get() = status == CloudConnectionStatus.EXPIRED || status == CloudConnectionStatus.REVOKED
}

data class CloudTokenBundle(
    val accessToken: String,
    val refreshToken: String = "",
    val tokenType: String = "Bearer",
    val expiresAtEpochMs: Long = 0L,
    val scope: String = "",
    val loginUser: String = "",
    val serverUrl: String = "",
    val authMode: String = AUTH_MODE_OAUTH_PKCE
) {
    fun isExpired(nowMs: Long = System.currentTimeMillis(), skewMs: Long = 60_000L): Boolean {
        if (expiresAtEpochMs <= 0L) return false
        return nowMs >= (expiresAtEpochMs - skewMs)
    }

    companion object {
        const val AUTH_MODE_OAUTH_PKCE = "oauth_pkce"
        const val AUTH_MODE_GOOGLE_PLAY = "google_play_auth"
    }
}

data class CloudFileItem(
    val id: String,
    val accountId: String,
    val provider: CloudProvider = CloudProvider.GOOGLE_DRIVE,
    val name: String,
    val remotePath: String,
    val parentId: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val modifiedTimeMs: Long,
    val mimeType: String = "application/octet-stream",
    val extension: String = name.substringAfterLast('.', "").lowercase(Locale.ROOT),
    val localCachedPath: String? = null,
    val webUrl: String? = null
) {
    val isDownloadedLocally: Boolean
        get() = !localCachedPath.isNullOrBlank() && java.io.File(localCachedPath).exists()

    val formattedSize: String
        get() = if (isDirectory) "Folder" else StorageDevice.formatBytes(sizeBytes)
}

data class CloudBreadcrumb(
    val folderId: String,
    val title: String
)

enum class CloudTransferDirection {
    UPLOAD,
    DOWNLOAD
}

enum class CloudTransferStatus {
    QUEUED,
    RUNNING,
    SUCCEEDED,
    FAILED,
    CANCELLED
}

data class CloudTransferTask(
    val workId: String,
    val accountId: String,
    val provider: CloudProvider = CloudProvider.GOOGLE_DRIVE,
    val fileName: String,
    val direction: CloudTransferDirection,
    val bytesTransferred: Long = 0L,
    val totalBytes: Long = 0L,
    val status: CloudTransferStatus = CloudTransferStatus.QUEUED,
    val message: String? = null,
    val localResultPath: String? = null
) {
    val progressFraction: Float
        get() = if (totalBytes > 0L) {
            (bytesTransferred.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
        } else 0f
}

data class CloudOAuthPendingSession(
    val providerId: String,
    val state: String,
    val codeVerifier: String,
    val redirectUri: String,
    val reconnectAccountId: String? = null,
    val loginHint: String = "",
    val createdAtMs: Long = System.currentTimeMillis()
)

sealed class CloudOperationResult<out T> {
    data class Success<T>(val data: T) : CloudOperationResult<T>()
    data class SessionExpired(val message: String) : CloudOperationResult<Nothing>()
    data class AccessRevoked(val message: String) : CloudOperationResult<Nothing>()
    data class Offline(val message: String) : CloudOperationResult<Nothing>()
    data class Error(val message: String) : CloudOperationResult<Nothing>()
}
