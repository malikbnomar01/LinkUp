package com.example.data.cloud

import android.accounts.Account
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Environment
import android.provider.OpenableColumns
import com.example.data.local.FileManagerRepository
import com.example.data.local.IndexedFileDao
import com.example.data.local.IndexedFileEntity
import com.example.data.local.StorageScannerEngine
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Tasks
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit

sealed class OAuthLaunchPlan {
    data class LaunchBrowser(val uri: Uri, val session: CloudOAuthPendingSession) : OAuthLaunchPlan()
    data class RequiresConfiguration(val provider: CloudProvider, val message: String) : OAuthLaunchPlan()
}

sealed class OAuthCompletionResult {
    data class Connected(val account: CloudAccount, val isReconnect: Boolean) : OAuthCompletionResult()
    data class Cancelled(val provider: CloudProvider?) : OAuthCompletionResult()
    data class Offline(val message: String) : OAuthCompletionResult()
    data class Error(val message: String) : OAuthCompletionResult()
}

interface NetworkConnectivityChecker {
    fun isOnline(): Boolean
}

class AndroidNetworkConnectivityChecker(private val context: Context) : NetworkConnectivityChecker {
    override fun isOnline(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return true
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }
}

object CloudStorageLocator {
    @Volatile
    private var instance: CloudStorageRepository? = null
    @Volatile
    private var instanceAppContext: Context? = null

    fun getRepository(context: Context): CloudStorageRepository {
        val appCtx = context.applicationContext
        val existing = instance
        if (existing != null && instanceAppContext === appCtx) {
            return existing
        }
        return synchronized(this) {
            val cur = instance
            if (cur != null && instanceAppContext === appCtx) {
                cur
            } else {
                CloudStorageRepository(appCtx).also {
                    instance = it
                    instanceAppContext = appCtx
                }
            }
        }
    }
}

