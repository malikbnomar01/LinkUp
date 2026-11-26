package com.example.data.local

import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit

enum class AuthApiErrorCode {
    INVALID_EMAIL,
    INVALID_CODE_FORMAT,
    INVALID_CODE,
    CODE_EXPIRED,
    CODE_INVALID_OR_USED,
    TOO_MANY_ATTEMPTS,
    RATE_LIMITED,
    EMAIL_DELIVERY_FAILED,
    SESSION_EXPIRED,
    NETWORK_ERROR,
    CONFIGURATION_REQUIRED,
    UNKNOWN
}

class AuthApiException(
    val errorCode: AuthApiErrorCode,
    override val message: String,
    val retryAfterSeconds: Int? = null,
    val remainingAttempts: Int? = null
) : Exception(message)

data class CodeRequestResult(
    val email: String,
    val expiresInSeconds: Int,
    val resendCooldownSeconds: Int
)

data class AuthSessionPayload(
    val userId: String,
    val email: String,
    val fullName: String,
    val username: String,
    val dateJoined: String,
    val accessToken: String,
    val refreshToken: String,
    val expiresAtEpochMs: Long,
    val refreshExpiresAtEpochMs: Long,
    val isNewUser: Boolean
)

interface AuthBackendTransport {
    suspend fun requestVerificationCode(email: String): Result<CodeRequestResult>
    suspend fun verifyCode(email: String, code: String): Result<AuthSessionPayload>
    suspend fun refreshSession(refreshToken: String): Result<AuthSessionPayload>
    suspend fun logout(refreshToken: String): Result<Unit>
}

/**
 * Production REST client communicating with the LinkUp OTP authentication backend over HTTPS.
 * Strictly avoids embedding any SMTP credentials or email API keys in the APK.
 */
