package com.example.util

import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.example.R

sealed class BiometricCheckResult {
    data object Available : BiometricCheckResult()
    data class Unavailable(val reason: String) : BiometricCheckResult()
}

data class BiometricHardwareCapabilities(
    val hasFingerprintHardware: Boolean,
    val hasFaceHardware: Boolean,
    val isBiometricEnrolled: Boolean,
    val statusMessage: String,
    val rawCanAuthenticateResult: Int
) {
    val hasAnyHardware: Boolean
        get() = hasFingerprintHardware || hasFaceHardware

    val canUseFingerprint: Boolean
        get() = hasFingerprintHardware && isBiometricEnrolled

    val canUseFace: Boolean
        get() = hasFaceHardware && isBiometricEnrolled

    val canUseAnyBiometric: Boolean
        get() = isBiometricEnrolled && (hasAnyHardware || rawCanAuthenticateResult == BiometricManager.BIOMETRIC_SUCCESS)
}

sealed class StrongFingerprintStatus {
    data object Ready : StrongFingerprintStatus()
    data object NoHardware : StrongFingerprintStatus()
    data object NoneEnrolled : StrongFingerprintStatus()
    data object HardwareUnavailable : StrongFingerprintStatus()
    data object SecurityUpdateRequired : StrongFingerprintStatus()
    data class Unsupported(val reason: String) : StrongFingerprintStatus()

    val isReady: Boolean
        get() = this is Ready
}

sealed class StrongFingerprintAuthResult {
    data class Succeeded(val cipher: javax.crypto.Cipher?) : StrongFingerprintAuthResult()
    data object Cancelled : StrongFingerprintAuthResult()
    data class Failed(val message: String, val isLockout: Boolean = false, val isPermanentLockout: Boolean = false, val errorCode: Int = 0) : StrongFingerprintAuthResult()
}

object BiometricAuthHelper {

    @Volatile
    var testCapabilitiesOverride: BiometricHardwareCapabilities? = null

    @Volatile
    var testAuthenticateOverride: ((
        title: String,
        subtitle: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit,
        onCancel: () -> Unit
    ) -> Unit)? = null

    @Volatile
    var testStrongFingerprintStatusOverride: StrongFingerprintStatus? = null

    @Volatile
    var testStrongAuthenticateOverride: ((
        title: String,
        subtitle: String,
        cipher: javax.crypto.Cipher?,
        onResult: (StrongFingerprintAuthResult) -> Unit
    ) -> Unit)? = null

    fun findFragmentActivity(context: Context): FragmentActivity? {
        var current: Context? = context
        while (current is ContextWrapper) {
            if (current is FragmentActivity) return current
            current = current.baseContext
        }
        return null
    }

    fun getHardwareCapabilities(
        context: Context,
        allowDeviceCredential: Boolean = false
    ): BiometricHardwareCapabilities {
        testCapabilitiesOverride?.let { return it }

        val pm = context.packageManager
        val hasFingerprint = pm.hasSystemFeature(PackageManager.FEATURE_FINGERPRINT)
        val hasFace = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            pm.hasSystemFeature(PackageManager.FEATURE_FACE)

        val authenticators = if (allowDeviceCredential && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            BiometricManager.Authenticators.BIOMETRIC_STRONG or
                BiometricManager.Authenticators.BIOMETRIC_WEAK or
                BiometricManager.Authenticators.DEVICE_CREDENTIAL
        } else {
            BiometricManager.Authenticators.BIOMETRIC_STRONG or
                BiometricManager.Authenticators.BIOMETRIC_WEAK
        }
        val canAuth = try {
            BiometricManager.from(context).canAuthenticate(authenticators)
        } catch (_: Throwable) {
            BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE
        }

        val localized = LocaleHelper.withPersistedLocale(context)
        val enrolled = canAuth == BiometricManager.BIOMETRIC_SUCCESS
        val message = when (canAuth) {
            BiometricManager.BIOMETRIC_SUCCESS -> localized.getString(R.string.bio_status_ready)
            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED ->
                localized.getString(R.string.bio_status_none_enrolled)
            BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE ->
                localized.getString(R.string.bio_status_hw_unavailable)
            BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE ->
                localized.getString(R.string.bio_status_no_hardware)
            BiometricManager.BIOMETRIC_ERROR_SECURITY_UPDATE_REQUIRED ->
                localized.getString(R.string.bio_status_sec_update)
            else -> localized.getString(R.string.bio_status_unsupported)
        }

        return BiometricHardwareCapabilities(
            hasFingerprintHardware = hasFingerprint &&
                canAuth != BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE,
            hasFaceHardware = hasFace &&
                canAuth != BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE,
            isBiometricEnrolled = enrolled,
            statusMessage = message,
            rawCanAuthenticateResult = canAuth
        )
    }

