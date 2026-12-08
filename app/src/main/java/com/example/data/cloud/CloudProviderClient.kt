package com.example.data.cloud

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import okio.source
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

data class CloudAccountProfile(
    val displayName: String,
    val emailOrUsername: String,
    val storageName: String,
    val quotaTotalBytes: Long = 0L,
    val quotaUsedBytes: Long = 0L
)

interface CloudProviderClient {
    val provider: CloudProvider

    suspend fun exchangeAuthorizationCode(
        code: String,
        pendingSession: CloudOAuthPendingSession
    ): CloudOperationResult<CloudTokenBundle>

    suspend fun refreshToken(
        tokens: CloudTokenBundle
    ): CloudOperationResult<CloudTokenBundle>

    suspend fun revokeToken(tokens: CloudTokenBundle): Boolean = true

    suspend fun fetchAccountProfile(
        account: CloudAccount,
        tokens: CloudTokenBundle
    ): CloudOperationResult<CloudAccountProfile>

    suspend fun listFolder(
        account: CloudAccount,
        tokens: CloudTokenBundle,
        folderIdOrPath: String
    ): CloudOperationResult<List<CloudFileItem>>

    suspend fun createFolder(
        account: CloudAccount,
        tokens: CloudTokenBundle,
        parentFolderIdOrPath: String,
        folderName: String
    ): CloudOperationResult<CloudFileItem>

    suspend fun renameItem(
        account: CloudAccount,
        tokens: CloudTokenBundle,
        item: CloudFileItem,
        newName: String
    ): CloudOperationResult<Unit>

    suspend fun moveItem(
        account: CloudAccount,
        tokens: CloudTokenBundle,
        item: CloudFileItem,
        targetFolderIdOrPath: String
    ): CloudOperationResult<Unit>

    suspend fun copyItem(
        account: CloudAccount,
        tokens: CloudTokenBundle,
        item: CloudFileItem,
        targetFolderIdOrPath: String
    ): CloudOperationResult<Unit>

    suspend fun deleteItem(
        account: CloudAccount,
        tokens: CloudTokenBundle,
        item: CloudFileItem
    ): CloudOperationResult<Unit>

    suspend fun downloadFile(
        account: CloudAccount,
        tokens: CloudTokenBundle,
        item: CloudFileItem,
        outputStream: OutputStream,
        isCancelled: () -> Boolean = { false },
        onProgress: (bytesRead: Long, totalBytes: Long) -> Unit = { _, _ -> }
    ): CloudOperationResult<Long>

    suspend fun uploadFile(
        account: CloudAccount,
        tokens: CloudTokenBundle,
        targetFolderIdOrPath: String,
        fileName: String,
        mimeType: String,
        contentLength: Long,
        openInputStream: () -> InputStream?,
        isCancelled: () -> Boolean = { false },
        onProgress: (bytesWritten: Long, totalBytes: Long) -> Unit = { _, _ -> }
    ): CloudOperationResult<CloudFileItem>
}

object CloudHttpHelper {

    val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
    val FORM_MEDIA = "application/x-www-form-urlencoded; charset=utf-8".toMediaType()
    val OCTET_MEDIA = "application/octet-stream".toMediaType()