class OkHttpAuthBackendTransport(
    private val baseUrlProvider: () -> String = { BuildConfig.LINKUP_AUTH_BASE_URL },
    private val client: OkHttpClient = defaultClient()
) : AuthBackendTransport {

    override suspend fun requestVerificationCode(email: String): Result<CodeRequestResult> {
        val body = JSONObject().put("email", email)
        return postJson("/api/auth/request-code", body) { json ->
            CodeRequestResult(
                email = json.optString("email", email).lowercase(),
                expiresInSeconds = json.optInt("expiresInSeconds", 300),
                resendCooldownSeconds = json.optInt("resendCooldownSeconds", 60)
            )
        }
    }

    override suspend fun verifyCode(email: String, code: String): Result<AuthSessionPayload> {
        val body = JSONObject()
            .put("email", email)
            .put("code", code)
        return postJson("/api/auth/verify-code", body) { json ->
            parseSessionPayload(json)
        }
    }

    override suspend fun refreshSession(refreshToken: String): Result<AuthSessionPayload> {
        val body = JSONObject().put("refreshToken", refreshToken)
        return postJson("/api/auth/refresh", body) { json ->
            parseSessionPayload(json)
        }
    }

    override suspend fun logout(refreshToken: String): Result<Unit> {
        val body = JSONObject().put("refreshToken", refreshToken)
        return postJson("/api/auth/logout", body, shortTimeout = true) { Unit }
    }

    private suspend fun <T> postJson(
        path: String,
        payload: JSONObject,
        shortTimeout: Boolean = false,
        parser: (JSONObject) -> T
    ): Result<T> = withContext(Dispatchers.IO) {
        val baseUrl = resolveValidBaseUrl()
            ?: return@withContext Result.failure(
                AuthApiException(
                    errorCode = AuthApiErrorCode.CONFIGURATION_REQUIRED,
                    message = "Authentication server URL is not configured. Configure LINKUP_AUTH_BASE_URL in AI Studio Secrets."
                )
            )

        val effectiveClient = if (shortTimeout) {
            client.newBuilder()
                .connectTimeout(4, TimeUnit.SECONDS)
                .readTimeout(4, TimeUnit.SECONDS)
                .writeTimeout(4, TimeUnit.SECONDS)
                .callTimeout(5, TimeUnit.SECONDS)
                .build()
        } else {
            client
        }

        val request = Request.Builder()
            .url("$baseUrl$path")
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .header("Accept", "application/json")
            .build()

        try {
            effectiveClient.newCall(request).execute().use { response ->
                val rawBody = response.body?.string().orEmpty()
                val json = try {
                    if (rawBody.isBlank()) JSONObject() else JSONObject(rawBody)
                } catch (_: Exception) {
                    JSONObject()
                }

                if (response.isSuccessful) {
                    return@withContext Result.success(parser(json))
                }

                val code = mapErrorCode(json.optString("errorCode", ""), response.code)
                val serverMessage = json.optString("message", "").trim()
                val userMessage = if (serverMessage.isNotBlank()) {
                    serverMessage
                } else {
                    defaultErrorMessage(code, response.code)
                }
                val retryAfter = if (json.has("retryAfterSeconds")) json.optInt("retryAfterSeconds") else null
                val remaining = if (json.has("remainingAttempts")) json.optInt("remainingAttempts") else null
                Result.failure(
                    AuthApiException(
                        errorCode = code,
                        message = userMessage,
                        retryAfterSeconds = retryAfter,
                        remainingAttempts = remaining
                    )
                )
            }
        } catch (e: SocketTimeoutException) {
            Result.failure(
                AuthApiException(
                    errorCode = AuthApiErrorCode.NETWORK_ERROR,
                    message = "Connection timed out. Check your internet connection and try again."
                )
            )
        } catch (e: IOException) {
            Result.failure(
                AuthApiException(
                    errorCode = AuthApiErrorCode.NETWORK_ERROR,
                    message = "Unable to reach the LinkUp authentication server. Check your internet connection."
                )
            )
        } catch (e: Exception) {
            Result.failure(
                AuthApiException(
                    errorCode = AuthApiErrorCode.UNKNOWN,
                    message = e.message?.takeIf { it.isNotBlank() }
                        ?: "Authentication failed unexpectedly. Please try again."
                )
            )
        }
    }

    private fun resolveValidBaseUrl(): String? {
        val raw = baseUrlProvider().trim().trimEnd('/')
        if (raw.isBlank()) return null
        val lower = raw.lowercase()
        val isHttps = lower.startsWith("https://")
        val isLocalLoopback = lower.startsWith("http://127.0.0.1") ||
            lower.startsWith("http://localhost") ||
            lower.startsWith("http://10.0.2.2")
        return if (isHttps || isLocalLoopback) raw else null
    }

    private fun parseSessionPayload(json: JSONObject): AuthSessionPayload {
        val userObj = json.optJSONObject("user") ?: JSONObject()
        val email = userObj.optString("email", "").trim().lowercase()
        val accessToken = json.optString("accessToken", "").trim()
        val refreshToken = json.optString("refreshToken", "").trim()
        if (email.isBlank() || accessToken.isBlank() || refreshToken.isBlank()) {
            throw AuthApiException(
                errorCode = AuthApiErrorCode.UNKNOWN,
                message = "Server returned an incomplete authentication session."
            )
        }
        return AuthSessionPayload(
            userId = userObj.optString("id", email),
            email = email,
            fullName = userObj.optString("fullName", email.substringBefore("@")),
            username = userObj.optString("username", email.substringBefore("@")),
            dateJoined = userObj.optString("dateJoined", "Nov 26, 2026"),
            accessToken = accessToken,
            refreshToken = refreshToken,
            expiresAtEpochMs = json.optLong("expiresAtEpochMs", System.currentTimeMillis() + 900_000L),
            refreshExpiresAtEpochMs = json.optLong(
                "refreshExpiresAtEpochMs",
                System.currentTimeMillis() + 30L * 24 * 60 * 60 * 1000
            ),
            isNewUser = json.optBoolean("isNewUser", false)
        )
    }

    private fun mapErrorCode(rawCode: String, httpStatus: Int): AuthApiErrorCode {
        return when (rawCode.uppercase()) {
            "INVALID_EMAIL" -> AuthApiErrorCode.INVALID_EMAIL
            "INVALID_CODE_FORMAT" -> AuthApiErrorCode.INVALID_CODE_FORMAT
            "INVALID_CODE" -> AuthApiErrorCode.INVALID_CODE
            "CODE_EXPIRED" -> AuthApiErrorCode.CODE_EXPIRED
            "CODE_INVALID_OR_USED" -> AuthApiErrorCode.CODE_INVALID_OR_USED
            "TOO_MANY_ATTEMPTS" -> AuthApiErrorCode.TOO_MANY_ATTEMPTS
            "RATE_LIMITED" -> AuthApiErrorCode.RATE_LIMITED
            "EMAIL_DELIVERY_FAILED" -> AuthApiErrorCode.EMAIL_DELIVERY_FAILED
            "SESSION_EXPIRED" -> AuthApiErrorCode.SESSION_EXPIRED
            else -> when (httpStatus) {
                400 -> AuthApiErrorCode.INVALID_EMAIL
                401 -> AuthApiErrorCode.INVALID_CODE
                429 -> AuthApiErrorCode.RATE_LIMITED
                502, 503, 504 -> AuthApiErrorCode.EMAIL_DELIVERY_FAILED
                else -> AuthApiErrorCode.UNKNOWN
            }
        }
    }

    private fun defaultErrorMessage(code: AuthApiErrorCode, status: Int): String {
        return when (code) {
            AuthApiErrorCode.INVALID_EMAIL -> "Please enter a valid email address."
            AuthApiErrorCode.INVALID_CODE_FORMAT -> "Enter the complete 8-digit verification code."
            AuthApiErrorCode.INVALID_CODE -> "Incorrect verification code. Please check your email and try again."
            AuthApiErrorCode.CODE_EXPIRED -> "This verification code has expired. Request a new code to continue."
            AuthApiErrorCode.CODE_INVALID_OR_USED -> "This verification code is no longer valid. Please request a new code."
            AuthApiErrorCode.TOO_MANY_ATTEMPTS -> "Too many incorrect attempts. Please request a new code later."
            AuthApiErrorCode.RATE_LIMITED -> "Please wait before requesting another code."
            AuthApiErrorCode.EMAIL_DELIVERY_FAILED -> "We couldn't send the verification email. Please try again."
            AuthApiErrorCode.SESSION_EXPIRED -> "Your session has expired. Please sign in again."
            AuthApiErrorCode.NETWORK_ERROR -> "Network error. Check your internet connection."
            AuthApiErrorCode.CONFIGURATION_REQUIRED -> "Authentication server URL is not configured."
            AuthApiErrorCode.UNKNOWN -> "Authentication error (HTTP $status). Please try again."
        }
    }

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .callTimeout(20, TimeUnit.SECONDS)
            .build()
    }
}
