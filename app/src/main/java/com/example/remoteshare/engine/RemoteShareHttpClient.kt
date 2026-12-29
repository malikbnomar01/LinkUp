package com.example.remoteshare.engine

import com.example.BuildConfig
import com.example.remoteshare.model.RemoteErrorReason
import com.example.remoteshare.model.RemoteGeneratedLink
import com.example.remoteshare.model.RemoteShareException
import com.example.remoteshare.model.RemoteShareFileInfo
import com.example.remoteshare.model.RemoteShareInfo
import com.example.sharecore.TransferPathUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

data class CreatedRemoteUpload(
    val baseUrl: String,
    val sessionId: String,
    val uploadToken: String,
    val chunkSizeBytes: Int,
    val files: List<RemoteShareFileInfo>,
    val emptyFolders: List<String> = emptyList()
)

data class ParsedRemoteLink(
    val baseUrl: String,
    val shareToken: String
)

/**
 * Strict HTTPS client for the real LinkUp Remote Share backend (`remote-share-backend/server.js`).
 * - Preserves nested folder structure (`relativePath`) and empty folders (`emptyFolders`).
 * - Supports chunked resumable uploads, SHA-256 verification, Range resumable downloads,
 *   pause/resume gating, expiration validation, and immediate sender deletion.
 * - NO artificial speed limit or file/folder size limit.
 */
