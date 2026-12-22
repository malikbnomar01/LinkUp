package com.example.share.engine

import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

enum class RemoteShareErrorCode {
    CONFIGURATION_REQUIRED,
    INSECURE_URL,
    INVALID_LINK,
    SHARE_EXPIRED,
    SHARE_REVOKED,
    NETWORK_ERROR,
    SERVER_ERROR,
    CHECKSUM_MISMATCH,
    UPLOAD_INCOMPLETE,
    RATE_LIMITED
}

class RemoteShareApiException(
    val code: RemoteShareErrorCode,
    override val message: String,
    val httpStatus: Int = 0
) : IOException(message)

data class RemoteUploadFileSpec(
    val clientFileId: String,
    val fileName: String,
    val sizeBytes: Long,
    val mimeType: String,
    val sha256: String
)

data class RemoteServerFileEntry(
    val fileId: String,
    val clientFileId: String,
    val fileName: String,
    val sizeBytes: Long,
    val mimeType: String,
    val receivedBytes: Long = 0L,
    val complete: Boolean = false,
    val sha256: String = ""
)

data class CreateShareResponse(
    val sessionId: String,
    val uploadToken: String,
    val chunkSizeBytes: Int,
    val maxTtlMs: Long,
    val requestedTtlMs: Long,
    val files: List<RemoteServerFileEntry>
)

data class UploadStatusResponse(
    val sessionId: String,
    val status: String,
    val chunkSizeBytes: Int,
    val files: List<RemoteServerFileEntry>
)

data class ChunkUploadResponse(
    val fileId: String,
    val receivedBytes: Long,
    val sizeBytes: Long,
    val complete: Boolean
)

data class FinalizedShareResponse(
    val sessionId: String,
    val shareToken: String,
    val shareUrl: String,
    val finalizedAt: Long,
    val expiresAt: Long,
    val ttlMs: Long,
    val items: List<RemoteServerFileEntry>
)

data class RemoteShareMetadata(
    val sessionId: String,
    val status: String,
    val fileCount: Int,
    val totalBytes: Long,
    val createdAt: Long,
    val finalizedAt: Long,
    val expiresAt: Long,
    val remainingMs: Long,
    val maxTtlMs: Long,
    val items: List<RemoteServerFileEntry>
)

data class RemoteManageStatus(
    val sessionId: String,
    val status: String,
    val storageDeleted: Boolean,
    val expiresAt: Long,
    val remainingMs: Long,
    val downloadCount: Int,
    val acceptCount: Int,
    val denyCount: Int
)

data class ParsedShareReference(
    val baseUrl: String,
    val shareToken: String
)

/**
 * HTTPS-enforced OkHttp client for the LinkUp Remote Share backend.
 * Supports chunked/resumable uploads, metadata lookup, accept/deny, HTTP Range resumable downloads,
 * SHA-256 verification, status checks, and immediate sender revocation.
 */
