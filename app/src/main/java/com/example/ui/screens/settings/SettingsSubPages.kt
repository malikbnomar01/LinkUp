package com.example.ui.screens.settings

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.local.AppLockAuthMethod
import com.example.data.local.AppSettings
import com.example.data.local.AuthManager
import com.example.data.local.DevicePermissionAudit
import com.example.data.local.SettingsRepository
import com.example.ui.components.GlassmorphicBadge
import com.example.ui.screens.toolpages.ToolPageLayout
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.DarkPrimaryBackground
import com.example.util.BiometricAuthHelper
import com.example.util.BiometricCheckResult
import com.example.util.LocalAppPreferences
import com.example.util.NotificationHelper

enum class SettingsSubPage {
    ACCOUNT,
    PRIVACY_SECURITY,
    NOTIFICATIONS,
    APPEARANCE,
    DATA_STORAGE,
    HOME_SHORTCUTS,
    LANGUAGE,
    HELP_SUPPORT,
    ABOUT
}

/**
 * 1. ACCOUNT & PROFILE PAGE
 */
@Composable
fun AccountSettingsPage(
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit = {},
    authManager: AuthManager? = null,
    appSettings: AppSettings = AppSettings(),
    onToggleTwoFactor: (Boolean) -> Unit = {},
    externalAccountsCount: Int = 0
) {
    val isDark = MaterialTheme.colorScheme.background == DarkPrimaryBackground
    val primaryColor = LocalAppPreferences.current.accentColor
    val user = authManager?.currentUser?.collectAsState()?.value

    var fullName by remember(user) { mutableStateOf(user?.fullName ?: "Guest User") }
    var username by remember(user) { mutableStateOf(user?.username ?: "guest") }
    val email = user?.email ?: ""

    val initials = remember(fullName) {
        fullName.trim().split(" ")
            .filter { it.isNotBlank() }
            .take(2)
            .joinToString("") { it.first().uppercase() }
            .ifBlank { "LU" }
    }

    ToolPageLayout(
        title = stringResource(R.string.subpage_account_title),
        icon = Icons.Default.Person,
        iconBg = Color(0xFF0284C7),
        subtitle = "Personal identity and verified Gmail session",
        onBack = onBack
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("account_settings_page"),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Profile Card Header
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.75f else 0.85f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(56.dp)
                                .clip(CircleShape)
                                .background(Brush.linearGradient(listOf(primaryColor, Color(0xFF0D9488)))),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(initials, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Color.White)
                        }

                        Spacer(modifier = Modifier.width(14.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = fullName,
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                GlassmorphicBadge(
                                    text = if (user != null) "ACTIVE" else "SIGNED OUT",
                                    badgeColor = primaryColor
                                )
                            }
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = if (user != null) "@$username" else "Not signed in",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // Editable Profile Fields
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.75f else 0.85f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Personal Information",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = primaryColor
                        )

                        OutlinedTextField(
                            value = fullName,
                            onValueChange = { fullName = it },
                            label = { Text("Full Name") },
                            enabled = user != null,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("account_input_fullname"),
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp)
                        )

                        OutlinedTextField(
                            value = username,
                            onValueChange = { username = it },
                            label = { Text("Username") },
                            enabled = user != null,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("account_input_username"),
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp)
                        )

                        OutlinedTextField(
                            value = email,
                            onValueChange = {},
                            label = { Text("Verified Email Address") },
                            enabled = false,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("account_input_email"),
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp)
                        )

                        Button(
                            onClick = {
                                val mgr = authManager
                                if (mgr == null || user == null) {
                                    onShowMessage("Please sign in first to update your profile.")
                                } else {
                                    val res = mgr.updateProfile(fullName, username)
                                    res.onSuccess {
                                        onShowMessage("Profile changes saved successfully")
                                    }.onFailure { err ->
                                        onShowMessage(err.message ?: "Could not save profile.")
                                    }
                                }
                            },
                            enabled = user != null,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("account_save_button"),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = primaryColor)
                        ) {
                            Text("Save Profile Changes", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            // Verification Security Card
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.75f else 0.85f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Email Verification Security",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = primaryColor
                        )
                        Text(
                            text = "Your account uses 8-digit Gmail verification codes with encrypted session tokens.",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Two-Factor Authentication (2FA)", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                Text("Require verification step on new sessions", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Switch(
                                checked = appSettings.twoFactorEnabled,
                                onCheckedChange = {
                                    onToggleTwoFactor(it)
                                    onShowMessage(if (it) "2FA enabled" else "2FA disabled")
                                },
                                colors = SwitchDefaults.colors(checkedThumbColor = primaryColor)
                            )
                        }
                    }
                }
            }

            // Linked Storage Summary
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.75f else 0.85f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Linked External Storages",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = primaryColor
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.CloudDone, contentDescription = null, tint = Color(0xFF10B981))
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Connected Locations", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                Text(
                                    text = if (externalAccountsCount > 0) "$externalAccountsCount mounted external/cloud path(s)" else "No external paths mounted yet",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            GlassmorphicBadge(
                                text = if (externalAccountsCount > 0) "$externalAccountsCount ACTIVE" else "LOCAL ONLY",
                                badgeColor = if (externalAccountsCount > 0) Color(0xFF10B981) else Color(0xFF64748B)
                            )
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(40.dp)) }
        }
    }
}

