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
}