class RemoteShareApiClient(
    private val baseUrlProvider: () -> String = { BuildConfig.LINKUP_REMOTE_SHARE_BASE_URL },
    private val allowLoopbackHttp: Boolean = BuildConfig.DEBUG,
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()
) {
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val binaryMediaType = "application/octet-stream".toMediaType()

    fun resolveConfiguredBaseUrl(): String? {
        val raw = baseUrlProvider().trim().trimEnd('/')
        if (raw.isBlank() || raw.startsWith("YOUR_", ignoreCase = true)) return null
        return validateBaseUrl(raw)
    }

    fun validateBaseUrl(rawUrl: String): String? {
        val trimmed = rawUrl.trim().trimEnd('/')
        val parsed = trimmed.toHttpUrlOrNull() ?: return null
        val scheme = parsed.scheme.lowercase()
        val host = parsed.host.lowercase()
        val isLoopback = host == "127.0.0.1" || host == "localhost" || host == "::1"
        if (scheme != "https" && !(allowLoopbackHttp && scheme == "http" && isLoopback)) {
            return null
        }
        return "${parsed.scheme}://${parsed.host}" +
            (if ((scheme == "https" && parsed.port != 443) || (scheme == "http" && parsed.port != 80)) ":${parsed.port}" else "")
    }

    fun parseShareInput(rawInput: String): Result<ParsedShareReference> {
        val cleaned = rawInput.trim()
        if (cleaned.isBlank()) {
            return Result.failure(
                RemoteShareApiException(
                    RemoteShareErrorCode.INVALID_LINK,
                    "Paste a LinkUp Remote Share link to continue."
                )
            )
        }

        // Handle full http(s)://.../s/<token> links
        if (cleaned.startsWith("https://", ignoreCase = true) || cleaned.startsWith("http://", ignoreCase = true)) {
            val httpUrl = cleaned.toHttpUrlOrNull()
                ?: return Result.failure(
                    RemoteShareApiException(RemoteShareErrorCode.INVALID_LINK, "The pasted link is not a valid URL.")
                )
            val base = validateBaseUrl("${httpUrl.scheme}://${httpUrl.host}:${httpUrl.port}")
                ?: return Result.failure(
                    RemoteShareApiException(
                        RemoteShareErrorCode.INSECURE_URL,
                        "For your security, Remote Share links must use HTTPS."
                    )
                )
            val segments = httpUrl.pathSegments.filter { it.isNotBlank() }
            val token = when {
                segments.size >= 2 && (segments[segments.size - 2] == "s" || segments[segments.size - 2] == "shares") ->
                    segments.last()
                else -> httpUrl.queryParameter("token").orEmpty()
            }.trim()
            if (!TOKEN_REGEX.matches(token)) {
                return Result.failure(
                    RemoteShareApiException(RemoteShareErrorCode.INVALID_LINK, "This link does not contain a valid Remote Share token.")
                )
            }
            return Result.success(ParsedShareReference(baseUrl = base, shareToken = token))
        }

        // Handle linkup://remote-share?token=<token> deep links
        if (cleaned.startsWith("linkup://", ignoreCase = true)) {
            val token = android.net.Uri.parse(cleaned).getQueryParameter("token").orEmpty().trim()
            if (!TOKEN_REGEX.matches(token)) {
                return Result.failure(
                    RemoteShareApiException(RemoteShareErrorCode.INVALID_LINK, "Invalid LinkUp Remote Share deep link.")
                )
            }
            val base = resolveConfiguredBaseUrl()
                ?: return Result.failure(configMissingException())
            return Result.success(ParsedShareReference(baseUrl = base, shareToken = token))
        }

        // Handle raw token pasted directly
        if (TOKEN_REGEX.matches(cleaned)) {
            val base = resolveConfiguredBaseUrl()
                ?: return Result.failure(configMissingException())
            return Result.success(ParsedShareReference(baseUrl = base, shareToken = cleaned))
        }

        return Result.failure(
            RemoteShareApiException(
                RemoteShareErrorCode.INVALID_LINK,
                "Please paste a valid LinkUp Remote Share HTTPS link."
            )
        )
    }

    suspend fun createSession(
        files: List<RemoteUploadFileSpec>,
        ttlMs: Long = MAX_TTL_MS
    ): Result<CreateShareResponse> = withContext(Dispatchers.IO) {
        val baseUrl = resolveConfiguredBaseUrl() ?: return@withContext Result.failure(configMissingException())
        val cappedTtl = ttlMs.coerceIn(60_000L, MAX_TTL_MS)
        val payload = JSONObject().apply {
            put("ttlMs", cappedTtl)
            put(
                "files",
                JSONArray().apply {
                    files.forEach { f ->
                        put(
                            JSONObject().apply {
                                put("clientFileId", f.clientFileId)
                                put("fileName", f.fileName)
                                put("sizeBytes", f.sizeBytes)
                                put("mimeType", f.mimeType)
                                if (f.sha256.isNotBlank()) put("sha256", f.sha256)
                            }
                        )
                    }
                }
            )
        }
        val request = Request.Builder()
            .url("$baseUrl/api/v1/shares")
            .post(payload.toString().toRequestBody(jsonMediaType))
            .build()
        executeJson(request) { json ->
            CreateShareResponse(
                sessionId = json.getString("sessionId"),
                uploadToken = json.getString("uploadToken"),
                chunkSizeBytes = json.optInt("chunkSizeBytes", DEFAULT_CHUNK_SIZE_BYTES),
                maxTtlMs = json.optLong("maxTtlMs", MAX_TTL_MS),
                requestedTtlMs = json.optLong("requestedTtlMs", cappedTtl),
                files = parseFileEntries(json.optJSONArray("files"))
            )
        }
    }

    suspend fun getUploadStatus(
        baseUrl: String,
        sessionId: String,
        uploadToken: String
    ): Result<UploadStatusResponse> = withContext(Dispatchers.IO) {
        val validBase = validateBaseUrl(baseUrl) ?: return@withContext Result.failure(insecureUrlException())
        val request = Request.Builder()
            .url("$validBase/api/v1/shares/$sessionId/upload-status")
            .header("Authorization", "Bearer $uploadToken")
            .get()
            .build()
        executeJson(request) { json ->
            UploadStatusResponse(
                sessionId = json.getString("sessionId"),
                status = json.optString("status", "UPLOADING"),
                chunkSizeBytes = json.optInt("chunkSizeBytes", DEFAULT_CHUNK_SIZE_BYTES),
                files = parseFileEntries(json.optJSONArray("files"))
            )
        }
    }

    suspend fun uploadChunk(
        baseUrl: String,
        sessionId: String,
        fileId: String,
        offset: Long,
        chunkBytes: ByteArray,
        length: Int,
        chunkSha256: String,
        uploadToken: String
    ): Result<ChunkUploadResponse> = withContext(Dispatchers.IO) {
        val validBase = validateBaseUrl(baseUrl) ?: return@withContext Result.failure(insecureUrlException())
        val request = Request.Builder()
            .url("$validBase/api/v1/shares/$sessionId/files/$fileId/chunks/$offset")
            .header("Authorization", "Bearer $uploadToken")
            .header("X-Chunk-SHA256", chunkSha256)
            .put(chunkBytes.toRequestBody(binaryMediaType, 0, length))
            .build()
        executeJson(request) { json ->
            ChunkUploadResponse(
                fileId = json.getString("fileId"),
                receivedBytes = json.optLong("receivedBytes", offset + length),
                sizeBytes = json.optLong("sizeBytes", 0L),
                complete = json.optBoolean("complete", false)
            )
        }
    }

    suspend fun finalizeSession(
        baseUrl: String,
        sessionId: String,
        uploadToken: String
    ): Result<FinalizedShareResponse> = withContext(Dispatchers.IO) {
        val validBase = validateBaseUrl(baseUrl) ?: return@withContext Result.failure(insecureUrlException())
        val request = Request.Builder()
            .url("$validBase/api/v1/shares/$sessionId/finalize")
            .header("Authorization", "Bearer $uploadToken")
            .post("{}".toRequestBody(jsonMediaType))
            .build()
        executeJson(request) { json ->
            FinalizedShareResponse(
                sessionId = json.getString("sessionId"),
                shareToken = json.getString("shareToken"),
                shareUrl = json.getString("shareUrl"),
                finalizedAt = json.optLong("finalizedAt", System.currentTimeMillis()),
                expiresAt = json.optLong("expiresAt", System.currentTimeMillis() + MAX_TTL_MS),
                ttlMs = json.optLong("ttlMs", MAX_TTL_MS).coerceAtMost(MAX_TTL_MS),
                items = parseFileEntries(json.optJSONArray("items"))
            )
        }
    }

    suspend fun getShareMetadata(
        baseUrl: String,
        shareToken: String
    ): Result<RemoteShareMetadata> = withContext(Dispatchers.IO) {
        val validBase = validateBaseUrl(baseUrl) ?: return@withContext Result.failure(insecureUrlException())
        val request = Request.Builder()
            .url("$validBase/api/v1/shares/$shareToken")
            .get()
            .build()
        executeJson(request) { json ->
            RemoteShareMetadata(
                sessionId = json.optString("sessionId", ""),
                status = json.optString("status", "ACTIVE"),
                fileCount = json.optInt("fileCount", 0),
                totalBytes = json.optLong("totalBytes", 0L),
                createdAt = json.optLong("createdAt", 0L),
                finalizedAt = json.optLong("finalizedAt", 0L),
                expiresAt = json.optLong("expiresAt", 0L),
                remainingMs = json.optLong("remainingMs", 0L),
                maxTtlMs = json.optLong("maxTtlMs", MAX_TTL_MS),
                items = parseFileEntries(json.optJSONArray("items"))
            )
        }
    }

    suspend fun submitDecision(
        baseUrl: String,
        shareToken: String,
        accept: Boolean
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val validBase = validateBaseUrl(baseUrl) ?: return@withContext Result.failure(insecureUrlException())
        val body = JSONObject().put("decision", if (accept) "accept" else "deny")
        val request = Request.Builder()
            .url("$validBase/api/v1/shares/$shareToken/decision")
            .post(body.toString().toRequestBody(jsonMediaType))
            .build()
        executeJson(request) { Unit }
    }

    suspend fun getManageStatus(
        baseUrl: String,
        sessionId: String,
        uploadToken: String
    ): Result<RemoteManageStatus> = withContext(Dispatchers.IO) {
        val validBase = validateBaseUrl(baseUrl) ?: return@withContext Result.failure(insecureUrlException())
        val request = Request.Builder()
            .url("$validBase/api/v1/shares/$sessionId/manage")
            .header("Authorization", "Bearer $uploadToken")
            .get()
            .build()
        executeJson(request) { json ->
            RemoteManageStatus(
                sessionId = json.optString("sessionId", sessionId),
                status = json.optString("status", "ACTIVE"),
                storageDeleted = json.optBoolean("storageDeleted", false),
                expiresAt = json.optLong("expiresAt", 0L),
                remainingMs = json.optLong("remainingMs", 0L),
                downloadCount = json.optInt("downloadCount", 0),
                acceptCount = json.optInt("acceptCount", 0),
                denyCount = json.optInt("denyCount", 0)
            )
        }
    }

    suspend fun revokeSession(
        baseUrl: String,
        sessionId: String,
        uploadToken: String
    ): Result<Boolean> = withContext(Dispatchers.IO) {
        val validBase = validateBaseUrl(baseUrl) ?: return@withContext Result.failure(insecureUrlException())
        val request = Request.Builder()
            .url("$validBase/api/v1/shares/$sessionId")
            .header("Authorization", "Bearer $uploadToken")
            .delete()
            .build()
        executeJson(request) { json ->
            json.optBoolean("filesDeleted", true)
        }
    }

    /**
     * Streams a remote file into [partFile] using HTTP Range resume when [partFile] already holds bytes.
     * Verifies SHA-256 on completion and rejects corrupted files cleanly.
     */
    suspend fun downloadFileWithResume(
        baseUrl: String,
        shareToken: String,
        fileId: String,
        expectedSizeBytes: Long,
        expectedSha256: String,
        partFile: File,
        onProgress: (downloadedBytes: Long) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        val validBase = validateBaseUrl(baseUrl) ?: return@withContext Result.failure(insecureUrlException())
        partFile.parentFile?.mkdirs()

        val existingBytes = if (partFile.exists()) partFile.length() else 0L
        if (expectedSizeBytes > 0L && existingBytes > expectedSizeBytes) {
            partFile.delete()
        }
        val resumeFrom = if (partFile.exists() && partFile.length() < expectedSizeBytes) partFile.length() else 0L

        if (expectedSizeBytes > 0L && partFile.exists() && partFile.length() == expectedSizeBytes) {
            val verified = expectedSha256.isBlank() ||
                FileIntegrityVerifier.calculateSha256(partFile).equals(expectedSha256, ignoreCase = true)
            if (verified) {
                onProgress(expectedSizeBytes)
                return@withContext Result.success(partFile)
            } else {
                partFile.delete()
            }
        }

        val reqBuilder = Request.Builder()
            .url("$validBase/api/v1/shares/$shareToken/files/$fileId/download")
            .get()
        if (resumeFrom > 0L) {
            reqBuilder.header("Range", "bytes=$resumeFrom-")
        }

        try {
            client.newCall(reqBuilder.build()).execute().use { response ->
                if (!response.isSuccessful) {
                    val bodyStr = response.body?.string().orEmpty()
                    return@withContext Result.failure(parseHttpError(response.code, bodyStr))
                }
                val isPartial = response.code == 206
                val append = isPartial && resumeFrom > 0L
                val startOffset = if (append) resumeFrom else 0L
                val body = response.body
                    ?: return@withContext Result.failure(
                        RemoteShareApiException(RemoteShareErrorCode.NETWORK_ERROR, "Empty response from server.")
                    )

                var totalWritten = startOffset
                val buffer = ByteArray(64 * 1024)
                body.byteStream().use { input ->
                    FileOutputStream(partFile, append).use { output ->
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            totalWritten += read
                            onProgress(totalWritten)
                        }
                        output.flush()
                    }
                }

                if (expectedSizeBytes > 0L && partFile.length() != expectedSizeBytes) {
                    return@withContext Result.failure(
                        RemoteShareApiException(
                            RemoteShareErrorCode.NETWORK_ERROR,
                            "Download interrupted (${partFile.length()} / $expectedSizeBytes bytes). Retrying…"
                        )
                    )
                }

                val headerSha = response.header("X-Content-SHA256").orEmpty().trim()
                val authoritativeSha = expectedSha256.ifBlank { headerSha }
                if (authoritativeSha.isNotBlank()) {
                    val actualSha = FileIntegrityVerifier.calculateSha256(partFile)
                    if (!actualSha.equals(authoritativeSha, ignoreCase = true)) {
                        partFile.delete()
                        return@withContext Result.failure(
                            RemoteShareApiException(
                                RemoteShareErrorCode.CHECKSUM_MISMATCH,
                                "File integrity check failed (SHA-256 mismatch). The corrupted download was discarded."
                            )
                        )
                    }
                }
                Result.success(partFile)
            }
        } catch (e: RemoteShareApiException) {
            Result.failure(e)
        } catch (e: IOException) {
            Result.failure(
                RemoteShareApiException(
                    RemoteShareErrorCode.NETWORK_ERROR,
                    e.message ?: "Connection interrupted while downloading."
                )
            )
        }
    }

    private fun <T> executeJson(request: Request, parser: (JSONObject) -> T): Result<T> {
        return try {
            client.newCall(request).execute().use { response ->
                val rawBody = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return Result.failure(parseHttpError(response.code, rawBody))
                }
                val json = if (rawBody.isBlank()) JSONObject() else JSONObject(rawBody)
                Result.success(parser(json))
            }
        } catch (e: RemoteShareApiException) {
            Result.failure(e)
        } catch (e: IOException) {
            Result.failure(
                RemoteShareApiException(
                    RemoteShareErrorCode.NETWORK_ERROR,
                    "Unable to reach the Remote Share server. Check your internet connection and try again."
                )
            )
        } catch (e: Exception) {
            Result.failure(
                RemoteShareApiException(
                    RemoteShareErrorCode.SERVER_ERROR,
                    e.message ?: "Unexpected server response."
                )
            )
        }
    }

    private fun parseHttpError(status: Int, body: String): RemoteShareApiException {
        val json = runCatching { JSONObject(body) }.getOrNull()
        val serverCode = json?.optString("error").orEmpty()
        val serverMsg = json?.optString("message").orEmpty()
        val (mappedCode, fallbackMsg) = when {
            serverCode == "SHARE_EXPIRED" -> RemoteShareErrorCode.SHARE_EXPIRED to "This Remote Share link has expired and its files were deleted."
            serverCode == "SHARE_REVOKED" -> RemoteShareErrorCode.SHARE_REVOKED to "The sender cancelled this Remote Share link and its files were deleted."
            serverCode == "INVALID_LINK" || status == 404 -> RemoteShareErrorCode.INVALID_LINK to "This Remote Share link is invalid or no longer available."
            serverCode == "CHECKSUM_MISMATCH" -> RemoteShareErrorCode.CHECKSUM_MISMATCH to "File integrity verification failed."
            serverCode == "UPLOAD_INCOMPLETE" -> RemoteShareErrorCode.UPLOAD_INCOMPLETE to "Upload did not finish completely."
            status == 429 -> RemoteShareErrorCode.RATE_LIMITED to "Too many requests. Please wait a moment and try again."
            status == 410 -> RemoteShareErrorCode.SHARE_EXPIRED to "This Remote Share link is no longer available."
            else -> RemoteShareErrorCode.SERVER_ERROR to "Server returned an error (HTTP $status)."
        }
        return RemoteShareApiException(mappedCode, serverMsg.ifBlank { fallbackMsg }, httpStatus = status)
    }

    private fun parseFileEntries(arr: JSONArray?): List<RemoteServerFileEntry> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                add(
                    RemoteServerFileEntry(
                        fileId = o.optString("fileId"),
                        clientFileId = o.optString("clientFileId"),
                        fileName = o.optString("fileName", "shared_file"),
                        sizeBytes = o.optLong("sizeBytes", 0L),
                        mimeType = o.optString("mimeType", "application/octet-stream"),
                        receivedBytes = o.optLong("receivedBytes", 0L),
                        complete = o.optBoolean("complete", false),
                        sha256 = o.optString("sha256", "")
                    )
                )
            }
        }
    }

    private fun configMissingException() = RemoteShareApiException(
        RemoteShareErrorCode.CONFIGURATION_REQUIRED,
        "Remote Share server URL is not configured. Deploy the LinkUp Remote Share backend and set LINKUP_REMOTE_SHARE_BASE_URL in AI Studio Secrets."
    )

    private fun insecureUrlException() = RemoteShareApiException(
        RemoteShareErrorCode.INSECURE_URL,
        "Remote Share requires an HTTPS server URL for secure transfers."
    )

    companion object {
        const val MAX_TTL_MS: Long = 8L * 60L * 60L * 1000L
        const val DEFAULT_CHUNK_SIZE_BYTES: Int = 2 * 1024 * 1024
        private val TOKEN_REGEX = Regex("^[A-Za-z0-9_-]{32,128}$")

        fun sha256Bytes(bytes: ByteArray, length: Int): String {
            val md = MessageDigest.getInstance("SHA-256")
            md.update(bytes, 0, length)
            return md.digest().joinToString("") { "%02x".format(it) }
        }
    }
}
