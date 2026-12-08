package com.example.data.cloud

import android.content.Context
import android.net.Uri
import androidx.work.Constraints
import androidx.work.Data
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.example.data.local.FileManagerRepository
import com.example.data.local.IndexedFileDao
import com.example.data.model.ExternalStorageAccount
import com.example.data.model.FileItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

sealed class CloudBrowserError {
    data class Offline(val message: String) : CloudBrowserError()
    data class SessionExpired(val message: String) : CloudBrowserError()
    data class AccessRevoked(val message: String) : CloudBrowserError()
    data class Generic(val message: String) : CloudBrowserError()
}

data class CloudBrowserUiState(
    val activeAccountId: String? = null,
    val breadcrumbs: List<CloudBreadcrumb> = emptyList(),
    val items: List<CloudFileItem> = emptyList(),
    val isLoading: Boolean = false,
    val error: CloudBrowserError? = null
) {
    val currentFolderId: String
        get() = breadcrumbs.lastOrNull()?.folderId.orEmpty()
}

class CloudController(
    private val context: Context,
    private val scope: CoroutineScope,
    val repository: CloudStorageRepository,
    private val indexedFileDao: IndexedFileDao,
    private val fileRepository: FileManagerRepository,
    private val wifiOnlyProvider: () -> Boolean,
    private val maxSimultaneousDownloadsProvider: () -> Int = { 3 },
    private val downloadDirProvider: () -> File? = { null },
    private val onNotifyMessage: (String) -> Unit,
    private val onLocalFileAdded: () -> Unit
) {
    private data class QueuedDownloadRequest(
        val account: CloudAccount,
        val item: CloudFileItem,
        val targetDir: File
    )

    private val pendingDownloadQueue = ArrayDeque<QueuedDownloadRequest>()
    private var activeRunningDownloadIds = mutableSetOf<String>()
    val accounts: StateFlow<List<CloudAccount>> = repository.accounts

    private val _browserState = MutableStateFlow(CloudBrowserUiState())
    val browserState: StateFlow<CloudBrowserUiState> = _browserState.asStateFlow()

    private val _activeTransfers = MutableStateFlow<List<CloudTransferTask>>(emptyList())
    val activeTransfers: StateFlow<List<CloudTransferTask>> = _activeTransfers.asStateFlow()

    private val _isConnectingAuth = MutableStateFlow(false)
    val isConnectingAuth: StateFlow<Boolean> = _isConnectingAuth.asStateFlow()

    private val _authErrorMessage = MutableStateFlow<String?>(null)
    val authErrorMessage: StateFlow<String?> = _authErrorMessage.asStateFlow()

    fun clearAuthFeedback() {
        _authErrorMessage.value = null
    }

    fun setConnectingAuth(connecting: Boolean) {
        _isConnectingAuth.value = connecting
        if (connecting) _authErrorMessage.value = null
    }

    fun onGoogleAuthFailed(message: String) {
        _isConnectingAuth.value = false
        _authErrorMessage.value = message
    }

    fun onGoogleAuthCancelled() {
        _isConnectingAuth.value = false
        onNotifyMessage("Google sign-in cancelled")
    }

    fun connectGoogleDriveWithAccessToken(
        accessToken: String,
        loginHintEmail: String = "",
        reconnectAccountId: String? = null,
        onConnected: (CloudAccount) -> Unit = {}
    ) {
        scope.launch {
            _isConnectingAuth.value = true
            _authErrorMessage.value = null
            when (val res = repository.connectGoogleDriveWithAccessToken(accessToken, loginHintEmail, reconnectAccountId)) {
                is OAuthCompletionResult.Connected -> {
                    _isConnectingAuth.value = false
                    onNotifyMessage("Connected to ${res.account.emailOrUsername.ifBlank { "Google Drive" }}")
                    openAccountFolder(res.account)
                    onConnected(res.account)
                }
                is OAuthCompletionResult.Cancelled -> {
                    _isConnectingAuth.value = false
                    onNotifyMessage("Google sign-in cancelled")
                }
                is OAuthCompletionResult.Offline -> {
                    _isConnectingAuth.value = false
                    _authErrorMessage.value = res.message
                    onNotifyMessage(res.message)
                }
                is OAuthCompletionResult.Error -> {
                    _isConnectingAuth.value = false
                    _authErrorMessage.value = res.message
                    onNotifyMessage(res.message)
                }
            }
        }
    }

    fun prepareOAuthLaunch(
        reconnectAccountId: String? = null,
        loginHint: String = ""
    ): OAuthLaunchPlan {
        _authErrorMessage.value = null
        return repository.prepareOAuthLaunch(CloudProvider.GOOGLE_DRIVE, reconnectAccountId, loginHint)
    }

    fun cancelPendingOAuth(): CloudProvider? {
        val cancelled = repository.cancelPendingOAuth()
        _isConnectingAuth.value = false
        if (cancelled != null) {
            onNotifyMessage("Google sign-in cancelled")
        }
        return cancelled
    }

    fun handleOAuthRedirect(uri: Uri, onConnected: (CloudAccount) -> Unit = {}) {
        scope.launch {
            _isConnectingAuth.value = true
            _authErrorMessage.value = null
            when (val res = repository.handleOAuthRedirect(uri)) {
                is OAuthCompletionResult.Connected -> {
                    _isConnectingAuth.value = false
                    onNotifyMessage("Connected to ${res.account.emailOrUsername.ifBlank { "Google Drive" }}")
                    openAccountFolder(res.account)
                    onConnected(res.account)
                }
                is OAuthCompletionResult.Cancelled -> {
                    _isConnectingAuth.value = false
                    onNotifyMessage("Google sign-in cancelled")
                }
                is OAuthCompletionResult.Offline -> {
                    _isConnectingAuth.value = false
                    _authErrorMessage.value = res.message
                    onNotifyMessage(res.message)
                }
                is OAuthCompletionResult.Error -> {
                    _isConnectingAuth.value = false
                    _authErrorMessage.value = res.message
                    onNotifyMessage(res.message)
                }
            }
        }
    }

    fun openAccountFolder(account: CloudAccount) {
        val rootCrumb = CloudBreadcrumb(
            folderId = account.provider.rootFolderId(),
            title = account.storageName
        )
        _browserState.value = CloudBrowserUiState(
            activeAccountId = account.id,
            breadcrumbs = listOf(rootCrumb),
            items = emptyList(),
            isLoading = true,
            error = null
        )
        loadFolderInternal(account.id, rootCrumb.folderId)
    }

    fun closeBrowser() {
        _browserState.value = CloudBrowserUiState()
    }

    fun navigateIntoFolder(folder: CloudFileItem) {
        if (!folder.isDirectory) return
        val current = _browserState.value
        val accountId = current.activeAccountId ?: return
        val nextCrumb = CloudBreadcrumb(folderId = folder.remotePath, title = folder.name)
        _browserState.value = current.copy(
            breadcrumbs = current.breadcrumbs + nextCrumb,
            isLoading = true,
            error = null
        )
        loadFolderInternal(accountId, nextCrumb.folderId)
    }

    fun navigateBackFolder(): Boolean {
        val current = _browserState.value
        val accountId = current.activeAccountId ?: return false
        if (current.breadcrumbs.size <= 1) {
            closeBrowser()
            return false
        }
        val popped = current.breadcrumbs.dropLast(1)
        _browserState.value = current.copy(
            breadcrumbs = popped,
            isLoading = true,
            error = null
        )
        loadFolderInternal(accountId, popped.last().folderId)
        return true
    }

    fun navigateToBreadcrumb(index: Int) {
        val current = _browserState.value
        val accountId = current.activeAccountId ?: return
        if (index < 0 || index >= current.breadcrumbs.size) return
        val targetCrumbs = current.breadcrumbs.take(index + 1)
        _browserState.value = current.copy(
            breadcrumbs = targetCrumbs,
            isLoading = true,
            error = null
        )
        loadFolderInternal(accountId, targetCrumbs.last().folderId)
    }

    fun refreshCurrentFolder() {
        val current = _browserState.value
        val accountId = current.activeAccountId ?: return
        _browserState.value = current.copy(isLoading = true, error = null)
        loadFolderInternal(accountId, current.currentFolderId, forceRefresh = true)
    }

    private fun loadFolderInternal(
        accountId: String,
        folderIdOrPath: String,
        forceRefresh: Boolean = false
    ) {
        scope.launch {
            when (val res = repository.listFolder(accountId, folderIdOrPath, forceRefresh = forceRefresh)) {
                is CloudOperationResult.Success -> {
                    if (_browserState.value.activeAccountId == accountId &&
                        _browserState.value.currentFolderId == folderIdOrPath
                    ) {
                        _browserState.value = _browserState.value.copy(
                            items = res.data,
                            isLoading = false,
                            error = null
                        )
                    }
                }
                is CloudOperationResult.Offline -> setBrowserError(accountId, CloudBrowserError.Offline(res.message))
                is CloudOperationResult.SessionExpired -> setBrowserError(accountId, CloudBrowserError.SessionExpired(res.message))
                is CloudOperationResult.AccessRevoked -> setBrowserError(accountId, CloudBrowserError.AccessRevoked(res.message))
                is CloudOperationResult.Error -> setBrowserError(accountId, CloudBrowserError.Generic(res.message))
            }
        }
    }

    private fun setBrowserError(accountId: String, err: CloudBrowserError) {
        if (_browserState.value.activeAccountId == accountId) {
            _browserState.value = _browserState.value.copy(isLoading = false, error = err)
        }
    }

    fun createFolder(folderName: String) {
        val current = _browserState.value
        val accountId = current.activeAccountId ?: return
        val parentId = current.currentFolderId
        scope.launch {
            when (val res = repository.createFolder(accountId, parentId, folderName)) {
                is CloudOperationResult.Success -> {
                    onNotifyMessage("Created folder ${res.data.name}")
                    refreshCurrentFolder()
                }
                is CloudOperationResult.Offline -> onNotifyMessage(res.message)
                is CloudOperationResult.SessionExpired -> handleBrowserFailure(accountId, CloudBrowserError.SessionExpired(res.message), res.message)
                is CloudOperationResult.AccessRevoked -> handleBrowserFailure(accountId, CloudBrowserError.AccessRevoked(res.message), res.message)
                is CloudOperationResult.Error -> onNotifyMessage(res.message)
            }
        }
    }

    fun renameItem(item: CloudFileItem, newName: String) {
        val accountId = item.accountId
        scope.launch {
            when (val res = repository.renameItem(accountId, item, newName)) {
                is CloudOperationResult.Success -> {
                    onNotifyMessage("Renamed to $newName")
                    refreshCurrentFolder()
                }
                is CloudOperationResult.Offline -> onNotifyMessage(res.message)
                is CloudOperationResult.SessionExpired -> handleBrowserFailure(accountId, CloudBrowserError.SessionExpired(res.message), res.message)
                is CloudOperationResult.AccessRevoked -> handleBrowserFailure(accountId, CloudBrowserError.AccessRevoked(res.message), res.message)
                is CloudOperationResult.Error -> onNotifyMessage(res.message)
            }
        }
    }

    fun moveItem(item: CloudFileItem, targetFolderIdOrPath: String) {
        val accountId = item.accountId
        scope.launch {
            when (val res = repository.moveItem(accountId, item, targetFolderIdOrPath)) {
                is CloudOperationResult.Success -> {
                    onNotifyMessage("Moved ${item.name}")
                    refreshCurrentFolder()
                }
                is CloudOperationResult.Offline -> onNotifyMessage(res.message)
                is CloudOperationResult.SessionExpired -> handleBrowserFailure(accountId, CloudBrowserError.SessionExpired(res.message), res.message)
                is CloudOperationResult.AccessRevoked -> handleBrowserFailure(accountId, CloudBrowserError.AccessRevoked(res.message), res.message)
                is CloudOperationResult.Error -> onNotifyMessage(res.message)
            }
        }
    }

    fun copyItem(item: CloudFileItem, targetFolderIdOrPath: String) {
        val accountId = item.accountId
        scope.launch {
            when (val res = repository.copyItem(accountId, item, targetFolderIdOrPath)) {
                is CloudOperationResult.Success -> {
                    onNotifyMessage("Copied ${item.name}")
                    refreshCurrentFolder()
                }
                is CloudOperationResult.Offline -> onNotifyMessage(res.message)
                is CloudOperationResult.SessionExpired -> handleBrowserFailure(accountId, CloudBrowserError.SessionExpired(res.message), res.message)
                is CloudOperationResult.AccessRevoked -> handleBrowserFailure(accountId, CloudBrowserError.AccessRevoked(res.message), res.message)
                is CloudOperationResult.Error -> onNotifyMessage(res.message)
            }
        }
    }

    fun deleteItem(item: CloudFileItem) {
        val accountId = item.accountId
        scope.launch {
            when (val res = repository.deleteItem(accountId, item)) {
                is CloudOperationResult.Success -> {
                    onNotifyMessage("Moved ${item.name} to Google Drive trash")
                    refreshCurrentFolder()
                }
                is CloudOperationResult.Offline -> onNotifyMessage(res.message)
                is CloudOperationResult.SessionExpired -> handleBrowserFailure(accountId, CloudBrowserError.SessionExpired(res.message), res.message)
                is CloudOperationResult.AccessRevoked -> handleBrowserFailure(accountId, CloudBrowserError.AccessRevoked(res.message), res.message)
                is CloudOperationResult.Error -> onNotifyMessage(res.message)
            }
        }
    }

    suspend fun listSubfoldersForPicker(accountId: String, folderIdOrPath: String): List<CloudFileItem> {
        return when (val res = repository.listFolder(accountId, folderIdOrPath)) {
            is CloudOperationResult.Success -> res.data.filter { it.isDirectory }
            else -> emptyList()
        }
    }

    fun downloadCloudFile(item: CloudFileItem, destinationDir: File? = null) {
        val account = accounts.value.firstOrNull { it.id == item.accountId } ?: return
        val customDir = downloadDirProvider()
            ?.takeIf { !com.example.data.local.LinkupStorageManager.isLegacyDownloadLinkupPath(it.absolutePath) }
            ?.takeIf { it.exists() || it.mkdirs() }
        val targetDir = destinationDir ?: customDir ?: repository.getCloudDownloadDirForFile(item.name, item.mimeType)
        val maxConcurrent = maxSimultaneousDownloadsProvider().coerceIn(1, 10)
        if (activeRunningDownloadIds.size >= maxConcurrent) {
            pendingDownloadQueue.addLast(QueuedDownloadRequest(account, item, targetDir))
            onNotifyMessage("Queued ${item.name} (${pendingDownloadQueue.size} waiting)")
            return
        }
        dispatchDownloadNow(account, item, targetDir)
    }

    private fun dispatchDownloadNow(account: CloudAccount, item: CloudFileItem, targetDir: File) {
        val wm = runCatching { WorkManager.getInstance(context) }.getOrNull()
        if (wm != null) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(if (wifiOnlyProvider()) NetworkType.UNMETERED else NetworkType.CONNECTED)
                .build()
            val input = Data.Builder()
                .putString(CloudTransferWorker.KEY_DIRECTION, CloudTransferDirection.DOWNLOAD.name)
                .putString(CloudTransferWorker.KEY_ACCOUNT_ID, item.accountId)
                .putString(CloudTransferWorker.KEY_PROVIDER_ID, item.provider.id)
                .putString(CloudTransferWorker.KEY_FILE_NAME, item.name)
                .putString(CloudTransferWorker.KEY_REMOTE_ID, item.id)
                .putString(CloudTransferWorker.KEY_REMOTE_PATH, item.remotePath)
                .putString(CloudTransferWorker.KEY_MIME_TYPE, item.mimeType)
                .putString(CloudTransferWorker.KEY_DEST_DIR, targetDir.absolutePath)
                .putLong(CloudTransferWorker.KEY_TOTAL_BYTES, item.sizeBytes)
                .build()
            val req = OneTimeWorkRequestBuilder<CloudTransferWorker>()
                .setConstraints(constraints)
                .setInputData(input)
                .build()

            val task = CloudTransferTask(
                workId = req.id.toString(),
                accountId = account.id,
                provider = account.provider,
                fileName = item.name,
                direction = CloudTransferDirection.DOWNLOAD,
                totalBytes = item.sizeBytes,
                status = CloudTransferStatus.QUEUED
            )
            activeRunningDownloadIds.add(task.workId)
            upsertTransferTask(task)
            wm.enqueue(req)
            observeWorkProgress(wm, req.id, task)
        } else {
            runFallbackDirectDownload(account, item, targetDir)
        }
    }

    private fun onDownloadSlotFreed(workId: String) {
        if (activeRunningDownloadIds.remove(workId)) {
            val maxConcurrent = maxSimultaneousDownloadsProvider().coerceIn(1, 10)
            while (activeRunningDownloadIds.size < maxConcurrent && pendingDownloadQueue.isNotEmpty()) {
                val next = pendingDownloadQueue.removeFirst()
                dispatchDownloadNow(next.account, next.item, next.targetDir)
            }
        }
    }

    fun uploadUriToCloud(accountId: String, uri: Uri, targetFolderIdOrPath: String) {
        val account = accounts.value.firstOrNull { it.id == accountId } ?: return
        val wm = runCatching { WorkManager.getInstance(context) }.getOrNull()
        if (wm != null) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(if (wifiOnlyProvider()) NetworkType.UNMETERED else NetworkType.CONNECTED)
                .build()
            val input = Data.Builder()
                .putString(CloudTransferWorker.KEY_DIRECTION, CloudTransferDirection.UPLOAD.name)
                .putString(CloudTransferWorker.KEY_ACCOUNT_ID, accountId)
                .putString(CloudTransferWorker.KEY_TARGET_FOLDER_ID, targetFolderIdOrPath)
                .putString(CloudTransferWorker.KEY_CONTENT_URI, uri.toString())
                .putString(CloudTransferWorker.KEY_FILE_NAME, uri.lastPathSegment ?: "upload")
                .build()
            val req = OneTimeWorkRequestBuilder<CloudTransferWorker>()
                .setConstraints(constraints)
                .setInputData(input)
                .build()
            val task = CloudTransferTask(
                workId = req.id.toString(),
                accountId = account.id,
                provider = account.provider,
                fileName = uri.lastPathSegment ?: "Selected file",
                direction = CloudTransferDirection.UPLOAD,
                status = CloudTransferStatus.QUEUED
            )
            upsertTransferTask(task)
            wm.enqueue(req)
            observeWorkProgress(wm, req.id, task)
        } else {
            scope.launch {
                when (val res = repository.uploadContentUri(accountId, targetFolderIdOrPath, uri)) {
                    is CloudOperationResult.Success -> {
                        onNotifyMessage("Uploaded ${res.data.name} to Google Drive")
                        refreshCurrentFolder()
                    }
                    is CloudOperationResult.Offline -> onNotifyMessage(res.message)
                    is CloudOperationResult.SessionExpired -> onNotifyMessage(res.message)
                    is CloudOperationResult.AccessRevoked -> onNotifyMessage(res.message)
                    is CloudOperationResult.Error -> onNotifyMessage(res.message)
                }
            }
        }
    }

    fun uploadLocalFileToCloud(
        accountId: String,
        localFile: FileItem,
        targetFolderIdOrPath: String = ""
    ) {
        val account = accounts.value.firstOrNull { it.id == accountId } ?: return
        val resolvedFolder = targetFolderIdOrPath.ifBlank { account.provider.rootFolderId() }
        val wm = runCatching { WorkManager.getInstance(context) }.getOrNull()
        if (wm != null) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(if (wifiOnlyProvider()) NetworkType.UNMETERED else NetworkType.CONNECTED)
                .build()
            val input = Data.Builder()
                .putString(CloudTransferWorker.KEY_DIRECTION, CloudTransferDirection.UPLOAD.name)
                .putString(CloudTransferWorker.KEY_ACCOUNT_ID, accountId)
                .putString(CloudTransferWorker.KEY_TARGET_FOLDER_ID, resolvedFolder)
                .putString(CloudTransferWorker.KEY_LOCAL_PATH, localFile.path)
                .putString(CloudTransferWorker.KEY_FILE_NAME, localFile.name)
                .putString(CloudTransferWorker.KEY_MIME_TYPE, localFile.mimeType)
                .putLong(CloudTransferWorker.KEY_TOTAL_BYTES, localFile.sizeBytes)
                .build()
            val req = OneTimeWorkRequestBuilder<CloudTransferWorker>()
                .setConstraints(constraints)
                .setInputData(input)
                .build()
            val task = CloudTransferTask(
                workId = req.id.toString(),
                accountId = account.id,
                provider = account.provider,
                fileName = localFile.name,
                direction = CloudTransferDirection.UPLOAD,
                totalBytes = localFile.sizeBytes,
                status = CloudTransferStatus.QUEUED
            )
            upsertTransferTask(task)
            wm.enqueue(req)
            observeWorkProgress(wm, req.id, task)
        } else {
            scope.launch {
                val res = repository.uploadLocalFile(
                    accountId = accountId,
                    targetFolderIdOrPath = resolvedFolder,
                    localFile = File(localFile.path),
                    mimeType = localFile.mimeType
                )
                when (res) {
                    is CloudOperationResult.Success -> {
                        onNotifyMessage("Uploaded ${res.data.name} to Google Drive")
                        if (_browserState.value.activeAccountId == accountId) refreshCurrentFolder()
                    }
                    is CloudOperationResult.Offline -> onNotifyMessage(res.message)
                    is CloudOperationResult.SessionExpired -> onNotifyMessage(res.message)
                    is CloudOperationResult.AccessRevoked -> onNotifyMessage(res.message)
                    is CloudOperationResult.Error -> onNotifyMessage(res.message)
                }
            }
        }
    }

    fun prepareLocalCopyForOpenOrShare(
        item: CloudFileItem,
        onReady: (FileItem) -> Unit
    ) {
        val existingPath = repository.getDownloadedPath(item.accountId, item.id)
        if (existingPath != null) {
            val file = File(existingPath)
            if (file.exists()) {
                onReady(fileRepository.mapToFileItem(file))
                return
            }
        }
        scope.launch {
            onNotifyMessage("Downloading ${item.name}...")
            val cacheDir = File(context.cacheDir, "cloud_preview/${item.accountId}").apply { mkdirs() }
            when (val res = repository.downloadCloudFile(item.accountId, item, cacheDir)) {
                is CloudOperationResult.Success -> {
                    val mapped = fileRepository.mapToFileItem(res.data)
                    refreshCurrentFolder()
                    withContext(Dispatchers.Main) {
                        onReady(mapped)
                    }
                }
                is CloudOperationResult.Offline -> onNotifyMessage(res.message)
                is CloudOperationResult.SessionExpired -> onNotifyMessage(res.message)
                is CloudOperationResult.AccessRevoked -> onNotifyMessage(res.message)
                is CloudOperationResult.Error -> onNotifyMessage(res.message)
            }
        }
    }

    fun cancelTransfer(workId: String) {
        runCatching {
            WorkManager.getInstance(context).cancelWorkById(UUID.fromString(workId))
        }
        _activeTransfers.value = _activeTransfers.value.filterNot { it.workId == workId }
        onNotifyMessage("Transfer cancelled")
    }

    fun dismissCompletedTransfer(workId: String) {
        _activeTransfers.value = _activeTransfers.value.filterNot { it.workId == workId }
    }

    fun refreshAccountConnection(accountId: String) {
        scope.launch {
            when (val res = repository.refreshAccountConnection(accountId)) {
                is CloudOperationResult.Success -> {
                    onNotifyMessage("Refreshed ${res.data.emailOrUsername.ifBlank { res.data.storageName }}")
                    if (_browserState.value.activeAccountId == accountId) {
                        refreshCurrentFolder()
                    }
                }
                is CloudOperationResult.Offline -> onNotifyMessage(res.message)
                is CloudOperationResult.SessionExpired -> onNotifyMessage(res.message)
                is CloudOperationResult.AccessRevoked -> onNotifyMessage(res.message)
                is CloudOperationResult.Error -> onNotifyMessage(res.message)
            }
        }
    }

    fun disconnectAccount(accountId: String) {
        scope.launch {
            val accLabel = accounts.value.firstOrNull { it.id == accountId }?.emailOrUsername?.ifBlank { "Google Drive" } ?: "Google Drive"
            repository.disconnectAccount(accountId)
            if (_browserState.value.activeAccountId == accountId) {
                closeBrowser()
            }
            onNotifyMessage("Disconnected $accLabel")
        }
    }

    fun toExternalStorageSummaries(): List<ExternalStorageAccount> {
        return accounts.value.map { acc ->
            ExternalStorageAccount(
                id = acc.id,
                name = acc.storageName,
                provider = acc.provider.displayName,
                accountEmailOrHost = acc.emailOrUsername,
                totalBytes = acc.quotaTotalBytes,
                usedBytes = acc.quotaUsedBytes,
                isConnected = acc.status == CloudConnectionStatus.CONNECTED,
                lastSyncTime = acc.status.label,
                files = emptyList(),
                mountedPath = ""
            )
        }
    }

    private fun observeWorkProgress(wm: WorkManager, workId: UUID, initialTask: CloudTransferTask) {
        scope.launch {
            wm.getWorkInfoByIdFlow(workId).collect { info ->
                if (info == null) return@collect
                val bytes = info.progress.getLong(CloudTransferWorker.KEY_BYTES_TRANSFERRED, initialTask.bytesTransferred)
                val total = info.progress.getLong(CloudTransferWorker.KEY_TOTAL_BYTES, initialTask.totalBytes)
                val status = when (info.state) {
                    WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED -> CloudTransferStatus.QUEUED
                    WorkInfo.State.RUNNING -> CloudTransferStatus.RUNNING
                    WorkInfo.State.SUCCEEDED -> CloudTransferStatus.SUCCEEDED
                    WorkInfo.State.FAILED -> CloudTransferStatus.FAILED
                    WorkInfo.State.CANCELLED -> CloudTransferStatus.CANCELLED
                }
                val resultPath = info.outputData.getString(CloudTransferWorker.KEY_RESULT_LOCAL_PATH)
                val errMsg = info.outputData.getString(CloudTransferWorker.KEY_ERROR_MESSAGE)
                upsertTransferTask(
                    initialTask.copy(
                        bytesTransferred = bytes,
                        totalBytes = total,
                        status = status,
                        message = errMsg,
                        localResultPath = resultPath
                    )
                )
                if (status == CloudTransferStatus.SUCCEEDED) {
                    if (initialTask.direction == CloudTransferDirection.DOWNLOAD) {
                        onLocalFileAdded()
                        onNotifyMessage("Downloaded ${initialTask.fileName} to device")
                        onDownloadSlotFreed(initialTask.workId)
                    } else {
                        onNotifyMessage("Uploaded ${initialTask.fileName} to Google Drive")
                    }
                    if (_browserState.value.activeAccountId == initialTask.accountId) {
                        refreshCurrentFolder()
                    }
                } else if (status == CloudTransferStatus.FAILED || status == CloudTransferStatus.CANCELLED) {
                    if (initialTask.direction == CloudTransferDirection.DOWNLOAD) {
                        onDownloadSlotFreed(initialTask.workId)
                    }
                    if (status == CloudTransferStatus.FAILED && !errMsg.isNullOrBlank()) {
                        onNotifyMessage(errMsg)
                    }
                }
            }
        }
    }

    private fun runFallbackDirectDownload(account: CloudAccount, item: CloudFileItem, destDir: File) {
        scope.launch {
            val taskId = "dl_${UUID.randomUUID().toString().take(8)}"
            activeRunningDownloadIds.add(taskId)
            val task = CloudTransferTask(
                workId = taskId,
                accountId = account.id,
                provider = account.provider,
                fileName = item.name,
                direction = CloudTransferDirection.DOWNLOAD,
                totalBytes = item.sizeBytes,
                status = CloudTransferStatus.RUNNING
            )
            upsertTransferTask(task)
            try {
                when (val res = repository.downloadCloudFile(account.id, item, destDir)) {
                    is CloudOperationResult.Success -> {
                        repository.indexDownloadedLocalFile(res.data, indexedFileDao, fileRepository)
                        upsertTransferTask(
                            task.copy(
                                bytesTransferred = res.data.length(),
                                totalBytes = res.data.length(),
                                status = CloudTransferStatus.SUCCEEDED,
                                localResultPath = res.data.absolutePath
                            )
                        )
                        onLocalFileAdded()
                        onNotifyMessage("Downloaded ${res.data.name} to ${destDir.name}")
                    }
                    is CloudOperationResult.Offline -> {
                        upsertTransferTask(task.copy(status = CloudTransferStatus.FAILED, message = res.message))
                        onNotifyMessage(res.message)
                    }
                    is CloudOperationResult.SessionExpired -> {
                        upsertTransferTask(task.copy(status = CloudTransferStatus.FAILED, message = res.message))
                        onNotifyMessage(res.message)
                    }
                    is CloudOperationResult.AccessRevoked -> {
                        upsertTransferTask(task.copy(status = CloudTransferStatus.FAILED, message = res.message))
                        onNotifyMessage(res.message)
                    }
                    is CloudOperationResult.Error -> {
                        upsertTransferTask(task.copy(status = CloudTransferStatus.FAILED, message = res.message))
                        onNotifyMessage(res.message)
                    }
                }
            } finally {
                onDownloadSlotFreed(taskId)
            }
        }
    }

    private fun upsertTransferTask(task: CloudTransferTask) {
        val current = _activeTransfers.value.toMutableList()
        val idx = current.indexOfFirst { it.workId == task.workId }
        if (idx >= 0) current[idx] = task else current.add(0, task)
        _activeTransfers.value = current
    }

    private fun handleBrowserFailure(accountId: String, err: CloudBrowserError, msg: String) {
        setBrowserError(accountId, err)
        onNotifyMessage(msg)
    }
}
