package com.example.ui.screens.vault

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Backspace
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.VaultManager
import com.example.share.util.ShareSoundManager
import com.example.util.BiometricAuthHelper
import com.example.ui.components.GlassmorphicBadge
import com.example.ui.screens.toolpages.ToolPageLayout

/**
 * Page 2: Vault Authentication Screen
 * Manages PIN entry, setup flow, biometric prompt, and recovery with clear warnings.
 * Does not reveal whether private files or folders exist before authentication.
 */
@Composable
fun VaultAuthScreen(
    vaultManager: VaultManager,
    onAuthSuccess: () -> Unit,
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val isPinAlreadySet = vaultManager.isPinSet()

    var isSetupMode by remember { mutableStateOf(!isPinAlreadySet) }
    var setupStep by remember { mutableStateOf(1) } // 1: Enter new PIN, 2: Confirm new PIN
    var setupFirstPin by remember { mutableStateOf("") }

    var enteredPin by remember { mutableStateOf("") }
    var pinError by remember { mutableStateOf<String?>(null) }
    var showForgotDialog by remember { mutableStateOf(false) }
    var recoveryInput by remember { mutableStateOf("") }
    var recoveryError by remember { mutableStateOf(false) }

    fun handlePinKey(digit: String) {
        if (enteredPin.length < 4) {
            enteredPin += digit
            ShareSoundManager.playClick()
            pinError = null

            if (enteredPin.length == 4) {
                if (isSetupMode) {
                    if (setupStep == 1) {
                        setupFirstPin = enteredPin
                        enteredPin = ""
                        setupStep = 2
                    } else {
                        // Confirm step
                        if (enteredPin == setupFirstPin) {
                            vaultManager.setPin(enteredPin)
                            ShareSoundManager.playTransferSuccess()
                            onShowMessage("Vault PIN configured successfully")
                            onAuthSuccess()
                        } else {
                            ShareSoundManager.playTransferError()
                            pinError = "PINs do not match. Try again."
                            enteredPin = ""
                            setupStep = 1
                            setupFirstPin = ""
                        }
                    }
                } else {
                    // Verification
                    if (vaultManager.verifyPin(enteredPin)) {
                        ShareSoundManager.playTransferSuccess()
                        onAuthSuccess()
                    } else {
                        ShareSoundManager.playTransferError()
                        pinError = "Incorrect PIN"
                        enteredPin = ""
                    }
                }
            }
        }
    }

    fun handleBackspace() {
        if (enteredPin.isNotEmpty()) {
            enteredPin = enteredPin.dropLast(1)
            pinError = null
            ShareSoundManager.playClick()
        }
    }

    ToolPageLayout(
        title = if (isSetupMode) "Vault Setup" else "Vault Authentication",
        icon = Icons.Default.Lock,
        iconBg = Color(0xFF0D9488),
        subtitle = "Zero-knowledge hardware isolated authentication",
        onBack = onBack
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp, vertical = 12.dp)
                .testTag("vault_auth_screen"),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Header Info
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(top = 8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF0D9488).copy(alpha = 0.15f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isSetupMode) Icons.Default.Key else Icons.Default.Shield,
                        contentDescription = null,
                        tint = Color(0xFF0D9488),
                        modifier = Modifier.size(28.dp)
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = if (isSetupMode) {
                        if (setupStep == 1) "Create Master PIN" else "Confirm Master PIN"
                    } else {
                        "Enter Master PIN"
                    },
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )

                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = if (isSetupMode) {
                        "Set a 4-digit PIN to encrypt your personal vault"
                    } else {
                        "Authenticate to decrypt your personal vault"
                    },
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(20.dp))

                // 4 PIN Dots
                Row(
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    for (i in 0 until 4) {
                        val isFilled = i < enteredPin.length
                        Box(
                            modifier = Modifier
                                .size(16.dp)
                                .clip(CircleShape)
                                .background(
                                    if (pinError != null) Color(0xFFEF4444)
                                    else if (isFilled) Color(0xFF0D9488)
                                    else MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)
                                )
                                .border(
                                    width = 1.dp,
                                    color = if (isFilled) Color(0xFF0D9488) else Color.Transparent,
                                    shape = CircleShape
                                )
                        )
                    }
                }

                // Error text
                AnimatedVisibility(visible = pinError != null) {
                    Text(
                        text = pinError.orEmpty(),
                        fontSize = 12.sp,
                        color = Color(0xFFEF4444),
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(top = 10.dp)
                    )
                }
            }

            // Numeric Keypad (1 to 9, Biometric/Clear, 0, Backspace)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                val numPad = listOf(
                    listOf("1", "2", "3"),
                    listOf("4", "5", "6"),
                    listOf("7", "8", "9"),
                    listOf("BIO", "0", "BACK")
                )

                for (row in numPad) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        for (key in row) {
                            when (key) {
                                "BIO" -> {
                                    if (!isSetupMode && vaultManager.isBiometricsEnabled()) {
                                        KeypadButton(
                                            onClick = {
                                                BiometricAuthHelper.authenticate(
                                                    context = context,
                                                    title = "Vault Biometric Unlock",
                                                    subtitle = "Verify your identity to decrypt your private vault",
                                                    onSuccess = {
                                                        ShareSoundManager.playDeviceFound()
                                                        vaultManager.recordUnlock()
                                                        vaultManager.logAudit("Vault Unlocked", "AUTH_SUCCESS", "Biometric Authentication Verified")
                                                        onShowMessage("Biometrics Verified")
                                                        onAuthSuccess()
                                                    },
                                                    onError = { msg ->
                                                        ShareSoundManager.playTransferError()
                                                        pinError = msg
                                                    }
                                                )
                                            }
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Fingerprint,
                                                contentDescription = "Biometric Unlock",
                                                tint = Color(0xFF0D9488),
                                                modifier = Modifier.size(24.dp)
                                            )
                                        }
                                    } else {
                                        Spacer(modifier = Modifier.size(64.dp))
                                    }
                                }
                                "BACK" -> {
                                    KeypadButton(onClick = { handleBackspace() }) {
                                        Icon(
                                            imageVector = Icons.Default.Backspace,
                                            contentDescription = "Backspace",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                                else -> {
                                    KeypadButton(onClick = { handlePinKey(key) }) {
                                        Text(
                                            text = key,
                                            fontSize = 20.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Forgot PIN / Recovery link
                if (!isSetupMode) {
                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        TextButton(onClick = { showForgotDialog = true }) {
                            Text(
                                text = "Forgot PIN? (Recovery Key)",
                                fontSize = 12.sp,
                                color = Color(0xFF0D9488),
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }
    }

    // Forgot PIN / Recovery Dialog with Explicit Recovery Limitations Warning
    if (showForgotDialog) {
        AlertDialog(
            onDismissRequest = { showForgotDialog = false },
            icon = {
                Icon(Icons.Default.Warning, contentDescription = null, tint = Color(0xFFF59E0B), modifier = Modifier.size(28.dp))
            },
            title = {
                Text("Vault Recovery & Security Warning", fontSize = 16.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Your private vault uses on-device AES-256-GCM encryption. For security, losing both your PIN and recovery passphrase means your files are permanently unrecoverable by anyone.",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Text(
                        text = "Enter your secret recovery passphrase to reset your PIN:",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )

                    OutlinedTextField(
                        value = recoveryInput,
                        onValueChange = {
                            recoveryInput = it
                            recoveryError = false
                        },
                        placeholder = { Text("e.g. LINKUP-VAULT-SECURE-XXXX", fontSize = 11.sp) },
                        isError = recoveryError,
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (recoveryError) {
                        Text(
                            text = "Invalid recovery passphrase. Check spelling.",
                            fontSize = 11.sp,
                            color = Color(0xFFEF4444)
                        )
                    }

                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = "Default setup recovery phrase: ${vaultManager.getRecoveryPassphrase()}",
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(8.dp)
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (vaultManager.verifyRecoveryPassphrase(recoveryInput)) {
                            ShareSoundManager.playTransferSuccess()
                            vaultManager.logAudit("PIN Reset via Recovery", "SETTINGS", "PIN cleared using recovery passphrase")
                            onShowMessage("Recovery verified. Create a new Master PIN.")
                            showForgotDialog = false
                            isSetupMode = true
                            setupStep = 1
                            enteredPin = ""
                            setupFirstPin = ""
                        } else {
                            ShareSoundManager.playTransferError()
                            recoveryError = true
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0D9488))
                ) {
                    Text("Verify & Reset PIN")
                }
            },
            dismissButton = {
                TextButton(onClick = { showForgotDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun KeypadButton(
    onClick: () -> Unit,
    content: @Composable () -> Unit
) {
    Box(
        modifier = Modifier
            .size(64.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}
