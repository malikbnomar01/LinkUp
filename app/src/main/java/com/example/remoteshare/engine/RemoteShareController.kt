package com.example.remoteshare.engine

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import com.example.remoteshare.model.RemoteCompletedFile
import com.example.remoteshare.model.RemoteErrorReason
import com.example.remoteshare.model.RemoteFormatters
import com.example.remoteshare.model.RemoteGeneratedLink
import com.example.remoteshare.model.RemoteSelectedFile
import com.example.remoteshare.model.RemoteShareException
import com.example.remoteshare.model.RemoteShareFileInfo
import com.example.remoteshare.model.RemoteShareInfo
import com.example.remoteshare.model.RemoteShareStage
import com.example.remoteshare.model.RemoteTransferKind
import com.example.remoteshare.model.RemoteTransferProgress
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Independent bridge passing incoming `linkup://remote-share?token=...` deep links
 * directly into the rebuilt Remote Share screen.
 */
object RemoteShareIncomingLinkBridge {
    private val _pendingLink = MutableStateFlow<String?>(null)
    val pendingLink: StateFlow<String?> = _pendingLink.asStateFlow()

    fun post(rawLink: String) {
        val clean = rawLink.trim()
        if (clean.isNotBlank()) _pendingLink.value = clean
    }

    fun consume(): String? {
        val value = _pendingLink.value
        _pendingLink.value = null
        return value
    }
}

/**
 * Self-contained controller for the rebuilt internet-based Remote Share system.
 * Completely independent from LinkUp Share (`com.example.localshare.*`) and legacy code.
 */
