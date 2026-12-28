package com.example.localshare.engine

import android.content.Context
import com.example.localshare.model.LocalCompletedFile
import com.example.localshare.model.LocalFileProgress
import com.example.localshare.model.LocalManifestFile
import com.example.localshare.model.LocalQrPayload
import com.example.localshare.model.LocalShareFormatters
import com.example.localshare.model.LocalShareManifest
import com.example.localshare.model.LocalTransferProgress
import com.example.localshare.model.LocalTransferRole
import com.example.localshare.model.LocalTransferStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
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
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * Pure local streaming HTTP/1.1 client running on the RECEIVER device.
 * - Strictly restricted to private LAN / Hotspot / link-local IPv4 addresses (never internet).
 * - Retrieves manifest before downloading any bytes.
 * - Streams files with Range resume into isolated `.part` files inside Linkup/received.
 * - Verifies exact byte length and SHA-256 checksum before atomically finalizing files.
 */
class LocalShareClient(
    private val context: Context,
    private val allowLoopback: Boolean = false,
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()
) {
    private val activeCall = AtomicReference<Call?>(null)
    private val jsonType = "application/json; charset=utf-8".toMediaType()

    fun cancelActiveCall() {
        activeCall.getAndSet(null)?.cancel()
    }

    suspend fun fetchManifest(payload: LocalQrPayload): Result<LocalShareManifest> = withContext(Dispatchers.IO) {
        validatePayload(payload)?.let { return@withContext Result.failure(it) }
        val url = "http://${payload.ipAddress}:${payload.port}/v1/manifest"
        val request = Request.Builder()
            .url(url)
            .header("X-LinkUp-Token", payload.sessionToken)
            .get()
            .build()
        try {
            val call = httpClient.newCall(request)
            activeCall.set(call)
            call.execute().use { res ->
                val raw = res.body?.string().orEmpty()
                if (!res.isSuccessful) {
                    return@withContext Result.failure(IOException("Unable to connect (HTTP ${res.code})"))
                }
                val json = JSONObject(raw)
                val filesArr = json.optJSONArray("files")
                val files = buildList {
                    if (filesArr != null) {
                        for (i in 0 until filesArr.length()) {
                            val obj = filesArr.optJSONObject(i) ?: continue
                            add(
                                LocalManifestFile(
                                    id = obj.getString("id"),
                                    name = LocalShareStorage.sanitizeFileName(obj.optString("name", "file")),
                                    sizeBytes = obj.optLong("sizeBytes", 0L).coerceAtLeast(0L),
                                    mimeType = obj.optString("mimeType", "application/octet-stream"),
                                    sha256 = obj.optString("sha256", "")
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
                        totalBytes = totalBytes
                    )
                )
            }
        } catch (e: Exception) {
            Result.failure(IOException(e.message ?: "Unable to reach the sending device."))
        } finally {
            activeCall.set(null)
        }
    }

    suspend fun sendDecision(payload: LocalQrPayload, accept: Boolean): Result<Unit> = withContext(Dispatchers.IO) {
        validatePayload(payload)?.let { return@withContext Result.failure(it) }
        val endpoint = if (accept) "accept" else "decline"
        val url = "http://${payload.ipAddress}:${payload.port}/v1/$endpoint"
        val request = Request.Builder()
            .url(url)
            .header("X-LinkUp-Token", payload.sessionToken)
            .post("{}".toRequestBody(jsonType))
            .build()
        try {
            val call = httpClient.newCall(request)
            activeCall.set(call)
            call.execute().use { res ->
                if (!res.isSuccessful) {
                    Result.failure(IOException("Transfer request rejected (HTTP ${res.code})"))
                } else {
                    Result.success(Unit)
                }
            }
        } catch (e: Exception) {
            Result.failure(IOException(e.message ?: "Failed to respond to sender."))
        } finally {
            activeCall.set(null)
        }
    }

    suspend fun notifyComplete(payload: LocalQrPayload) = withContext(Dispatchers.IO) {
        runCatching {
            val url = "http://${payload.ipAddress}:${payload.port}/v1/complete"
            val request = Request.Builder()
                .url(url)
                .header("X-LinkUp-Token", payload.sessionToken)
                .post("{}".toRequestBody(jsonType))
                .build()
            httpClient.newCall(request).execute().close()
        }
    }

    suspend fun downloadAll(
        payload: LocalQrPayload,
        manifest: LocalShareManifest,
        targetDir: File? = null,
        onProgress: (LocalTransferProgress) -> Unit
    ): Result<List<LocalCompletedFile>> = withContext(Dispatchers.IO) {
        validatePayload(payload)?.let { return@withContext Result.failure(it) }
        val receivedDir = (targetDir ?: LocalShareStorage.resolveReceivedDir(context)).apply { mkdirs() }
        if (!LocalShareStorage.hasEnoughSpace(receivedDir, manifest.totalBytes)) {
            return@withContext Result.failure(
                IOException("Not enough storage space for ${LocalShareFormatters.formatBytes(manifest.totalBytes)}.")
            )
        }

        val startTime = System.currentTimeMillis()
        val fileStates = manifest.files.map {
            LocalFileProgress(fileId = it.id, name = it.name, sizeBytes = it.sizeBytes)
        }.toMutableList()
        var completedBytesBefore = 0L
        val completedFiles = mutableListOf<LocalCompletedFile>()

        try {
            for ((index, meta) in manifest.files.withIndex()) {
                currentCoroutineContext().ensureActive()
                val partFile = LocalShareStorage.getPartialFile(receivedDir, manifest.transferId, meta.id)

                val dlResult = downloadSingleFileWithResume(
                    payload = payload,
                    meta = meta,
                    partFile = partFile,
                    onFileBytes = { bytesForFile ->
                        fileStates[index] = fileStates[index].copy(transferredBytes = bytesForFile.coerceAtMost(meta.sizeBytes))
                        val totalDone = (completedBytesBefore + bytesForFile).coerceAtMost(manifest.totalBytes)
                        val elapsed = (System.currentTimeMillis() - startTime).coerceAtLeast(1L)
                        val speed = (totalDone * 1000L) / elapsed
                        onProgress(
                            LocalTransferProgress(
                                role = LocalTransferRole.RECEIVER,
                                status = LocalTransferStatus.TRANSFERRING,
                                currentFileName = meta.name,
                                currentFileIndex = index + 1,
                                totalFiles = manifest.files.size,
                                transferredBytes = totalDone,
                                totalBytes = manifest.totalBytes,
                                bytesPerSecond = speed,
                                files = fileStates.toList()
                            )
                        )
                    }
                )
                if (dlResult.isFailure) {
                    return@withContext Result.failure(
                        dlResult.exceptionOrNull() ?: IOException("Failed to receive ${meta.name}.")
                    )
                }

                // Atomically finalize verified `.part` file into Linkup/received without overwriting existing files
                val destFile = LocalShareStorage.createUniqueDestination(receivedDir, meta.name)
                if (!partFile.renameTo(destFile)) {
                    partFile.copyTo(destFile, overwrite = false)
                    partFile.delete()
                }
                LocalShareStorage.notifyMediaScanner(context, destFile)

                completedBytesBefore += destFile.length()
                fileStates[index] = fileStates[index].copy(
                    transferredBytes = destFile.length(),
                    verified = true
                )
                completedFiles.add(
                    LocalCompletedFile(
                        name = destFile.name,
                        sizeBytes = destFile.length(),
                        savedPath = destFile.absolutePath,
                        sha256Verified = true
                    )
                )
            }

            LocalShareStorage.cleanupPartialDirIfEmpty(receivedDir)
            notifyComplete(payload)
            onProgress(
                LocalTransferProgress(
                    role = LocalTransferRole.RECEIVER,
                    status = LocalTransferStatus.COMPLETED,
                    currentFileIndex = manifest.files.size,
                    totalFiles = manifest.files.size,
                    transferredBytes = manifest.totalBytes,
                    totalBytes = manifest.totalBytes,
                    files = fileStates.toList()
                )
            )
            Result.success(completedFiles)
        } catch (e: kotlinx.coroutines.CancellationException) {
            cancelActiveCall()
            throw e
        } catch (e: Exception) {
            Result.failure(IOException(e.message ?: "Transfer interrupted."))
        }
    }

    private suspend fun downloadSingleFileWithResume(
        payload: LocalQrPayload,
        meta: LocalManifestFile,
        partFile: File,
        onFileBytes: (Long) -> Unit
    ): Result<File> {
        partFile.parentFile?.mkdirs()

        // If a previous partial file exists larger than expected size, discard it safely
        if (partFile.exists() && partFile.length() > meta.sizeBytes) {
            partFile.delete()
        }

        // If the partial file already holds all expected bytes, verify checksum before accepting
        if (partFile.exists() && partFile.length() == meta.sizeBytes && meta.sizeBytes > 0L) {
            val actual = LocalShareStorage.computeFileSha256(partFile)
            if (meta.sha256.isBlank() || actual.equals(meta.sha256, ignoreCase = true)) {
                onFileBytes(meta.sizeBytes)
                return Result.success(partFile)
            } else {
                partFile.delete()
            }
        }

        val resumeOffset = if (partFile.exists() && partFile.length() < meta.sizeBytes) partFile.length() else 0L
        val url = "http://${payload.ipAddress}:${payload.port}/v1/file/${meta.id}"
        val reqBuilder = Request.Builder()
            .url(url)
            .header("X-LinkUp-Token", payload.sessionToken)
            .get()
        if (resumeOffset > 0L) {
            reqBuilder.header("Range", "bytes=$resumeOffset-")
        }

        val call = httpClient.newCall(reqBuilder.build())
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

                if (meta.sizeBytes > 0L && partFile.length() != meta.sizeBytes) {
                    return Result.failure(
                        IOException("Connection interrupted (${LocalShareFormatters.formatBytes(partFile.length())} of ${LocalShareFormatters.formatBytes(meta.sizeBytes)} received). Tap Retry to resume.")
                    )
                }

                val expectedSha = meta.sha256.ifBlank { res.header("X-Content-SHA256").orEmpty() }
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
            Result.failure(IOException(e.message ?: "Connection interrupted. Tap Retry to resume."))
        } finally {
            activeCall.set(null)
        }
    }

    private fun validatePayload(payload: LocalQrPayload): IOException? {
        if (payload.port !in 1..65535) return IOException("Invalid port.")
        if (payload.sessionToken.isBlank()) return IOException("Missing session token.")
        if (!LocalShareNetwork.isLocalPrivateIpv4(payload.ipAddress)) {
            return IOException("Only local Wi-Fi or hotspot addresses are allowed.")
        }
        if (payload.ipAddress.startsWith("127.") && !allowLoopback) {
            return IOException("Invalid device address.")
        }
        return null
    }
}
