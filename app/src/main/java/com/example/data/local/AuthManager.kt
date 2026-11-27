package com.example.data.local

import android.content.Context
import androidx.annotation.VisibleForTesting
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class UserAccount(
    val id: String = "",
    val email: String,
    val fullName: String,
    val username: String,
    val dateJoined: String,
    val isVerified: Boolean = true,
    val avatarRes: String = "img_pic_mountain"
)

sealed interface AuthSessionState {
    data object RestoringSession : AuthSessionState
    data class Unauthenticated(val message: String? = null) : AuthSessionState
    data class AwaitingVerification(
        val email: String,
        val expiresAtEpochMs: Long,
        val resendAvailableAtEpochMs: Long,
        val infoMessage: String? = null
    ) : AuthSessionState

    data class Authenticated(
        val user: UserAccount,
        val accessToken: String,
        val expiresAtEpochMs: Long
    ) : AuthSessionState

    data object Guest : AuthSessionState
}

val AuthSessionState.canAccessApp: Boolean
    get() = this is AuthSessionState.Authenticated || this is AuthSessionState.Guest

/**
 * Manages passwordless Gmail 8-digit OTP verification, encrypted session persistence,
 * proactive session refresh on expiration, and clean logout.
 */
class AuthManager(
    context: Context,
    private val transport: AuthBackendTransport = testTransportFactory?.invoke(context)
        ?: OkHttpAuthBackendTransport(),
    private val storage: AuthSessionStorage = AuthSessionStorage(context),
    private val nowProvider: () -> Long = { System.currentTimeMillis() }
) {

    private val _authState = MutableStateFlow<AuthSessionState>(AuthSessionState.Unauthenticated())
    val authState: StateFlow<AuthSessionState> = _authState.asStateFlow()

    private val _currentUser = MutableStateFlow<UserAccount?>(null)
    val currentUser: StateFlow<UserAccount?> = _currentUser.asStateFlow()

    private val _isIntroCompleted = MutableStateFlow(storage.isIntroCompleted())
    val isIntroCompleted: StateFlow<Boolean> = _isIntroCompleted.asStateFlow()

    private var pendingRefreshOnStartup = false

    init {
        restorePersistedSession()
    }

    private fun restorePersistedSession() {
        val persisted = storage.loadSession()
        if (persisted == null) {
            _currentUser.value = null
            _authState.value = if (storage.isGuestMode()) {
                AuthSessionState.Guest
            } else {
                AuthSessionState.Unauthenticated()
            }
            return
        }

        val now = nowProvider()
        if (now >= persisted.refreshExpiresAtEpochMs) {
            storage.clearSession()
            _currentUser.value = null
            _authState.value = AuthSessionState.Unauthenticated("Your session has expired. Please sign in again.")
            return
        }

        val user = persisted.toUserAccount()
        if (now + SESSION_REFRESH_BUFFER_MS < persisted.expiresAtEpochMs) {
            _currentUser.value = user
            _authState.value = AuthSessionState.Authenticated(
                user = user,
                accessToken = persisted.accessToken,
                expiresAtEpochMs = persisted.expiresAtEpochMs
            )
            pendingRefreshOnStartup = false
        } else {
            // Access token is expired or expiring immediately — require backend refresh before granting access
            _currentUser.value = null
            _authState.value = AuthSessionState.RestoringSession
            pendingRefreshOnStartup = true
        }
    }

    /**
     * Validates an email address and returns the normalized lowercase address, or null if invalid.
     */
    fun normalizeAndValidateEmail(rawEmail: String): String? {
        val clean = rawEmail.trim().lowercase()
        if (clean.isEmpty() || clean.length > 254) return null
        if (!EMAIL_REGEX.matches(clean)) return null
        return clean
    }

    /**
     * Step 1: Requests a server-generated 8-digit verification code sent to [rawEmail].
     */
    suspend fun requestVerificationCode(rawEmail: String): Result<AuthSessionState.AwaitingVerification> {
        val cleanEmail = normalizeAndValidateEmail(rawEmail)
            ?: return Result.failure(
                AuthApiException(
                    errorCode = AuthApiErrorCode.INVALID_EMAIL,
                    message = "Please enter a valid email address."
                )
            )

        val apiResult = transport.requestVerificationCode(cleanEmail)
        return apiResult.fold(
            onSuccess = { res ->
                val now = nowProvider()
                val state = AuthSessionState.AwaitingVerification(
                    email = res.email,
                    expiresAtEpochMs = now + res.expiresInSeconds * 1000L,
                    resendAvailableAtEpochMs = now + res.resendCooldownSeconds * 1000L,
                    infoMessage = null
                )
                _authState.value = state
                Result.success(state)
            },
            onFailure = { err ->
                val mapped = (err as? AuthApiException) ?: AuthApiException(
                    errorCode = AuthApiErrorCode.UNKNOWN,
                    message = err.message ?: "Could not send verification code."
                )
                Result.failure(mapped)
            }
        )
    }

    /**
     * Step 2: Verifies the 8-digit code with the backend and persists the resulting encrypted session.
     * Creates a new account automatically if the email is new, or signs into the existing account.
     */
    suspend fun verifyCode(rawEmail: String, rawCode: String): Result<UserAccount> {
        val cleanEmail = normalizeAndValidateEmail(rawEmail)
            ?: return Result.failure(
                AuthApiException(
                    errorCode = AuthApiErrorCode.INVALID_EMAIL,
                    message = "Please enter a valid email address."
                )
            )

        val cleanCode = rawCode.filter { it.isDigit() }
        if (cleanCode.length != OTP_LENGTH) {
            return Result.failure(
                AuthApiException(
                    errorCode = AuthApiErrorCode.INVALID_CODE_FORMAT,
                    message = "Please enter the complete 8-digit verification code."
                )
            )
        }

        val apiResult = transport.verifyCode(cleanEmail, cleanCode)
        return apiResult.fold(
            onSuccess = { payload ->
                val persisted = PersistedAuthSession(
                    userId = payload.userId,
                    email = payload.email,
                    fullName = payload.fullName.ifBlank { deriveNameFromEmail(payload.email) },
                    username = payload.username.ifBlank { payload.email.substringBefore("@") },
                    dateJoined = payload.dateJoined.ifBlank { formatDate(nowProvider()) },
                    accessToken = payload.accessToken,
                    refreshToken = payload.refreshToken,
                    expiresAtEpochMs = payload.expiresAtEpochMs,
                    refreshExpiresAtEpochMs = payload.refreshExpiresAtEpochMs
                )
                storage.saveSession(persisted)
                val user = persisted.toUserAccount()
                _currentUser.value = user
                _authState.value = AuthSessionState.Authenticated(
                    user = user,
                    accessToken = persisted.accessToken,
                    expiresAtEpochMs = persisted.expiresAtEpochMs
                )
                pendingRefreshOnStartup = false
                Result.success(user)
            },
            onFailure = { err ->
                val mapped = (err as? AuthApiException) ?: AuthApiException(
                    errorCode = AuthApiErrorCode.UNKNOWN,
                    message = err.message ?: "Verification failed. Please try again."
                )
                Result.failure(mapped)
            }
        )
    }

    /**
     * Checks session expiration and refreshes tokens transparently if needed.
     * If refresh fails or no valid session exists, clears stored tokens and transitions to Unauthenticated.
     */
    suspend fun ensureValidSession(): Boolean {
        val persisted = storage.loadSession()
        if (persisted == null) {
            if (storage.isGuestMode() || _authState.value is AuthSessionState.Guest) {
                _currentUser.value = null
                _authState.value = AuthSessionState.Guest
                return true
            }
            if (_authState.value is AuthSessionState.Authenticated ||
                _authState.value is AuthSessionState.RestoringSession
            ) {
                forceExpireSession("Please sign in with your email to continue.")
            }
            return false
        }

        val now = nowProvider()
        if (now >= persisted.refreshExpiresAtEpochMs) {
            forceExpireSession("Your session has expired. Please sign in again.")
            return false
        }

        val needsRefresh = pendingRefreshOnStartup || (now + SESSION_REFRESH_BUFFER_MS >= persisted.expiresAtEpochMs)
        if (!needsRefresh) {
            val user = persisted.toUserAccount()
            if (_authState.value !is AuthSessionState.Authenticated) {
                _currentUser.value = user
                _authState.value = AuthSessionState.Authenticated(
                    user = user,
                    accessToken = persisted.accessToken,
                    expiresAtEpochMs = persisted.expiresAtEpochMs
                )
            }
            return true
        }

        val refreshResult = transport.refreshSession(persisted.refreshToken)
        return refreshResult.fold(
            onSuccess = { payload ->
                val nextPersisted = PersistedAuthSession(
                    userId = payload.userId,
                    email = payload.email,
                    fullName = payload.fullName.ifBlank { persisted.fullName },
                    username = payload.username.ifBlank { persisted.username },
                    dateJoined = payload.dateJoined.ifBlank { persisted.dateJoined },
                    accessToken = payload.accessToken,
                    refreshToken = payload.refreshToken,
                    expiresAtEpochMs = payload.expiresAtEpochMs,
                    refreshExpiresAtEpochMs = payload.refreshExpiresAtEpochMs
                )
                storage.saveSession(nextPersisted)
                val user = nextPersisted.toUserAccount()
                _currentUser.value = user
                _authState.value = AuthSessionState.Authenticated(
                    user = user,
                    accessToken = nextPersisted.accessToken,
                    expiresAtEpochMs = nextPersisted.expiresAtEpochMs
                )
                pendingRefreshOnStartup = false
                true
            },
            onFailure = {
                forceExpireSession("Your session expired and could not be refreshed. Please sign in again.")
                false
            }
        )
    }

    fun backToEmailEntry() {
        _authState.value = AuthSessionState.Unauthenticated()
    }

    /**
     * Enters LinkUp in Guest mode without requiring Gmail verification.
     * Guest users can later sign in cleanly from Profile or Settings.
     */
    fun continueAsGuest() {
        storage.clearSession()
        storage.setGuestMode(true)
        pendingRefreshOnStartup = false
        _currentUser.value = null
        _authState.value = AuthSessionState.Guest
    }

    /**
     * Exits Guest mode and navigates back to the Gmail sign-in screen.
     */
    fun exitGuestToLogin() {
        storage.setGuestMode(false)
        pendingRefreshOnStartup = false
        _currentUser.value = null
        _authState.value = AuthSessionState.Unauthenticated()
    }

    /**
     * Ends the user's authenticated session, revokes backend token (best-effort),
     * clears all encrypted tokens from device storage, and returns to Login screen.
     */
    suspend fun logout() {
        val persisted = storage.loadSession()
        storage.clearSession()
        pendingRefreshOnStartup = false
        _currentUser.value = null
        _authState.value = AuthSessionState.Unauthenticated()
        if (persisted != null && persisted.refreshToken.isNotBlank()) {
            runCatching { transport.logout(persisted.refreshToken) }
        }
    }

    fun updateProfile(fullName: String, username: String): Result<UserAccount> {
        val persisted = storage.loadSession()
            ?: return Result.failure(IllegalStateException("No authenticated user session."))
        val cleanName = fullName.trim()
        val cleanUsername = username.trim().lowercase().removePrefix("@")
        if (cleanName.length < 2) {
            return Result.failure(IllegalArgumentException("Full name must be at least 2 characters."))
        }
        if (cleanUsername.length < 2) {
            return Result.failure(IllegalArgumentException("Username must be at least 2 characters."))
        }
        val updatedSession = persisted.copy(
            fullName = cleanName,
            username = cleanUsername
        )
        storage.saveSession(updatedSession)
        val user = updatedSession.toUserAccount()
        _currentUser.value = user
        if (_authState.value is AuthSessionState.Authenticated) {
            _authState.value = AuthSessionState.Authenticated(
                user = user,
                accessToken = updatedSession.accessToken,
                expiresAtEpochMs = updatedSession.expiresAtEpochMs
            )
        }
        return Result.success(user)
    }

    fun setIntroCompleted(completed: Boolean) {
        _isIntroCompleted.value = completed
        storage.setIntroCompleted(completed)
    }

    fun resetIntroForTesting() {
        _isIntroCompleted.value = false
        storage.setIntroCompleted(false)
    }

    private fun forceExpireSession(reason: String) {
        storage.clearSession()
        pendingRefreshOnStartup = false
        _currentUser.value = null
        _authState.value = AuthSessionState.Unauthenticated(reason)
    }

    private fun PersistedAuthSession.toUserAccount(): UserAccount = UserAccount(
        id = userId,
        email = email,
        fullName = fullName,
        username = username,
        dateJoined = dateJoined,
        isVerified = true,
        avatarRes = "img_pic_mountain"
    )

    private fun deriveNameFromEmail(email: String): String {
        val local = email.substringBefore("@")
        return local.split('.', '_', '-')
            .filter { it.isNotBlank() }
            .joinToString(" ") { part ->
                part.replaceFirstChar { ch -> ch.titlecase(Locale.getDefault()) }
            }
            .ifBlank { "LinkUp User" }
    }

    private fun formatDate(nowMs: Long): String {
        return SimpleDateFormat("MMM dd, yyyy", Locale.US).format(Date(nowMs))
    }

    companion object {
        const val OTP_LENGTH = 8
        private const val SESSION_REFRESH_BUFFER_MS = 30_000L
        private val EMAIL_REGEX = Regex(
            "^[A-Za-z0-9+._%\\-]{1,64}@[A-Za-z0-9][A-Za-z0-9\\-]{0,63}(\\.[A-Za-z0-9][A-Za-z0-9\\-]{0,63})+$"
        )

        @Volatile
        var testTransportFactory: ((Context) -> AuthBackendTransport)? = null

        @VisibleForTesting
        fun seedAuthenticatedSessionForTesting(
            context: Context,
            email: String = "tester@gmail.com",
            fullName: String = "LinkUp Tester",
            expiresInMs: Long = 3_600_000L
        ) {
            val now = System.currentTimeMillis()
            AuthSessionStorage(context).saveSession(
                PersistedAuthSession(
                    userId = "test-user-1",
                    email = email.trim().lowercase(),
                    fullName = fullName,
                    username = email.substringBefore("@"),
                    dateJoined = "Nov 26, 2026",
                    accessToken = "test-access-token",
                    refreshToken = "test-refresh-token",
                    expiresAtEpochMs = now + expiresInMs,
                    refreshExpiresAtEpochMs = now + 30L * 24 * 60 * 60 * 1000
                )
            )
        }
    }
}
