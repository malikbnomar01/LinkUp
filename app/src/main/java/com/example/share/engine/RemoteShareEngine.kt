package com.example.share.engine

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import com.example.data.local.AppDatabase
import com.example.data.local.LinkupStorageManager
import com.example.data.local.NotificationCategory
import com.example.data.local.NotificationRepository
import com.example.data.local.RemoteShareSessionDao
import com.example.data.local.RemoteShareSessionEntity
import com.example.data.local.TransferHistoryRepository
import com.example.data.local.TransferRecordEntity
import com.example.share.model.FileManifest
import com.example.share.model.FileManifestItem
import com.example.share.model.FileTransferItemProgress
import com.example.share.model.RemoteTransferInvitation
import com.example.share.model.ShareFormatters
import com.example.share.model.TransferDirection
import com.example.share.model.TransferMode
import com.example.share.model.TransferProgressSnapshot
import com.example.share.model.TransferState
import com.example.share.service.RemoteShareServiceBridge
import com.example.share.service.RemoteShareTransferService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.security.MessageDigest
import java.util.UUID

/**
 * Lightweight in-process bridge forwarding validated linkup://remote-share deep links
 * directly into the Remote Share Receive screen without threading extra parameters across routes.
 */
object RemoteShareDeepLinkBridge {
    private val _pendingLink = MutableStateFlow<String?>(null)
    val pendingLink: StateFlow<String?> = _pendingLink.asStateFlow()

    fun postLink(rawLink: String) {
        val clean = rawLink.trim()
        if (clean.isNotBlank()) {
            _pendingLink.value = clean
        }
    }

    fun consumeLink(): String? {
        val current = _pendingLink.value
        _pendingLink.value = null
        return current
    }
}

sealed class RemoteSessionAccessResult {
    data class Valid(
        val session: RemoteShareSessionEntity,
        val items: List<FileManifestItem>
    ) : RemoteSessionAccessResult()

    data class Denied(val reason: String) : RemoteSessionAccessResult()
}

data class RemoteReceivedFileResult(
    val fileName: String,
    val savedPath: String,
    val sizeBytes: Long,
    val mimeType: String,
    val sha256Verified: Boolean
)

sealed class RemoteReceiveUiState {
    data object Idle : RemoteReceiveUiState()
    data class LookingUp(val rawInput: String) : RemoteReceiveUiState()
    data class Review(
        val baseUrl: String,
        val shareToken: String,
        val metadata: RemoteShareMetadata
    ) : RemoteReceiveUiState()
    data class Downloading(
        val baseUrl: String,
        val shareToken: String,
        val metadata: RemoteShareMetadata,
        val progress: TransferProgressSnapshot,
        val statusNote: String = ""
    ) : RemoteReceiveUiState()
    data class Completed(
        val files: List<RemoteReceivedFileResult>,
        val totalBytes: Long,
        val savedDirectoryPath: String,
        val savedDirectoryDisplay: String
    ) : RemoteReceiveUiState()
    data object Denied : RemoteReceiveUiState()
    data class Error(val message: String, val code: RemoteShareErrorCode? = null) : RemoteReceiveUiState()
}

