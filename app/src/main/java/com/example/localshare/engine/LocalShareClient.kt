package com.example.localshare.engine

import android.content.Context
import com.example.localshare.model.LocalCompletedFile
import com.example.localshare.model.LocalFileProgress
import com.example.localshare.model.LocalManifestFile
import com.example.localshare.model.LocalNearbyDevice
import com.example.localshare.model.LocalQrPayload
import com.example.localshare.model.LocalShareFormatters
import com.example.localshare.model.LocalShareManifest
import com.example.localshare.model.LocalTransferProgress
import com.example.localshare.model.LocalTransferRole
import com.example.localshare.model.LocalTransferStatus
import com.example.sharecore.ConflictResolution
import com.example.sharecore.FolderTransferProgress
import com.example.sharecore.ShareFormatters
import com.example.sharecore.TransferItemStatus
import com.example.sharecore.TransferPathUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownServiceException
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import javax.net.ssl.SSLException

/**
 * Pure local streaming HTTPS (TLS 1.2/1.3) client running on the RECEIVER.
 * - Strictly restricted to private LAN / Hotspot / link-local IPv4 addresses (never internet).
 * - Pins the exact peer TLS certificate SHA-256 fingerprint from the QR code or NSD TXT record.
 * - Recreates full nested folder hierarchies and empty folders inside Linkup/received.
 * - Enforces ConflictResolution (KEEP_BOTH / OVERWRITE) so existing data is never silently overwritten.
 * - Supports pause/resume, exact HTTP Range resume on `.part` files, skipping already-completed
 *   files, retrying individual failed files, and streaming SHA-256 verification before finalizing.
 */