class RemoteShareHttpClient(
    private val baseUrlProvider: () -> String = { BuildConfig.LINKUP_REMOTE_SHARE_BASE_URL },
    private val allowLoopbackHttp: Boolean = false,
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(180, TimeUnit.SECONDS)
        .writeTimeout(180, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()
) {
    private val jsonType = "application/json; charset=utf-8".toMediaType()
    private val binaryType = "application/octet-stream".toMediaType()
    private val activeCall = AtomicReference<Call?>(null)
    private val pausedFlag = AtomicBoolean(false)

    fun cancelActiveCall() {
        pausedFlag.set(false)
        activeCall.getAndSet(null)?.cancel()
    }

    fun setPaused(paused: Boolean) {
        pausedFlag.set(paused)
    }

    fun getConfiguredBaseUrl(): String? {
        val raw = baseUrlProvider().trim().trimEnd('/')
        if (raw.isBlank() || raw.startsWith("YOUR_", ignoreCase = true)) return null
        return validateBaseUrl(raw)
    }

    fun validateBaseUrl(rawUrl: String): String? {
        val parsed = rawUrl.trim().trimEnd('/').toHttpUrlOrNull() ?: return null
        val scheme = parsed.scheme.lowercase()
        val host = parsed.host.lowercase()
        val isLoopback = host == "127.0.0.1" || host == "localhost" || host == "::1"
        if (scheme != "https" && !(allowLoopbackHttp && scheme == "http" && isLoopback)) {
            return null
        }
        val portSuffix = if ((scheme == "https" && parsed.port != 443) || (scheme == "http" && parsed.port != 80)) {
            ":${parsed.port}"
        } else {
            ""
        }
        return "$scheme://${parsed.host}$portSuffix"
    }

    fun parseShareLink(rawInput: String): Result<ParsedRemoteLink> {
        val clean = rawInput.trim()
        if (clean.isBlank()) {
            return Result.failure(RemoteShareException(RemoteErrorReason.INVALID_LINK, "Paste a Remote Share link."))
        }

        if (clean.startsWith("https://", ignoreCase = true) || clean.startsWith("http://", ignoreCase = true)) {
            val httpUrl = clean.toHttpUrlOrNull()
                ?: return Result.failure(RemoteShareException(RemoteErrorReason.INVALID_LINK, "Invalid link format."))
            val base = validateBaseUrl("${httpUrl.scheme}://${httpUrl.host}:${httpUrl.port}")
                ?: return Result.failure(
                    RemoteShareException(RemoteErrorReason.INSECURE_URL, "Remote Share links must use HTTPS.")
                )
            val segs = httpUrl.pathSegments.filter { it.isNotBlank() }
            val token = when {
                segs.size >= 2 && (segs[segs.size - 2] == "s" || segs[segs.size - 2] == "shares") -> segs.last()
                else -> httpUrl.queryParameter("token").orEmpty()
            }.trim()
            if (!TOKEN_REGEX.matches(token)) {
                return Result.failure(
                    RemoteShareException(RemoteErrorReason.INVALID_LINK, "Invalid Remote Share link.")
                )
            }
            return Result.success(ParsedRemoteLink(baseUrl = base, shareToken = token))
        }

        if (clean.startsWith("linkup://", ignoreCase = true)) {
            val token = clean.substringAfter("token=", "").substringBefore('&').trim()
            if (!TOKEN_REGEX.matches(token)) {
                return Result.failure(
                    RemoteShareException(RemoteErrorReason.INVALID_LINK, "Invalid Remote Share link.")
                )
            }
            val base = getConfiguredBaseUrl()
                ?: return Result.failure(notConfiguredError())
            return Result.success(ParsedRemoteLink(baseUrl = base, shareToken = token))
        }

        if (TOKEN_REGEX.matches(clean)) {
            val base = getConfiguredBaseUrl()
                ?: return Result.failure(notConfiguredError())
            return Result.success(ParsedRemoteLink(baseUrl = base, shareToken = clean))
        }

        return Result.failure(
            RemoteShareException(RemoteErrorReason.INVALID_LINK, "Enter a valid HTTPS Remote Share link.")
        )
    }

    suspend fun createUploadSession(
        files: List<RemoteShareFileInfo>,
        emptyFolders: List<String> = emptyList(),
        ttlMs: Long = MAX_TTL_MS
    ): Result<CreatedRemoteUpload> = withContext(Dispatchers.IO) {
        val baseUrl = getConfiguredBaseUrl() ?: return@withContext Result.failure(notConfiguredError())
        val payload = JSONObject().apply {
            put("ttlMs", ttlMs.coerceIn(60_000L, MAX_TTL_MS))
            put("emptyFolders", JSONArray(emptyFolders))
            put("files", JSONArray().apply {
                files.forEach { f ->
                    put(JSONObject().apply {
                        put("clientFileId", f.clientFileId)
                        put("fileName", f.name)
                        put("relativePath", f.effectiveRelativePath)
                        put("sizeBytes", f.sizeBytes)
                        put("mimeType", f.mimeType)
                        if (f.sha256.isNotBlank()) put("sha256", f.sha256)
                    })
                }
            })
        }
        val req = Request.Builder()
            .url("$baseUrl/api/v1/shares")
            .post(payload.toString().toRequestBody(jsonType))
            .build()
        executeJson(req) { json ->
            CreatedRemoteUpload(
                baseUrl = baseUrl,
                sessionId = json.getString("sessionId"),
                uploadToken = json.getString("uploadToken"),
                chunkSizeBytes = json.optInt("chunkSizeBytes", DEFAULT_CHUNK_BYTES).coerceIn(64 * 1024, 4 * 1024 * 1024),
                files = parseFiles(json.optJSONArray("files")),
                emptyFolders = parseStringArray(json.optJSONArray("emptyFolders"))
            )
        }
    }

    suspend fun getUploadStatus(
        baseUrl: String,
        sessionId: String,
        uploadToken: String
    ): Result<List<RemoteShareFileInfo>> = withContext(Dispatchers.IO) {
        val valid = validateBaseUrl(baseUrl) ?: return@withContext Result.failure(insecureError())
        val req = Request.Builder()
            .url("$valid/api/v1/shares/$sessionId/upload-status")
            .header("Authorization", "Bearer $uploadToken")
            .get()
            .build()
        executeJson(req) { json -> parseFiles(json.optJSONArray("files")) }
    }

    suspend fun uploadChunk(
        baseUrl: String,
        sessionId: String,
        fileId: String,
        offset: Long,
        data: ByteArray,
        length: Int,
        chunkSha256: String,
        uploadToken: String
    ): Result<Long> = withContext(Dispatchers.IO) {
        val valid = validateBaseUrl(baseUrl) ?: return@withContext Result.failure(insecureError())
        val req = Request.Builder()
            .url("$valid/api/v1/shares/$sessionId/files/$fileId/chunks/$offset")
            .header("Authorization", "Bearer $uploadToken")
            .header("X-Chunk-SHA256", chunkSha256)
            .put(data.toRequestBody(binaryType, 0, length))
            .build()
        executeJson(req) { json -> json.optLong("receivedBytes", offset + length) }
    }

    suspend fun finalizeSession(
        baseUrl: String,
        sessionId: String,
        uploadToken: String
    ): Result<RemoteGeneratedLink> = withContext(Dispatchers.IO) {
        val valid = validateBaseUrl(baseUrl) ?: return@withContext Result.failure(insecureError())
        val req = Request.Builder()
            .url("$valid/api/v1/shares/$sessionId/finalize")
            .header("Authorization", "Bearer $uploadToken")
            .post("{}".toRequestBody(jsonType))
            .build()
        executeJson(req) { json ->
            val items = parseFiles(json.optJSONArray("items"))
            RemoteGeneratedLink(
                baseUrl = valid,
                sessionId = json.getString("sessionId"),
                uploadToken = uploadToken,
                shareToken = json.getString("shareToken"),
                shareUrl = json.getString("shareUrl"),
                fileCount = items.size,
                totalBytes = json.optLong("totalBytes", items.sumOf { it.sizeBytes }),
                expiresAtMs = json.optLong("expiresAt", System.currentTimeMillis() + MAX_TTL_MS)
            )
        }
    }

    suspend fun deleteSession(
        baseUrl: String,
        sessionId: String,
        uploadToken: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val valid = validateBaseUrl(baseUrl) ?: return@withContext Result.failure(insecureError())
        val req = Request.Builder()
            .url("$valid/api/v1/shares/$sessionId")
            .header("Authorization", "Bearer $uploadToken")
            .delete()
            .build()
        executeJson(req) { Unit }
    }

    suspend fun lookupShare(baseUrl: String, shareToken: String): Result<RemoteShareInfo> = withContext(Dispatchers.IO) {
        val valid = validateBaseUrl(baseUrl) ?: return@withContext Result.failure(insecureError())
        val req = Request.Builder()
            .url("$valid/api/v1/shares/$shareToken")
            .get()
            .build()
        executeJson(req) { json ->
            val files = parseFiles(json.optJSONArray("items"))
            RemoteShareInfo(
                baseUrl = valid,
                shareToken = shareToken,
                sessionId = json.optString("sessionId", shareToken.take(16)),
                fileCount = json.optInt("fileCount", files.size),
                totalBytes = json.optLong("totalBytes", files.sumOf { it.sizeBytes }),
                expiresAtMs = json.optLong("expiresAt", 0L),
                remainingMs = json.optLong("remainingMs", 0L),
                files = files,
                emptyFolders = parseStringArray(json.optJSONArray("emptyFolders"))
            )
        }
    }

    suspend fun submitDecision(baseUrl: String, shareToken: String, accept: Boolean): Result<Unit> = withContext(Dispatchers.IO) {
        val valid = validateBaseUrl(baseUrl) ?: return@withContext Result.failure(insecureError())
        val body = JSONObject().put("decision", if (accept) "accept" else "deny")
        val req = Request.Builder()
            .url("$valid/api/v1/shares/$shareToken/decision")
            .post(body.toString().toRequestBody(jsonType))
            .build()
        executeJson(req) { Unit }
    }

    suspend fun downloadFileWithResume(
        baseUrl: String,
        shareToken: String,
        file: RemoteShareFileInfo,
        partFile: File,
        onBytes: (Long) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        val valid = validateBaseUrl(baseUrl) ?: return@withContext Result.failure(insecureError())
        partFile.parentFile?.mkdirs()

        if (partFile.exists() && partFile.length() > file.sizeBytes) {
            partFile.delete()
        }
        if (file.sizeBytes == 0L) {
            if (!partFile.exists()) partFile.createNewFile()
            if (file.sha256.isNotBlank()) {
                val actual = RemoteShareStorage.sha256File(partFile)
                if (!actual.equals(file.sha256, ignoreCase = true)) {
                    partFile.delete()
                    return@withContext Result.failure(
                        RemoteShareException(RemoteErrorReason.INTEGRITY_FAILED, "Integrity check failed for ${file.name}.")
                    )
                }
            }
            onBytes(0L)
            return@withContext Result.success(partFile)
        }
        if (partFile.exists() && partFile.length() == file.sizeBytes) {
            val actual = RemoteShareStorage.sha256File(partFile)
            if (file.sha256.isBlank() || actual.equals(file.sha256, ignoreCase = true)) {
                onBytes(file.sizeBytes)
                return@withContext Result.success(partFile)
            } else {
                partFile.delete()
            }
        }

        val resumeOffset = if (partFile.exists() && partFile.length() < file.sizeBytes) partFile.length() else 0L
        val builder = Request.Builder()
            .url("$valid/api/v1/shares/$shareToken/files/${file.fileId}/download")
            .get()
        if (resumeOffset > 0L) {
            builder.header("Range", "bytes=$resumeOffset-")
        }

        val call = httpClient.newCall(builder.build())
        activeCall.set(call)
        try {
            call.execute().use { res ->
                if (!res.isSuccessful) {
                    return@withContext Result.failure(mapHttpError(res.code, res.body?.string().orEmpty()))
                }
                val append = res.code == 206 && resumeOffset > 0L
                val startOffset = if (append) resumeOffset else 0L
                val md = MessageDigest.getInstance("SHA-256")
                if (startOffset > 0L) {
                    RemoteShareStorage.feedPrefixToDigest(partFile, startOffset, md)
                }

                val body = res.body ?: return@withContext Result.failure(
                    RemoteShareException(RemoteErrorReason.NETWORK_INTERRUPTED, "Empty download stream.")
                )
                val buf = ByteArray(RemoteShareStorage.BUFFER_SIZE)
                var written = startOffset
                var lastEmit = 0L

                body.byteStream().use { input ->
                    BufferedOutputStream(FileOutputStream(partFile, append), RemoteShareStorage.BUFFER_SIZE).use { out ->
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            while (pausedFlag.get()) {
                                currentCoroutineContext().ensureActive()
                                out.flush()
                                delay(100L)
                            }
                            val read = input.read(buf)
                            if (read <= 0) break
                            out.write(buf, 0, read)
                            md.update(buf, 0, read)
                            written += read
                            val now = System.currentTimeMillis()
                            if (now - lastEmit >= 120L || written == file.sizeBytes) {
                                lastEmit = now
                                onBytes(written)
                            }
                        }
                        out.flush()
                    }
                }

                if (partFile.length() != file.sizeBytes) {
                    return@withContext Result.failure(
                        RemoteShareException(
                            RemoteErrorReason.NETWORK_INTERRUPTED,
                            "Download interrupted. Tap Retry to resume."
                        )
                    )
                }

                val expectedSha = file.sha256.ifBlank { res.header("X-Content-SHA256").orEmpty() }
                if (expectedSha.isNotBlank()) {
                    val actualSha = RemoteShareStorage.toHex(md.digest())
                    if (!actualSha.equals(expectedSha, ignoreCase = true)) {
                        partFile.delete()
                        return@withContext Result.failure(
                            RemoteShareException(
                                RemoteErrorReason.INTEGRITY_FAILED,
                                "Integrity check failed for ${file.name}. Incomplete data was discarded."
                            )
                        )
                    }
                }
                onBytes(file.sizeBytes)
                Result.success(partFile)
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: RemoteShareException) {
            Result.failure(e)
        } catch (e: IOException) {
            Result.failure(
                RemoteShareException(
                    RemoteErrorReason.NETWORK_INTERRUPTED,
                    e.message ?: "Connection interrupted. Tap Retry to resume."
                )
            )
        } finally {
            activeCall.set(null)
        }
    }

    private fun <T> executeJson(req: Request, parse: (JSONObject) -> T): Result<T> {
        val call = httpClient.newCall(req)
        activeCall.set(call)
        return try {
            call.execute().use { res ->
                val raw = res.body?.string().orEmpty()
                if (!res.isSuccessful) {
                    return Result.failure(mapHttpError(res.code, raw))
                }
                val json = if (raw.isBlank()) JSONObject() else JSONObject(raw)
                Result.success(parse(json))
            }
        } catch (e: RemoteShareException) {
            Result.failure(e)
        } catch (_: IOException) {
            Result.failure(
                RemoteShareException(
                    RemoteErrorReason.NETWORK_INTERRUPTED,
                    "Unable to reach the Remote Share server."
                )
            )
        } catch (e: Exception) {
            Result.failure(
                RemoteShareException(
                    RemoteErrorReason.SERVER_ERROR,
                    e.message ?: "Unexpected server response."
                )
            )
        } finally {
            activeCall.set(null)
        }
    }

    private fun mapHttpError(status: Int, body: String): RemoteShareException {
        val json = runCatching { JSONObject(body) }.getOrNull()
        val code = json?.optString("error").orEmpty()
        val msg = json?.optString("message").orEmpty()
        val (reason, fallback) = when {
            code == "SHARE_EXPIRED" -> RemoteErrorReason.LINK_EXPIRED to "This link has expired."
            code == "SHARE_REVOKED" -> RemoteErrorReason.LINK_DELETED to "This link was deleted by the sender."
            code == "INVALID_LINK" || status == 404 -> RemoteErrorReason.INVALID_LINK to "This link is invalid or unavailable."
            code == "CHECKSUM_MISMATCH" -> RemoteErrorReason.INTEGRITY_FAILED to "File integrity check failed."
            status == 410 -> RemoteErrorReason.LINK_EXPIRED to "This link is no longer available."
            else -> RemoteErrorReason.SERVER_ERROR to "Server error (HTTP $status)."
        }
        return RemoteShareException(reason, msg.ifBlank { fallback }, httpCode = status)
    }

    private fun parseFiles(arr: JSONArray?): List<RemoteShareFileInfo> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val cleanName = RemoteShareStorage.sanitizeName(o.optString("fileName", "shared_file"))
                val relPath = RemoteShareStorage.sanitizeRelativePath(
                    o.optString("relativePath", cleanName),
                    cleanName
                )
                add(
                    RemoteShareFileInfo(
                        fileId = o.optString("fileId"),
                        clientFileId = o.optString("clientFileId"),
                        name = TransferPathUtils.leafName(relPath).ifBlank { cleanName },
                        sizeBytes = o.optLong("sizeBytes", 0L).coerceAtLeast(0L),
                        mimeType = o.optString("mimeType", "application/octet-stream"),
                        sha256 = o.optString("sha256", ""),
                        receivedBytes = o.optLong("receivedBytes", 0L).coerceAtLeast(0L),
                        complete = o.optBoolean("complete", false),
                        relativePath = relPath
                    )
                )
            }
        }
    }

    private fun parseStringArray(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val clean = RemoteShareStorage.sanitizeFolderRelativePath(arr.optString(i))
                if (clean.isNotEmpty()) add(clean)
            }
        }
    }

    private fun notConfiguredError() = RemoteShareException(
        RemoteErrorReason.SERVER_NOT_CONFIGURED,
        "Remote Share server URL is not configured. Set LINKUP_REMOTE_SHARE_BASE_URL in AI Studio Secrets."
    )

    private fun insecureError() = RemoteShareException(
        RemoteErrorReason.INSECURE_URL,
        "Remote Share requires HTTPS."
    )

    companion object {
        const val MAX_TTL_MS = 8L * 60L * 60L * 1000L
        const val DEFAULT_CHUNK_BYTES = 2 * 1024 * 1024
        private val TOKEN_REGEX = Regex("^[A-Za-z0-9_-]{32,128}$")
    }
}