/**
 * 2. PRIVACY & SECURITY PAGE
 */
@Composable
fun PrivacySecuritySettingsPage(
    isBiometricsEnabled: Boolean,
    isAppLockEnabled: Boolean,
    onToggleBiometrics: (Boolean) -> Unit,
    onToggleAppLock: (Boolean) -> Unit,
    onOpenVault: () -> Unit,
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit = {},
    appSettings: AppSettings = AppSettings(),
    permissionAudit: DevicePermissionAudit? = null,
    isPinSet: Boolean = false,
    onTogglePrivateVaultEnabled: (Boolean) -> Unit = {},
    onToggleStealthMode: (Boolean) -> Unit = {},
    onToggleIncognitoBrowsing: (Boolean) -> Unit = {},
    onAutoLockTimeoutChange: (Long) -> Unit = {},
    onChangePin: (currentPin: String, newPin: String) -> Boolean = { _, _ -> false },
    onSelectAppLockMethod: (AppLockAuthMethod) -> Unit = {},
    onChangeAppLockCredential: (AppLockAuthMethod, String, String) -> Boolean = { _, _, _ -> false },
    onVerifyAppLockCredential: (String) -> Boolean = { false },
    onToggleFingerprint: (Boolean) -> Unit = {},
    onToggleFace: (Boolean) -> Unit = {},
    onRequestStoragePermission: () -> Unit = {}
) {
    val context = LocalContext.current
    val isDark = MaterialTheme.colorScheme.background == DarkPrimaryBackground
    val primaryColor = LocalAppPreferences.current.accentColor
    val audit = permissionAudit ?: remember(context) { SettingsRepository(context).auditDevicePermissions() }
    val bioCapabilities = remember(context) { BiometricAuthHelper.getHardwareCapabilities(context) }

    var showPinChangeDialog by remember { mutableStateOf(false) }
    var currentPinInput by remember { mutableStateOf("") }
    var newPinInput by remember { mutableStateOf("") }
    var confirmPinInput by remember { mutableStateOf("") }
    var pinDialogError by remember { mutableStateOf<String?>(null) }

    val timeoutOptions = listOf(
        0L to "Immediate",
        60_000L to "1 min",
        300_000L to "5 min",
        900_000L to "15 min"
    )

    ToolPageLayout(
        title = stringResource(R.string.subpage_privacy_title),
        icon = Icons.Default.Security,
        iconBg = Color(0xFF0D9488),
        subtitle = "Biometrics, master PIN & hardware encryption",
        onBack = onBack
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("privacy_settings_page"),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Hardware Encryption Badge Card
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = if (isDark) Color(0xFF0F2644) else Color(0xFFE0F2FE)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0xFF0D9488).copy(alpha = 0.2f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.Shield, contentDescription = null, tint = Color(0xFF0D9488))
                        }

                        Spacer(modifier = Modifier.width(12.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "AES-256-GCM Keystore Active",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Zero-knowledge hardware encrypted Room DB table",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // Authentication & Locks
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.75f else 0.85f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "Authentication & Lock Control",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = primaryColor
                        )

                        if (bioCapabilities.hasFingerprintHardware) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.Fingerprint, contentDescription = null, tint = primaryColor, modifier = Modifier.size(20.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column {
                                        Text("Fingerprint Authentication", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                        Text(
                                            text = if (bioCapabilities.isBiometricEnrolled) "Unlock LinkUp and Vault with Fingerprint"
                                            else "Enroll a fingerprint in Android Settings",
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                if (bioCapabilities.isBiometricEnrolled) {
                                    Switch(
                                        checked = appSettings.fingerprintEnabled,
                                        onCheckedChange = { enable ->
                                            if (isAppLockEnabled && !enable && !appSettings.faceEnabled) {
                                                onShowMessage("Keep Fingerprint or Face ID enabled while App Lock is active.")
                                            } else {
                                                onToggleFingerprint(enable)
                                                onToggleBiometrics(enable || appSettings.faceEnabled)
                                            }
                                        },
                                        colors = SwitchDefaults.colors(checkedThumbColor = primaryColor),
                                        modifier = Modifier.testTag("toggle_fingerprint_switch")
                                    )
                                } else {
                                    TextButton(onClick = {
                                        runCatching { context.startActivity(BiometricAuthHelper.createBiometricEnrollIntent()) }
                                    }) {
                                        Text("Enroll")
                                    }
                                }
                            }
                        }

                        if (bioCapabilities.hasFaceHardware) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.Face, contentDescription = null, tint = primaryColor, modifier = Modifier.size(20.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column {
                                        Text("Face ID Authentication", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                        Text(
                                            text = if (bioCapabilities.isBiometricEnrolled) "Unlock LinkUp and Vault with Face ID"
                                            else "Enroll face unlock in Android Settings",
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                if (bioCapabilities.isBiometricEnrolled) {
                                    Switch(
                                        checked = appSettings.faceEnabled,
                                        onCheckedChange = { enable ->
                                            if (isAppLockEnabled && !enable && !appSettings.fingerprintEnabled) {
                                                onShowMessage("Keep Fingerprint or Face ID enabled while App Lock is active.")
                                            } else {
                                                onToggleFace(enable)
                                                onToggleBiometrics(enable || appSettings.fingerprintEnabled)
                                            }
                                        },
                                        colors = SwitchDefaults.colors(checkedThumbColor = primaryColor),
                                        modifier = Modifier.testTag("toggle_face_switch")
                                    )
                                } else {
                                    TextButton(onClick = {
                                        runCatching { context.startActivity(BiometricAuthHelper.createBiometricEnrollIntent()) }
                                    }) {
                                        Text("Enroll")
                                    }
                                }
                            }
                        }

                        if (!bioCapabilities.hasFingerprintHardware && !bioCapabilities.hasFaceHardware) {
                            Text(
                                text = "Biometric unlock is unavailable because this device has no fingerprint or face sensor.",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.testTag("privacy_no_biometrics_notice")
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("App Lock on Launch", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                Text(
                                    text = "Require Fingerprint or Face ID when LinkUp opens or resumes",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = isAppLockEnabled,
                                onCheckedChange = { enable ->
                                    if (enable) {
                                        if (!bioCapabilities.canUseAnyBiometric) {
                                            val msg = if (bioCapabilities.hasAnyHardware) {
                                                "Enroll Fingerprint or Face ID in Android Settings first."
                                            } else {
                                                "Fingerprint or Face ID hardware is required for App Lock."
                                            }
                                            onShowMessage(msg)
                                        } else {
                                            if (!appSettings.fingerprintEnabled && !appSettings.faceEnabled) {
                                                if (bioCapabilities.canUseFingerprint) onToggleFingerprint(true)
                                                if (bioCapabilities.canUseFace) onToggleFace(true)
                                                onToggleBiometrics(true)
                                            }
                                            onToggleAppLock(true)
                                        }
                                    } else {
                                        BiometricAuthHelper.authenticate(
                                            context = context,
                                            title = "Deactivate App Lock",
                                            subtitle = "Confirm Fingerprint or Face ID to turn off App Lock",
                                            negativeButtonText = "Cancel",
                                            onSuccess = {
                                                onToggleAppLock(false)
                                                onShowMessage("App Lock deactivated")
                                            },
                                            onError = { err -> onShowMessage(err) },
                                            onCancel = { onShowMessage("Authentication cancelled. App Lock remains active.") }
                                        )
                                    }
                                },
                                colors = SwitchDefaults.colors(checkedThumbColor = primaryColor),
                                modifier = Modifier.testTag("toggle_app_lock_switch")
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Private Vault Enabled", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                Text("Allow access to encrypted storage vault in Tools", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Switch(
                                checked = appSettings.privateVaultEnabled,
                                onCheckedChange = onTogglePrivateVaultEnabled,
                                colors = SwitchDefaults.colors(checkedThumbColor = primaryColor),
                                modifier = Modifier.testTag("toggle_private_vault_switch")
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Stealth Privacy Mode", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                Text("Mask screen preview in Recent Apps & block screenshots", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Switch(
                                checked = appSettings.stealthPrivacyMode,
                                onCheckedChange = {
                                    onToggleStealthMode(it)
                                    onShowMessage(if (it) "Stealth Mode activated" else "Stealth Mode disabled")
                                },
                                colors = SwitchDefaults.colors(checkedThumbColor = primaryColor),
                                modifier = Modifier.testTag("toggle_stealth_mode_switch")
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Incognito File Browsing", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                Text("Do not record recent files or search query histories", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Switch(
                                checked = appSettings.incognitoBrowsing,
                                onCheckedChange = {
                                    onToggleIncognitoBrowsing(it)
                                    onShowMessage(if (it) "Incognito mode on" else "Incognito mode off")
                                },
                                colors = SwitchDefaults.colors(checkedThumbColor = primaryColor),
                                modifier = Modifier.testTag("toggle_incognito_switch")
                            )
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Auto-Lock Timeout", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                timeoutOptions.forEach { (ms, label) ->
                                    val selected = appSettings.autoLockTimeoutMs == ms
                                    OutlinedButton(
                                        onClick = {
                                            onAutoLockTimeoutChange(ms)
                                            onShowMessage("Auto-lock timeout set to $label")
                                        },
                                        modifier = Modifier.weight(1f),
                                        shape = RoundedCornerShape(10.dp),
                                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
                                        colors = if (selected) ButtonDefaults.outlinedButtonColors(
                                            containerColor = primaryColor.copy(alpha = 0.16f)
                                        ) else ButtonDefaults.outlinedButtonColors()
                                    ) {
                                        Text(
                                            text = label,
                                            fontSize = 10.sp,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                            color = if (selected) primaryColor else MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Encrypted Private Vault Shortcut & PIN
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.75f else 0.85f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Master Vault PIN & Access",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = primaryColor
                        )

                        Text(
                            text = "Your private vault stores hardware-encrypted confidential documents, cryptographic keys, and secret notes.",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = {
                                    if (appSettings.privateVaultEnabled) {
                                        onOpenVault()
                                    } else {
                                        onShowMessage("Enable Private Vault above to access secured files.")
                                    }
                                },
                                enabled = appSettings.privateVaultEnabled,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("open_vault_from_settings_btn"),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = primaryColor)
                            ) {
                                Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Open Private Vault", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }

                            OutlinedButton(
                                onClick = {
                                    currentPinInput = ""
                                    newPinInput = ""
                                    confirmPinInput = ""
                                    pinDialogError = null
                                    showPinChangeDialog = true
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("change_master_pin_btn"),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Default.VpnKey, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (isPinSet) "Change Vault PIN" else "Set Vault PIN", fontSize = 12.sp)
                            }
                        }
                    }
                }
            }

            // Permissions Status (Live Audit)
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.75f else 0.85f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Device Permissions Audit",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = primaryColor
                        )

                        PermissionRow(
                            name = "Storage Access",
                            status = audit.storageStatus,
                            badgeColor = if (audit.storageGranted) Color(0xFF10B981) else Color(0xFFF59E0B),
                            onClick = onRequestStoragePermission
                        )
                        PermissionRow(
                            name = "Biometric Sensor",
                            status = audit.biometricStatus,
                            badgeColor = if (audit.biometricReady) Color(0xFF10B981) else Color(0xFF64748B),
                            onClick = {
                                try {
                                    context.startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS))
                                } catch (_: Exception) {
                                }
                            }
                        )
                        PermissionRow(
                            name = "Network Connectivity",
                            status = audit.networkStatus,
                            badgeColor = if (audit.networkActive) Color(0xFF10B981) else Color(0xFFF59E0B)
                        )
                        PermissionRow(
                            name = "Notifications",
                            status = audit.notificationStatus,
                            badgeColor = if (audit.notificationGranted) Color(0xFF10B981) else Color(0xFFF59E0B),
                            onClick = {
                                try {
                                    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                        data = Uri.parse("package:${context.packageName}")
                                    }
                                    context.startActivity(intent)
                                } catch (_: Exception) {
                                }
                            }
                        )
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(40.dp)) }
        }
    }

    if (showPinChangeDialog) {
        AlertDialog(
            onDismissRequest = { showPinChangeDialog = false },
            title = { Text(if (isPinSet) "Change Vault PIN" else "Create Vault PIN", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (isPinSet) {
                        OutlinedTextField(
                            value = currentPinInput,
                            onValueChange = {
                                currentPinInput = it.filter { ch -> ch.isDigit() }
                                pinDialogError = null
                            },
                            label = { Text("Current Vault PIN") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    OutlinedTextField(
                        value = newPinInput,
                        onValueChange = {
                            newPinInput = it.filter { ch -> ch.isDigit() }.take(12)
                            pinDialogError = null
                        },
                        label = { Text("New Vault PIN (4-12 digits)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = confirmPinInput,
                        onValueChange = {
                            confirmPinInput = it.filter { ch -> ch.isDigit() }.take(12)
                            pinDialogError = null
                        },
                        label = { Text("Confirm Vault PIN") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (pinDialogError != null) {
                        Text(
                            text = pinDialogError ?: "",
                            color = MaterialTheme.colorScheme.error,
                            fontSize = 12.sp
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        when {
                            newPinInput.length < 4 -> {
                                pinDialogError = "Vault PIN must be at least 4 digits."
                            }
                            newPinInput != confirmPinInput -> {
                                pinDialogError = "Vault PINs do not match."
                            }
                            else -> {
                                val ok = onChangePin(currentPinInput, newPinInput)
                                if (ok) {
                                    showPinChangeDialog = false
                                    onShowMessage("Vault PIN saved securely")
                                } else {
                                    pinDialogError = "Current Vault PIN is incorrect."
                                }
                            }
                        }
                    }
                ) {
                    Text(stringResource(R.string.action_save), color = primaryColor, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showPinChangeDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}

@Composable
private fun PermissionRow(
    name: String,
    status: String,
    badgeColor: Color,
    onClick: (() -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(name, fontSize = 13.sp)
        GlassmorphicBadge(text = status, badgeColor = badgeColor)
    }
}

/**
 * 3. NOTIFICATIONS PAGE
 */
@Composable
fun NotificationsSettingsPage(
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit = {},
    appSettings: AppSettings = AppSettings(),
    onToggleMaster: (Boolean) -> Unit = {},
    onToggleFileTransfers: (Boolean) -> Unit = {},
    onToggleLowStorage: (Boolean) -> Unit = {},
    onToggleSecurityAlerts: (Boolean) -> Unit = {},
    onToggleJunkSuggestions: (Boolean) -> Unit = {},
    onToggleSound: (Boolean) -> Unit = {},
    onToggleVibrate: (Boolean) -> Unit = {},
    onSendTestNotification: () -> Unit = {},
    onPermissionUpdated: () -> Unit = {}
) {
    val context = LocalContext.current
    val isDark = MaterialTheme.colorScheme.background == DarkPrimaryBackground
    val primaryColor = LocalAppPreferences.current.accentColor
    var hasSysPermission by remember(context) {
        mutableStateOf(NotificationHelper.hasNotificationPermission(context))
    }

    val notificationPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasSysPermission = granted || NotificationHelper.hasNotificationPermission(context)
        onPermissionUpdated()
        if (granted) {
            onToggleMaster(true)
            onShowMessage("Notifications turned ON")
        } else {
            onShowMessage("Notification permission denied in Android settings")
        }
    }

    ToolPageLayout(
        title = stringResource(R.string.subpage_notifications_title),
        icon = Icons.Default.Notifications,
        iconBg = Color(0xFF8B5CF6),
        subtitle = "Push notifications, alert sounds & storage triggers",
        onBack = onBack
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("notifications_settings_page"),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (!hasSysPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                item {
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = Color(0xFFF59E0B).copy(alpha = 0.14f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Text("System Permission Required", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                Text(
                                    "Allow Android notifications so alerts appear in the system shade.",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Button(
                                onClick = {
                                    notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                },
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = primaryColor)
                            ) {
                                Text(stringResource(R.string.action_grant), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            // Master Switch
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.75f else 0.85f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.notif_allow_push),
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Receive system notifications and transfer logs",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = appSettings.notificationsEnabled,
                            onCheckedChange = { enabled ->
                                if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !NotificationHelper.hasNotificationPermission(context)) {
                                    onToggleMaster(true)
                                    notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                } else {
                                    onToggleMaster(enabled)
                                    onShowMessage(if (enabled) "Notifications turned ON" else "Notifications muted")
                                }
                            },
                            colors = SwitchDefaults.colors(checkedThumbColor = primaryColor),
                            modifier = Modifier.testTag("master_notification_switch")
                        )
                    }
                }
            }

            // Notification Categories
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.75f else 0.85f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.notif_triggers),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = primaryColor
                        )

                        NotificationToggleRow(
                            "File Transfers & Downloads",
                            "Notify when batch compression or transfer finishes",
                            appSettings.notifyFileTransfers,
                            appSettings.notificationsEnabled,
                            primaryColor,
                            onToggleFileTransfers
                        )
                        NotificationToggleRow(
                            "Low Storage Warning",
                            "Alert when free device storage is under 10%",
                            appSettings.notifyLowStorage,
                            appSettings.notificationsEnabled,
                            primaryColor,
                            onToggleLowStorage
                        )
                        NotificationToggleRow(
                            "Security & Vault Intruder Alert",
                            "Notify on failed biometric / PIN unlock attempts",
                            appSettings.notifySecurityAlerts,
                            appSettings.notificationsEnabled,
                            primaryColor,
                            onToggleSecurityAlerts
                        )
                        NotificationToggleRow(
                            "Weekly Junk Clean Suggestions",
                            "Suggest removing duplicate and cache files",
                            appSettings.notifyJunkSuggestions,
                            appSettings.notificationsEnabled,
                            primaryColor,
                            onToggleJunkSuggestions
                        )
                    }
                }
            }

            // Sound & Haptics
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.75f else 0.85f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.notif_sound_vibration),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = primaryColor
                        )

                        NotificationToggleRow(
                            "Notification Chime",
                            "Play audio alert chime on incoming file events",
                            appSettings.notificationSoundEnabled,
                            appSettings.notificationsEnabled,
                            primaryColor,
                            onToggleSound
                        )
                        NotificationToggleRow(
                            "Haptic Vibration",
                            "Vibrate device on transfer completion",
                            appSettings.notificationVibrateEnabled,
                            appSettings.notificationsEnabled,
                            primaryColor,
                            onToggleVibrate
                        )

                        Spacer(modifier = Modifier.height(4.dp))

                        Button(
                            onClick = onSendTestNotification,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("send_test_notification_btn"),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = primaryColor)
                        ) {
                            Text(stringResource(R.string.notif_send_test), fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(40.dp)) }
        }
    }
}

@Composable
private fun NotificationToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean,
    accentColor: Color,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(checkedThumbColor = accentColor)
        )
    }
}