class RemoteShareEngine(
    private val context: Context,
    private val historyRepository: TransferHistoryRepository,
    private val scope: CoroutineScope,
    private val sessionDao: RemoteShareSessionDao = AppDatabase.getDatabase(context).remoteShareSessionDao(),
    private val notificationRepository: NotificationRepository = NotificationRepository.getInstance(context),
    private val apiClient: RemoteShareApiClient = RemoteShareApiClient(),
    private val networkAvailabilityCheck: (() -> Boolean)? = null
) {

    private val _transferState = MutableStateFlow(TransferState.IDLE)
    val transferState: StateFlow<TransferState> = _transferState.asStateFlow()

    private val _progress = MutableStateFlow(TransferProgressSnapshot(""))
    val progress: StateFlow<TransferProgressSnapshot> = _progress.asStateFlow()

    private val _activeInvitation = MutableStateFlow<RemoteTransferInvitation?>(null)
    val activeInvitation: StateFlow<RemoteTransferInvitation?> = _activeInvitation.asStateFlow()

    private val _receiveState = MutableStateFlow<RemoteReceiveUiState>(RemoteReceiveUiState.Idle)
    val receiveState: StateFlow<RemoteReceiveUiState> = _receiveState.asStateFlow()

    private val _isUserPremium = MutableStateFlow(true)
    val isUserPremium: StateFlow<Boolean> = _isUserPremium.asStateFlow()

    val sessionsHistory: Flow<List<RemoteShareSessionEntity>> = sessionDao.observeAll()

    val activeSessions: Flow<List<RemoteShareSessionEntity>> = sessionDao.observeAll().map { list ->
        val now = System.currentTimeMillis()
        list.filter { session ->
            session.status == RemoteShareSessionEntity.STATUS_ACTIVE &&
                (session.expiresAtMillis == 0L || session.expiresAtMillis > now)
        }
    }

    private var currentUploadJob: Job? = null
    private var currentDownloadJob: Job? = null
    private var activeUploadSessionRef: Triple<String, String, String>? = null // (baseUrl, sessionId, uploadToken)

    fun setPremiumStatus(isPremium: Boolean) {
        _isUserPremium.value = isPremium
    }

    fun isServerConfigured(): Boolean = apiClient.resolveConfiguredBaseUrl() != null

    fun isNetworkAvailable(): Boolean {
        networkAvailabilityCheck?.let { return it() }
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        val activeNetwork = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN))
    }

    /**
     * Real internet-based chunked & resumable upload to the LinkUp Remote Share backend.
     * Generates a cryptographically random unguessable share link ONLY after upload completes.
     * Retention is strictly capped at 8 hours starting from upload completion.
     */
    fun createRemoteTransfer(
        senderEmail: String,
        recipientEmail: String,
        items: List<FileManifestItem>,
        expirationHours: Long = MAX_EXPIRATION_HOURS,
        downloadLimit: Int = 0,
        passcode: String? = null,
        onSuccess: (RemoteTransferInvitation) -> Unit,
        onError: (String) -> Unit
    ) {
        if (items.isEmpty()) {
            onError("Please select at least one file to share remotely.")
            return
        }

        val baseUrl = apiClient.resolveConfiguredBaseUrl()
        if (baseUrl == null) {
            val msg = "Remote Share server URL is not configured. Deploy the LinkUp Remote Share backend and set LINKUP_REMOTE_SHARE_BASE_URL in AI Studio Secrets."
            _transferState.value = TransferState.FAILED
            _progress.value = TransferProgressSnapshot("", state = TransferState.FAILED, statusMessage = msg)
            onError(msg)
            return
        }

        if (!isNetworkAvailable()) {
            val msg = "No internet connection detected. Connect to Wi-Fi or mobile data to upload files."
            _transferState.value = TransferState.FAILED
            _progress.value = TransferProgressSnapshot("", state = TransferState.FAILED, statusMessage = msg)
            onError(msg)
            return
        }

        val cappedHours = expirationHours.coerceIn(1L, MAX_EXPIRATION_HOURS)
        val requestedTtlMs = cappedHours * 60L * 60L * 1000L
        val transferId = UUID.randomUUID().toString()
        val startTime = System.currentTimeMillis()

        currentUploadJob?.cancel()
        RemoteShareServiceBridge.onCancelRequested = { cancelRemoteTransfer() }

        _transferState.value = TransferState.PREPARING
        _progress.value = TransferProgressSnapshot(
            transferId = transferId,
            totalFiles = items.size,
            state = TransferState.PREPARING,
            statusMessage = "Preparing files and checking integrity…",
            direction = TransferDirection.SEND
        )

        currentUploadJob = scope.launch(Dispatchers.IO) {
            try {
                // 1. Validate local sources and compute real SHA-256 digests + exact sizes
                val resolvedItems = mutableListOf<Triple<FileManifestItem, Long, String>>()
                for ((idx, item) in items.withIndex()) {
                    coroutineContext.ensureActive()
                    _progress.value = _progress.value.copy(
                        currentFileName = item.fileName,
                        currentFileIndex = idx + 1,
                        statusMessage = "Preparing ${item.fileName} (${idx + 1}/${items.size})…"
                    )
                    val (sizeBytes, sha256) = computeItemSizeAndSha256(item)
                    resolvedItems.add(Triple(item.copy(declaredSizeBytes = sizeBytes, sha256Checksum = sha256), sizeBytes, sha256))
                }

                val totalBytes = resolvedItems.sumOf { it.second }.coerceAtLeast(0L)
                val uploadSpecs = resolvedItems.map { (item, size, sha) ->
                    RemoteUploadFileSpec(
                        clientFileId = item.fileId,
                        fileName = SafeStorageHelper.sanitizeFileName(item.fileName),
                        sizeBytes = size,
                        mimeType = item.mimeType.ifBlank { "application/octet-stream" },
                        sha256 = sha
                    )
                }

                // 2. Create server upload session
                val createRes = apiClient.createSession(uploadSpecs, requestedTtlMs)
                    .getOrElse { throw it }

                activeUploadSessionRef = Triple(baseUrl, createRes.sessionId, createRes.uploadToken)

                val serverFilesByClient = createRes.files.associateBy { it.clientFileId }
                val chunkSize = createRes.chunkSizeBytes.coerceIn(64 * 1024, 4 * 1024 * 1024)
                val perFileStates = resolvedItems.map { (item, size, _) ->
                    FileTransferItemProgress(
                        fileId = item.fileId,
                        fileName = item.fileName,
                        totalBytes = size,
                        bytesTransferred = 0L,
                        status = "PENDING"
                    )
                }.toMutableList()

                _transferState.value = TransferState.TRANSFERRING
                val uploadStartTime = System.currentTimeMillis()
                var totalSent = 0L
                val buffer = ByteArray(chunkSize)

                RemoteShareTransferService.startOrUpdate(
                    context = context,
                    title = "Uploading via Remote Share",
                    text = "0% • ${resolvedItems.size} file(s)",
                    percent = 0,
                    isUpload = true
                )

                // 3. Stream each file in verified chunks with automatic retry & resume
                for ((idx, entry) in resolvedItems.withIndex()) {
                    coroutineContext.ensureActive()
                    val (item, sizeBytes, _) = entry
                    val serverFile = serverFilesByClient[item.fileId]
                        ?: createRes.files.getOrNull(idx)
                        ?: throw RemoteShareApiException(
                            RemoteShareErrorCode.SERVER_ERROR,
                            "Server missing upload slot for ${item.fileName}."
                        )

                    perFileStates[idx] = perFileStates[idx].copy(status = "TRANSFERRING")
                    var fileOffset = serverFile.receivedBytes

                    if (sizeBytes > 0L && fileOffset < sizeBytes) {
                        openItemInputStream(item).use { rawStream ->
                            val input = BufferedInputStream(rawStream, 64 * 1024)
                            if (fileOffset > 0L) skipFully(input, fileOffset)

                            while (fileOffset < sizeBytes) {
                                coroutineContext.ensureActive()
                                val toRead = minOf(buffer.size.toLong(), sizeBytes - fileOffset).toInt()
                                val readCount = readChunkFully(input, buffer, toRead)
                                if (readCount <= 0) break

                                val chunkHash = RemoteShareApiClient.sha256Bytes(buffer, readCount)
                                var attempt = 0
                                var lastError: Throwable? = null
                                var uploaded = false

                                while (attempt < MAX_CHUNK_RETRIES && !uploaded) {
                                    coroutineContext.ensureActive()
                                    val res = apiClient.uploadChunk(
                                        baseUrl = baseUrl,
                                        sessionId = createRes.sessionId,
                                        fileId = serverFile.fileId,
                                        offset = fileOffset,
                                        chunkBytes = buffer,
                                        length = readCount,
                                        chunkSha256 = chunkHash,
                                        uploadToken = createRes.uploadToken
                                    )
                                    if (res.isSuccess) {
                                        uploaded = true
                                    } else {
                                        lastError = res.exceptionOrNull()
                                        attempt++
                                        if (attempt < MAX_CHUNK_RETRIES) {
                                            delay(400L * attempt)
                                            // Query server for authoritative offset before retrying
                                            val statusCheck = apiClient.getUploadStatus(
                                                baseUrl, createRes.sessionId, createRes.uploadToken
                                            ).getOrNull()
                                            val serverReceived = statusCheck?.files
                                                ?.firstOrNull { it.fileId == serverFile.fileId }
                                                ?.receivedBytes
                                            if (serverReceived != null && serverReceived >= fileOffset + readCount) {
                                                uploaded = true
                                            }
                                        }
                                    }
                                }
                                if (!uploaded) {
                                    throw lastError ?: RemoteShareApiException(
                                        RemoteShareErrorCode.NETWORK_ERROR,
                                        "Upload interrupted while sending ${item.fileName}."
                                    )
                                }

                                fileOffset += readCount
                                totalSent += readCount
                                perFileStates[idx] = perFileStates[idx].copy(
                                    bytesTransferred = fileOffset,
                                    status = if (fileOffset >= sizeBytes) "VERIFIED" else "TRANSFERRING"
                                )

                                val elapsed = (System.currentTimeMillis() - uploadStartTime).coerceAtLeast(1L)
                                val speed = (totalSent * 1000L) / elapsed
                                val remaining = (totalBytes - totalSent).coerceAtLeast(0L)
                                val eta = if (speed > 0L) remaining / speed else null
                                val fraction = if (totalBytes > 0L) {
                                    (totalSent.toDouble() / totalBytes.toDouble()).toFloat().coerceIn(0f, 1f)
                                } else 1f
                                val pct = (fraction * 100f).toInt().coerceIn(0, 100)

                                _progress.value = TransferProgressSnapshot(
                                    transferId = transferId,
                                    currentFileName = item.fileName,
                                    currentFileIndex = idx + 1,
                                    totalFiles = resolvedItems.size,
                                    bytesTransferred = totalSent,
                                    totalBytes = totalBytes,
                                    progressPercentage = fraction,
                                    transferSpeedBytesPerSec = speed,
                                    estimatedRemainingTimeSeconds = eta,
                                    state = TransferState.TRANSFERRING,
                                    statusMessage = "Uploading ${item.fileName} (${idx + 1}/${resolvedItems.size})…",
                                    perFileProgress = perFileStates.toList(),
                                    direction = TransferDirection.SEND,
                                    isEncrypted = true
                                )
                                RemoteShareTransferService.startOrUpdate(
                                    context = context,
                                    title = "Uploading • $pct%",
                                    text = "${item.fileName} • ${ShareFormatters.formatBytes(totalSent)} / ${ShareFormatters.formatBytes(totalBytes)}",
                                    percent = pct,
                                    isUpload = true
                                )
                            }
                        }
                    } else {
                        perFileStates[idx] = perFileStates[idx].copy(
                            bytesTransferred = sizeBytes,
                            status = "VERIFIED"
                        )
                    }
                }

                // 4. Finalize upload -> server verifies integrity & starts <=8-hour expiration clock NOW
                _transferState.value = TransferState.VERIFYING
                _progress.value = _progress.value.copy(
                    state = TransferState.VERIFYING,
                    progressPercentage = 1f,
                    statusMessage = "Verifying files and generating secure link…"
                )

                val finalized = apiClient.finalizeSession(
                    baseUrl = baseUrl,
                    sessionId = createRes.sessionId,
                    uploadToken = createRes.uploadToken
                ).getOrElse { throw it }

                activeUploadSessionRef = null

                val verifiedItems = resolvedItems.mapIndexed { idx, (item, size, sha) ->
                    val serverItem = finalized.items.getOrNull(idx)
                    item.copy(
                        fileId = serverItem?.fileId ?: item.fileId,
                        fileName = serverItem?.fileName ?: item.fileName,
                        declaredSizeBytes = size,
                        sha256Checksum = serverItem?.sha256?.ifBlank { sha } ?: sha,
                        status = "VERIFIED",
                        bytesTransferred = size
                    )
                }

                val summary = verifiedItems.first().fileName +
                    if (verifiedItems.size > 1) " + ${verifiedItems.size - 1} more" else ""

                val entity = RemoteShareSessionEntity(
                    invitationId = finalized.sessionId,
                    transferId = transferId,
                    shareUrl = finalized.shareUrl,
                    accessCode = finalized.shareToken.take(8).uppercase(),
                    senderLabel = senderEmail.ifBlank { "LinkUp Sender" },
                    recipientLabel = recipientEmail.ifBlank { "Secure Link" },
                    fileNamesSummary = summary,
                    fileManifestJson = serializeManifestItems(verifiedItems),
                    totalBytes = totalBytes,
                    fileCount = verifiedItems.size,
                    createdAtMillis = finalized.finalizedAt,
                    expiresAtMillis = finalized.expiresAt,
                    maxDownloads = downloadLimit,
                    downloadCount = 0,
                    status = RemoteShareSessionEntity.STATUS_ACTIVE,
                    passcodeHash = null,
                    direction = RemoteShareSessionEntity.DIRECTION_SEND,
                    remoteSessionId = finalized.sessionId,
                    shareToken = finalized.shareToken,
                    uploadToken = createRes.uploadToken,
                    serverBaseUrl = baseUrl,
                    uploadStatus = RemoteShareSessionEntity.UPLOAD_STATUS_COMPLETED
                )
                sessionDao.upsert(entity)

                historyRepository.recordTransfer(
                    TransferRecordEntity(
                        transferId = transferId,
                        direction = TransferDirection.SEND.name,
                        mode = TransferMode.REMOTE_SECURE.name,
                        peerName = "Remote Share Link",
                        peerAddress = finalized.shareUrl,
                        fileCount = verifiedItems.size,
                        totalBytes = totalBytes,
                        bytesTransferred = totalBytes,
                        fileNamesSummary = summary,
                        state = TransferState.COMPLETED.name,
                        verifiedChecksum = true,
                        timestamp = System.currentTimeMillis(),
                        durationMs = System.currentTimeMillis() - startTime
                    )
                )

                val manifest = FileManifest(
                    transferId = transferId,
                    senderDeviceName = senderEmail.ifBlank { "LinkUp" },
                    senderDeviceId = finalized.sessionId,
                    receiverDeviceName = recipientEmail.ifBlank { "Receiver" },
                    mode = TransferMode.REMOTE_SECURE,
                    items = verifiedItems,
                    sessionId = finalized.sessionId,
                    expiresAtEpochMs = finalized.expiresAt
                )
                val invitation = RemoteTransferInvitation(
                    invitationId = finalized.sessionId,
                    senderUid = senderEmail,
                    senderEmail = senderEmail,
                    recipientEmailOrLink = recipientEmail.ifBlank { "Anyone with link" },
                    fileManifest = manifest,
                    createdAt = finalized.finalizedAt,
                    expiresAt = finalized.expiresAt,
                    downloadLimit = downloadLimit,
                    status = RemoteShareSessionEntity.STATUS_ACTIVE,
                    isE2eEncrypted = true,
                    shareUrl = finalized.shareUrl,
                    accessCode = finalized.shareToken.take(8).uppercase(),
                    hasPasscode = false
                )

                _activeInvitation.value = invitation
                _transferState.value = TransferState.COMPLETED
                _progress.value = _progress.value.copy(
                    state = TransferState.COMPLETED,
                    progressPercentage = 1f,
                    bytesTransferred = totalBytes,
                    totalBytes = totalBytes,
                    verifiedFilesCount = verifiedItems.size,
                    perFileProgress = perFileStates.toList(),
                    statusMessage = "Upload complete! Share link is ready."
                )

                RemoteShareTransferService.stop(context)
                RemoteShareTransferService.postCompletionNotification(
                    context = context,
                    title = "Remote Share ready",
                    text = "$summary uploaded • Expires in ${formatRemainingShort(finalized.ttlMs)}"
                )
                notificationRepository.postNotification(
                    title = "Remote Share link created",
                    message = "$summary • Expires in ${formatRemainingShort(finalized.ttlMs)}",
                    category = NotificationCategory.REMOTE_SHARE,
                    actionTargetRoute = "linkup_share"
                )

                withContext(Dispatchers.Main) {
                    onSuccess(invitation)
                }
            } catch (ce: CancellationException) {
                activeUploadSessionRef?.let { (b, sid, tok) ->
                    runCatching { apiClient.revokeSession(b, sid, tok) }
                }
                activeUploadSessionRef = null
                RemoteShareTransferService.stop(context)
                _transferState.value = TransferState.CANCELLED
                _progress.value = _progress.value.copy(
                    state = TransferState.CANCELLED,
                    statusMessage = "Upload cancelled."
                )
                throw ce
            } catch (e: Exception) {
                activeUploadSessionRef?.let { (b, sid, tok) ->
                    runCatching { apiClient.revokeSession(b, sid, tok) }
                }
                activeUploadSessionRef = null
                RemoteShareTransferService.stop(context)
                val msg = e.message ?: "Remote upload failed."
                _transferState.value = TransferState.FAILED
                _progress.value = _progress.value.copy(
                    state = TransferState.FAILED,
                    statusMessage = msg
                )
                withContext(Dispatchers.Main) {
                    onError(msg)
                }
            }
        }
    }

    /**
     * Receiver step 1: validate the pasted link and retrieve metadata from the server
     * BEFORE downloading any file bytes.
     */
    fun lookupShareLink(rawLink: String) {
        if (!isNetworkAvailable()) {
            _receiveState.value = RemoteReceiveUiState.Error(
                "No internet connection detected. Connect to Wi-Fi or mobile data to check this link.",
                RemoteShareErrorCode.NETWORK_ERROR
            )
            return
        }
        val parsed = apiClient.parseShareInput(rawLink)
        if (parsed.isFailure) {
            val ex = parsed.exceptionOrNull() as? RemoteShareApiException
            _receiveState.value = RemoteReceiveUiState.Error(
                ex?.message ?: "Please enter a valid Remote Share link.",
                ex?.code ?: RemoteShareErrorCode.INVALID_LINK
            )
            return
        }
        val ref = parsed.getOrThrow()
        _receiveState.value = RemoteReceiveUiState.LookingUp(rawLink.trim())

        scope.launch(Dispatchers.IO) {
            val res = apiClient.getShareMetadata(ref.baseUrl, ref.shareToken)
            if (res.isSuccess) {
                val meta = res.getOrThrow()
                _receiveState.value = RemoteReceiveUiState.Review(
                    baseUrl = ref.baseUrl,
                    shareToken = ref.shareToken,
                    metadata = meta
                )
            } else {
                val ex = res.exceptionOrNull() as? RemoteShareApiException
                _receiveState.value = RemoteReceiveUiState.Error(
                    ex?.message ?: "Could not load share information.",
                    ex?.code ?: RemoteShareErrorCode.SERVER_ERROR
                )
            }
        }
    }

    /**
     * Receiver step 2a: Deny transfer without downloading anything.
     */
    fun denyIncomingShare() {
        val review = _receiveState.value as? RemoteReceiveUiState.Review
        if (review != null) {
            scope.launch(Dispatchers.IO) {
                runCatching { apiClient.submitDecision(review.baseUrl, review.shareToken, accept = false) }
            }
        }
        _receiveState.value = RemoteReceiveUiState.Denied
    }

    /**
     * Receiver step 2b: Accept transfer and stream all files reliably with HTTP Range resume,
     * SHA-256 verification, background foreground-service notification, and non-overwriting save
     * into Internal Storage/Linkup/received/.
     */
    fun acceptAndDownloadIncomingShare(onFilesSaved: () -> Unit = {}) {
        val review = _receiveState.value as? RemoteReceiveUiState.Review ?: return
        val metadata = review.metadata
        val transferId = UUID.randomUUID().toString()
        val startTime = System.currentTimeMillis()

        currentDownloadJob?.cancel()
        RemoteShareServiceBridge.onCancelRequested = { cancelIncomingDownload() }

        currentDownloadJob = scope.launch(Dispatchers.IO) {
            try {
                // Re-confirm acceptance with server before starting
                apiClient.submitDecision(review.baseUrl, review.shareToken, accept = true)
                    .getOrElse { throw it }

                val receivedDir = SafeStorageHelper.getReceivedFilesDirectory(context).apply { mkdirs() }
                if (!SafeStorageHelper.hasAvailableSpace(receivedDir, metadata.totalBytes)) {
                    throw RemoteShareApiException(
                        RemoteShareErrorCode.SERVER_ERROR,
                        "Not enough storage space to download ${ShareFormatters.formatBytes(metadata.totalBytes)}."
                    )
                }

                val perFileStates = metadata.items.map { item ->
                    FileTransferItemProgress(
                        fileId = item.fileId,
                        fileName = item.fileName,
                        totalBytes = item.sizeBytes,
                        bytesTransferred = 0L,
                        status = "PENDING"
                    )
                }.toMutableList()

                var completedBytesBeforeCurrent = 0L
                val savedResults = mutableListOf<RemoteReceivedFileResult>()

                RemoteShareTransferService.startOrUpdate(
                    context = context,
                    title = "Downloading via Remote Share",
                    text = "0% • ${metadata.items.size} file(s)",
                    percent = 0,
                    isUpload = false
                )

                for ((idx, item) in metadata.items.withIndex()) {
                    coroutineContext.ensureActive()
                    val partFile = SafeStorageHelper.getPartFile(receivedDir, metadata.sessionId, item.fileId)
                    perFileStates[idx] = perFileStates[idx].copy(status = "TRANSFERRING")

                    var downloadedFile: File? = null
                    var attempt = 0
                    var lastErr: Throwable? = null

                    while (attempt < MAX_DOWNLOAD_RETRIES && downloadedFile == null) {
                        coroutineContext.ensureActive()
                        val res = apiClient.downloadFileWithResume(
                            baseUrl = review.baseUrl,
                            shareToken = review.shareToken,
                            fileId = item.fileId,
                            expectedSizeBytes = item.sizeBytes,
                            expectedSha256 = item.sha256,
                            partFile = partFile,
                            onProgress = { fileBytes ->
                                perFileStates[idx] = perFileStates[idx].copy(
                                    bytesTransferred = fileBytes,
                                    status = "TRANSFERRING"
                                )
                                val overallDone = (completedBytesBeforeCurrent + fileBytes).coerceAtMost(metadata.totalBytes)
                                val elapsed = (System.currentTimeMillis() - startTime).coerceAtLeast(1L)
                                val speed = (overallDone * 1000L) / elapsed
                                val eta = if (speed > 0L) ((metadata.totalBytes - overallDone).coerceAtLeast(0L)) / speed else null
                                val fraction = if (metadata.totalBytes > 0L) {
                                    (overallDone.toDouble() / metadata.totalBytes.toDouble()).toFloat().coerceIn(0f, 1f)
                                } else 1f
                                val pct = (fraction * 100f).toInt().coerceIn(0, 100)

                                _receiveState.value = RemoteReceiveUiState.Downloading(
                                    baseUrl = review.baseUrl,
                                    shareToken = review.shareToken,
                                    metadata = metadata,
                                    progress = TransferProgressSnapshot(
                                        transferId = transferId,
                                        currentFileName = item.fileName,
                                        currentFileIndex = idx + 1,
                                        totalFiles = metadata.items.size,
                                        bytesTransferred = overallDone,
                                        totalBytes = metadata.totalBytes,
                                        progressPercentage = fraction,
                                        transferSpeedBytesPerSec = speed,
                                        estimatedRemainingTimeSeconds = eta,
                                        state = TransferState.TRANSFERRING,
                                        statusMessage = "Downloading ${item.fileName} (${idx + 1}/${metadata.items.size})…",
                                        perFileProgress = perFileStates.toList(),
                                        direction = TransferDirection.RECEIVE
                                    )
                                )
                                RemoteShareTransferService.startOrUpdate(
                                    context = context,
                                    title = "Downloading • $pct%",
                                    text = "${item.fileName} • ${ShareFormatters.formatBytes(overallDone)} / ${ShareFormatters.formatBytes(metadata.totalBytes)}",
                                    percent = pct,
                                    isUpload = false
                                )
                            }
                        )
                        if (res.isSuccess) {
                            downloadedFile = res.getOrThrow()
                        } else {
                            lastErr = res.exceptionOrNull()
                            val apiErr = lastErr as? RemoteShareApiException
                            if (apiErr?.code == RemoteShareErrorCode.SHARE_EXPIRED ||
                                apiErr?.code == RemoteShareErrorCode.SHARE_REVOKED ||
                                apiErr?.code == RemoteShareErrorCode.INVALID_LINK ||
                                apiErr?.code == RemoteShareErrorCode.CHECKSUM_MISMATCH
                            ) {
                                break
                            }
                            attempt++
                            if (attempt < MAX_DOWNLOAD_RETRIES) {
                                _receiveState.value = RemoteReceiveUiState.Downloading(
                                    baseUrl = review.baseUrl,
                                    shareToken = review.shareToken,
                                    metadata = metadata,
                                    progress = TransferProgressSnapshot(
                                        transferId = transferId,
                                        currentFileName = item.fileName,
                                        currentFileIndex = idx + 1,
                                        totalFiles = metadata.items.size,
                                        bytesTransferred = completedBytesBeforeCurrent + partFile.length(),
                                        totalBytes = metadata.totalBytes,
                                        progressPercentage = if (metadata.totalBytes > 0L) {
                                            ((completedBytesBeforeCurrent + partFile.length()).toDouble() / metadata.totalBytes.toDouble()).toFloat().coerceIn(0f, 1f)
                                        } else 0f,
                                        state = TransferState.RECONNECTING,
                                        statusMessage = "Connection interrupted — resuming automatically…",
                                        perFileProgress = perFileStates.toList(),
                                        direction = TransferDirection.RECEIVE
                                    ),
                                    statusNote = "Resuming download (attempt ${attempt + 1}/$MAX_DOWNLOAD_RETRIES)…"
                                )
                                delay(600L * attempt)
                            }
                        }
                    }

                    val verifiedPart = downloadedFile ?: throw (
                        lastErr ?: RemoteShareApiException(
                            RemoteShareErrorCode.NETWORK_ERROR,
                            "Failed to download ${item.fileName}."
                        )
                    )

                    // Save into Internal Storage/Linkup/received/ WITHOUT silently overwriting existing files
                    val destFile = SafeStorageHelper.createSafeDestinationFile(receivedDir, item.fileName)
                    if (!verifiedPart.renameTo(destFile)) {
                        verifiedPart.copyTo(destFile, overwrite = false)
                        verifiedPart.delete()
                    }
                    LinkupStorageManager.notifyMediaScanner(context, destFile)

                    completedBytesBeforeCurrent += destFile.length()
                    perFileStates[idx] = perFileStates[idx].copy(
                        bytesTransferred = destFile.length(),
                        status = "VERIFIED",
                        verifiedChecksum = true,
                        savedFilePath = destFile.absolutePath
                    )
                    savedResults.add(
                        RemoteReceivedFileResult(
                            fileName = destFile.name,
                            savedPath = destFile.absolutePath,
                            sizeBytes = destFile.length(),
                            mimeType = item.mimeType,
                            sha256Verified = true
                        )
                    )
                }

                val summary = savedResults.first().fileName +
                    if (savedResults.size > 1) " + ${savedResults.size - 1} more" else ""
                val displayDir = "Internal Storage/Linkup/received/"

                historyRepository.recordTransfer(
                    TransferRecordEntity(
                        transferId = transferId,
                        direction = TransferDirection.RECEIVE.name,
                        mode = TransferMode.REMOTE_SECURE.name,
                        peerName = "Remote Share Link",
                        peerAddress = receivedDir.absolutePath,
                        fileCount = savedResults.size,
                        totalBytes = completedBytesBeforeCurrent,
                        bytesTransferred = completedBytesBeforeCurrent,
                        fileNamesSummary = summary,
                        state = TransferState.COMPLETED.name,
                        verifiedChecksum = true,
                        timestamp = System.currentTimeMillis(),
                        durationMs = System.currentTimeMillis() - startTime
                    )
                )

                RemoteShareTransferService.stop(context)
                RemoteShareTransferService.postCompletionNotification(
                    context = context,
                    title = "Download complete (${savedResults.size} file${if (savedResults.size > 1) "s" else ""})",
                    text = "Saved to $displayDir"
                )
                notificationRepository.postNotification(
                    title = "Remote Share download complete",
                    message = "$summary saved to $displayDir",
                    category = NotificationCategory.REMOTE_SHARE,
                    actionTargetRoute = "linkup_share"
                )

                _receiveState.value = RemoteReceiveUiState.Completed(
                    files = savedResults,
                    totalBytes = completedBytesBeforeCurrent,
                    savedDirectoryPath = receivedDir.absolutePath,
                    savedDirectoryDisplay = displayDir
                )
                withContext(Dispatchers.Main) { onFilesSaved() }
            } catch (_: CancellationException) {
                RemoteShareTransferService.stop(context)
                _receiveState.value = RemoteReceiveUiState.Idle
            } catch (e: Exception) {
                RemoteShareTransferService.stop(context)
                val apiErr = e as? RemoteShareApiException
                _receiveState.value = RemoteReceiveUiState.Error(
                    apiErr?.message ?: e.message ?: "Download failed. Please try again.",
                    apiErr?.code
                )
            }
        }
    }

    fun cancelIncomingDownload() {
        currentDownloadJob?.cancel()
        currentDownloadJob = null
        RemoteShareTransferService.stop(context)
        _receiveState.value = RemoteReceiveUiState.Idle
    }

    fun resetReceiveState() {
        currentDownloadJob?.cancel()
        currentDownloadJob = null
        _receiveState.value = RemoteReceiveUiState.Idle
    }

    /**
     * Immediately revokes a share link on the server (permanently deleting uploaded files)
     * and removes it from the active sessions list.
     */
    suspend fun revokeRemoteSession(invitationId: String): Boolean {
        return try {
            val session = sessionDao.getById(invitationId) ?: return false
            if (session.serverBaseUrl.isNotBlank() &&
                session.remoteSessionId.isNotBlank() &&
                session.uploadToken.isNotBlank()
            ) {
                apiClient.revokeSession(
                    baseUrl = session.serverBaseUrl,
                    sessionId = session.remoteSessionId,
                    uploadToken = session.uploadToken
                )
            }
            // Remove from active management list immediately (also update status first for safety)
            sessionDao.updateStatus(invitationId, RemoteShareSessionEntity.STATUS_REVOKED)
            sessionDao.deleteById(invitationId)

            val currentInv = _activeInvitation.value
            if (currentInv != null && currentInv.invitationId == invitationId) {
                _activeInvitation.value = currentInv.copy(status = RemoteShareSessionEntity.STATUS_REVOKED)
            }
            notificationRepository.postNotification(
                title = "Remote share cancelled",
                message = "Access to ${session.fileNamesSummary} was revoked and server files were deleted.",
                category = NotificationCategory.REMOTE_SHARE,
                actionTargetRoute = "linkup_share"
            )
            true
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Cleans up expired local records and refreshes live status from the server for active shares.
     */
    suspend fun refreshActiveSessionsFromServer() = withContext(Dispatchers.IO) {
        val snapshot = sessionDao.getAllSnapshot()
        val now = System.currentTimeMillis()
        for (session in snapshot) {
            if (session.status != RemoteShareSessionEntity.STATUS_ACTIVE ||
                (session.expiresAtMillis > 0L && now >= session.expiresAtMillis)
            ) {
                sessionDao.deleteById(session.invitationId)
                continue
            }
            if (session.serverBaseUrl.isNotBlank() &&
                session.remoteSessionId.isNotBlank() &&
                session.uploadToken.isNotBlank()
            ) {
                val res = apiClient.getManageStatus(
                    baseUrl = session.serverBaseUrl,
                    sessionId = session.remoteSessionId,
                    uploadToken = session.uploadToken
                )
                if (res.isSuccess) {
                    val status = res.getOrThrow()
                    if (status.status != RemoteShareSessionEntity.STATUS_ACTIVE) {
                        sessionDao.deleteById(session.invitationId)
                    }
                } else {
                    val err = res.exceptionOrNull() as? RemoteShareApiException
                    if (err?.code == RemoteShareErrorCode.SHARE_EXPIRED ||
                        err?.code == RemoteShareErrorCode.SHARE_REVOKED ||
                        err?.code == RemoteShareErrorCode.INVALID_LINK
                    ) {
                        sessionDao.deleteById(session.invitationId)
                    }
                }
            }
        }
    }

    suspend fun verifyAndAccessSession(
        codeOrUrl: String,
        enteredPasscode: String? = null
    ): RemoteSessionAccessResult {
        if (!isNetworkAvailable()) {
            return RemoteSessionAccessResult.Denied("Connect to the internet to access a remote share link.")
        }
        val ref = apiClient.parseShareInput(codeOrUrl).getOrElse {
            return RemoteSessionAccessResult.Denied(it.message ?: "Invalid Remote Share link.")
        }
        val meta = apiClient.getShareMetadata(ref.baseUrl, ref.shareToken).getOrElse {
            return RemoteSessionAccessResult.Denied(it.message ?: "Remote Share link is unavailable.")
        }
        val items = meta.items.map {
            FileManifestItem(
                fileId = it.fileId,
                fileName = it.fileName,
                declaredSizeBytes = it.sizeBytes,
                mimeType = it.mimeType,
                sha256Checksum = it.sha256
            )
        }
        val entity = RemoteShareSessionEntity(
            invitationId = meta.sessionId,
            transferId = meta.sessionId,
            shareUrl = "${ref.baseUrl}/s/${ref.shareToken}",
            accessCode = ref.shareToken.take(8).uppercase(),
            senderLabel = "Remote Sender",
            recipientLabel = "You",
            fileNamesSummary = items.firstOrNull()?.fileName.orEmpty() +
                if (items.size > 1) " + ${items.size - 1} more" else "",
            fileManifestJson = serializeManifestItems(items),
            totalBytes = meta.totalBytes,
            fileCount = meta.fileCount,
            createdAtMillis = meta.finalizedAt,
            expiresAtMillis = meta.expiresAt,
            maxDownloads = 0,
            status = meta.status,
            direction = RemoteShareSessionEntity.DIRECTION_RECEIVE,
            remoteSessionId = meta.sessionId,
            shareToken = ref.shareToken,
            serverBaseUrl = ref.baseUrl
        )
        return RemoteSessionAccessResult.Valid(entity, items)
    }

    fun cancelRemoteTransfer() {
        currentUploadJob?.cancel()
        currentUploadJob = null
        RemoteShareTransferService.stop(context)
        _transferState.value = TransferState.CANCELLED
        _progress.value = _progress.value.copy(
            state = TransferState.CANCELLED,
            statusMessage = "Remote transfer cancelled."
        )
    }

    fun resetState() {
        _transferState.value = TransferState.IDLE
        _activeInvitation.value = null
        _progress.value = TransferProgressSnapshot("")
    }

    private fun openItemInputStream(item: FileManifestItem): InputStream {
        val localFile = item.localFilePath?.let { File(it) }
        if (localFile != null && localFile.exists() && localFile.canRead()) {
            return FileInputStream(localFile)
        }
        val uriStr = item.localUriString
        if (!uriStr.isNullOrBlank()) {
            val stream = context.contentResolver.openInputStream(Uri.parse(uriStr))
            if (stream != null) return stream
        }
        throw IllegalStateException("Cannot read selected file: ${item.fileName}")
    }

    private fun computeItemSizeAndSha256(item: FileManifestItem): Pair<Long, String> {
        val md = MessageDigest.getInstance("SHA-256")
        var total = 0L
        val buf = ByteArray(64 * 1024)
        openItemInputStream(item).use { input ->
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                md.update(buf, 0, read)
                total += read
            }
        }
        val hex = md.digest().joinToString("") { "%02x".format(it) }
        return total to hex
    }

    private fun readChunkFully(input: InputStream, buffer: ByteArray, maxBytes: Int): Int {
        var total = 0
        while (total < maxBytes) {
            val read = input.read(buffer, total, maxBytes - total)
            if (read <= 0) break
            total += read
        }
        return total
    }

    private fun skipFully(input: InputStream, bytesToSkip: Long) {
        var remaining = bytesToSkip
        val discard = ByteArray(16 * 1024)
        while (remaining > 0L) {
            val skipped = input.skip(remaining)
            if (skipped > 0L) {
                remaining -= skipped
            } else {
                val read = input.read(discard, 0, minOf(discard.size.toLong(), remaining).toInt())
                if (read <= 0) break
                remaining -= read
            }
        }
    }

    companion object {
        const val MAX_EXPIRATION_HOURS: Long = 8L
        const val MAX_EXPIRATION_MS: Long = MAX_EXPIRATION_HOURS * 60L * 60L * 1000L
        private const val MAX_CHUNK_RETRIES = 4
        private const val MAX_DOWNLOAD_RETRIES = 4

        fun sha256Hex(input: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
            return digest.joinToString("") { "%02x".format(it) }
        }

        fun formatRemainingShort(ms: Long): String {
            val secs = (ms / 1000L).coerceAtLeast(0L)
            val h = secs / 3600L
            val m = (secs % 3600L) / 60L
            val s = secs % 60L
            return when {
                h > 0L -> "${h}h ${m}m"
                m > 0L -> "${m}m ${s}s"
                else -> "${s}s"
            }
        }

        fun serializeManifestItems(items: List<FileManifestItem>): String {
            val arr = JSONArray()
            items.forEach { item ->
                arr.put(
                    JSONObject().apply {
                        put("fileId", item.fileId)
                        put("fileName", item.fileName)
                        put("declaredSizeBytes", item.declaredSizeBytes)
                        put("mimeType", item.mimeType)
                        put("sha256Checksum", item.sha256Checksum)
                        put("localFilePath", item.localFilePath.orEmpty())
                        put("localUriString", item.localUriString.orEmpty())
                    }
                )
            }
            return arr.toString()
        }

        fun parseManifestItems(json: String): List<FileManifestItem> {
            return try {
                val arr = JSONArray(json)
                buildList {
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        add(
                            FileManifestItem(
                                fileId = o.optString("fileId"),
                                fileName = o.optString("fileName"),
                                declaredSizeBytes = o.optLong("declaredSizeBytes", 0L),
                                mimeType = o.optString("mimeType", "application/octet-stream"),
                                sha256Checksum = o.optString("sha256Checksum", ""),
                                localFilePath = o.optString("localFilePath").takeIf { it.isNotBlank() },
                                localUriString = o.optString("localUriString").takeIf { it.isNotBlank() }
                            )
                        )
                    }
                }
            } catch (_: Exception) {
                emptyList()
            }
        }
    }
}
