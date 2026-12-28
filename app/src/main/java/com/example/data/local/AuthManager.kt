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
    val accountNumber: Long = 0L,
    val email: String,
    val fullName: String,
    val username: String,
    val dateJoined: String,
    val isVerified: Boolean = true,
    val avatarRes: String = "img_pic_mountain"
) {
    /**
     * Six-digit leading-zero display format (e.g., "000001"), derived strictly from backend [accountNumber].
     * Display formatting only; never generates a local ID.
     */
    fun formattedAccountId(): String? =
        if (accountNumber > 0L) accountNumber.toString().padStart(6, '0') else null

    /**
     * Exact canonical numerical ID (e.g., "1", "2", "3") for clipboard copying.
     */
    fun exactNumericAccountId(): String? =
        if (accountNumber > 0L) accountNumber.toString() else null
}

sealed interface AuthSessionState {
    data object RestoringSession : AuthSessionState
    data class Unauthenticated(val message: String? = null) : AuthSessionState
    data class AwaitingVerification(
        val email: String,
        val expiresAtEpochMs: Long,
        val resendAvailableAtEpochMs: Long,
        val infoMessage: String? = null,
        val isRecoveryMode: Boolean = false
    ) : AuthSessionState

    data class DeviceConflict(
        val email: String,
        val message: String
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
 * Manages passwordless Gmail 8-digit OTP verification, strict single-device enforcement,
 * email-verified account recovery, encrypted session persistence, and proactive refresh.
 */
class AuthManager(
    context: Context,
    private val deviceIdentityProvider: DeviceIdentityProvider = DeviceIdentityProvider(context),
    private val transport: AuthBackendTransport = testTransportFactory?.invoke(context)
        ?: OkHttpAuthBackendTransport(
            deviceIdProvider = { deviceIdentityProvider.getOrCreateDeviceId() },
            deviceNameProvider = { deviceIdentityProvider.getDeviceDisplayName() }
        ),
    private val storage: AuthSessionStorage = AuthSessionStorage(context),
    private val nowProvider: () -> Long = { System.currentTimeMillis() }
) {

    private val appContext = context.applicationContext
    private val _authState = MutableStateFlow<AuthSessionState>(AuthSessionState.Unauthenticated())
    val authState: StateFlow<AuthSessionState> = _authState.asStateFlow()

    private val _currentUser = MutableStateFlow<UserAccount?>(null)
    val currentUser: StateFlow<UserAccount?> = _currentUser.asStateFlow()

    private val _isIntroCompleted = MutableStateFlow(storage.isIntroCompleted())
    val isIntroCompleted: StateFlow<Boolean> = _isIntroCompleted.asStateFlow()

    private var pendingRefreshOnStartup = false

    init {
        // Ensure device installation identifier is initialized early per installation
        deviceIdentityProvider.getOrCreateDeviceId()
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
            pendingRefreshOnStartup = persisted.accountNumber <= 0L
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
                    infoMessage = null,
                    isRecoveryMode = false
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
     * Starts secure account recovery by sending an 8-digit recovery code to the registered email.
     */
    suspend fun requestRecoveryCode(rawEmail: String): Result<AuthSessionState.AwaitingVerification> {
        val cleanEmail = normalizeAndValidateEmail(rawEmail)
            ?: return Result.failure(
                AuthApiException(
                    errorCode = AuthApiErrorCode.INVALID_EMAIL,
                    message = "Please enter a valid email address."
                )
            )

        val apiResult = transport.requestRecoveryCode(cleanEmail)
        return apiResult.fold(
            onSuccess = { res ->
                val now = nowProvider()
                val state = AuthSessionState.AwaitingVerification(
                    email = res.email,
                    expiresAtEpochMs = now + res.expiresInSeconds * 1000L,
                    resendAvailableAtEpochMs = now + res.resendCooldownSeconds * 1000L,
                    infoMessage = "Recovery code sent to ${res.email}. Verifying will release your previous device.",
                    isRecoveryMode = true
                )
                _authState.value = state
                Result.success(state)
            },
            onFailure = { err ->
                val mapped = (err as? AuthApiException) ?: AuthApiException(
                    errorCode = AuthApiErrorCode.UNKNOWN,
                    message = err.message ?: "Could not send recovery verification code."
                )
                Result.failure(mapped)
            }
        )
    }

    /**
     * Step 2: Verifies the 8-digit code with the backend and persists the resulting encrypted session.
     * Enforces backend single-device policy; if active on another device, transitions to DeviceConflict
     * so the user can either log out from the prior device or run email-verified recovery.
     */
    suspend fun verifyCode(rawEmail: String, rawCode: String): Result<UserAccount> {
        val isRecovery = (_authState.value as? AuthSessionState.AwaitingVerification)?.isRecoveryMode == true
        return verifyCodeInternal(rawEmail, rawCode, isRecovery)
    }

    suspend fun verifyRecoveryCode(rawEmail: String, rawCode: String): Result<UserAccount> {
        return verifyCodeInternal(rawEmail, rawCode, isRecovery = true)
    }

    private suspend fun verifyCodeInternal(
        rawEmail: String,
        rawCode: String,
        isRecovery: Boolean
    ): Result<UserAccount> {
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

        val apiResult = if (isRecovery) {
            transport.verifyRecoveryCode(cleanEmail, cleanCode)
        } else {
            transport.verifyCode(cleanEmail, cleanCode)
        }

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
                    refreshExpiresAtEpochMs = payload.refreshExpiresAtEpochMs,
                    accountNumber = payload.accountNumber.coerceAtLeast(0L)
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
                if (mapped.errorCode == AuthApiErrorCode.DEVICE_ALREADY_ACTIVE) {
                    _authState.value = AuthSessionState.DeviceConflict(
                        email = cleanEmail,
                        message = SINGLE_DEVICE_BLOCK_MESSAGE
                    )
                }
                Result.failure(mapped)
            }
        )
    }

    /**
     * Links a verified Firebase Google Sign-In user into LinkUp's authenticated session state
     * without disturbing backend Email OTP single-device sessions when already signed in.
     */
    fun completeFirebaseGoogleSignIn(
        firebaseUid: String,
        email: String?,
        displayName: String?
    ): UserAccount {
        val now = nowProvider()
        val resolvedEmail = email?.trim()?.lowercase()?.takeIf { it.isNotBlank() }
            ?: "${firebaseUid.take(12)}@google.user"
        val resolvedName = displayName?.trim()?.takeIf { it.isNotBlank() }
            ?: deriveNameFromEmail(resolvedEmail)
        val persisted = PersistedAuthSession(
            userId = firebaseUid,
            email = resolvedEmail,
            fullName = resolvedName,
            username = resolvedEmail.substringBefore("@"),
            dateJoined = formatDate(now),
            accessToken = "$FIREBASE_GOOGLE_TOKEN_PREFIX$firebaseUid",
            refreshToken = "$FIREBASE_GOOGLE_TOKEN_PREFIX$firebaseUid",
            expiresAtEpochMs = now + 24L * 60L * 60L * 1000L,
            refreshExpiresAtEpochMs = now + 30L * 24L * 60L * 60L * 1000L,
            accountNumber = 0L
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
        return user
    }

    /**
     * Checks session expiration and validates/refreshes active device registration.
     * - Expired or revoked sessions are strictly cleared and blocked.
     * - Valid sessions work offline cleanly when the backend is unreachable.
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
        if (persisted.refreshToken.startsWith(FIREBASE_GOOGLE_TOKEN_PREFIX)) {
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
        if (now >= persisted.refreshExpiresAtEpochMs) {
            forceExpireSession("Your session has expired. Please sign in again.")
            return false
        }

        val isAccessTokenExpired = now + SESSION_REFRESH_BUFFER_MS >= persisted.expiresAtEpochMs
        val needsRefresh = pendingRefreshOnStartup || isAccessTokenExpired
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
            // Online check: catch server-side revocation (e.g., recovered on another device) without breaking offline usage
            val validation = transport.validateActiveSession(persisted.refreshToken)
            val failure = validation.exceptionOrNull() as? AuthApiException
            if (failure != null &&
                (failure.errorCode == AuthApiErrorCode.DEVICE_SESSION_REVOKED ||
                    failure.errorCode == AuthApiErrorCode.SESSION_EXPIRED)
            ) {
                forceExpireSession(failure.message)
                return false
            }
            return true
        }

        val refreshResult = transport.refreshSession(persisted.refreshToken)
        return refreshResult.fold(
            onSuccess = { payload ->
                val resolvedAccountNumber = if (payload.accountNumber > 0L) {
                    payload.accountNumber
                } else {
                    persisted.accountNumber
                }
                val nextPersisted = PersistedAuthSession(
                    userId = payload.userId,
                    email = payload.email,
                    fullName = persisted.fullName.ifBlank { payload.fullName },
                    username = persisted.username.ifBlank { payload.username },
                    dateJoined = payload.dateJoined.ifBlank { persisted.dateJoined },
                    accessToken = payload.accessToken,
                    refreshToken = payload.refreshToken,
                    expiresAtEpochMs = payload.expiresAtEpochMs,
                    refreshExpiresAtEpochMs = payload.refreshExpiresAtEpochMs,
                    accountNumber = resolvedAccountNumber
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
            onFailure = { err ->
                val apiErr = err as? AuthApiException
                val isOfflineTransient =
                    apiErr?.errorCode == AuthApiErrorCode.NETWORK_ERROR ||
                        apiErr?.errorCode == AuthApiErrorCode.CONFIGURATION_REQUIRED
                if (isOfflineTransient && !isAccessTokenExpired) {
                    // Token wasn't expired yet (was only missing accountNumber backfill); stay usable offline
                    val user = persisted.toUserAccount()
                    _currentUser.value = user
                    _authState.value = AuthSessionState.Authenticated(
                        user = user,
                        accessToken = persisted.accessToken,
                        expiresAtEpochMs = persisted.expiresAtEpochMs
                    )
                    pendingRefreshOnStartup = true
                    true
                } else {
                    val reason = if (apiErr?.errorCode == AuthApiErrorCode.DEVICE_SESSION_REVOKED) {
                        apiErr.message
                    } else {
                        "Your session expired and could not be refreshed. Please sign in again."
                    }
                    forceExpireSession(reason)
                    false
                }
            }
        )
    }

    fun backToEmailEntry() {
        _authState.value = AuthSessionState.Unauthenticated()
    }

    fun continueAsGuest() {
        storage.clearSession()
        storage.setGuestMode(true)
        pendingRefreshOnStartup = false
        _currentUser.value = null
        _authState.value = AuthSessionState.Guest
        VaultManager.bumpEntitlementVersion()
        com.example.widget.TasksWidgetUpdater.refreshAllWidgetsAsync(appContext)
        com.example.widget.BlockNoteWidgetUpdater.refreshAllWidgetsAsync(appContext)
    }

    fun exitGuestToLogin() {
        storage.setGuestMode(false)
        pendingRefreshOnStartup = false
        _currentUser.value = null
        _authState.value = AuthSessionState.Unauthenticated()
        VaultManager.bumpEntitlementVersion()
        com.example.widget.TasksWidgetUpdater.refreshAllWidgetsAsync(appContext)
        com.example.widget.BlockNoteWidgetUpdater.refreshAllWidgetsAsync(appContext)
    }

    /**
     * Ends the user's authenticated session, releases the active-device lock on the backend,
     * clears all encrypted tokens from device storage, and returns to Login screen.
     */
    suspend fun logout() {
        val persisted = storage.loadSession()
        storage.clearSession()
        pendingRefreshOnStartup = false
        _currentUser.value = null
        _authState.value = AuthSessionState.Unauthenticated()
        VaultManager.bumpEntitlementVersion()
        com.example.widget.TasksWidgetUpdater.refreshAllWidgetsAsync(appContext)
        com.example.widget.BlockNoteWidgetUpdater.refreshAllWidgetsAsync(appContext)
        if (persisted != null &&
            persisted.refreshToken.isNotBlank() &&
            !persisted.refreshToken.startsWith(FIREBASE_GOOGLE_TOKEN_PREFIX)
        ) {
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
        // Account ID (userId & accountNumber) are immutable and cannot be modified on device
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
        accountNumber = accountNumber,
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
        const val SINGLE_DEVICE_BLOCK_MESSAGE =
            "This account is already active on another device. Log out from your previous device before signing in here."
        private const val FIREBASE_GOOGLE_TOKEN_PREFIX = "firebase_google:"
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
            expiresInMs: Long = 3_600_000L,
            accountNumber: Long = 1L
        ) {
            val now = System.currentTimeMillis()
            val storage = AuthSessionStorage(context)
            storage.setIntroCompleted(true)
            storage.saveSession(
                PersistedAuthSession(
                    userId = "test-user-1",
                    email = email.trim().lowercase(),
                    fullName = fullName,
                    username = email.substringBefore("@"),
                    dateJoined = "Nov 26, 2026",
                    accessToken = "test-access-token",
                    refreshToken = "test-refresh-token",
                    expiresAtEpochMs = now + expiresInMs,
                    refreshExpiresAtEpochMs = now + 30L * 24 * 60 * 60 * 1000,
                    accountNumber = accountNumber
                )
            )
        }
    }
}