class LocalShareClient(
    private val context: Context,
    private val allowLoopback: Boolean = false
) {
    private val activeCall = AtomicReference<Call?>(null)
    private val pausedFlag = AtomicBoolean(false)
    private val jsonType = "application/json; charset=utf-8".toMediaType()
    private val clientCache = HashMap<String, OkHttpClient>()

    fun cancelActiveCall() {
        pausedFlag.set(false)
        activeCall.getAndSet(null)?.cancel()
    }

    fun setPaused(paused: Boolean) {
        pausedFlag.set(paused)
    }

    fun isPaused(): Boolean = pausedFlag.get()

    private fun getPinnedClient(host: String, fingerprint: String): OkHttpClient {
        val key = "$host|${fingerprint.lowercase()}"
        synchronized(clientCache) {
            return clientCache.getOrPut(key) {
                LocalShareTls.createPinnedClient(
                    expectedHost = host,
                    expectedFingerprintSha256 = fingerprint
                )
            }
        }
    }

    private fun baseUrl(payload: LocalQrPayload): String =
        "https://${payload.ipAddress}:${payload.port}"

    suspend fun sendOfferToNearbyReceiver(
        receiver: LocalNearbyDevice,
        offerPayload: LocalQrPayload
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (!LocalShareNetwork.isLocalPrivateIpv4(receiver.ipAddress) ||
            (receiver.ipAddress.startsWith("127.") && !allowLoopback)
        ) {
            return@withContext Result.failure(IOException("Only local Wi-Fi or hotspot addresses are allowed."))
        }
        if (!LocalShareTls.isValidFingerprint(receiver.certFingerprint)) {
            return@withContext Result.failure(IOException("Device certificate could not be verified."))
        }
        val body = JSONObject().apply {
            put("ip", offerPayload.ipAddress)
            put("port", offerPayload.port)
            put("tok", offerPayload.sessionToken)
            put("proto", "https")
            put("fp", offerPayload.certFingerprint)
            put("senderName", offerPayload.senderName)
            put("fileCount", offerPayload.fileCount)
            put("totalBytes", offerPayload.totalBytes)
        }
        val request = Request.Builder()
            .url("https://${receiver.ipAddress}:${receiver.port}/v1/offer")
            .post(body.toString().toRequestBody(jsonType))
            .build()
        try {
            val http = getPinnedClient(receiver.ipAddress, receiver.certFingerprint)
            val call = http.newCall(request)
            activeCall.set(call)
            call.execute().use { res ->
                if (!res.isSuccessful) {
                    Result.failure(IOException("Could not reach ${receiver.deviceName} (HTTP ${res.code})."))
                } else {
                    Result.success(Unit)
                }
            }
        } catch (e: Exception) {
            Result.failure(IOException(formatNetworkError(receiver.ipAddress, e)))
        } finally {
            activeCall.set(null)
        }
    }

    suspend fun fetchManifest(payload: LocalQrPayload): Result<LocalShareManifest> = withContext(Dispatchers.IO) {
        validatePayload(payload)?.let { return@withContext Result.failure(it) }
        val request = Request.Builder()
            .url("${baseUrl(payload)}/v1/manifest")
            .header("X-LinkUp-Token", payload.sessionToken)
            .get()
            .build()
        try {
            val http = getPinnedClient(payload.ipAddress, payload.certFingerprint)
            val call = http.newCall(request)
            activeCall.set(call)
            call.execute().use { res ->
                val raw = res.body?.string().orEmpty()
                if (!res.isSuccessful) {
                    return@withContext Result.failure(
                        IOException(
                            if (res.code == 403) "Invalid pairing token. Please rescan the QR code."
                            else "Unable to connect (HTTP ${res.code})."
                        )
                    )
                }
                val json = JSONObject(raw)
                val emptyArr = json.optJSONArray("emptyFolders")
                val emptyFolders = buildList {
                    if (emptyArr != null) {
                        for (i in 0 until emptyArr.length()) {
                            val clean = LocalShareStorage.sanitizeFolderRelativePath(emptyArr.optString(i))
                            if (clean.isNotEmpty()) add(clean)
                        }
                    }
                }
                val filesArr = json.optJSONArray("files")
                val files = buildList {
                    if (filesArr != null) {
                        for (i in 0 until filesArr.length()) {
                            val obj = filesArr.optJSONObject(i) ?: continue
                            val safeName = LocalShareStorage.sanitizeFileName(obj.optString("name", "file"))
                            val relPath = LocalShareStorage.sanitizeRelativePath(
                                obj.optString("relativePath", safeName),
                                safeName
                            )
                            add(
                                LocalManifestFile(
                                    id = obj.getString("id"),
                                    name = TransferPathUtils.leafName(relPath).ifBlank { safeName },
                                    sizeBytes = obj.optLong("sizeBytes", 0L).coerceAtLeast(0L),
                                    mimeType = obj.optString("mimeType", "application/octet-stream"),
                                    sha256 = obj.optString("sha256", ""),
                                    relativePath = relPath
                                )
                            )
                        }
                    }
                }
                val totalBytes = json.optLong("totalBytes", files.sumOf { it.sizeBytes }).coerceAtLeast(0L)
                Result.success(
                    LocalShareManifest(
                        transferId = json.optString("transferId", ""),
                        senderName = json.optString("senderName", payload.senderName),
                        files = files,
                        totalBytes = totalBytes,
                        emptyFolders = emptyFolders
                    )
                )
            }
        } catch (e: Exception) {
            Result.failure(IOException(formatNetworkError(payload.ipAddress, e)))
        } finally {
            activeCall.set(null)
        }
    }

    suspend fun sendDecision(payload: LocalQrPayload, accept: Boolean): Result<Unit> = withContext(Dispatchers.IO) {
        validatePayload(payload)?.let { return@withContext Result.failure(it) }
        val endpoint = if (accept) "accept" else "decline"
        val request = Request.Builder()
            .url("${baseUrl(payload)}/v1/$endpoint")
            .header("X-LinkUp-Token", payload.sessionToken)
            .post("{}".toRequestBody(jsonType))
            .build()
        try {
            val http = getPinnedClient(payload.ipAddress, payload.certFingerprint)
            val call = http.newCall(request)
            activeCall.set(call)
            call.execute().use { res ->
                if (!res.isSuccessful) {
                    Result.failure(IOException("Transfer request rejected (HTTP ${res.code})."))
                } else {
                    Result.success(Unit)
                }
            }
        } catch (e: Exception) {
            Result.failure(IOException(formatNetworkError(payload.ipAddress, e)))
        } finally {
            activeCall.set(null)
        }
    }

    suspend fun sendPauseState(payload: LocalQrPayload, paused: Boolean) = withContext(Dispatchers.IO) {
        pausedFlag.set(paused)
        runCatching {
            val endpoint = if (paused) "pause" else "resume"
            val http = getPinnedClient(payload.ipAddress, payload.certFingerprint)
            val request = Request.Builder()
                .url("${baseUrl(payload)}/v1/$endpoint")
                .header("X-LinkUp-Token", payload.sessionToken)
                .post("{}".toRequestBody(jsonType))
                .build()
            http.newCall(request).execute().close()
        }
    }

    suspend fun notifyFileDone(payload: LocalQrPayload, fileId: String) = withContext(Dispatchers.IO) {
        runCatching {
            val http = getPinnedClient(payload.ipAddress, payload.certFingerprint)
            val body = JSONObject().put("fileId", fileId).toString()
            val request = Request.Builder()
                .url("${baseUrl(payload)}/v1/file-done")
                .header("X-LinkUp-Token", payload.sessionToken)
                .post(body.toRequestBody(jsonType))
                .build()
            http.newCall(request).execute().close()
        }
    }

    suspend fun fetchExpectedChecksum(payload: LocalQrPayload, fileId: String): String = withContext(Dispatchers.IO) {
        try {
            val http = getPinnedClient(payload.ipAddress, payload.certFingerprint)
            val request = Request.Builder()
                .url("${baseUrl(payload)}/v1/checksum/$fileId")
                .header("X-LinkUp-Token", payload.sessionToken)
                .get()
                .build()
            http.newCall(request).execute().use { res ->
                if (!res.isSuccessful) return@withContext ""
                val text = res.body?.string().orEmpty()
                if (text.isBlank()) "" else JSONObject(text).optString("sha256", "")
            }
        } catch (_: Exception) {
            ""
        }
    }

    suspend fun notifyComplete(payload: LocalQrPayload) = withContext(Dispatchers.IO) {
        runCatching {
            val http = getPinnedClient(payload.ipAddress, payload.certFingerprint)
            val request = Request.Builder()
                .url("${baseUrl(payload)}/v1/complete")
                .header("X-LinkUp-Token", payload.sessionToken)
                .post("{}".toRequestBody(jsonType))
                .build()
            http.newCall(request).execute().close()
        }
    }

    suspend fun downloadAll(
        payload: LocalQrPayload,
        manifest: LocalShareManifest,
        targetDir: File? = null,
        conflictResolution: ConflictResolution = ConflictResolution.KEEP_BOTH,
        alreadyCompletedIds: MutableSet<String> = mutableSetOf(),
        onlyRetryFileIds: Set<String>? = null,
        topLevelFolderRemap: MutableMap<String, String> = mutableMapOf(),
        onFileVerified: (LocalManifestFile, LocalCompletedFile) -> Unit = { _, _ -> },
        onProgress: (LocalTransferProgress) -> Unit
    ): Result<List<LocalCompletedFile>> = withContext(Dispatchers.IO) {
        validatePayload(payload)?.let { return@withContext Result.failure(it) }
        if (conflictResolution == ConflictResolution.CANCEL) {
            return@withContext Result.failure(IOException("Transfer cancelled."))
        }
        val receivedDir = (targetDir ?: LocalShareStorage.resolveReceivedDir(context)).apply { mkdirs() }
        val remainingNeeded = manifest.files
            .filter { it.id !in alreadyCompletedIds }
            .sumOf { it.sizeBytes }
        if (!LocalShareStorage.hasEnoughSpace(receivedDir, remainingNeeded)) {
            return@withContext Result.failure(
                IOException("Not enough storage space for ${LocalShareFormatters.formatBytes(remainingNeeded)}.")
            )
        }

        // Recreate empty folders first so even empty directories are guaranteed preserved
        LocalShareStorage.recreateEmptyFolders(
            receivedDir = receivedDir,
            emptyFolders = manifest.emptyFolders,
            resolution = conflictResolution,
            topLevelFolderRemap = topLevelFolderRemap
        )

        val startTime = System.currentTimeMillis()
        val fileStates = manifest.files.map { f ->
            val done = f.id in alreadyCompletedIds
            LocalFileProgress(
                fileId = f.id,
                name = f.name,
                sizeBytes = f.sizeBytes,
                transferredBytes = if (done) f.sizeBytes else 0L,
                verified = done,
                relativePath = f.effectiveRelativePath,
                status = if (done) TransferItemStatus.COMPLETED else TransferItemStatus.PENDING
            )
        }.toMutableList()

        val completedFiles = mutableListOf<LocalCompletedFile>()
        val failedIds = mutableListOf<String>()

        fun emitSnapshot(
            status: LocalTransferStatus,
            currentName: String,
            currentIdx: Int,
            message: String = ""
        ) {
            val totalDone = fileStates.sumOf { it.transferredBytes }.coerceAtMost(manifest.totalBytes)
            val elapsed = (System.currentTimeMillis() - startTime).coerceAtLeast(1L)
            val speed = if (status == LocalTransferStatus.TRANSFERRING) (totalDone * 1000L) / elapsed else 0L
            val remaining = (manifest.totalBytes - totalDone).coerceAtLeast(0L)
            val eta = if (status == LocalTransferStatus.TRANSFERRING) {
                ShareFormatters.formatEtaSeconds(remaining, speed)
            } else {
                null
            }
            val completedCount = fileStates.count { it.status == TransferItemStatus.COMPLETED || it.verified }
            val failedCount = fileStates.count { it.status == TransferItemStatus.FAILED }
            val pendingCount = (fileStates.size - completedCount - failedCount).coerceAtLeast(0)
            onProgress(
                LocalTransferProgress(
                    role = LocalTransferRole.RECEIVER,
                    status = status,
                    currentFileName = currentName,
                    currentFileIndex = currentIdx,
                    totalFiles = manifest.files.size,
                    transferredBytes = totalDone,
                    totalBytes = manifest.totalBytes,
                    bytesPerSecond = speed,
                    etaSeconds = eta,
                    completedCount = completedCount,
                    pendingCount = pendingCount,
                    failedCount = failedCount,
                    files = fileStates.toList(),
                    folderProgress = buildFolderProgress(fileStates),
                    message = message
                )
            )
        }

        try {
            for ((index, meta) in manifest.files.withIndex()) {
                currentCoroutineContext().ensureActive()

                if (meta.id in alreadyCompletedIds) {
                    continue
                }
                if (onlyRetryFileIds != null && meta.id !in onlyRetryFileIds) {
                    continue
                }

                // Wait while paused without tearing down or discarding partial progress
                while (pausedFlag.get()) {
                    currentCoroutineContext().ensureActive()
                    fileStates[index] = fileStates[index].copy(status = TransferItemStatus.PAUSED)
                    emitSnapshot(LocalTransferStatus.PAUSED, meta.name, index + 1, "Transfer paused")
                    delay(120L)
                }

                val partFile = LocalShareStorage.getPartialFile(receivedDir, manifest.transferId, meta.id)
                fileStates[index] = fileStates[index].copy(status = TransferItemStatus.TRANSFERRING)

                var dlResult: Result<File>? = null
                var attempt = 0
                while (attempt < MAX_FILE_RETRIES) {
                    currentCoroutineContext().ensureActive()
                    dlResult = downloadSingleFileWithResume(
                        payload = payload,
                        meta = meta,
                        partFile = partFile,
                        onFileBytes = { bytesForFile ->
                            fileStates[index] = fileStates[index].copy(
                                transferredBytes = bytesForFile.coerceAtMost(meta.sizeBytes),
                                status = if (pausedFlag.get()) TransferItemStatus.PAUSED else TransferItemStatus.TRANSFERRING
                            )
                            emitSnapshot(
                                status = if (pausedFlag.get()) LocalTransferStatus.PAUSED else LocalTransferStatus.TRANSFERRING,
                                currentName = meta.name,
                                currentIdx = index + 1
                            )
                        }
                    )
                    if (dlResult.isSuccess) break
                    val errMsg = dlResult.exceptionOrNull()?.message.orEmpty()
                    // Do not blindly retry checksum tampering or forbidden rejections
                    if (errMsg.contains("integrity", ignoreCase = true) ||
                        errMsg.contains("not accepted", ignoreCase = true)
                    ) {
                        break
                    }
                    attempt++
                    if (attempt < MAX_FILE_RETRIES) {
                        emitSnapshot(
                            LocalTransferStatus.CONNECTING,
                            meta.name,
                            index + 1,
                            "Reconnecting to resume ${meta.name} (attempt ${attempt + 1}/$MAX_FILE_RETRIES)…"
                        )
                        val backoffMs = (450L * (1 shl (attempt - 1).coerceAtMost(4))).coerceAtMost(5_000L)
                        delay(backoffMs)
                    }
                }

                if (dlResult == null || dlResult.isFailure) {
                    val errMsg = dlResult?.exceptionOrNull()?.message ?: "Failed to receive ${meta.name}."
                    fileStates[index] = fileStates[index].copy(
                        status = TransferItemStatus.FAILED,
                        errorMessage = errMsg
                    )
                    failedIds.add(meta.id)
                    emitSnapshot(LocalTransferStatus.TRANSFERRING, meta.name, index + 1, errMsg)
                    continue
                }

                // Finalize verified file into its exact relative folder inside Linkup/received
                fileStates[index] = fileStates[index].copy(status = TransferItemStatus.VERIFYING)
                val destFile = LocalShareStorage.resolveDestinationForRelativePath(
                    receivedDir = receivedDir,
                    relativePath = meta.effectiveRelativePath,
                    resolution = conflictResolution,
                    topLevelFolderRemap = topLevelFolderRemap
                )
                if (conflictResolution == ConflictResolution.OVERWRITE && destFile.exists()) {
                    destFile.delete()
                }
                if (!partFile.renameTo(destFile)) {
                    partFile.copyTo(destFile, overwrite = conflictResolution == ConflictResolution.OVERWRITE)
                    partFile.delete()
                }
                LocalShareStorage.notifyMediaScanner(context, destFile)

                val doneRecord = LocalCompletedFile(
                    name = destFile.name,
                    sizeBytes = destFile.length(),
                    savedPath = destFile.absolutePath,
                    sha256Verified = true,
                    relativePath = meta.effectiveRelativePath
                )
                alreadyCompletedIds.add(meta.id)
                completedFiles.add(doneRecord)
                fileStates[index] = fileStates[index].copy(
                    transferredBytes = destFile.length(),
                    verified = true,
                    status = TransferItemStatus.COMPLETED,
                    errorMessage = ""
                )
                onFileVerified(meta, doneRecord)
                notifyFileDone(payload, meta.id)
                emitSnapshot(LocalTransferStatus.TRANSFERRING, meta.name, index + 1)
            }

            if (failedIds.isNotEmpty()) {
                val firstErr = fileStates.firstOrNull { it.status == TransferItemStatus.FAILED }?.errorMessage
                    ?: "${failedIds.size} file(s) failed."
                emitSnapshot(LocalTransferStatus.FAILED, "", manifest.files.size, firstErr)
                return@withContext Result.failure(IOException(firstErr))
            }

            LocalShareStorage.cleanupPartialDirIfEmpty(receivedDir)
            notifyComplete(payload)
            emitSnapshot(LocalTransferStatus.COMPLETED, "", manifest.files.size)
            Result.success(completedFiles)
        } catch (e: kotlinx.coroutines.CancellationException) {
            cancelActiveCall()
            throw e
        } catch (e: Exception) {
            Result.failure(IOException(formatNetworkError(payload.ipAddress, e)))
        }
    }

    private suspend fun downloadSingleFileWithResume(
        payload: LocalQrPayload,
        meta: LocalManifestFile,
        partFile: File,
        onFileBytes: (Long) -> Unit
    ): Result<File> {
        partFile.parentFile?.mkdirs()

        if (partFile.exists() && partFile.length() > meta.sizeBytes) {
            partFile.delete()
        }

        if (meta.sizeBytes == 0L) {
            if (!partFile.exists()) partFile.createNewFile()
            if (meta.sha256.isNotBlank()) {
                val actual = LocalShareStorage.computeFileSha256(partFile)
                if (!actual.equals(meta.sha256, ignoreCase = true)) {
                    partFile.delete()
                    return Result.failure(IOException("File integrity check failed for ${meta.name}."))
                }
            }
            onFileBytes(0L)
            return Result.success(partFile)
        }

        if (partFile.exists() && partFile.length() == meta.sizeBytes) {
            val expectedSha = meta.sha256.ifBlank { fetchExpectedChecksum(payload, meta.id) }
            val actual = LocalShareStorage.computeFileSha256(partFile)
            if (expectedSha.isBlank() || actual.equals(expectedSha, ignoreCase = true)) {
                onFileBytes(meta.sizeBytes)
                return Result.success(partFile)
            } else {
                partFile.delete()
            }
        }

        val resumeOffset = if (partFile.exists() && partFile.length() < meta.sizeBytes) partFile.length() else 0L
        val reqBuilder = Request.Builder()
            .url("${baseUrl(payload)}/v1/file/${meta.id}")
            .header("X-LinkUp-Token", payload.sessionToken)
            .get()
        if (resumeOffset > 0L) {
            reqBuilder.header("Range", "bytes=$resumeOffset-")
        }

        val http = getPinnedClient(payload.ipAddress, payload.certFingerprint)
        val call = http.newCall(reqBuilder.build())
        activeCall.set(call)
        return try {
            call.execute().use { res ->
                if (!res.isSuccessful) {
                    return Result.failure(
                        IOException(
                            if (res.code == 403) "Transfer was not accepted."
                            else "Transfer failed (HTTP ${res.code})."
                        )
                    )
                }
                val isPartial = res.code == 206 && resumeOffset > 0L
                val startOffset = if (isPartial) resumeOffset else 0L
                val md = MessageDigest.getInstance("SHA-256")
                if (startOffset > 0L) {
                    LocalShareStorage.feedPrefixToDigest(partFile, startOffset, md)
                }

                val body = res.body ?: return Result.failure(IOException("Empty file stream."))
                var written = startOffset
                val buffer = ByteArray(LocalShareStorage.STREAM_BUFFER_SIZE)
                var lastEmitAt = 0L

                body.byteStream().use { input ->
                    BufferedOutputStream(FileOutputStream(partFile, isPartial), LocalShareStorage.STREAM_BUFFER_SIZE).use { out ->
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            while (pausedFlag.get()) {
                                currentCoroutineContext().ensureActive()
                                out.flush()
                                delay(80L)
                            }
                            val read = input.read(buffer)
                            if (read <= 0) break
                            out.write(buffer, 0, read)
                            md.update(buffer, 0, read)
                            written += read
                            val now = System.currentTimeMillis()
                            if (now - lastEmitAt >= 120L || written == meta.sizeBytes) {
                                lastEmitAt = now
                                onFileBytes(written)
                            }
                        }
                        out.flush()
                    }
                }

                if (partFile.length() != meta.sizeBytes) {
                    return Result.failure(
                        IOException("Connection interrupted (${LocalShareFormatters.formatBytes(partFile.length())} of ${LocalShareFormatters.formatBytes(meta.sizeBytes)} received). Tap Retry to resume.")
                    )
                }

                var expectedSha = meta.sha256.ifBlank { res.header("X-Content-SHA256").orEmpty() }
                if (expectedSha.isBlank()) {
                    expectedSha = fetchExpectedChecksum(payload, meta.id)
                }
                if (expectedSha.isNotBlank()) {
                    val computedSha = LocalShareStorage.toHex(md.digest())
                    if (!computedSha.equals(expectedSha, ignoreCase = true)) {
                        partFile.delete()
                        return Result.failure(
                            IOException("File integrity check failed for ${meta.name}. Corrupted data was discarded.")
                        )
                    }
                }
                onFileBytes(meta.sizeBytes)
                Result.success(partFile)
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(IOException(formatNetworkError(payload.ipAddress, e)))
        } finally {
            activeCall.set(null)
        }
    }

    private fun buildFolderProgress(items: List<LocalFileProgress>): List<FolderTransferProgress> {
        val grouped = LinkedHashMap<String, MutableList<LocalFileProgress>>()
        items.forEach { fp ->
            val top = TransferPathUtils.topLevelFolderName(fp.effectiveRelativePath) ?: return@forEach
            grouped.getOrPut(top) { mutableListOf() }.add(fp)
        }
        return grouped.map { (name, list) ->
            FolderTransferProgress(
                folderName = name,
                completedFiles = list.count { it.status == TransferItemStatus.COMPLETED || it.verified },
                totalFiles = list.size,
                transferredBytes = list.sumOf { it.transferredBytes },
                totalBytes = list.sumOf { it.sizeBytes }
            )
        }
    }

    private fun validatePayload(payload: LocalQrPayload): IOException? {
        if (payload.protocol.lowercase() != "https") {
            return IOException("Insecure protocol rejected. Update LinkUp on both devices.")
        }
        if (payload.port !in 1..65535) return IOException("Invalid port.")
        if (payload.sessionToken.isBlank()) return IOException("Missing session token.")
        if (!LocalShareTls.isValidFingerprint(payload.certFingerprint)) {
            return IOException("Missing or invalid device security fingerprint.")
        }
        if (!LocalShareNetwork.isLocalPrivateIpv4(payload.ipAddress)) {
            return IOException("Only local Wi-Fi or hotspot addresses are allowed.")
        }
        if (payload.ipAddress.startsWith("127.") && !allowLoopback) {
            return IOException("Invalid device address.")
        }
        return null
    }

    private fun formatNetworkError(ip: String, e: Exception): String = when (e) {
        is UnknownServiceException ->
            "Network policy blocked the connection. Make sure both devices are on the latest version of LinkUp."
        is SSLException ->
            "Secure verification failed with $ip. Rescan the current QR code and retry."
        is ConnectException ->
            "Could not reach $ip. Ensure both devices are on the same Wi-Fi network or hotspot and AP isolation is off."
        is SocketTimeoutException ->
            "Connection to $ip timed out. Check Wi-Fi signal or router client isolation."
        else -> e.message ?: "Unable to connect to $ip."
    }

    companion object {
        private const val MAX_FILE_RETRIES = 5
    }
}
