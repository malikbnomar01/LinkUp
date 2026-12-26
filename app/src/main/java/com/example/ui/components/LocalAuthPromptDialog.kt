package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.keyframes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backspace
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.DarkElectricBlue
import com.example.ui.theme.DarkPrimaryBackground
import com.example.ui.theme.LightPrimaryBlue
import com.example.util.BiometricAuthHelper
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Local Authentication Prompt Dialog for App Lock and Private Vault access.
 * Enforces configured PIN verification (or guides initial PIN setup when unset)
 * and invokes hardware Android BiometricPrompt when requested.
 */
@Composable
fun LocalAuthPromptDialog(
    title: String = stringResource(R.string.comp_vault_auth_title),
    subtitle: String = stringResource(R.string.comp_vault_auth_subtitle),
    storedPinHash: String? = null,
    isBiometricsEnabled: Boolean = true,
    onPinCreated: ((String) -> Unit)? = null,
    onVerifyCredential: ((String) -> Boolean)? = null,
    onSuccess: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val bioCapabilities = remember(context) { BiometricAuthHelper.getHardwareCapabilities(context) }
    val canShowBiometricButton = isBiometricsEnabled && bioCapabilities.canUseAnyBiometric
    val isSetupMode = storedPinHash.isNullOrBlank()
    var setupStep by remember { mutableIntStateOf(1) }
    var firstSetupPin by remember { mutableStateOf("") }
    var enteredPin by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    val shakeOffset = remember { Animatable(0f) }
    val coroutineScope = rememberCoroutineScope()

    val isDark = com.example.ui.theme.LocalIsDarkTheme.current
    val primaryAccent = if (isDark) DarkElectricBlue else LightPrimaryBlue

    fun triggerShake() {
        coroutineScope.launch {
            shakeOffset.animateTo(
                targetValue = 0f,
                animationSpec = keyframes {
                    durationMillis = 400
                    0f at 0
                    -20f at 50
                    20f at 100
                    -20f at 150
                    20f at 200
                    -10f at 250
                    10f at 300
                    0f at 400
                }
            )
        }
    }

    fun handlePinComplete(pin: String) {
        if (isSetupMode) {
            if (setupStep == 1) {
                firstSetupPin = pin
                enteredPin = ""
                setupStep = 2
                errorMessage = null
            } else {
                if (pin == firstSetupPin) {
                    onPinCreated?.invoke(pin)
                    errorMessage = null
                    onSuccess()
                } else {
                    errorMessage = context.getString(R.string.comp_pin_mismatch_err)
                    enteredPin = ""
                    firstSetupPin = ""
                    setupStep = 1
                    triggerShake()
                }
            }
            return
        }

        val verified = when {
            onVerifyCredential != null -> onVerifyCredential(pin)
            !storedPinHash.isNullOrBlank() -> verifyLegacyHashConstantTime(pin, storedPinHash)
            else -> false
        }
        if (verified) {
            errorMessage = null
            onSuccess()
        } else {
            errorMessage = context.getString(R.string.comp_pin_incorrect_err)
            enteredPin = ""
            triggerShake()
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp)
            .testTag("local_auth_dialog"),
        shape = RoundedCornerShape(24.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        title = null,
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(60.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(
                                listOf(primaryAccent.copy(alpha = 0.2f), Color(0xFF10B981).copy(alpha = 0.2f))
                            )
                        )
                        .border(1.5.dp, primaryAccent, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Security,
                        contentDescription = stringResource(R.string.comp_security_desc),
                        tint = primaryAccent,
                        modifier = Modifier.size(32.dp)
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                Text(
                    text = when {
                        isSetupMode && setupStep == 1 -> stringResource(R.string.comp_create_pin_title)
                        isSetupMode && setupStep == 2 -> stringResource(R.string.comp_confirm_pin_title)
                        else -> title
                    },
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = if (isSetupMode) stringResource(R.string.comp_setup_pin_subtitle) else subtitle,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    lineHeight = 16.sp
                )

                Spacer(modifier = Modifier.height(20.dp))

                Row(
                    modifier = Modifier
                        .offset { IntOffset(shakeOffset.value.roundToInt(), 0) }
                        .padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    for (i in 0 until 4) {
                        val isFilled = i < enteredPin.length
                        Box(
                            modifier = Modifier
                                .size(16.dp)
                                .clip(CircleShape)
                                .background(
                                    if (isFilled) primaryAccent else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.2f)
                                )
                                .border(
                                    1.dp,
                                    if (isFilled) primaryAccent else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
                                    CircleShape
                                )
                        )
                    }
                }

                AnimatedVisibility(visible = errorMessage != null) {
                    Text(
                        text = errorMessage ?: "",
                        color = Color(0xFFEF4444),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }

                Spacer(modifier = Modifier.height(18.dp))

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    val rows = listOf(
                        listOf("1", "2", "3"),
                        listOf("4", "5", "6"),
                        listOf("7", "8", "9"),
                        listOf("BIO", "0", "DEL")
                    )

                    for (row in rows) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            for (key in row) {
                                when (key) {
                                    "BIO" -> {
                                        if (!isSetupMode && canShowBiometricButton) {
                                            IconButton(
                                                onClick = {
                                                    BiometricAuthHelper.authenticate(
                                                        context = context,
                                                        title = title,
                                                        subtitle = subtitle,
                                                        onSuccess = {
                                                            errorMessage = null
                                                            onSuccess()
                                                        },
                                                        onError = { msg ->
                                                            errorMessage = msg
                                                            triggerShake()
                                                        },
                                                        onCancel = {
                                                            errorMessage = context.getString(R.string.applock_cancel_error)
                                                        }
                                                    )
                                                },
                                                modifier = Modifier
                                                    .size(54.dp)
                                                    .testTag("auth_dialog_biometric_button")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Fingerprint,
                                                    contentDescription = stringResource(R.string.comp_biometric_unlock),
                                                    tint = Color(0xFF10B981),
                                                    modifier = Modifier.size(28.dp)
                                                )
                                            }
                                        } else {
                                            Spacer(modifier = Modifier.size(54.dp))
                                        }
                                    }
                                    "DEL" -> {
                                        IconButton(
                                            onClick = {
                                                if (enteredPin.isNotEmpty()) {
                                                    enteredPin = enteredPin.dropLast(1)
                                                    errorMessage = null
                                                }
                                            },
                                            modifier = Modifier.size(54.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Backspace,
                                                contentDescription = stringResource(R.string.comp_backspace_desc),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(22.dp)
                                            )
                                        }
                                    }
                                    else -> {
                                        Box(
                                            modifier = Modifier
                                                .size(54.dp)
                                                .clip(CircleShape)
                                                .background(
                                                    if (isDark) Color(0xFF1E293B) else Color(0xFFF1F5F9)
                                                )
                                                .clickable {
                                                    if (enteredPin.length < 4) {
                                                        enteredPin += key
                                                        errorMessage = null
                                                        if (enteredPin.length == 4) {
                                                            handlePinComplete(enteredPin)
                                                        }
                                                    }
                                                },
                                            contentAlignment = Alignment.Center
                                        ) {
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
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("auth_dialog_cancel")
            ) {
                Text(stringResource(R.string.action_cancel), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    )
}

private fun verifyLegacyHashConstantTime(pin: String, storedHash: String): Boolean {
    val bytes = java.security.MessageDigest.getInstance("SHA-256").digest(pin.toByteArray())
    val hex = bytes.joinToString("") { "%02x".format(it) }
    return java.security.MessageDigest.isEqual(
        hex.toByteArray(Charsets.UTF_8),
        storedHash.toByteArray(Charsets.UTF_8)
    )
}
