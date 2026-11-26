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

    fun getHardwareCapabilities(context: Context): BiometricHardwareCapabilities {
        testCapabilitiesOverride?.let { return it }

        val pm = context.packageManager
        val hasFingerprint = pm.hasSystemFeature(PackageManager.FEATURE_FINGERPRINT)
        val hasFace = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            pm.hasSystemFeature(PackageManager.FEATURE_FACE)

        val authenticators = BiometricManager.Authenticators.BIOMETRIC_STRONG or
            BiometricManager.Authenticators.BIOMETRIC_WEAK
        val canAuth = try {
            BiometricManager.from(context).canAuthenticate(authenticators)
        } catch (_: Throwable) {
            BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE
        }

        val enrolled = canAuth == BiometricManager.BIOMETRIC_SUCCESS
        val message = when (canAuth) {
            BiometricManager.BIOMETRIC_SUCCESS -> "Biometric credentials ready"
            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED ->
                "Biometric hardware detected, but no fingerprint or face is enrolled in Android Settings."
            BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE ->
                "Biometric sensor is currently unavailable."
            BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE ->
                "No biometric hardware present on this device."
            BiometricManager.BIOMETRIC_ERROR_SECURITY_UPDATE_REQUIRED ->
                "A system security update is required for biometric authentication."
            else -> "Biometric authentication is not supported on this device."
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

    fun checkAvailability(context: Context): BiometricCheckResult {
        val caps = getHardwareCapabilities(context)
        return if (caps.canUseAnyBiometric) {
            BiometricCheckResult.Available
        } else {
            BiometricCheckResult.Unavailable(caps.statusMessage)
        }
    }

    fun createBiometricEnrollIntent(): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Intent(Settings.ACTION_BIOMETRIC_ENROLL).apply {
                putExtra(
                    Settings.EXTRA_BIOMETRIC_AUTHENTICATORS_ALLOWED,
                    BiometricManager.Authenticators.BIOMETRIC_STRONG or
                        BiometricManager.Authenticators.BIOMETRIC_WEAK
                )
            }
        } else {
            Intent(Settings.ACTION_SECURITY_SETTINGS)
        }
    }

    fun authenticate(
        context: Context,
        title: String = "Unlock LinkUp Security",
        subtitle: String = "Confirm with Fingerprint or Face ID",
        negativeButtonText: String = "Cancel",
        onSuccess: () -> Unit,
        onError: (String) -> Unit,
        onCancel: () -> Unit = {}
    ) {
        when (val availability = checkAvailability(context)) {
            is BiometricCheckResult.Unavailable -> {
                onError(availability.reason)
                return
            }
            BiometricCheckResult.Available -> {}
        }

        testAuthenticateOverride?.let { override ->
            override(title, subtitle, onSuccess, onError, onCancel)
            return
        }

        val activity = findFragmentActivity(context)
        if (activity == null) {
            onError("Biometric prompt requires an active screen context.")
            return
        }

        val executor = ContextCompat.getMainExecutor(context)
        val prompt = BiometricPrompt(
            activity,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    onSuccess()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    when (errorCode) {
                        BiometricPrompt.ERROR_NEGATIVE_BUTTON,
                        BiometricPrompt.ERROR_USER_CANCELED,
                        BiometricPrompt.ERROR_CANCELED -> onCancel()
                        BiometricPrompt.ERROR_LOCKOUT ->
                            onError("Too many biometric attempts. Try again in 30 seconds.")
                        BiometricPrompt.ERROR_LOCKOUT_PERMANENT ->
                            onError("Biometrics locked by Android. Re-authenticate biometrics in device settings.")
                        else -> onError(errString.toString())
                    }
                }

                override fun onAuthenticationFailed() {
                    onError("Biometric not recognized. Try Fingerprint or Face ID again.")
                }
            }
        )

        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setNegativeButtonText(negativeButtonText)
            .setAllowedAuthenticators(
                BiometricManager.Authenticators.BIOMETRIC_STRONG or
                    BiometricManager.Authenticators.BIOMETRIC_WEAK
            )
            .build()

        prompt.authenticate(promptInfo)
    }
}