/**
 * 4. APPEARANCE PAGE
 */
@Composable
fun AppearanceSettingsPage(
    currentTheme: AppThemeMode,
    onThemeChange: (AppThemeMode) -> Unit,
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit = {},
    appSettings: AppSettings = AppSettings(),
    onAccentColorChange: (Long) -> Unit = {},
    onToggleFrostedGlass: (Boolean) -> Unit = {},
    onToggleAnimatedWaves: (Boolean) -> Unit = {},
    onFontScaleChange: (Float) -> Unit = {},
    onToggleAnimations: (Boolean) -> Unit = {}
) {
    val isDark = MaterialTheme.colorScheme.background == DarkPrimaryBackground
    val primaryColor = LocalAppPreferences.current.accentColor

    val fontScales = listOf(
        0.85f to "Compact",
        1.0f to "Standard",
        1.15f to "Large"
    )

    ToolPageLayout(
        title = stringResource(R.string.subpage_appearance_title),
        icon = Icons.Default.Palette,
        iconBg = Color(0xFFF59E0B),
        subtitle = "Theme, accent colors, glassmorphic styling",
        onBack = onBack
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("appearance_settings_page"),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Theme Mode Selector Cards
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.75f else 0.85f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.appearance_theme_selection),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = primaryColor
                        )

                        ThemeCardOption(
                            title = "Black / Dark Cyber Theme",
                            subtitle = "OLED deep black (#000000) with neon electric blue waves",
                            isSelected = currentTheme == AppThemeMode.BLACK,
                            accentColor = primaryColor,
                            onClick = {
                                onThemeChange(AppThemeMode.BLACK)
                                onShowMessage("Dark Cyber theme activated")
                            }
                        )

                        ThemeCardOption(
                            title = "Light Azure Theme",
                            subtitle = "Crisp frosted white with 70% glassmorphic transparency",
                            isSelected = currentTheme == AppThemeMode.LIGHT,
                            accentColor = primaryColor,
                            onClick = {
                                onThemeChange(AppThemeMode.LIGHT)
                                onShowMessage("Light Azure theme activated")
                            }
                        )

                        ThemeCardOption(
                            title = "Follow Android System",
                            subtitle = "Automatically align with device day / night schedule",
                            isSelected = currentTheme == AppThemeMode.SYSTEM,
                            accentColor = primaryColor,
                            onClick = {
                                onThemeChange(AppThemeMode.SYSTEM)
                                onShowMessage("System theme tracking enabled")
                            }
                        )
                    }
                }
            }

            // Accent Color Chooser
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.75f else 0.85f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.appearance_accent_highlights),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = primaryColor
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AppSettings.SUPPORTED_ACCENTS.forEach { (argb, name) ->
                                val col = Color(argb)
                                val isSelected = appSettings.accentColorArgb == argb
                                Box(
                                    modifier = Modifier
                                        .size(46.dp)
                                        .clip(CircleShape)
                                        .background(col)
                                        .border(
                                            width = if (isSelected) 3.dp else 1.dp,
                                            color = if (isSelected) Color.White else Color.Transparent,
                                            shape = CircleShape
                                        )
                                        .clickable {
                                            onAccentColorChange(argb)
                                            onShowMessage("Accent color set to $name")
                                        }
                                        .testTag("accent_swatch_${name.lowercase().replace(" ", "_")}"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (isSelected) {
                                        Icon(Icons.Default.Check, contentDescription = name, tint = Color.White, modifier = Modifier.size(20.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Glassmorphism & Visual Effects
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.75f else 0.85f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.appearance_visual_effects),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = primaryColor
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("70% Translucent Frosted Glass", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                Text("Authentic pass-through light blur on cards and badges", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Switch(
                                checked = appSettings.frostedGlassEnabled,
                                onCheckedChange = onToggleFrostedGlass,
                                colors = SwitchDefaults.colors(checkedThumbColor = primaryColor)
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Ambient Animated Waves", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                Text("Subtle cyber pulse in background canvas", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Switch(
                                checked = appSettings.animatedWavesEnabled,
                                onCheckedChange = onToggleAnimatedWaves,
                                colors = SwitchDefaults.colors(checkedThumbColor = primaryColor)
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("UI Transitions & Animations", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                Text("Smooth page and modal motion effects", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Switch(
                                checked = appSettings.animationsEnabled,
                                onCheckedChange = onToggleAnimations,
                                colors = SwitchDefaults.colors(checkedThumbColor = primaryColor)
                            )
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Typography Scale", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                fontScales.forEach { (scale, label) ->
                                    val selected = kotlin.math.abs(appSettings.fontScale - scale) < 0.05f
                                    OutlinedButton(
                                        onClick = {
                                            onFontScaleChange(scale)
                                            onShowMessage("Font size set to $label")
                                        },
                                        modifier = Modifier.weight(1f),
                                        shape = RoundedCornerShape(10.dp),
                                        colors = if (selected) ButtonDefaults.outlinedButtonColors(
                                            containerColor = primaryColor.copy(alpha = 0.16f)
                                        ) else ButtonDefaults.outlinedButtonColors()
                                    ) {
                                        Text(
                                            text = label,
                                            fontSize = 11.sp,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                            color = if (selected) primaryColor else MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(40.dp)) }
        }
    }
}

@Composable
private fun ThemeCardOption(
    title: String,
    subtitle: String,
    isSelected: Boolean,
    accentColor: Color,
    onClick: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) accentColor.copy(alpha = 0.15f) else Color.Transparent
        ),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = if (isSelected) 1.5.dp else 0.5.dp,
                color = if (isSelected) accentColor else Color.Gray.copy(alpha = 0.3f),
                shape = RoundedCornerShape(12.dp)
            )
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(2.dp))
                Text(subtitle, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (isSelected) {
                Icon(Icons.Default.Check, contentDescription = "Selected", tint = accentColor, modifier = Modifier.size(20.dp))
            }
        }
    }
}