class RemoteShareController(
    private val context: Context,
    private val httpClient: RemoteShareHttpClient = RemoteShareHttpClient(),
    private val internetCheck: (() -> Boolean)? = null
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var activeJob: Job? = null
    private var activeUploadRef: Triple<String, String, String>? = null // baseUrl, sessionId, uploadToken

    private val _stage = MutableStateFlow(RemoteShareStage.HOME)
    val stage: StateFlow<RemoteShareStage> = _stage.asStateFlow()

    private val _selectedFiles = MutableStateFlow<List<RemoteSelectedFile>>(emptyList())
    val selectedFiles: StateFlow<List<RemoteSelectedFile>> = _selectedFiles.asStateFlow()

    private val _linkInput = MutableStateFlow("")
    val linkInput: StateFlow<String> = _linkInput.asStateFlow()

    private val _generatedLink = MutableStateFlow<RemoteGeneratedLink?>(null)
    val generatedLink: StateFlow<RemoteGeneratedLink?> = _generatedLink.asStateFlow()

    private val _incomingInfo = MutableStateFlow<RemoteShareInfo?>(null)
    val incomingInfo: StateFlow<RemoteShareInfo?> = _incomingInfo.asStateFlow()

    private val _progress = MutableStateFlow(RemoteTransferProgress(kind = RemoteTransferKind.UPLOAD))
    val progress: StateFlow<RemoteTransferProgress> = _progress.asStateFlow()

    private val _completedFiles = MutableStateFlow<List<RemoteCompletedFile>>(emptyList())
    val completedFiles: StateFlow<List<RemoteCompletedFile>> = _completedFiles.asStateFlow()

    private val _errorMessage = MutableStateFlow("")
    val errorMessage: StateFlow<String> = _errorMessage.asStateFlow()

    private val _retryKind = MutableStateFlow<RemoteTransferKind?>(null)
    val retryKind: StateFlow<RemoteTransferKind?> = _retryKind.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    fun openSendPicker() {
        _errorMessage.value = ""
        _stage.value = RemoteShareStage.SENDER_SELECT
    }

    fun openReceiveInput(prefillLink: String? = null) {
        _errorMessage.value = ""
        _incomingInfo.value = null
        if (!prefillLink.isNullOrBlank()) {
            _linkInput.value = prefillLink.trim()
        }
        _stage.value = RemoteShareStage.RECEIVER_INPUT
    }

    fun updateLinkInput(value: String) {
        _linkInput.value = value
    }

    fun stageFilesFromPaths(paths: List<Pair<String, String>>) {
        scope.launch {
            val resolved = withContext(Dispatchers.IO) {
                paths.mapNotNull { (path, mime) -> RemoteShareStorage.resolveFromPath(path, mime) }
            }
            if (resolved.isNotEmpty()) {
                _selectedFiles.value = resolved
                _stage.value = RemoteShareStage.SENDER_SELECT
            }
        }
    }

    fun addSelectedUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        scope.launch {
            val added = withContext(Dispatchers.IO) {
                uris.mapNotNull { RemoteShareStorage.resolveFromUri(context, it) }
            }
            if (added.isEmpty()) return@launch
            val existing = _selectedFiles.value.map { it.uri?.toString() ?: it.filePath.orEmpty() }.toSet()
            val unique = added.filter { (it.uri?.toString() ?: it.filePath.orEmpty()) !in existing }
            _selectedFiles.value = _selectedFiles.value + unique
            _stage.value = RemoteShareStage.SENDER_SELECT
        }
    }

    fun removeSelectedFile(id: String) {
        _selectedFiles.value = _selectedFiles.value.filterNot { it.id == id }
    }

    fun hasInternet(): Boolean {
        internetCheck?.let { return it() }
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    fun startUpload() {
        val chosen = _selectedFiles.value
        if (chosen.isEmpty()) {
            _errorMessage.value = "Select at least one file."
            return
        }
        if (httpClient.getConfiguredBaseUrl() == null) {
            _errorMessage.value = "Remote Share server URL is not configured. Set LINKUP_REMOTE_SHARE_BASE_URL in AI Studio Secrets."
            _retryKind.value = null
            _stage.value = RemoteShareStage.ERROR
            return
        }
        if (!hasInternet()) {
            _errorMessage.value = "No internet connection. Connect to Wi-Fi or mobile data."
            _retryKind.value = RemoteTransferKind.UPLOAD
            _stage.value = RemoteShareStage.ERROR
            return
        }

        activeJob?.cancel()
        _errorMessage.value = ""
        _retryKind.value = null
        _progress.value = RemoteTransferProgress(
            kind = RemoteTransferKind.UPLOAD,
            totalFiles = chosen.size,
            totalBytes = chosen.sumOf { it.sizeBytes },
            statusNote = "Preparing…"
        )
        _stage.value = RemoteShareStage.SENDER_UPLOADING

        activeJob = scope.launch {
            try {
                // 1. Stream-compute exact sizes & SHA-256 digests without loading entire files into RAM
                val prepared = withContext(Dispatchers.IO) {
                    chosen.mapIndexed { idx, file ->
                        coroutineContext.ensureActive()
                        _progress.value = _progress.value.copy(
                            currentFileName = file.name,
                            currentFileIndex = idx + 1,
                            statusNote = "Checking ${file.name}…"
                        )
                        val (size, sha) = RemoteShareStorage.computeSizeAndSha256(context, file)
                        file.copy(sizeBytes = size) to RemoteShareFileInfo(
                            fileId = "",
                            clientFileId = file.id,
                            name = RemoteShareStorage.sanitizeName(file.name),
                            sizeBytes = size,
                            mimeType = file.mimeType,
                            sha256 = sha
                        )
                    }
                }
                val sources = prepared.map { it.first }
                val specs = prepared.map { it.second }
                val totalBytes = specs.sumOf { it.sizeBytes }

                // 2. Create secure upload session on backend
                val session = httpClient.createUploadSession(specs).getOrElse { throw it }
                activeUploadRef = Triple(session.baseUrl, session.sessionId, session.uploadToken)

                val serverByClient = session.files.associateBy { it.clientFileId }
                val chunkBuf = ByteArray(session.chunkSizeBytes)
                var totalSent = 0L
                val startMs = System.currentTimeMillis()

                // 3. Stream each file in SHA-256 verified chunks with automatic retry/resume
                for ((idx, src) in sources.withIndex()) {
                    coroutineContext.ensureActive()
                    val serverFile = serverByClient[src.id] ?: session.files.getOrNull(idx)
                        ?: throw RemoteShareException(RemoteErrorReason.SERVER_ERROR, "Missing upload slot for ${src.name}.")

                    var offset = serverFile.receivedBytes
                    if (src.sizeBytes > 0L && offset < src.sizeBytes) {
                        withContext(Dispatchers.IO) {
                            RemoteShareStorage.openStream(context, src).use { input ->
                                if (offset > 0L) skipFully(input, offset)
                                while (offset < src.sizeBytes) {
                                    coroutineContext.ensureActive()
                                    val toRead = minOf(chunkBuf.size.toLong(), src.sizeBytes - offset).toInt()
                                    val readCount = readFully(input, chunkBuf, toRead)
                                    if (readCount <= 0) break

                                    val chunkSha = RemoteShareStorage.sha256Bytes(chunkBuf, readCount)
                                    var attempt = 0
                                    var done = false
                                    var lastErr: Throwable? = null

                                    while (attempt < MAX_RETRIES && !done) {
                                        coroutineContext.ensureActive()
                                        val res = httpClient.uploadChunk(
                                            baseUrl = session.baseUrl,
                                            sessionId = session.sessionId,
                                            fileId = serverFile.fileId,
                                            offset = offset,
                                            data = chunkBuf,
                                            length = readCount,
                                            chunkSha256 = chunkSha,
                                            uploadToken = session.uploadToken
                                        )
                                        if (res.isSuccess) {
                                            done = true
                                        } else {
                                            lastErr = res.exceptionOrNull()
                                            attempt++
                                            if (attempt < MAX_RETRIES) {
                                                delay(400L * attempt)
                                                val remoteBytes = httpClient.getUploadStatus(
                                                    session.baseUrl, session.sessionId, session.uploadToken
                                                ).getOrNull()?.firstOrNull { it.fileId == serverFile.fileId }?.receivedBytes
                                                if (remoteBytes != null && remoteBytes >= offset + readCount) {
                                                    done = true
                                                }
                                            }
                                        }
                                    }
                                    if (!done) {
                                        throw lastErr ?: RemoteShareException(
                                            RemoteErrorReason.NETWORK_INTERRUPTED,
                                            "Upload interrupted while sending ${src.name}."
                                        )
                                    }
                                    offset += readCount
                                    totalSent += readCount
                                    val elapsed = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                                    val speed = (totalSent * 1000L) / elapsed
                                    _progress.value = RemoteTransferProgress(
                                        kind = RemoteTransferKind.UPLOAD,
                                        currentFileName = src.name,
                                        currentFileIndex = idx + 1,
                                        totalFiles = sources.size,
                                        transferredBytes = totalSent,
                                        totalBytes = totalBytes,
                                        bytesPerSecond = speed,
                                        statusNote = "Uploading…"
                                    )
                                }
                            }
                        }
                    }
                }

                // 4. Finalize upload -> backend verifies SHA-256 and returns unpredictable HTTPS share link
                _progress.value = _progress.value.copy(
                    transferredBytes = totalBytes,
                    totalBytes = totalBytes,
                    statusNote = "Finalizing link…"
                )
                val link = httpClient.finalizeSession(
                    baseUrl = session.baseUrl,
                    sessionId = session.sessionId,
                    uploadToken = session.uploadToken
                ).getOrElse { throw it }

                activeUploadRef = null
                _generatedLink.value = link
                _stage.value = RemoteShareStage.SENDER_LINK_READY
            } catch (_: CancellationException) {
                cleanupPendingUpload()
                _stage.value = RemoteShareStage.SENDER_SELECT
            } catch (e: Exception) {
                cleanupPendingUpload()
                _errorMessage.value = e.message ?: "Upload failed."
                _retryKind.value = if ((e as? RemoteShareException)?.reason == RemoteErrorReason.SERVER_NOT_CONFIGURED) {
                    null
                } else {
                    RemoteTransferKind.UPLOAD
                }
                _stage.value = RemoteShareStage.ERROR
            }
        }
    }

    fun deleteGeneratedLink() {
        val link = _generatedLink.value ?: return
        _isBusy.value = true
        scope.launch {
            httpClient.deleteSession(link.baseUrl, link.sessionId, link.uploadToken)
            _isBusy.value = false
            _generatedLink.value = null
            _selectedFiles.value = emptyList()
            _stage.value = RemoteShareStage.HOME
        }
    }

    fun lookupLink(rawInput: String = _linkInput.value) {
        _linkInput.value = rawInput.trim()
        if (!hasInternet()) {
            _errorMessage.value = "No internet connection. Connect to Wi-Fi or mobile data."
            _retryKind.value = null
            _stage.value = RemoteShareStage.ERROR
            return
        }
        val parsed = httpClient.parseShareLink(rawInput)
        if (parsed.isFailure) {
            _errorMessage.value = parsed.exceptionOrNull()?.message ?: "Invalid Remote Share link."
            _retryKind.value = null
            _stage.value = RemoteShareStage.ERROR
            return
        }
        val ref = parsed.getOrThrow()
        _isBusy.value = true
        _errorMessage.value = ""
        activeJob?.cancel()
        activeJob = scope.launch {
            val res = httpClient.lookupShare(ref.baseUrl, ref.shareToken)
            _isBusy.value = false
            if (res.isSuccess) {
                _incomingInfo.value = res.getOrThrow()
                _stage.value = RemoteShareStage.RECEIVER_CONFIRM
            } else {
                _errorMessage.value = res.exceptionOrNull()?.message ?: "Unable to retrieve transfer info."
                _retryKind.value = null
                _stage.value = RemoteShareStage.ERROR
            }
        }
    }

    fun declineIncoming() {
        val info = _incomingInfo.value
        if (info != null) {
            scope.launch {
                httpClient.submitDecision(info.baseUrl, info.shareToken, accept = false)
            }
        }
        resetToHome()
    }

    fun acceptAndDownload(targetDir: File? = null, onSaved: () -> Unit = {}) {
        val info = _incomingInfo.value ?: return
        _errorMessage.value = ""
        _retryKind.value = null
        _progress.value = RemoteTransferProgress(
            kind = RemoteTransferKind.DOWNLOAD,
            totalFiles = info.files.size,
            totalBytes = info.totalBytes,
            statusNote = "Connecting…"
        )
        _stage.value = RemoteShareStage.RECEIVER_DOWNLOADING

        activeJob?.cancel()
        activeJob = scope.launch {
            try {
                httpClient.submitDecision(info.baseUrl, info.shareToken, accept = true)
                    .getOrElse { throw it }

                val receivedDir = withContext(Dispatchers.IO) {
                    (targetDir ?: RemoteShareStorage.resolveReceivedDir(context)).apply { mkdirs() }
                }
                if (!RemoteShareStorage.hasEnoughSpace(receivedDir, info.totalBytes)) {
                    throw RemoteShareException(
                        RemoteErrorReason.INSUFFICIENT_STORAGE,
                        "Not enough storage space for ${RemoteFormatters.formatBytes(info.totalBytes)}."
                    )
                }

                val startMs = System.currentTimeMillis()
                var doneBefore = 0L
                val saved = mutableListOf<RemoteCompletedFile>()

                for ((idx, file) in info.files.withIndex()) {
                    coroutineContext.ensureActive()
                    val partFile = RemoteShareStorage.getPartFile(receivedDir, info.sessionId, file.fileId)
                    var verifiedPart: File? = null
                    var attempt = 0
                    var lastErr: Throwable? = null

                    while (attempt < MAX_RETRIES && verifiedPart == null) {
                        coroutineContext.ensureActive()
                        val dl = httpClient.downloadFileWithResume(
                            baseUrl = info.baseUrl,
                            shareToken = info.shareToken,
                            file = file,
                            partFile = partFile,
                            onBytes = { fileBytes ->
                                val totalDone = (doneBefore + fileBytes).coerceAtMost(info.totalBytes)
                                val elapsed = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                                val speed = (totalDone * 1000L) / elapsed
                                _progress.value = RemoteTransferProgress(
                                    kind = RemoteTransferKind.DOWNLOAD,
                                    currentFileName = file.name,
                                    currentFileIndex = idx + 1,
                                    totalFiles = info.files.size,
                                    transferredBytes = totalDone,
                                    totalBytes = info.totalBytes,
                                    bytesPerSecond = speed,
                                    statusNote = "Downloading…"
                                )
                            }
                        )
                        if (dl.isSuccess) {
                            verifiedPart = dl.getOrThrow()
                        } else {
                            lastErr = dl.exceptionOrNull()
                            val reason = (lastErr as? RemoteShareException)?.reason
                            if (reason == RemoteErrorReason.LINK_EXPIRED ||
                                reason == RemoteErrorReason.LINK_DELETED ||
                                reason == RemoteErrorReason.INVALID_LINK ||
                                reason == RemoteErrorReason.INTEGRITY_FAILED
                            ) {
                                break
                            }
                            attempt++
                            if (attempt < MAX_RETRIES) {
                                _progress.value = _progress.value.copy(statusNote = "Reconnecting…")
                                delay(500L * attempt)
                            }
                        }
                    }

                    val completedPart = verifiedPart ?: throw (
                        lastErr ?: RemoteShareException(
                            RemoteErrorReason.NETWORK_INTERRUPTED,
                            "Failed to download ${file.name}."
                        )
                    )

                    val dest = withContext(Dispatchers.IO) {
                        val target = RemoteShareStorage.createUniqueDestination(receivedDir, file.name)
                        if (!completedPart.renameTo(target)) {
                            completedPart.copyTo(target, overwrite = false)
                            completedPart.delete()
                        }
                        RemoteShareStorage.notifyMediaScanner(context, target)
                        target
                    }
                    doneBefore += dest.length()
                    saved.add(
                        RemoteCompletedFile(
                            name = dest.name,
                            sizeBytes = dest.length(),
                            savedPath = dest.absolutePath
                        )
                    )
                }

                withContext(Dispatchers.IO) {
                    RemoteShareStorage.cleanupPartDirIfEmpty(receivedDir)
                }
                _completedFiles.value = saved
                _stage.value = RemoteShareStage.COMPLETED
                onSaved()
            } catch (_: CancellationException) {
                _stage.value = RemoteShareStage.RECEIVER_INPUT
            } catch (e: Exception) {
                val reason = (e as? RemoteShareException)?.reason
                _errorMessage.value = e.message ?: "Download failed."
                _retryKind.value = if (reason == RemoteErrorReason.NETWORK_INTERRUPTED || reason == RemoteErrorReason.SERVER_ERROR) {
                    RemoteTransferKind.DOWNLOAD
                } else {
                    null
                }
                _stage.value = RemoteShareStage.ERROR
            }
        }
    }

    fun cancelActiveTransfer() {
        val prevStage = _stage.value
        activeJob?.cancel()
        activeJob = null
        httpClient.cancelActiveCall()
        if (prevStage == RemoteShareStage.SENDER_UPLOADING) {
            scope.launch { cleanupPendingUpload() }
            _stage.value = RemoteShareStage.SENDER_SELECT
        } else {
            _stage.value = RemoteShareStage.HOME
        }
    }

    fun retry() {
        when (_retryKind.value) {
            RemoteTransferKind.UPLOAD -> startUpload()
            RemoteTransferKind.DOWNLOAD -> acceptAndDownload()
            null -> resetToHome()
        }
    }

    fun navigateBack(): Boolean {
        return when (_stage.value) {
            RemoteShareStage.HOME -> false
            RemoteShareStage.SENDER_SELECT -> {
                _stage.value = RemoteShareStage.HOME
                true
            }
            RemoteShareStage.SENDER_UPLOADING -> {
                cancelActiveTransfer()
                true
            }
            RemoteShareStage.SENDER_LINK_READY -> {
                resetToHome()
                true
            }
            RemoteShareStage.RECEIVER_INPUT -> {
                _stage.value = RemoteShareStage.HOME
                true
            }
            RemoteShareStage.RECEIVER_CONFIRM -> {
                declineIncoming()
                true
            }
            RemoteShareStage.RECEIVER_DOWNLOADING -> {
                cancelActiveTransfer()
                true
            }
            RemoteShareStage.COMPLETED, RemoteShareStage.ERROR -> {
                resetToHome()
                true
            }
        }
    }

    fun resetToHome() {
        activeJob?.cancel()
        activeJob = null
        httpClient.cancelActiveCall()
        _incomingInfo.value = null
        _completedFiles.value = emptyList()
        _errorMessage.value = ""
        _retryKind.value = null
        _isBusy.value = false
        _stage.value = RemoteShareStage.HOME
    }

    private suspend fun cleanupPendingUpload() {
        val ref = activeUploadRef ?: return
        activeUploadRef = null
        runCatching { httpClient.deleteSession(ref.first, ref.second, ref.third) }
    }

    fun dispose() {
        activeJob?.cancel()
        httpClient.cancelActiveCall()
        scope.cancel()
    }

    private fun readFully(input: java.io.InputStream, buffer: ByteArray, targetLen: Int): Int {
        var total = 0
        while (total < targetLen) {
            val read = input.read(buffer, total, targetLen - total)
            if (read <= 0) break
            total += read
        }
        return total
    }

    private fun skipFully(input: java.io.InputStream, count: Long) {
        var left = count
        val sink = ByteArray(16 * 1024)
        while (left > 0L) {
            val s = input.skip(left)
            if (s > 0L) left -= s
            else {
                val r = input.read(sink, 0, minOf(left, sink.size.toLong()).toInt())
                if (r <= 0) break
                left -= r
            }
        }
    }

    companion object {
        private const val MAX_RETRIES = 3
    }
}