    val defaultClient: OkHttpClient by lazy {
        val dispatcher = okhttp3.Dispatcher().apply {
            maxRequests = 32
            maxRequestsPerHost = 8
        }
        OkHttpClient.Builder()
            .dispatcher(dispatcher)
            .connectionPool(okhttp3.ConnectionPool(6, 5, TimeUnit.MINUTES))
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    fun mapNetworkException(e: Exception): CloudOperationResult.Offline {
        return when (e) {
            is UnknownHostException,
            is SocketTimeoutException,
            is IOException -> CloudOperationResult.Offline(
                "Unable to connect. Check your internet connection and try again."
            )
            else -> CloudOperationResult.Offline(
                e.message ?: "Unable to connect. Check your internet connection and try again."
            )
        }
    }

    fun mapHttpError(code: Int, body: String): CloudOperationResult<Nothing> {
        val lower = body.lowercase(Locale.ROOT)
        return when {
            code == 401 -> CloudOperationResult.SessionExpired(
                "Your session has expired. Please reconnect."
            )
            code == 403 && (lower.contains("revoked") || lower.contains("invalid_grant") || lower.contains("insufficient")) ->
                CloudOperationResult.AccessRevoked(
                    "Access was revoked or permissions are insufficient. Please reconnect."
                )
            code == 400 && (lower.contains("invalid_grant") || lower.contains("expired_token")) ->
                CloudOperationResult.SessionExpired(
                    "Your session has expired. Please reconnect."
                )
            else -> {
                val msg = extractErrorMessage(body) ?: "Cloud request failed (HTTP $code)"
                CloudOperationResult.Error(msg)
            }
        }
    }

    fun extractErrorMessage(body: String): String? {
        if (body.isBlank()) return null
        return try {
            val obj = JSONObject(body)
            obj.optString("error_description").takeIf { it.isNotBlank() }
                ?: obj.optString("error_summary").takeIf { it.isNotBlank() }
                ?: obj.optJSONObject("error")?.optString("message")?.takeIf { it.isNotBlank() }
                ?: obj.optString("message").takeIf { it.isNotBlank() }
                ?: obj.optString("error").takeIf { it.isNotBlank() }
        } catch (_: Exception) {
            null
        }
    }

    fun performPkceCodeExchange(
        client: OkHttpClient,
        provider: CloudProvider,
        code: String,
        pendingSession: CloudOAuthPendingSession
    ): CloudOperationResult<CloudTokenBundle> {
        val clientId = provider.configuredClientId()
        if (clientId.isBlank()) {
            return CloudOperationResult.Error("${provider.displayName} Client ID is not configured.")
        }
        val params = mapOf(
            "grant_type" to "authorization_code",
            "code" to code,
            "client_id" to clientId,
            "redirect_uri" to pendingSession.redirectUri,
            "code_verifier" to pendingSession.codeVerifier
        )
        val req = Request.Builder()
            .url(provider.tokenEndpoint)
            .post(OAuthPkceHelper.formEncode(params).toRequestBody(FORM_MEDIA))
            .header("Accept", "application/json")
            .build()

        return executeTokenRequest(client, req, existingRefreshToken = "")
    }

    fun performTokenRefresh(
        client: OkHttpClient,
        provider: CloudProvider,
        tokens: CloudTokenBundle
    ): CloudOperationResult<CloudTokenBundle> {
        if (tokens.refreshToken.isBlank()) {
            return CloudOperationResult.SessionExpired("Your session has expired. Please reconnect.")
        }
        val clientId = provider.configuredClientId()
        if (clientId.isBlank()) {
            return CloudOperationResult.SessionExpired("${provider.displayName} Client ID is not configured.")
        }
        val params = mapOf(
            "grant_type" to "refresh_token",
            "refresh_token" to tokens.refreshToken,
            "client_id" to clientId
        )
        val req = Request.Builder()
            .url(provider.tokenEndpoint)
            .post(OAuthPkceHelper.formEncode(params).toRequestBody(FORM_MEDIA))
            .header("Accept", "application/json")
            .build()

        return executeTokenRequest(client, req, existingRefreshToken = tokens.refreshToken)
    }

    private fun executeTokenRequest(
        client: OkHttpClient,
        req: Request,
        existingRefreshToken: String
    ): CloudOperationResult<CloudTokenBundle> {
        return try {
            client.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return mapHttpError(resp.code, raw)
                }
                val obj = JSONObject(raw)
                val access = obj.optString("access_token", "")
                if (access.isBlank()) {
                    return CloudOperationResult.SessionExpired("Missing access token from provider.")
                }
                val refresh = obj.optString("refresh_token", "").ifBlank { existingRefreshToken }
                val expiresIn = obj.optLong("expires_in", 3600L)
                val expiresAt = if (expiresIn > 0L) System.currentTimeMillis() + expiresIn * 1000L else 0L
                CloudOperationResult.Success(
                    CloudTokenBundle(
                        accessToken = access,
                        refreshToken = refresh,
                        tokenType = obj.optString("token_type", "Bearer"),
                        expiresAtEpochMs = expiresAt,
                        scope = obj.optString("scope", "")
                    )
                )
            }
        } catch (e: Exception) {
            mapNetworkException(e)
        }
    }

    fun performRevokePost(client: OkHttpClient, url: String, token: String): Boolean {
        if (url.isBlank() || token.isBlank()) return false
        return try {
            val req = Request.Builder()
                .url(url)
                .post(OAuthPkceHelper.formEncode(mapOf("token" to token)).toRequestBody(FORM_MEDIA))
                .build()
            client.newCall(req).execute().use { it.isSuccessful }
        } catch (_: Exception) {
            false
        }
    }

    fun streamingUploadBody(
        mimeType: String,
        contentLength: Long,
        openInputStream: () -> InputStream?,
        isCancelled: () -> Boolean,
        onProgress: (Long, Long) -> Unit
    ): RequestBody {
        val mediaType = runCatching { mimeType.toMediaType() }.getOrElse { OCTET_MEDIA }
        return object : RequestBody() {
            override fun contentType() = mediaType
            override fun contentLength() = if (contentLength >= 0L) contentLength else -1L
            override fun writeTo(sink: BufferedSink) {
                val input = openInputStream() ?: throw IOException("Unable to open local file for upload")
                input.use { stream ->
                    val buffer = ByteArray(16 * 1024)
                    var totalWritten = 0L
                    while (true) {
                        if (isCancelled()) throw IOException("Transfer cancelled")
                        val read = stream.read(buffer)
                        if (read == -1) break
                        sink.write(buffer, 0, read)
                        totalWritten += read
                        onProgress(totalWritten, contentLength)
                    }
                    sink.flush()
                }
            }
        }
    }

    fun streamDownloadResponse(
        client: OkHttpClient,
        request: Request,
        outputStream: OutputStream,
        fallbackTotalBytes: Long,
        isCancelled: () -> Boolean,
        onProgress: (Long, Long) -> Unit
    ): CloudOperationResult<Long> {
        return try {
            client.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) {
                    val bodyStr = resp.body?.string().orEmpty()
                    return mapHttpError(resp.code, bodyStr)
                }
                val body = resp.body ?: return CloudOperationResult.Error("Empty response body from cloud provider")
                val expectedTotal = body.contentLength().takeIf { it > 0L } ?: fallbackTotalBytes
                body.byteStream().use { input ->
                    val buffer = ByteArray(16 * 1024)
                    var totalRead = 0L
                    while (true) {
                        if (isCancelled()) {
                            return CloudOperationResult.Error("Download cancelled")
                        }
                        val read = input.read(buffer)
                        if (read == -1) break
                        outputStream.write(buffer, 0, read)
                        totalRead += read
                        onProgress(totalRead, expectedTotal)
                    }
                    outputStream.flush()
                    CloudOperationResult.Success(totalRead)
                }
            }
        } catch (e: Exception) {
            if (isCancelled()) CloudOperationResult.Error("Download cancelled")
            else mapNetworkException(e)
        }
    }

    private val datePatterns = listOf(
        "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
        "yyyy-MM-dd'T'HH:mm:ss'Z'",
        "yyyy-MM-dd'T'HH:mm:ssXXX",
        "EEE, dd MMM yyyy HH:mm:ss zzz"
    )

    private val threadLocalFormatters = ThreadLocal.withInitial {
        val utc = TimeZone.getTimeZone("UTC")
        datePatterns.map { pattern ->
            SimpleDateFormat(pattern, Locale.US).apply { timeZone = utc }
        }
    }

    fun parseIsoOrHttpDate(raw: String?): Long {
        if (raw.isNullOrBlank()) return System.currentTimeMillis()
        val formatters = threadLocalFormatters.get() ?: return System.currentTimeMillis()
        for (sdf in formatters) {
            try {
                val parsed = sdf.parse(raw)
                if (parsed != null) return parsed.time
            } catch (_: Exception) {}
        }
        return System.currentTimeMillis()
    }
}
