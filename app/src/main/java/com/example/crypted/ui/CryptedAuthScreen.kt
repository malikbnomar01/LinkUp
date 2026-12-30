package com.example.crypted.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.EnhancedEncryption
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.crypted.data.CryptedRepository
import com.example.crypted.model.CryptedAuthMethod
import com.example.crypted.model.CryptedSettings
import com.example.ui.components.glassmorphicSurface
import com.example.ui.screens.toolpages.ToolPageLayout
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.LocalIsGoldenTheme
import com.example.util.BiometricAuthHelper
import com.example.util.LocalAppPreferences
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Non-bypassable authentication & first-time setup gate for CRYPTED.
 * Pressing Back or Cancel always exits CRYPTED completely (`onExit()`) and never unlocks it.
 */
@Composable
fun CryptedAuthScreen(
    repository: CryptedRepository,
    settings: CryptedSettings,
    onAuthenticated: () -> Unit,
    onExit: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    // Back ALWAYS exits CRYPTED; never bypasses authentication
    BackHandler { onExit() }

    if (!settings.isConfigured) {
        CryptedSetupContent(
            repository = repository,
            onSetupComplete = onAuthenticated,
            onExit = onExit,
            onShowMessage = onShowMessage
        )
    } else {
        CryptedUnlockContent(
            repository = repository,
            settings = settings,
            onUnlocked = onAuthenticated,
            onExit = onExit,
            onShowMessage = onShowMessage
        )
    }
}