class CloudStorageRepository(
    private val context: Context,
    val tokenVault: CloudTokenVault = CloudTokenVault(context.applicationContext),
    val accountStore: CloudAccountStore = CloudAccountStore(context.applicationContext),
    private val connectivityChecker: NetworkConnectivityChecker = AndroidNetworkConnectivityChecker(context.applicationContext),
    private val silentGoogleTokenRefresher: (suspend (emailHint: String) -> String?)? = null,
    clients: List<CloudProviderClient> = listOf(GoogleDriveCloudClient())
) {
    private val clientMap: Map<CloudProvider, CloudProviderClient> = clients.associateBy { it.provider }

    val accounts: StateFlow<List<CloudAccount>> = accountStore.accounts

    private val _downloadedLocalPaths = MutableStateFlow<Map<String, String>>(emptyMap())
    val downloadedLocalPaths: StateFlow<Map<String, String>> = _downloadedLocalPaths.asStateFlow()

    fun isOnline(): Boolean = connectivityChecker.isOnline()

    fun getClient(provider: CloudProvider = CloudProvider.GOOGLE_DRIVE): CloudProviderClient? =
        clientMap[provider]

    fun getDownloadedPath(accountId: String, remoteItemId: String): String? {
        val candidate = _downloadedLocalPaths.value["$accountId::$remoteItemId"] ?: return null
        return candidate.takeIf { File(it).exists() }
    }

    fun registerDownloadedCopy(accountId: String, remoteItemId: String, localPath: String) {
        _downloadedLocalPaths.value = _downloadedLocalPaths.value + ("$accountId::$remoteItemId" to localPath)
    }

    fun prepareOAuthLaunch(
        provider: CloudProvider = CloudProvider.GOOGLE_DRIVE,
        reconnectAccountId: String? = null,
        loginHint: String = ""
    ): OAuthLaunchPlan {
        val clientId = provider.configuredClientId()
        if (clientId.isBlank()) {
            return OAuthLaunchPlan.RequiresConfiguration(
                provider = provider,
                message = "To enable Google Drive sign-in on this device, register an Android OAuth client (package + SHA-1) in Google Cloud Console for Gmail sign-in, or configure GOOGLE_DRIVE_CLIENT_ID in AI Studio Secrets."
            )
        }
        val pkce = OAuthPkceHelper.generatePkcePair()
        val session = CloudOAuthPendingSession(
            providerId = provider.id,
            state = OAuthPkceHelper.generateState(),
            codeVerifier = pkce.codeVerifier,
            redirectUri = provider.redirectUri,
            reconnectAccountId = reconnectAccountId,
            loginHint = loginHint.trim()
        )
        tokenVault.savePendingOAuthSession(session)
        val uri = OAuthPkceHelper.buildAuthorizationUri(provider, clientId, session)
        return OAuthLaunchPlan.LaunchBrowser(uri = uri, session = session)
    }

    fun cancelPendingOAuth(): CloudProvider? {
        val pending = tokenVault.consumePendingOAuthSession() ?: return null
        return CloudProvider.fromId(pending.providerId)
    }

    fun hasPendingOAuthSession(): Boolean = tokenVault.peekPendingOAuthSession() != null

    /**
     * Completes Google Drive connection using an access token issued natively by
     * Google Play Services AuthorizationClient after Gmail sign-in & consent.
     */
    suspend fun connectGoogleDriveWithAccessToken(
        accessToken: String,
        loginHintEmail: String = "",
        reconnectAccountId: String? = null
    ): OAuthCompletionResult = withContext(Dispatchers.IO) {
        if (accessToken.isBlank()) {
            return@withContext OAuthCompletionResult.Error("Google sign-in did not return a Drive access token.")
        }
        if (!isOnline()) {
            return@withContext OAuthCompletionResult.Offline(
                "Unable to connect to Google Drive. Check your internet connection and try again."
            )
        }
        val bundle = CloudTokenBundle(
            accessToken = accessToken,
            refreshToken = "",
            tokenType = "Bearer",
            expiresAtEpochMs = System.currentTimeMillis() + 55L * 60_000L,
            scope = CloudProvider.GOOGLE_DRIVE.scopes.joinToString(" "),
            loginUser = loginHintEmail.trim(),
            authMode = CloudTokenBundle.AUTH_MODE_GOOGLE_PLAY
        )
        finalizeAuthenticatedAccount(
            provider = CloudProvider.GOOGLE_DRIVE,
            tokens = bundle,
            reconnectAccountId = reconnectAccountId
        )
    }

    suspend fun handleOAuthRedirect(uri: Uri): OAuthCompletionResult = withContext(Dispatchers.IO) {
        val payload = OAuthPkceHelper.parseRedirectUri(uri)
            ?: return@withContext OAuthCompletionResult.Error("Unrecognized Google sign-in redirect.")

        val pending = tokenVault.consumePendingOAuthSession()
            ?: return@withContext OAuthCompletionResult.Error("Google sign-in session expired before completion. Please try again.")

        val pendingProvider = CloudProvider.fromId(pending.providerId) ?: CloudProvider.GOOGLE_DRIVE
        if (payload.isCancelled) {
            return@withContext OAuthCompletionResult.Cancelled(payload.provider ?: pendingProvider)
        }
        if (!payload.error.isNullOrBlank()) {
            val desc = payload.errorDescription ?: payload.error
            return@withContext OAuthCompletionResult.Error("Google sign-in failed: $desc")
        }
        if (payload.state.isNullOrBlank() || payload.state != pending.state) {
            return@withContext OAuthCompletionResult.Error("Security state verification failed. Please retry signing in.")
        }
        val code = payload.code
        if (code.isNullOrBlank()) {
            return@withContext OAuthCompletionResult.Error("Authorization code missing from Google response.")
        }
        if (!isOnline()) {
            return@withContext OAuthCompletionResult.Offline(
                "Unable to connect to Google Drive. Check your internet connection and try again."
            )
        }

        val client = getClient(CloudProvider.GOOGLE_DRIVE)
            ?: return@withContext OAuthCompletionResult.Error("Google Drive client unavailable.")

        when (val tokenRes = client.exchangeAuthorizationCode(code, pending)) {
            is CloudOperationResult.Success -> {
                finalizeAuthenticatedAccount(
                    provider = CloudProvider.GOOGLE_DRIVE,
                    tokens = tokenRes.data.copy(
                        loginUser = pending.loginHint,
                        authMode = CloudTokenBundle.AUTH_MODE_OAUTH_PKCE
                    ),
                    reconnectAccountId = pending.reconnectAccountId
                )
            }
            is CloudOperationResult.Offline -> OAuthCompletionResult.Offline(tokenRes.message)
            is CloudOperationResult.SessionExpired -> OAuthCompletionResult.Error(tokenRes.message)
            is CloudOperationResult.AccessRevoked -> OAuthCompletionResult.Error(tokenRes.message)
            is CloudOperationResult.Error -> OAuthCompletionResult.Error(tokenRes.message)
        }
    }

    private suspend fun finalizeAuthenticatedAccount(
        provider: CloudProvider,
        tokens: CloudTokenBundle,
        reconnectAccountId: String?
    ): OAuthCompletionResult {
        val client = getClient(provider)
            ?: return OAuthCompletionResult.Error("Google Drive client unavailable.")

        val tempId = reconnectAccountId ?: "gdrive_${UUID.randomUUID().toString().take(8)}"
        val probeAccount = CloudAccount(
            id = tempId,
            provider = provider,
            displayName = "Google Drive",
            emailOrUsername = tokens.loginUser,
            storageName = "My Drive"
        )
        val profile = when (val pRes = client.fetchAccountProfile(probeAccount, tokens)) {
            is CloudOperationResult.Success -> pRes.data
            is CloudOperationResult.Offline -> return OAuthCompletionResult.Offline(pRes.message)
            is CloudOperationResult.SessionExpired -> return OAuthCompletionResult.Error(pRes.message)
            is CloudOperationResult.AccessRevoked -> return OAuthCompletionResult.Error(pRes.message)
            is CloudOperationResult.Error -> return OAuthCompletionResult.Error(pRes.message)
        }

        val resolvedEmail = profile.emailOrUsername.ifBlank { tokens.loginUser }
        val existingMatch = accountStore.getSnapshot().firstOrNull { acc ->
            (reconnectAccountId != null && acc.id == reconnectAccountId) ||
                (resolvedEmail.isNotBlank() && acc.emailOrUsername.equals(resolvedEmail, ignoreCase = true))
        }
        val finalId = existingMatch?.id ?: tempId
        val storedTokens = tokens.copy(loginUser = resolvedEmail)
        val account = CloudAccount(
            id = finalId,
            provider = provider,
            displayName = profile.displayName.ifBlank { "Google Account" },
            emailOrUsername = resolvedEmail,
            storageName = profile.storageName.ifBlank { "My Drive" },
            quotaTotalBytes = profile.quotaTotalBytes,
            quotaUsedBytes = profile.quotaUsedBytes,
            status = CloudConnectionStatus.CONNECTED,
            lastSyncedAtMs = System.currentTimeMillis(),
            statusDetail = null
        )

        tokenVault.saveTokens(finalId, storedTokens)
        accountStore.upsert(account)
        return OAuthCompletionResult.Connected(
            account = account,
            isReconnect = existingMatch != null
        )
    }

    suspend fun refreshAccountConnection(accountId: String): CloudOperationResult<CloudAccount> =
        withContext(Dispatchers.IO) {
            executeAuthenticated(accountId) { account, client, tokens ->
                when (val profRes = client.fetchAccountProfile(account, tokens)) {
                    is CloudOperationResult.Success -> {
                        val prof = profRes.data
                        val updated = account.copy(
                            displayName = prof.displayName.ifBlank { account.displayName },
                            emailOrUsername = prof.emailOrUsername.ifBlank { account.emailOrUsername },
                            storageName = prof.storageName.ifBlank { account.storageName },
                            quotaTotalBytes = prof.quotaTotalBytes,
                            quotaUsedBytes = prof.quotaUsedBytes,
                            status = CloudConnectionStatus.CONNECTED,
                            lastSyncedAtMs = System.currentTimeMillis(),
                            statusDetail = null
                        )
                        accountStore.upsert(updated)
                        CloudOperationResult.Success(updated)
                    }
                    is CloudOperationResult.Offline -> profRes
                    is CloudOperationResult.SessionExpired -> profRes
                    is CloudOperationResult.AccessRevoked -> profRes
                    is CloudOperationResult.Error -> profRes
                }
            }
        }

    private data class CachedFolderEntry(
        val items: List<CloudFileItem>,
        val cachedAtMs: Long
    )

    private val folderCache = java.util.concurrent.ConcurrentHashMap<String, CachedFolderEntry>()
    private val folderCacheTtlMs = 30_000L

    private fun folderCacheKey(accountId: String, folderIdOrPath: String): String =
        "$accountId::${folderIdOrPath.ifBlank { "root" }}"

    fun invalidateFolderCache(accountId: String, folderIdOrPath: String? = null) {
        if (folderIdOrPath == null) {
            val prefix = "$accountId::"
            folderCache.keys.removeIf { it.startsWith(prefix) }
        } else {
            folderCache.remove(folderCacheKey(accountId, folderIdOrPath))
        }
    }

    suspend fun disconnectAccount(accountId: String): Boolean = withContext(Dispatchers.IO) {
        val account = accountStore.getSnapshot().firstOrNull { it.id == accountId }
        val tokens = tokenVault.getTokens(accountId)
        if (account != null && tokens != null && isOnline()) {
            runCatching { getClient(account.provider)?.revokeToken(tokens) }
        }
        tokenVault.removeTokens(accountId)
        accountStore.remove(accountId)
        invalidateFolderCache(accountId)
        _downloadedLocalPaths.value = _downloadedLocalPaths.value.filterKeys { !it.startsWith("$accountId::") }
        true
    }

    suspend fun listFolder(
        accountId: String,
        folderIdOrPath: String,
        forceRefresh: Boolean = false
    ): CloudOperationResult<List<CloudFileItem>> = withContext(Dispatchers.IO) {
        val key = folderCacheKey(accountId, folderIdOrPath)
        if (!forceRefresh) {
            val cached = folderCache[key]
            if (cached != null && (System.currentTimeMillis() - cached.cachedAtMs) <= folderCacheTtlMs) {
                val annotated = cached.items.map { item ->
                    item.copy(localCachedPath = getDownloadedPath(accountId, item.id))
                }
                return@withContext CloudOperationResult.Success(annotated)
            }
        }
        executeAuthenticated(accountId) { account, client, tokens ->
            when (val res = client.listFolder(account, tokens, folderIdOrPath)) {
                is CloudOperationResult.Success -> {
                    val annotated = res.data.map { item ->
                        item.copy(localCachedPath = getDownloadedPath(accountId, item.id))
                    }
                    folderCache[key] = CachedFolderEntry(annotated, System.currentTimeMillis())
                    CloudOperationResult.Success(annotated)
                }
                else -> res
            }
        }
    }

    suspend fun createFolder(
        accountId: String,
        parentFolderIdOrPath: String,
        folderName: String
    ): CloudOperationResult<CloudFileItem> = withContext(Dispatchers.IO) {
        val trimmed = folderName.trim()
        if (trimmed.isEmpty() || trimmed.contains('/')) {
            return@withContext CloudOperationResult.Error("Enter a valid folder name.")
        }
        val res = executeAuthenticated(accountId) { account, client, tokens ->
            client.createFolder(account, tokens, parentFolderIdOrPath, trimmed)
        }
        if (res is CloudOperationResult.Success) {
            invalidateFolderCache(accountId, parentFolderIdOrPath)
        }
        res
    }

    suspend fun renameItem(
        accountId: String,
        item: CloudFileItem,
        newName: String
    ): CloudOperationResult<Unit> = withContext(Dispatchers.IO) {
        val trimmed = newName.trim()
        if (trimmed.isEmpty() || trimmed.contains('/')) {
            return@withContext CloudOperationResult.Error("Enter a valid file or folder name.")
        }
        val res = executeAuthenticated(accountId) { account, client, tokens ->
            client.renameItem(account, tokens, item, trimmed)
        }
        if (res is CloudOperationResult.Success) {
            invalidateFolderCache(accountId, item.parentId)
        }
        res
    }

    suspend fun moveItem(
        accountId: String,
        item: CloudFileItem,
        targetFolderIdOrPath: String
    ): CloudOperationResult<Unit> = withContext(Dispatchers.IO) {
        val res = executeAuthenticated(accountId) { account, client, tokens ->
            client.moveItem(account, tokens, item, targetFolderIdOrPath)
        }
        if (res is CloudOperationResult.Success) {
            invalidateFolderCache(accountId)
        }
        res
    }

    suspend fun copyItem(
        accountId: String,
        item: CloudFileItem,
        targetFolderIdOrPath: String
    ): CloudOperationResult<Unit> = withContext(Dispatchers.IO) {
        val res = executeAuthenticated(accountId) { account, client, tokens ->
            client.copyItem(account, tokens, item, targetFolderIdOrPath)
        }
        if (res is CloudOperationResult.Success) {
            invalidateFolderCache(accountId, targetFolderIdOrPath)
        }
        res
    }

    suspend fun deleteItem(
        accountId: String,
        item: CloudFileItem
    ): CloudOperationResult<Unit> = withContext(Dispatchers.IO) {
        val res = executeAuthenticated(accountId) { account, client, tokens ->
            client.deleteItem(account, tokens, item)
        }
        if (res is CloudOperationResult.Success) {
            invalidateFolderCache(accountId, item.parentId)
        }
        res
    }

    suspend fun downloadCloudFile(
        accountId: String,
        item: CloudFileItem,
        destinationDir: File,
        isCancelled: () -> Boolean = { false },
        onProgress: (Long, Long) -> Unit = { _, _ -> }
    ): CloudOperationResult<File> = withContext(Dispatchers.IO) {
        if (!destinationDir.exists()) destinationDir.mkdirs()
        val destFile = resolveUniqueLocalFile(destinationDir, item.name)
        val res = executeAuthenticated(accountId) { account, client, tokens ->
            destFile.outputStream().use { out ->
                client.downloadFile(
                    account = account,
                    tokens = tokens,
                    item = item,
                    outputStream = out,
                    isCancelled = isCancelled,
                    onProgress = onProgress
                )
            }
        }
        when (res) {
            is CloudOperationResult.Success -> {
                registerDownloadedCopy(accountId, item.id, destFile.absolutePath)
                CloudOperationResult.Success(destFile)
            }
            is CloudOperationResult.Offline,
            is CloudOperationResult.SessionExpired,
            is CloudOperationResult.AccessRevoked,
            is CloudOperationResult.Error -> {
                destFile.delete()
                res
            }
        }
    }

    suspend fun uploadLocalFile(
        accountId: String,
        targetFolderIdOrPath: String,
        localFile: File,
        mimeType: String,
        isCancelled: () -> Boolean = { false },
        onProgress: (Long, Long) -> Unit = { _, _ -> }
    ): CloudOperationResult<CloudFileItem> = withContext(Dispatchers.IO) {
        if (!localFile.exists() || !localFile.canRead()) {
            return@withContext CloudOperationResult.Error("Local file is unavailable.")
        }
        val length = localFile.length()
        val res = executeAuthenticated(accountId) { account, client, tokens ->
            client.uploadFile(
                account = account,
                tokens = tokens,
                targetFolderIdOrPath = targetFolderIdOrPath,
                fileName = localFile.name,
                mimeType = mimeType,
                contentLength = length,
                openInputStream = { localFile.inputStream() },
                isCancelled = isCancelled,
                onProgress = onProgress
            )
        }
        if (res is CloudOperationResult.Success) {
            invalidateFolderCache(accountId, targetFolderIdOrPath)
        }
        res
    }

    suspend fun uploadContentUri(
        accountId: String,
        targetFolderIdOrPath: String,
        sourceUri: Uri,
        isCancelled: () -> Boolean = { false },
        onProgress: (Long, Long) -> Unit = { _, _ -> }
    ): CloudOperationResult<CloudFileItem> = withContext(Dispatchers.IO) {
        val meta = queryUriMeta(sourceUri)
        val res = executeAuthenticated(accountId) { account, client, tokens ->
            client.uploadFile(
                account = account,
                tokens = tokens,
                targetFolderIdOrPath = targetFolderIdOrPath,
                fileName = meta.fileName,
                mimeType = meta.mimeType,
                contentLength = meta.sizeBytes,
                openInputStream = { context.contentResolver.openInputStream(sourceUri) },
                isCancelled = isCancelled,
                onProgress = onProgress
            )
        }
        if (res is CloudOperationResult.Success) {
            invalidateFolderCache(accountId, targetFolderIdOrPath)
        }
        res
    }

    private data class UriFileMeta(val fileName: String, val mimeType: String, val sizeBytes: Long)

    private fun queryUriMeta(uri: Uri): UriFileMeta {
        var name = "upload_${System.currentTimeMillis()}"
        var size = -1L
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (nameIdx >= 0) name = cursor.getString(nameIdx)?.takeIf { it.isNotBlank() } ?: name
                val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) size = cursor.getLong(sizeIdx)
            }
        }
        val mime = context.contentResolver.getType(uri)
            ?: StorageScannerEngine.detectMimeType(name, name.substringAfterLast('.', ""), null)
        return UriFileMeta(fileName = name, mimeType = mime, sizeBytes = size)
    }

    private suspend fun trySilentTokenRefresh(
        account: CloudAccount,
        client: CloudProviderClient,
        tokens: CloudTokenBundle
    ): CloudOperationResult<CloudTokenBundle> {
        if (tokens.authMode == CloudTokenBundle.AUTH_MODE_GOOGLE_PLAY && tokens.refreshToken.isBlank()) {
            val emailHint = account.emailOrUsername.ifBlank { tokens.loginUser }
            val newToken = silentGoogleTokenRefresher?.invoke(emailHint)
                ?: requestSilentGooglePlayAccessToken(emailHint)
            return if (!newToken.isNullOrBlank()) {
                CloudOperationResult.Success(
                    tokens.copy(
                        accessToken = newToken,
                        expiresAtEpochMs = System.currentTimeMillis() + 55L * 60_000L
                    )
                )
            } else {
                CloudOperationResult.SessionExpired("Your Google session has expired. Please reconnect.")
            }
        }
        return client.refreshToken(tokens)
    }

    private fun requestSilentGooglePlayAccessToken(emailHint: String): String? {
        return try {
            val builder = AuthorizationRequest.builder()
                .setRequestedScopes(CloudProvider.GOOGLE_DRIVE.scopes.map { Scope(it) })
            if (emailHint.isNotBlank()) {
                builder.setAccount(Account(emailHint, "com.google"))
            }
            val result = Tasks.await(
                Identity.getAuthorizationClient(context).authorize(builder.build()),
                12,
                TimeUnit.SECONDS
            )
            if (!result.hasResolution()) result.accessToken else null
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun <T> executeAuthenticated(
        accountId: String,
        action: suspend (CloudAccount, CloudProviderClient, CloudTokenBundle) -> CloudOperationResult<T>
    ): CloudOperationResult<T> {
        val account = accountStore.getSnapshot().firstOrNull { it.id == accountId }
            ?: return CloudOperationResult.Error("Google Drive account is no longer connected.")
        val client = getClient(account.provider)
            ?: return CloudOperationResult.Error("Google Drive client unavailable.")

        if (!isOnline()) {
            accountStore.updateStatus(
                accountId,
                CloudConnectionStatus.OFFLINE,
                "Unable to connect to Google Drive. Check your internet connection and try again."
            )
            return CloudOperationResult.Offline(
                "Unable to connect to Google Drive. Check your internet connection and try again."
            )
        }

        var tokens = tokenVault.getTokens(accountId)
        if (tokens == null) {
            val msg = "Your Google session has expired. Please reconnect."
            accountStore.updateStatus(accountId, CloudConnectionStatus.EXPIRED, msg)
            return CloudOperationResult.SessionExpired(msg)
        }

        if (tokens.isExpired()) {
            when (val refRes = trySilentTokenRefresh(account, client, tokens)) {
                is CloudOperationResult.Success -> {
                    tokens = refRes.data
                    tokenVault.saveTokens(accountId, tokens)
                }
                is CloudOperationResult.Offline -> {
                    accountStore.updateStatus(accountId, CloudConnectionStatus.OFFLINE, refRes.message)
                    return refRes
                }
                is CloudOperationResult.AccessRevoked -> {
                    accountStore.updateStatus(accountId, CloudConnectionStatus.REVOKED, refRes.message)
                    return refRes
                }
                is CloudOperationResult.SessionExpired,
                is CloudOperationResult.Error -> {
                    val msg = "Your Google session has expired. Please reconnect."
                    accountStore.updateStatus(accountId, CloudConnectionStatus.EXPIRED, msg)
                    return CloudOperationResult.SessionExpired(msg)
                }
            }
        }

        val firstAttempt = action(account, client, tokens)
        return when (firstAttempt) {
            is CloudOperationResult.Success -> {
                if (account.status != CloudConnectionStatus.CONNECTED) {
                    accountStore.updateStatus(accountId, CloudConnectionStatus.CONNECTED, null)
                }
                firstAttempt
            }
            is CloudOperationResult.SessionExpired -> {
                val canAttemptRefresh = tokens.refreshToken.isNotBlank() ||
                    tokens.authMode == CloudTokenBundle.AUTH_MODE_GOOGLE_PLAY
                if (canAttemptRefresh) {
                    when (val refRes = trySilentTokenRefresh(account, client, tokens)) {
                        is CloudOperationResult.Success -> {
                            tokenVault.saveTokens(accountId, refRes.data)
                            val retry = action(account, client, refRes.data)
                            when (retry) {
                                is CloudOperationResult.Success -> {
                                    accountStore.updateStatus(accountId, CloudConnectionStatus.CONNECTED, null)
                                    retry
                                }
                                is CloudOperationResult.SessionExpired -> {
                                    val msg = "Your Google session has expired. Please reconnect."
                                    accountStore.updateStatus(accountId, CloudConnectionStatus.EXPIRED, msg)
                                    CloudOperationResult.SessionExpired(msg)
                                }
                                is CloudOperationResult.AccessRevoked -> {
                                    accountStore.updateStatus(accountId, CloudConnectionStatus.REVOKED, retry.message)
                                    retry
                                }
                                is CloudOperationResult.Offline -> {
                                    accountStore.updateStatus(accountId, CloudConnectionStatus.OFFLINE, retry.message)
                                    retry
                                }
                                is CloudOperationResult.Error -> retry
                            }
                        }
                        is CloudOperationResult.Offline -> {
                            accountStore.updateStatus(accountId, CloudConnectionStatus.OFFLINE, refRes.message)
                            refRes
                        }
                        is CloudOperationResult.AccessRevoked -> {
                            accountStore.updateStatus(accountId, CloudConnectionStatus.REVOKED, refRes.message)
                            refRes
                        }
                        else -> {
                            val msg = "Your Google session has expired. Please reconnect."
                            accountStore.updateStatus(accountId, CloudConnectionStatus.EXPIRED, msg)
                            CloudOperationResult.SessionExpired(msg)
                        }
                    }
                } else {
                    val msg = "Your Google session has expired. Please reconnect."
                    accountStore.updateStatus(accountId, CloudConnectionStatus.EXPIRED, msg)
                    firstAttempt
                }
            }
            is CloudOperationResult.AccessRevoked -> {
                accountStore.updateStatus(accountId, CloudConnectionStatus.REVOKED, firstAttempt.message)
                firstAttempt
            }
            is CloudOperationResult.Offline -> {
                accountStore.updateStatus(accountId, CloudConnectionStatus.OFFLINE, firstAttempt.message)
                firstAttempt
            }
            is CloudOperationResult.Error -> firstAttempt
        }
    }

    fun getDefaultCloudDownloadDir(): File {
        return com.example.data.local.LinkupStorageManager.getSubfolder(
            context,
            com.example.data.local.LinkupFolderCategory.DOWNLOADED
        )
    }

    fun getCloudDownloadDirForFile(fileName: String, mimeType: String? = null): File {
        return getDefaultCloudDownloadDir()
    }

    suspend fun indexDownloadedLocalFile(
        localFile: File,
        indexedFileDao: IndexedFileDao,
        fileRepository: FileManagerRepository
    ) = withContext(Dispatchers.IO) {
        if (localFile.exists()) {
            com.example.data.local.LinkupStorageManager.notifyMediaScanner(context, localFile)
            val mapped = fileRepository.mapToFileItem(localFile)
            indexedFileDao.upsertOne(IndexedFileEntity.fromFileItem(mapped))
        }
    }

    private fun resolveUniqueLocalFile(dir: File, originalName: String): File {
        return com.example.data.local.LinkupStorageManager.resolveUniqueFile(dir, originalName)
    }
}