    fun checkAvailability(
        context: Context,
        allowDeviceCredential: Boolean = false
    ): BiometricCheckResult {
        val caps = getHardwareCapabilities(context, allowDeviceCredential)
        if (caps.canUseAnyBiometric) return BiometricCheckResult.Available
        if (allowDeviceCredential) {
            val km = context.getSystemService(Context.KEYGUARD_SERVICE) as? android.app.KeyguardManager
            if (km?.isDeviceSecure == true) {
                return BiometricCheckResult.Available
            }
        }
        return BiometricCheckResult.Unavailable(caps.statusMessage)
    }

    fun createBiometricEnrollIntent(): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Intent(Settings.ACTION_BIOMETRIC_ENROLL).apply {
                putExtra(
                    Settings.EXTRA_BIOMETRIC_AUTHENTICATORS_ALLOWED,
                    BiometricManager.Authenticators.BIOMETRIC_STRONG or
                        BiometricManager.Authenticators.BIOMETRIC_WEAK or
                        BiometricManager.Authenticators.DEVICE_CREDENTIAL
                )
            }
        } else {
            Intent(Settings.ACTION_SECURITY_SETTINGS)
        }
    }

    fun authenticate(
        context: Context,
        title: String? = null,
        subtitle: String? = null,
        negativeButtonText: String? = null,
        allowDeviceCredential: Boolean = false,
        onSuccess: () -> Unit,
        onError: (String) -> Unit,
        onCancel: () -> Unit = {}
    ) {
        val localized = LocaleHelper.withPersistedLocale(context)
        val effectiveTitle = title ?: localized.getString(R.string.bio_default_title)
        val effectiveSubtitle = subtitle ?: localized.getString(R.string.bio_default_subtitle)
        val effectiveNegative = negativeButtonText ?: localized.getString(R.string.action_cancel)

        if (testAuthenticateOverride == null) {
            when (val availability = checkAvailability(context, allowDeviceCredential)) {
                is BiometricCheckResult.Unavailable -> {
                    onError(availability.reason)
                    return
                }
                BiometricCheckResult.Available -> {}
            }
        }

        testAuthenticateOverride?.let { override ->
            override(effectiveTitle, effectiveSubtitle, onSuccess, onError, onCancel)
            return
        }

        val activity = findFragmentActivity(context)
        if (activity == null) {
            onError(localized.getString(R.string.bio_err_no_activity))
            return
        }

        val settled = java.util.concurrent.atomic.AtomicBoolean(false)
        val wrappedSuccess: () -> Unit = {
            if (settled.compareAndSet(false, true)) {
                onSuccess()
            }
        }
        val wrappedCancel: () -> Unit = {
            if (settled.compareAndSet(false, true)) {
                onCancel()
            }
        }
        val wrappedTerminalError: (String) -> Unit = { message ->
            if (settled.compareAndSet(false, true)) {
                onError(message)
            }
        }

        val executor = ContextCompat.getMainExecutor(context)
        val prompt = BiometricPrompt(
            activity,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    wrappedSuccess()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    when (errorCode) {
                        BiometricPrompt.ERROR_NEGATIVE_BUTTON,
                        BiometricPrompt.ERROR_USER_CANCELED,
                        BiometricPrompt.ERROR_CANCELED -> wrappedCancel()
                        BiometricPrompt.ERROR_LOCKOUT ->
                            wrappedTerminalError(localized.getString(R.string.bio_err_lockout))
                        BiometricPrompt.ERROR_LOCKOUT_PERMANENT ->
                            wrappedTerminalError(localized.getString(R.string.bio_err_lockout_perm))
                        else -> wrappedTerminalError(errString.toString())
                    }
                }

                override fun onAuthenticationFailed() {
                    // Non-terminal retry failure inside BiometricPrompt: notify UI without closing/unlocking
                    if (!settled.get()) {
                        onError(localized.getString(R.string.bio_err_failed))
                    }
                }
            }
        )

        val promptBuilder = BiometricPrompt.PromptInfo.Builder()
            .setTitle(effectiveTitle)
            .setSubtitle(effectiveSubtitle)

        if (allowDeviceCredential) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                promptBuilder.setAllowedAuthenticators(
                    BiometricManager.Authenticators.BIOMETRIC_STRONG or
                        BiometricManager.Authenticators.BIOMETRIC_WEAK or
                        BiometricManager.Authenticators.DEVICE_CREDENTIAL
                )
            } else {
                @Suppress("DEPRECATION")
                promptBuilder.setDeviceCredentialAllowed(true)
            }
        } else {
            promptBuilder
                .setNegativeButtonText(effectiveNegative)
                .setAllowedAuthenticators(
                    BiometricManager.Authenticators.BIOMETRIC_STRONG or
                        BiometricManager.Authenticators.BIOMETRIC_WEAK
                )
        }

        prompt.authenticate(promptBuilder.build())
    }

    /**
     * Checks strictly for BIOMETRIC_STRONG capability paired with fingerprint hardware.
     * Never accepts BIOMETRIC_WEAK or DEVICE_CREDENTIAL (PIN, pattern, or password).
     */
    fun getStrongFingerprintStatus(context: Context): StrongFingerprintStatus {
        testStrongFingerprintStatusOverride?.let { return it }

        val pm = context.packageManager
        val hasFingerprintHardware = pm.hasSystemFeature(PackageManager.FEATURE_FINGERPRINT)
        if (!hasFingerprintHardware) {
            return StrongFingerprintStatus.NoHardware
        }

        val canAuth = try {
            BiometricManager.from(context)
                .canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG)
        } catch (_: Throwable) {
            return StrongFingerprintStatus.Unsupported("Strong biometric authentication is unavailable on this device.")
        }

        return when (canAuth) {
            BiometricManager.BIOMETRIC_SUCCESS -> StrongFingerprintStatus.Ready
            BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE -> StrongFingerprintStatus.NoHardware
            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> StrongFingerprintStatus.NoneEnrolled
            BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE -> StrongFingerprintStatus.HardwareUnavailable
            BiometricManager.BIOMETRIC_ERROR_SECURITY_UPDATE_REQUIRED -> StrongFingerprintStatus.SecurityUpdateRequired
            else -> StrongFingerprintStatus.Unsupported("Strong fingerprint authentication is not supported on this device.")
        }
    }

    /**
     * Opens system biometric enrollment strictly scoped to BIOMETRIC_STRONG.
     */
    fun createStrongFingerprintEnrollIntent(): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Intent(Settings.ACTION_BIOMETRIC_ENROLL).apply {
                putExtra(
                    Settings.EXTRA_BIOMETRIC_AUTHENTICATORS_ALLOWED,
                    BiometricManager.Authenticators.BIOMETRIC_STRONG
                )
            }
        } else {
            Intent(Settings.ACTION_SECURITY_SETTINGS)
        }
    }

    /**
     * Prompts exclusively with BIOMETRIC_STRONG (never BIOMETRIC_WEAK, never DEVICE_CREDENTIAL).
     * When [cipher] is provided, wraps it in a BiometricPrompt.CryptoObject so Android Keystore
     * unlocks the cryptographic key only upon successful strong biometric verification.
     */
    fun authenticateStrongFingerprint(
        context: Context,
        title: String,
        subtitle: String,
        negativeButtonText: String,
        cipher: javax.crypto.Cipher? = null,
        onRetryMessage: ((String) -> Unit)? = null,
        onResult: (StrongFingerprintAuthResult) -> Unit
    ) {
        val localized = LocaleHelper.withPersistedLocale(context)

        testStrongAuthenticateOverride?.let { override ->
            override(title, subtitle, cipher, onResult)
            return
        }

        when (val status = getStrongFingerprintStatus(context)) {
            StrongFingerprintStatus.Ready -> {}
            StrongFingerprintStatus.NoHardware -> {
                onResult(StrongFingerprintAuthResult.Failed("This device does not have fingerprint hardware required for Crypted."))
                return
            }
            StrongFingerprintStatus.NoneEnrolled -> {
                onResult(StrongFingerprintAuthResult.Failed("No fingerprint is enrolled. Please set up a fingerprint in device Settings."))
                return
            }
            StrongFingerprintStatus.HardwareUnavailable -> {
                onResult(StrongFingerprintAuthResult.Failed("Fingerprint sensor is temporarily unavailable. Please try again."))
                return
            }
            StrongFingerprintStatus.SecurityUpdateRequired -> {
                onResult(StrongFingerprintAuthResult.Failed("A security update is required before fingerprint authentication can be used."))
                return
            }
            is StrongFingerprintStatus.Unsupported -> {
                onResult(StrongFingerprintAuthResult.Failed(status.reason))
                return
            }
        }

        val activity = findFragmentActivity(context)
        if (activity == null) {
            onResult(StrongFingerprintAuthResult.Failed(localized.getString(R.string.bio_err_no_activity)))
            return
        }

        val settled = java.util.concurrent.atomic.AtomicBoolean(false)
        val executor = ContextCompat.getMainExecutor(context)
        val prompt = BiometricPrompt(
            activity,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    if (settled.compareAndSet(false, true)) {
                        val authedCipher = result.cryptoObject?.cipher
                        if (cipher != null && authedCipher == null) {
                            onResult(
                                StrongFingerprintAuthResult.Failed(
                                    "Hardware-backed fingerprint authentication did not return an unlocked key."
                                )
                            )
                        } else {
                            onResult(StrongFingerprintAuthResult.Succeeded(authedCipher))
                        }
                    }
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    if (!settled.compareAndSet(false, true)) return
                    when (errorCode) {
                        BiometricPrompt.ERROR_NEGATIVE_BUTTON,
                        BiometricPrompt.ERROR_USER_CANCELED,
                        BiometricPrompt.ERROR_CANCELED -> {
                            onResult(StrongFingerprintAuthResult.Cancelled)
                        }
                        BiometricPrompt.ERROR_LOCKOUT -> {
                            onResult(
                                StrongFingerprintAuthResult.Failed(
                                    message = "Too many failed fingerprint attempts. Wait a moment and try again.",
                                    isLockout = true,
                                    errorCode = errorCode
                                )
                            )
                        }
                        BiometricPrompt.ERROR_LOCKOUT_PERMANENT -> {
                            onResult(
                                StrongFingerprintAuthResult.Failed(
                                    message = "Fingerprint sensor is locked by Android after too many failed attempts.",
                                    isLockout = true,
                                    isPermanentLockout = true,
                                    errorCode = errorCode
                                )
                            )
                        }
                        BiometricPrompt.ERROR_NO_BIOMETRICS -> {
                            onResult(
                                StrongFingerprintAuthResult.Failed(
                                    message = "No fingerprint is enrolled. Please add a fingerprint in device Settings.",
                                    errorCode = errorCode
                                )
                            )
                        }
                        BiometricPrompt.ERROR_HW_UNAVAILABLE,
                        BiometricPrompt.ERROR_HW_NOT_PRESENT -> {
                            onResult(
                                StrongFingerprintAuthResult.Failed(
                                    message = "Fingerprint hardware is unavailable.",
                                    errorCode = errorCode
                                )
                            )
                        }
                        else -> {
                            onResult(
                                StrongFingerprintAuthResult.Failed(
                                    message = errString.toString().ifBlank { "Fingerprint authentication failed." },
                                    errorCode = errorCode
                                )
                            )
                        }
                    }
                }

                override fun onAuthenticationFailed() {
                    if (!settled.get()) {
                        onRetryMessage?.invoke("Fingerprint not recognized. Try again.")
                    }
                }
            }
        )

        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setNegativeButtonText(negativeButtonText)
            .setConfirmationRequired(true)
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
            .build()

        if (cipher != null) {
            prompt.authenticate(promptInfo, BiometricPrompt.CryptoObject(cipher))
        } else {
            prompt.authenticate(promptInfo)
        }
    }
}