@Composable
private fun CryptedSetupContent(
    repository: CryptedRepository,
    onSetupComplete: () -> Unit,
    onExit: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isDark = LocalIsDarkTheme.current
    val isGolden = LocalIsGoldenTheme.current
    val visualPrefs = LocalAppPreferences.current

    var selectedMethod by remember { mutableStateOf(CryptedAuthMethod.PIN) }
    var secret by remember { mutableStateOf("") }
    var confirmSecret by remember { mutableStateOf("") }
    var showSecret by remember { mutableStateOf(false) }
    val biometricAvailable = remember { BiometricAuthHelper.getHardwareCapabilities(context).canUseAnyBiometric }
    var enableBiometric by remember { mutableStateOf(biometricAvailable) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var isBusy by remember { mutableStateOf(false) }
    var generatedRecoveryCode by remember { mutableStateOf<String?>(null) }
    var recoverySavedConfirmed by remember { mutableStateOf(false) }

    val accent = MaterialTheme.colorScheme.primary
    val onAccent = MaterialTheme.colorScheme.onPrimary

    ToolPageLayout(
        title = "Set Up CRYPTED",
        subtitle = "AES-256-GCM • Offline Encrypted Vault",
        icon = Icons.Default.EnhancedEncryption,
        iconBg = accent,
        onBack = onExit,
        pageTagKey = "crypted_setup"
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .testTag("crypted_setup_screen"),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 520.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 6.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {

            if (generatedRecoveryCode != null) {
                val code = generatedRecoveryCode!!
                Box(
                    modifier = Modifier
                        .size(68.dp)
                        .clip(CircleShape)
                        .background(accent.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Shield,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(34.dp)
                    )
                }
                Text(
                    text = "Save Your Recovery Code",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = "Store this code somewhere safe offline. If you forget your PIN or password, it is the only way to regain access to your encrypted files.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .glassmorphicSurface(
                            isDark = isDark,
                            shape = RoundedCornerShape(16.dp),
                            accentColor = accent,
                            frostedEnabled = visualPrefs.frostedGlassEnabled,
                            isGolden = isGolden
                        )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = code,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                            letterSpacing = 1.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.testTag("crypted_recovery_code_text")
                        )
                        OutlinedButton(
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cm.setPrimaryClip(ClipData.newPlainText("CRYPTED Recovery Code", code))
                                onShowMessage("Recovery code copied. Store it securely offline.")
                            },
                            modifier = Modifier.testTag("crypted_copy_recovery_button")
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Copy Code")
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = recoverySavedConfirmed,
                        onCheckedChange = { recoverySavedConfirmed = it },
                        modifier = Modifier.testTag("crypted_recovery_confirm_checkbox")
                    )
                    Text(
                        text = "I saved my recovery code in a secure place",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Button(
                    onClick = onSetupComplete,
                    enabled = recoverySavedConfirmed,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("crypted_enter_vault_button"),
                    colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = onAccent)
                ) {
                    Text("Open CRYPTED", fontWeight = FontWeight.Bold)
                }
            } else {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .background(accent.copy(alpha = if (isDark) 0.22f else 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Lock,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(34.dp)
                    )
                }

                Text(
                    text = "Private AES-256-GCM Encrypted Storage",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = "Files encrypted in CRYPTED are stored exclusively offline on this device. Your PIN or password is never stored in plain text.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    FilterChip(
                        selected = selectedMethod == CryptedAuthMethod.PIN,
                        onClick = {
                            selectedMethod = CryptedAuthMethod.PIN
                            secret = ""
                            confirmSecret = ""
                            errorMessage = null
                        },
                        label = { Text("PIN (4–12 digits)") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = accent.copy(alpha = 0.20f),
                            selectedLabelColor = MaterialTheme.colorScheme.onSurface
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("crypted_method_pin_chip")
                    )
                    FilterChip(
                        selected = selectedMethod == CryptedAuthMethod.PASSWORD,
                        onClick = {
                            selectedMethod = CryptedAuthMethod.PASSWORD
                            secret = ""
                            confirmSecret = ""
                            errorMessage = null
                        },
                        label = { Text("Password (6+)") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = accent.copy(alpha = 0.20f),
                            selectedLabelColor = MaterialTheme.colorScheme.onSurface
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("crypted_method_password_chip")
                    )
                }

                val keyboardType = if (selectedMethod == CryptedAuthMethod.PIN) {
                    KeyboardType.NumberPassword
                } else {
                    KeyboardType.Password
                }

                OutlinedTextField(
                    value = secret,
                    onValueChange = { input ->
                        if (selectedMethod == CryptedAuthMethod.PIN) {
                            secret = input.filter { it.isDigit() }.take(12)
                        } else {
                            secret = input
                        }
                        errorMessage = null
                    },
                    label = { Text(if (selectedMethod == CryptedAuthMethod.PIN) "Create PIN" else "Create Password") },
                    singleLine = true,
                    visualTransformation = if (showSecret) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
                    trailingIcon = {
                        IconButton(onClick = { showSecret = !showSecret }) {
                            Icon(
                                imageVector = if (showSecret) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = if (showSecret) "Hide secret" else "Show secret"
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("crypted_setup_secret_input")
                )

                OutlinedTextField(
                    value = confirmSecret,
                    onValueChange = { input ->
                        if (selectedMethod == CryptedAuthMethod.PIN) {
                            confirmSecret = input.filter { it.isDigit() }.take(12)
                        } else {
                            confirmSecret = input
                        }
                        errorMessage = null
                    },
                    label = { Text(if (selectedMethod == CryptedAuthMethod.PIN) "Confirm PIN" else "Confirm Password") },
                    singleLine = true,
                    visualTransformation = if (showSecret) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("crypted_setup_confirm_input")
                )

                if (biometricAvailable) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .glassmorphicSurface(
                                isDark = isDark,
                                shape = RoundedCornerShape(14.dp),
                                accentColor = accent,
                                frostedEnabled = visualPrefs.frostedGlassEnabled,
                                isGolden = isGolden
                            )
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Fingerprint, contentDescription = null, tint = accent)
                            Column {
                                Text("Fingerprint / Biometric Unlock", fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurface)
                                Text("Use device biometrics alongside your credential", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        Switch(
                            checked = enableBiometric,
                            onCheckedChange = { enableBiometric = it },
                            colors = SwitchDefaults.colors(checkedThumbColor = accent),
                            modifier = Modifier.testTag("crypted_setup_biometric_switch")
                        )
                    }
                }

                if (errorMessage != null) {
                    Text(
                        text = errorMessage!!,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.testTag("crypted_setup_error")
                    )
                }

                Button(
                    onClick = {
                        if (secret != confirmSecret) {
                            errorMessage = "Entries do not match."
                            return@Button
                        }
                        val err = repository.validateSecret(secret.toCharArray(), selectedMethod)
                        if (err != null) {
                            errorMessage = err
                            return@Button
                        }
                        isBusy = true
                        scope.launch {
                            val result = repository.setupCredentials(secret.toCharArray(), selectedMethod, enableBiometric)
                            isBusy = false
                            secret = ""
                            confirmSecret = ""
                            result.onSuccess { code ->
                                generatedRecoveryCode = code
                            }.onFailure {
                                errorMessage = it.message ?: "Setup failed."
                            }
                        }
                    },
                    enabled = !isBusy && secret.isNotEmpty() && confirmSecret.isNotEmpty(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("crypted_create_vault_button"),
                    colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = onAccent)
                ) {
                    Text(if (isBusy) "Creating Vault…" else "Create Encrypted Vault", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
    }
}

@Composable
private fun CryptedUnlockContent(
    repository: CryptedRepository,
    settings: CryptedSettings,
    onUnlocked: () -> Unit,
    onExit: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isDark = LocalIsDarkTheme.current
    val isGolden = LocalIsGoldenTheme.current
    val visualPrefs = LocalAppPreferences.current
    val accent = MaterialTheme.colorScheme.primary
    val onAccent = MaterialTheme.colorScheme.onPrimary

    var secret by remember { mutableStateOf("") }
    var showSecret by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var isVerifying by remember { mutableStateOf(false) }
    var lockoutRemainingMs by remember { mutableLongStateOf(repository.getLockoutRemainingMs()) }
    var showRecoveryMode by remember { mutableStateOf(false) }
    var recoveryInput by remember { mutableStateOf("") }
    var newResetSecret by remember { mutableStateOf("") }
    var newResetCode by remember { mutableStateOf<String?>(null) }

    val biometricAvailable = remember {
        settings.biometricEnabled && BiometricAuthHelper.getHardwareCapabilities(context).canUseAnyBiometric
    }

    LaunchedEffect(lockoutRemainingMs) {
        if (lockoutRemainingMs > 0L) {
            delay(1000L)
            lockoutRemainingMs = repository.getLockoutRemainingMs()
        }
    }

    fun launchBiometric() {
        BiometricAuthHelper.authenticate(
            context = context,
            title = "Unlock CRYPTED",
            subtitle = "Authenticate to access your encrypted items",
            negativeButtonText = "Cancel",
            onSuccess = {
                scope.launch {
                    repository.performStartupRecovery()
                    repository.loadVaultData()
                    onUnlocked()
                }
            },
            onError = { msg ->
                errorMessage = msg
            },
            onCancel = {
                // Cancel NEVER bypasses auth; stays locked
            }
        )
    }

    ToolPageLayout(
        title = "CRYPTED",
        subtitle = "Authentication Required",
        icon = Icons.Default.Lock,
        iconBg = accent,
        onBack = onExit,
        pageTagKey = "crypted_lock"
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .testTag("crypted_lock_screen"),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 460.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 10.dp, vertical = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(76.dp)
                        .clip(CircleShape)
                        .background(accent.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Lock,
                        contentDescription = "Locked",
                        tint = accent,
                        modifier = Modifier.size(36.dp)
                    )
                }

                if (newResetCode != null) {
                    Text("Credential Updated", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                    Text(
                        "Save your new recovery code offline:",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    Box(
                        modifier = Modifier.glassmorphicSurface(
                            isDark = isDark,
                            shape = RoundedCornerShape(14.dp),
                            accentColor = accent,
                            frostedEnabled = visualPrefs.frostedGlassEnabled,
                            isGolden = isGolden
                        )
                    ) {
                        Text(
                            text = newResetCode!!,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                    Button(
                        onClick = onUnlocked,
                        colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = onAccent),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                    ) {
                        Text("Continue to CRYPTED", fontWeight = FontWeight.Bold)
                    }
            } else if (showRecoveryMode) {
                Text("Recover Access", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    "Enter the recovery code generated during setup and choose a new ${if (settings.authMethod == CryptedAuthMethod.PIN) "PIN" else "password"}.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                OutlinedTextField(
                    value = recoveryInput,
                    onValueChange = {
                        recoveryInput = it
                        errorMessage = null
                    },
                    label = { Text("Recovery Code") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("crypted_recovery_input")
                )
                OutlinedTextField(
                    value = newResetSecret,
                    onValueChange = {
                        newResetSecret = if (settings.authMethod == CryptedAuthMethod.PIN) {
                            it.filter { ch -> ch.isDigit() }.take(12)
                        } else it
                        errorMessage = null
                    },
                    label = { Text(if (settings.authMethod == CryptedAuthMethod.PIN) "New PIN" else "New Password") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = if (settings.authMethod == CryptedAuthMethod.PIN) KeyboardType.NumberPassword else KeyboardType.Password
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("crypted_recovery_new_secret_input")
                )
                if (errorMessage != null) {
                    Text(errorMessage!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                Button(
                    onClick = {
                        isVerifying = true
                        scope.launch {
                            val res = repository.resetCredentialsWithRecoveryCode(
                                recoveryCode = recoveryInput,
                                newSecret = newResetSecret.toCharArray(),
                                newMethod = settings.authMethod
                            )
                            isVerifying = false
                            res.onSuccess { code ->
                                newResetCode = code
                                recoveryInput = ""
                                newResetSecret = ""
                            }.onFailure {
                                errorMessage = it.message ?: "Recovery failed."
                            }
                        }
                    },
                    enabled = !isVerifying && recoveryInput.isNotBlank() && newResetSecret.isNotBlank(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("crypted_recovery_submit_button"),
                    colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = onAccent)
                ) {
                    Text("Verify & Reset")
                }
                TextButton(onClick = {
                    showRecoveryMode = false
                    errorMessage = null
                }) {
                    Text("Back to Unlock")
                }
            } else {
                Text(
                    text = "Authentication Required",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Enter your ${if (settings.authMethod == CryptedAuthMethod.PIN) "PIN" else "password"} to decrypt and view your private items.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )

                if (lockoutRemainingMs > 0L) {
                    val secs = ((lockoutRemainingMs + 999L) / 1000L).toInt()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.errorContainer)
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.WarningAmber, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                        Text(
                            text = "Too many failed attempts. Try again in ${secs}s.",
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.testTag("crypted_lockout_banner")
                        )
                    }
                }

                OutlinedTextField(
                    value = secret,
                    onValueChange = { input ->
                        secret = if (settings.authMethod == CryptedAuthMethod.PIN) {
                            input.filter { it.isDigit() }.take(12)
                        } else input
                        errorMessage = null
                    },
                    label = { Text(if (settings.authMethod == CryptedAuthMethod.PIN) "PIN" else "Password") },
                    singleLine = true,
                    enabled = lockoutRemainingMs <= 0L && !isVerifying,
                    visualTransformation = if (showSecret) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = if (settings.authMethod == CryptedAuthMethod.PIN) KeyboardType.NumberPassword else KeyboardType.Password
                    ),
                    trailingIcon = {
                        IconButton(onClick = { showSecret = !showSecret }) {
                            Icon(
                                imageVector = if (showSecret) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = if (showSecret) "Hide" else "Show"
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("crypted_unlock_input")
                )

                if (errorMessage != null) {
                    Text(
                        text = errorMessage!!,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.testTag("crypted_unlock_error")
                    )
                }

                Button(
                    onClick = {
                        isVerifying = true
                        scope.launch {
                            val res = repository.verifyCredentials(secret.toCharArray())
                            isVerifying = false
                            secret = ""
                            when (res) {
                                is CryptedRepository.AuthResult.Success -> onUnlocked()
                                is CryptedRepository.AuthResult.Invalid -> {
                                    errorMessage = "Incorrect ${if (settings.authMethod == CryptedAuthMethod.PIN) "PIN" else "password"}. ${res.attemptsRemainingBeforeLockout} attempt(s) left before lockout."
                                }
                                is CryptedRepository.AuthResult.LockedOut -> {
                                    lockoutRemainingMs = res.remainingMs
                                    errorMessage = "Too many failed attempts. Please wait."
                                }
                                is CryptedRepository.AuthResult.NotConfigured -> onExit()
                            }
                        }
                    },
                    enabled = secret.isNotEmpty() && lockoutRemainingMs <= 0L && !isVerifying,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("crypted_unlock_button"),
                    colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = onAccent)
                ) {
                    Text(if (isVerifying) "Verifying…" else "Unlock", fontWeight = FontWeight.Bold)
                }

                if (biometricAvailable) {
                    OutlinedButton(
                        onClick = { launchBiometric() },
                        enabled = lockoutRemainingMs <= 0L,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("crypted_biometric_button")
                    ) {
                        Icon(Icons.Default.Fingerprint, contentDescription = null, tint = accent)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Use Fingerprint")
                    }
                }

                if (settings.hasRecoveryCode) {
                    TextButton(
                        onClick = {
                            showRecoveryMode = true
                            errorMessage = null
                        },
                        modifier = Modifier.testTag("crypted_forgot_button")
                    ) {
                        Text("Forgot PIN/Password? Use Recovery Code")
                    }
                }

                TextButton(
                    onClick = onExit,
                    modifier = Modifier.testTag("crypted_cancel_button")
                ) {
                    Text("Cancel & Exit")
                }
            }
        }
    }
    }
}
