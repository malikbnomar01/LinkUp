package com.example.crypted.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EnhancedEncryption
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.crypted.crypto.CryptedCryptoEngine
import com.example.crypted.data.CryptedRepository
import com.example.crypted.model.CryptedSettings
import com.example.ui.components.glassmorphicSurface
import com.example.ui.screens.toolpages.ToolPageLayout
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.LocalIsGoldenTheme
import com.example.util.BiometricAuthHelper
import com.example.util.LocalAppPreferences
import com.example.util.StrongFingerprintAuthResult
import com.example.util.StrongFingerprintStatus
import kotlinx.coroutines.launch

/**
 * Strictly fingerprint-only authentication and first-time setup gate for CRYPTED.
 *
 * Security invariants:
 * - Uses Android BiometricPrompt with BIOMETRIC_STRONG ONLY.
 * - Never offers PIN, password, pattern, recovery code, or device-credential fallback.
 * - Unlocks/wraps the Android Keystore master key via BiometricPrompt.CryptoObject.
 * - Back or Cancel always exits CRYPTED completely and never grants access.
 * - If fingerprint enrollment changes and invalidates the Keystore key, encrypted blobs are
 *   preserved intact and never silently wiped or downgraded.
 */
@Composable
fun CryptedAuthScreen(
    repository: CryptedRepository,
    settings: CryptedSettings,
    onAuthenticated: () -> Unit,
    onExit: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    // Back ALWAYS exits CRYPTED; never bypasses fingerprint verification
    BackHandler { onExit() }

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val isDark = LocalIsDarkTheme.current
    val isGolden = LocalIsGoldenTheme.current
    val visualPrefs = LocalAppPreferences.current
    val accent = MaterialTheme.colorScheme.primary
    val onAccent = MaterialTheme.colorScheme.onPrimary

    val isExistingVault = settings.isConfigured || repository.hasWrappedMasterKey()

    var fpStatus by remember { mutableStateOf(BiometricAuthHelper.getStrongFingerprintStatus(context)) }
    var isAuthenticating by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var isErrorState by remember { mutableStateOf(false) }
    var isLockedOut by remember { mutableStateOf(false) }
    var isKeyInvalidated by remember { mutableStateOf(false) }
    var showReinitConfirm by remember { mutableStateOf(false) }
    var hasAutoPrompted by remember { mutableStateOf(false) }

    // Re-check fingerprint enrollment whenever returning from Android Settings
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                fpStatus = BiometricAuthHelper.getStrongFingerprintStatus(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun launchFingerprintFlow() {
        val currentStatus = BiometricAuthHelper.getStrongFingerprintStatus(context)
        fpStatus = currentStatus
        if (!currentStatus.isReady) {
            isErrorState = true
            statusMessage = when (currentStatus) {
                StrongFingerprintStatus.NoHardware ->
                    "This device does not have fingerprint hardware. Crypted requires strong fingerprint authentication."
                StrongFingerprintStatus.NoneEnrolled ->
                    "No fingerprint is enrolled on this device. Set up a fingerprint in Android Settings to open Crypted."
                StrongFingerprintStatus.HardwareUnavailable ->
                    "The fingerprint sensor is temporarily unavailable. Please try again."
                StrongFingerprintStatus.SecurityUpdateRequired ->
                    "A device security update is required before fingerprint authentication can be used."
                is StrongFingerprintStatus.Unsupported -> currentStatus.reason
                StrongFingerprintStatus.Ready -> null
            }
            return
        }

        statusMessage = null
        isErrorState = false
        isLockedOut = false
        isKeyInvalidated = false
        isAuthenticating = true

        if (isExistingVault) {
            when (val cipherRes = repository.crypto.createUnwrapCipher(repository.vaultDir)) {
                CryptedCryptoEngine.KeyCipherResult.KeyMissing -> {
                    isAuthenticating = false
                    isErrorState = true
                    statusMessage = "Vault encryption key record is missing. Existing encrypted files were kept untouched."
                }
                CryptedCryptoEngine.KeyCipherResult.KeyInvalidated -> {
                    isAuthenticating = false
                    isKeyInvalidated = true
                    isErrorState = true
                    statusMessage = "Your device fingerprints changed, so Android invalidated the previous Crypted security key. Existing encrypted files have NOT been deleted."
                }
                is CryptedCryptoEngine.KeyCipherResult.Error -> {
                    isAuthenticating = false
                    isErrorState = true
                    statusMessage = cipherRes.message
                }
                is CryptedCryptoEngine.KeyCipherResult.Ready -> {
                    BiometricAuthHelper.authenticateStrongFingerprint(
                        context = context,
                        title = "Unlock CRYPTED",
                        subtitle = "Verify your fingerprint to open encrypted storage",
                        negativeButtonText = "Cancel",
                        cipher = cipherRes.cipher,
                        onRetryMessage = { msg ->
                            isErrorState = true
                            statusMessage = msg
                        },
                        onResult = { result ->
                            when (result) {
                                is StrongFingerprintAuthResult.Succeeded -> {
                                    val authedCipher = result.cipher
                                    if (authedCipher == null) {
                                        isAuthenticating = false
                                        isErrorState = true
                                        statusMessage = "Hardware fingerprint key could not be unlocked. Access denied."
                                        return@authenticateStrongFingerprint
                                    }
                                    scope.launch {
                                        val unlockRes = repository.unlockFingerprintVault(authedCipher)
                                        isAuthenticating = false
                                        unlockRes.onSuccess {
                                            if (cipherRes.isLegacyMigration) {
                                                // Re-wrap legacy key under strong biometric key if supported
                                                val wrapRes = repository.crypto.createWrapCipher()
                                                if (wrapRes is CryptedCryptoEngine.KeyCipherResult.Ready) {
                                                    onShowMessage("Vault unlocked. Re-verify fingerprint on next lock to finish hardware key upgrade.")
                                                }
                                            }
                                            onAuthenticated()
                                        }.onFailure { err ->
                                            isErrorState = true
                                            statusMessage = err.message ?: "Unable to unlock Crypted."
                                        }
                                    }
                                }
                                StrongFingerprintAuthResult.Cancelled -> {
                                    isAuthenticating = false
                                    isErrorState = false
                                    statusMessage = "Fingerprint authentication cancelled. Crypted remains locked."
                                }
                                is StrongFingerprintAuthResult.Failed -> {
                                    isAuthenticating = false
                                    isErrorState = true
                                    isLockedOut = result.isLockout
                                    statusMessage = result.message
                                }
                            }
                        }
                    )
                }
            }
        } else {
            when (val cipherRes = repository.crypto.createWrapCipher()) {
                CryptedCryptoEngine.KeyCipherResult.KeyInvalidated -> {
                    isAuthenticating = false
                    isKeyInvalidated = true
                    isErrorState = true
                    statusMessage = "Fingerprint enrollment changed before setup completed. Please try again."
                }
                CryptedCryptoEngine.KeyCipherResult.KeyMissing -> {
                    isAuthenticating = false
                    isErrorState = true
                    statusMessage = "Unable to prepare encryption key."
                }
                is CryptedCryptoEngine.KeyCipherResult.Error -> {
                    isAuthenticating = false
                    isErrorState = true
                    statusMessage = cipherRes.message
                }
                is CryptedCryptoEngine.KeyCipherResult.Ready -> {
                    BiometricAuthHelper.authenticateStrongFingerprint(
                        context = context,
                        title = "Set Up CRYPTED",
                        subtitle = "Verify your fingerprint to create your encrypted vault key",
                        negativeButtonText = "Cancel",
                        cipher = cipherRes.cipher,
                        onRetryMessage = { msg ->
                            isErrorState = true
                            statusMessage = msg
                        },
                        onResult = { result ->
                            when (result) {
                                is StrongFingerprintAuthResult.Succeeded -> {
                                    val authedCipher = result.cipher
                                    if (authedCipher == null) {
                                        isAuthenticating = false
                                        isErrorState = true
                                        statusMessage = "Hardware fingerprint key could not be created. Setup cancelled."
                                        return@authenticateStrongFingerprint
                                    }
                                    scope.launch {
                                        val setupRes = repository.setupFingerprintVault(authedCipher)
                                        isAuthenticating = false
                                        setupRes.onSuccess {
                                            onShowMessage("CRYPTED is now secured with your fingerprint.")
                                            onAuthenticated()
                                        }.onFailure { err ->
                                            isErrorState = true
                                            statusMessage = err.message ?: "Unable to initialize CRYPTED."
                                        }
                                    }
                                }
                                StrongFingerprintAuthResult.Cancelled -> {
                                    isAuthenticating = false
                                    isErrorState = false
                                    statusMessage = "Setup cancelled. Crypted remains locked."
                                }
                                is StrongFingerprintAuthResult.Failed -> {
                                    isAuthenticating = false
                                    isErrorState = true
                                    isLockedOut = result.isLockout
                                    statusMessage = result.message
                                }
                            }
                        }
                    )
                }
            }
        }
    }

    fun launchReinitializeAfterInvalidation() {
        val currentStatus = BiometricAuthHelper.getStrongFingerprintStatus(context)
        if (!currentStatus.isReady) {
            fpStatus = currentStatus
            return
        }
        isAuthenticating = true
        when (val wrapRes = repository.crypto.createWrapCipher(forceRecreateKey = true)) {
            is CryptedCryptoEngine.KeyCipherResult.Ready -> {
                BiometricAuthHelper.authenticateStrongFingerprint(
                    context = context,
                    title = "Create New Vault Key",
                    subtitle = "Confirm with your current fingerprint",
                    negativeButtonText = "Cancel",
                    cipher = wrapRes.cipher,
                    onResult = { result ->
                        when (result) {
                            is StrongFingerprintAuthResult.Succeeded -> {
                                val authedCipher = result.cipher
                                if (authedCipher == null) {
                                    isAuthenticating = false
                                    statusMessage = "Could not authorize new security key."
                                    return@authenticateStrongFingerprint
                                }
                                scope.launch {
                                    val res = repository.reinitializeAfterKeyInvalidation(authedCipher)
                                    isAuthenticating = false
                                    res.onSuccess {
                                        isKeyInvalidated = false
                                        onShowMessage("New fingerprint key created. Previous encrypted files were archived safely.")
                                        onAuthenticated()
                                    }.onFailure { err ->
                                        isErrorState = true
                                        statusMessage = err.message ?: "Could not create new key."
                                    }
                                }
                            }
                            StrongFingerprintAuthResult.Cancelled -> {
                                isAuthenticating = false
                                statusMessage = "Cancelled. Previous vault records remain untouched."
                            }
                            is StrongFingerprintAuthResult.Failed -> {
                                isAuthenticating = false
                                isErrorState = true
                                statusMessage = result.message
                            }
                        }
                    }
                )
            }
            is CryptedCryptoEngine.KeyCipherResult.Error -> {
                isAuthenticating = false
                isErrorState = true
                statusMessage = wrapRes.message
            }
            else -> {
                isAuthenticating = false
                isErrorState = true
                statusMessage = "Unable to recreate security key."
            }
        }
    }

    // Automatically trigger the system strong fingerprint prompt once when ready
    LaunchedEffect(fpStatus, isExistingVault) {
        if (!hasAutoPrompted && fpStatus.isReady && !isKeyInvalidated) {
            hasAutoPrompted = true
            launchFingerprintFlow()
        }
    }

    ToolPageLayout(
        title = if (isExistingVault) "CRYPTED" else "Set Up CRYPTED",
        subtitle = "Fingerprint Required • AES-256-GCM",
        icon = if (isExistingVault) Icons.Default.Lock else Icons.Default.EnhancedEncryption,
        iconBg = accent,
        onBack = onExit,
        pageTagKey = if (isExistingVault) "crypted_lock" else "crypted_setup"
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .testTag(if (isExistingVault) "crypted_lock_screen" else "crypted_setup_screen"),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 460.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(84.dp)
                        .clip(CircleShape)
                        .background(accent.copy(alpha = if (isDark) 0.22f else 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    if (isAuthenticating) {
                        CircularProgressIndicator(
                            color = accent,
                            modifier = Modifier.size(40.dp)
                        )
                    } else {
                        Icon(
                            imageVector = if (fpStatus.isReady && !isKeyInvalidated) Icons.Default.Fingerprint else Icons.Default.WarningAmber,
                            contentDescription = "Fingerprint security",
                            tint = if (fpStatus.isReady && !isKeyInvalidated) accent else MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(42.dp)
                        )
                    }
                }

                Text(
                    text = when {
                        isKeyInvalidated -> "Fingerprint Enrollment Changed"
                        !fpStatus.isReady -> "Fingerprint Setup Required"
                        isExistingVault -> "Verify Your Fingerprint"
                        else -> "Secure CRYPTED With Fingerprint"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurface
                )

                Text(
                    text = when {
                        isKeyInvalidated ->
                            "Android permanently invalidated the previous security key because your enrolled fingerprints changed. Crypted will not weaken security or delete your encrypted blobs."
                        fpStatus is StrongFingerprintStatus.NoHardware ->
                            "Crypted requires compatible strong fingerprint hardware. PIN, password, and device lock screen fallback are disabled for your protection."
                        fpStatus is StrongFingerprintStatus.NoneEnrolled ->
                            "No fingerprint is enrolled on this device. Add a fingerprint in Android Settings to enable and open Crypted. PIN and password access are not permitted."
                        fpStatus is StrongFingerprintStatus.HardwareUnavailable ->
                            "The fingerprint sensor is currently unavailable. Wait a moment and try again."
                        fpStatus is StrongFingerprintStatus.SecurityUpdateRequired ->
                            "Android requires a security update before strong fingerprint authentication can be used."
                        isExistingVault ->
                            "Crypted is unlocked exclusively with your enrolled fingerprint. Your encryption key is protected by Android Keystore and never stored as a PIN, password, or plain file."
                        else ->
                            "Your private vault uses hardware-backed AES-256-GCM encryption bound directly to your fingerprint. No PIN or password is created or stored."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )

                // Security status summary card
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .glassmorphicSurface(
                            isDark = isDark,
                            shape = RoundedCornerShape(14.dp),
                            accentColor = accent,
                            frostedEnabled = visualPrefs.frostedGlassEnabled,
                            isGolden = isGolden
                        )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Fingerprint-Only Protection",
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "• Strong biometric authentication only\n• Android Keystore AES-256-GCM key binding\n• No PIN, password, or device credential bypass\n• Locks automatically when sent to background",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (!statusMessage.isNullOrBlank()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (isErrorState) MaterialTheme.colorScheme.errorContainer
                                else MaterialTheme.colorScheme.surfaceVariant
                            )
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = if (isErrorState) Icons.Default.WarningAmber else Icons.Default.Fingerprint,
                            contentDescription = null,
                            tint = if (isErrorState) MaterialTheme.colorScheme.error else accent
                        )
                        Text(
                            text = statusMessage!!,
                            color = if (isErrorState) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.testTag("crypted_auth_status_message")
                        )
                    }
                }

                when {
                    isKeyInvalidated -> {
                        OutlinedButton(
                            onClick = { showReinitConfirm = true },
                            enabled = !isAuthenticating && fpStatus.isReady,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("crypted_reinit_key_button")
                        ) {
                            Icon(Icons.Default.Fingerprint, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Create New Key (Archive Old Metadata)")
                        }
                    }
                    fpStatus is StrongFingerprintStatus.NoneEnrolled ||
                        fpStatus is StrongFingerprintStatus.SecurityUpdateRequired -> {
                        Button(
                            onClick = {
                                runCatching {
                                    context.startActivity(BiometricAuthHelper.createStrongFingerprintEnrollIntent())
                                }.onFailure {
                                    onShowMessage("Open Android Settings → Security → Fingerprint to enroll.")
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = onAccent),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 50.dp)
                                .testTag("crypted_open_fingerprint_settings_button")
                        ) {
                            Icon(Icons.Default.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Open Fingerprint Settings", fontWeight = FontWeight.Bold)
                        }
                        OutlinedButton(
                            onClick = {
                                fpStatus = BiometricAuthHelper.getStrongFingerprintStatus(context)
                                if (fpStatus.isReady) launchFingerprintFlow()
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("crypted_recheck_fingerprint_button")
                        ) {
                            Text("Check Again")
                        }
                    }
                    fpStatus.isReady -> {
                        Button(
                            onClick = { launchFingerprintFlow() },
                            enabled = !isAuthenticating,
                            colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = onAccent),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 50.dp)
                                .testTag("crypted_biometric_button")
                        ) {
                            Icon(Icons.Default.Fingerprint, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = when {
                                    isAuthenticating -> "Waiting for Fingerprint…"
                                    isLockedOut -> "Retry Fingerprint"
                                    isExistingVault -> "Unlock With Fingerprint"
                                    else -> "Verify Fingerprint & Create Vault"
                                },
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                TextButton(
                    onClick = onExit,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("crypted_cancel_button")
                ) {
                    Text("Cancel & Exit")
                }
            }
        }
    }

    if (showReinitConfirm) {
        AlertDialog(
            onDismissRequest = { showReinitConfirm = false },
            containerColor = MaterialTheme.colorScheme.surface,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
            textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            icon = { Icon(Icons.Default.WarningAmber, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            title = { Text("Create New Security Key?", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Android invalidated your previous key because enrolled fingerprints changed. " +
                        "Previously encrypted files cannot be decrypted without the invalidated key, " +
                        "so Crypted will archive their metadata safely without deleting any encrypted blobs " +
                        "and initialize a fresh fingerprint-protected key."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showReinitConfirm = false
                        launchReinitializeAfterInvalidation()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = onAccent)
                ) {
                    Text("Continue")
                }
            },
            dismissButton = {
                TextButton(onClick = { showReinitConfirm = false }) { Text("Cancel") }
            }
        )
    }
}
