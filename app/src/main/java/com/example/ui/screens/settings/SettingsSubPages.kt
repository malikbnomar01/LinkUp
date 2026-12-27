package com.example.ui.screens.settings

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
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
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.filled.ContentCopy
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
import androidx.compose.ui.text.font.FontFamily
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
import com.example.data.model.TaskNotificationSound
import com.example.tasks.TaskSoundPlayer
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
    val context = LocalContext.current
    val isDark = com.example.ui.theme.LocalIsDarkTheme.current
    val primaryColor = LocalAppPreferences.current.accentColor
    val user = authManager?.currentUser?.collectAsState()?.value

    val guestLabel = stringResource(R.string.settings_guest_user)
    var fullName by remember(user, guestLabel) { mutableStateOf(user?.fullName ?: guestLabel) }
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
        subtitle = stringResource(R.string.account_settings_subtitle),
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
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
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
                                        text = if (user != null) stringResource(R.string.account_badge_active) else stringResource(R.string.account_badge_signed_out),
                                        badgeColor = primaryColor
                                    )
                                }
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = if (user != null) "@$username" else stringResource(R.string.account_not_signed_in),
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        val displayAcctId = user?.formattedAccountId()
                        val exactAcctId = user?.exactNumericAccountId()
                        if (displayAcctId != null && exactAcctId != null) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(primaryColor.copy(alpha = 0.08f))
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column {
                                    Text(
                                        text = stringResource(R.string.account_id_label),
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = displayAcctId,
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontFamily = FontFamily.Monospace,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                        cm.setPrimaryClip(ClipData.newPlainText(context.getString(R.string.account_id_label), exactAcctId))
                                        onShowMessage(context.getString(R.string.account_id_copied_msg))
                                    }
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.ContentCopy,
                                        contentDescription = stringResource(R.string.account_id_copy_desc),
                                        tint = primaryColor,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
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
                            text = stringResource(R.string.account_personal_info),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = primaryColor
                        )

                        OutlinedTextField(
                            value = fullName,
                            onValueChange = { fullName = it },
                            label = { Text(stringResource(R.string.account_full_name)) },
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
                            label = { Text(stringResource(R.string.account_username)) },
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
                            label = { Text(stringResource(R.string.account_verified_email)) },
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
                                    onShowMessage(context.getString(R.string.account_sign_in_first_msg))
                                } else {
                                    val res = mgr.updateProfile(fullName, username)
                                    res.onSuccess {
                                        onShowMessage(context.getString(R.string.account_profile_saved_msg))
                                    }.onFailure { err ->
                                        onShowMessage(err.message ?: context.getString(R.string.account_profile_save_error))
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
                            Text(stringResource(R.string.account_save_profile_btn), fontWeight = FontWeight.Bold)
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
                            text = stringResource(R.string.account_email_verify_security),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = primaryColor
                        )
                        Text(
                            text = stringResource(R.string.account_email_verify_desc),
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(stringResource(R.string.account_2fa_full), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                Text(stringResource(R.string.account_2fa_require_desc), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Switch(
                                checked = appSettings.twoFactorEnabled,
                                onCheckedChange = {
                                    onToggleTwoFactor(it)
                                    onShowMessage(if (it) context.getString(R.string.account_2fa_on_short) else context.getString(R.string.account_2fa_off_short))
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
                            text = stringResource(R.string.account_linked_external),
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
                                Text(stringResource(R.string.account_connected_locations), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                Text(
                                    text = if (externalAccountsCount > 0) stringResource(R.string.account_mounted_paths_fmt, externalAccountsCount) else stringResource(R.string.account_no_external_paths),
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            GlassmorphicBadge(
                                text = if (externalAccountsCount > 0) stringResource(R.string.account_active_count_fmt, externalAccountsCount) else stringResource(R.string.account_local_only_badge),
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
    val isDark = com.example.ui.theme.LocalIsDarkTheme.current
    val primaryColor = LocalAppPreferences.current.accentColor
    val audit = permissionAudit ?: remember(context) { SettingsRepository(context).auditDevicePermissions() }
    val bioCapabilities = remember(context) { BiometricAuthHelper.getHardwareCapabilities(context) }

    var showPinChangeDialog by remember { mutableStateOf(false) }
    var currentPinInput by remember { mutableStateOf("") }
    var newPinInput by remember { mutableStateOf("") }
    var confirmPinInput by remember { mutableStateOf("") }
    var pinDialogError by remember { mutableStateOf<String?>(null) }

    val timeoutOptions = listOf(
        0L to stringResource(R.string.privacy_timeout_immediate),
        60_000L to stringResource(R.string.privacy_timeout_1m),
        300_000L to stringResource(R.string.privacy_timeout_5m),
        900_000L to stringResource(R.string.privacy_timeout_15m)
    )

    ToolPageLayout(
        title = stringResource(R.string.subpage_privacy_title),
        icon = Icons.Default.Security,
        iconBg = Color(0xFF0D9488),
        subtitle = stringResource(R.string.privacy_subtitle),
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
                                text = stringResource(R.string.privacy_aes_active),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = stringResource(R.string.privacy_aes_desc),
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
                            text = stringResource(R.string.privacy_auth_lock_control),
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
                                        Text(stringResource(R.string.privacy_fingerprint_title), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                        Text(
                                            text = if (bioCapabilities.isBiometricEnrolled) stringResource(R.string.privacy_fingerprint_desc)
                                            else stringResource(R.string.privacy_fingerprint_enroll),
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
                                                onShowMessage(context.getString(R.string.privacy_keep_biometric_msg))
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
                                        Text(stringResource(R.string.privacy_enroll_btn))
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
                                        Text(stringResource(R.string.privacy_face_title), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                        Text(
                                            text = if (bioCapabilities.isBiometricEnrolled) stringResource(R.string.privacy_face_desc)
                                            else stringResource(R.string.privacy_face_enroll),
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
                                                onShowMessage(context.getString(R.string.privacy_keep_biometric_msg))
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
                                        Text(stringResource(R.string.privacy_enroll_btn))
                                    }
                                }
                            }
                        }

                        if (!bioCapabilities.hasFingerprintHardware && !bioCapabilities.hasFaceHardware) {
                            Text(
                                text = stringResource(R.string.privacy_no_biometric_hw),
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
                                Text(stringResource(R.string.privacy_app_lock_title), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                Text(
                                    text = stringResource(R.string.privacy_app_lock_desc),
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
                                                context.getString(R.string.privacy_enroll_first_msg)
                                            } else {
                                                context.getString(R.string.privacy_hw_required_msg)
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
                                            title = context.getString(R.string.privacy_deactivate_lock_title),
                                            subtitle = context.getString(R.string.privacy_deactivate_lock_sub),
                                            negativeButtonText = context.getString(R.string.action_cancel),
                                            onSuccess = {
                                                onToggleAppLock(false)
                                                onShowMessage(context.getString(R.string.privacy_lock_deactivated))
                                            },
                                            onError = { err -> onShowMessage(err) },
                                            onCancel = { onShowMessage(context.getString(R.string.privacy_auth_cancelled)) }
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
                                Text(stringResource(R.string.privacy_vault_enabled), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                Text(stringResource(R.string.privacy_vault_enabled_desc), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                                Text(stringResource(R.string.privacy_stealth_mode), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                Text(stringResource(R.string.privacy_stealth_mode_desc), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Switch(
                                checked = appSettings.stealthPrivacyMode,
                                onCheckedChange = {
                                    onToggleStealthMode(it)
                                    onShowMessage(if (it) context.getString(R.string.privacy_stealth_on) else context.getString(R.string.privacy_stealth_off))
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
                                Text(stringResource(R.string.privacy_incognito_title), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                Text(stringResource(R.string.privacy_incognito_desc), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Switch(
                                checked = appSettings.incognitoBrowsing,
                                onCheckedChange = {
                                    onToggleIncognitoBrowsing(it)
                                    onShowMessage(if (it) context.getString(R.string.privacy_incognito_on) else context.getString(R.string.privacy_incognito_off))
                                },
                                colors = SwitchDefaults.colors(checkedThumbColor = primaryColor),
                                modifier = Modifier.testTag("toggle_incognito_switch")
                            )
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(stringResource(R.string.privacy_auto_lock_timeout), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                timeoutOptions.forEach { (ms, label) ->
                                    val selected = appSettings.autoLockTimeoutMs == ms
                                    OutlinedButton(
                                        onClick = {
                                            onAutoLockTimeoutChange(ms)
                                            onShowMessage(context.getString(R.string.privacy_timeout_set_msg, label))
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
                            text = stringResource(R.string.privacy_master_pin_title),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = primaryColor
                        )

                        Text(
                            text = stringResource(R.string.privacy_master_pin_desc),
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(
                                AppLockAuthMethod.PIN to "PIN",
                                AppLockAuthMethod.PASSWORD to "Password"
                            ).forEach { (method, label) ->
                                val selected = appSettings.appLockAuthMethod == method
                                FilterChip(
                                    selected = selected,
                                    onClick = {
                                        onSelectAppLockMethod(method)
                                        onShowMessage("App Lock method set to $label")
                                    },
                                    label = {
                                        Text(
                                            text = label,
                                            fontSize = 12.sp,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                        )
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = primaryColor.copy(alpha = 0.2f),
                                        selectedLabelColor = primaryColor
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("applock_method_${method.name.lowercase()}")
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = {
                                    if (appSettings.privateVaultEnabled) {
                                        onOpenVault()
                                    } else {
                                        onShowMessage(context.getString(R.string.privacy_enable_vault_first))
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
                                Text(stringResource(R.string.privacy_open_vault_btn), fontSize = 12.sp, fontWeight = FontWeight.Bold)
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
                                Text(
                                    text = if (appSettings.appLockAuthMethod == AppLockAuthMethod.PASSWORD) {
                                        if (isPinSet) "Change Password" else "Set Password"
                                    } else {
                                        if (isPinSet) stringResource(R.string.privacy_change_pin_btn) else stringResource(R.string.privacy_set_pin_btn)
                                    },
                                    fontSize = 12.sp
                                )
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
                            text = stringResource(R.string.privacy_permissions_audit),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = primaryColor
                        )

                        PermissionRow(
                            name = stringResource(R.string.privacy_perm_storage),
                            status = audit.storageStatus,
                            badgeColor = if (audit.storageGranted) Color(0xFF10B981) else Color(0xFFF59E0B),
                            onClick = onRequestStoragePermission
                        )
                        PermissionRow(
                            name = stringResource(R.string.privacy_perm_biometric),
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
                            name = stringResource(R.string.privacy_perm_network),
                            status = audit.networkStatus,
                            badgeColor = if (audit.networkActive) Color(0xFF10B981) else Color(0xFFF59E0B)
                        )
                        PermissionRow(
                            name = stringResource(R.string.privacy_perm_notifications),
                            status = audit.notificationStatus,
                            badgeColor = if (audit.notificationGranted) Color(0xFF10B981) else Color(0xFFF59E0B),
                            onClick = {
                                try {
                                    val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                                            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                        }
                                    } else {
                                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                            data = Uri.parse("package:${context.packageName}")
                                        }
                                    }
                                    context.startActivity(intent)
                                } catch (_: Exception) {
                                    runCatching {
                                        context.startActivity(
                                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                                data = Uri.parse("package:${context.packageName}")
                                            }
                                        )
                                    }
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
        val isPasswordMethod = appSettings.appLockAuthMethod == AppLockAuthMethod.PASSWORD
        val maxLen = if (isPasswordMethod) 64 else 12
        val kbType = if (isPasswordMethod) KeyboardType.Password else KeyboardType.NumberPassword
        AlertDialog(
            onDismissRequest = { showPinChangeDialog = false },
            title = {
                Text(
                    text = if (isPasswordMethod) {
                        if (isPinSet) "Change Master Password" else "Create Master Password"
                    } else {
                        if (isPinSet) stringResource(R.string.privacy_change_pin_btn) else stringResource(R.string.privacy_create_pin_title)
                    },
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (isPinSet) {
                        OutlinedTextField(
                            value = currentPinInput,
                            onValueChange = {
                                currentPinInput = if (isPasswordMethod) it.take(maxLen) else it.filter { ch -> ch.isDigit() }
                                pinDialogError = null
                            },
                            label = { Text(if (isPasswordMethod) "Current password" else stringResource(R.string.privacy_current_pin_label)) },
                            keyboardOptions = KeyboardOptions(keyboardType = kbType),
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    OutlinedTextField(
                        value = newPinInput,
                        onValueChange = {
                            newPinInput = if (isPasswordMethod) it.take(maxLen) else it.filter { ch -> ch.isDigit() }.take(maxLen)
                            pinDialogError = null
                        },
                        label = { Text(if (isPasswordMethod) "New password (min 4 chars)" else stringResource(R.string.privacy_new_pin_label)) },
                        keyboardOptions = KeyboardOptions(keyboardType = kbType),
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = confirmPinInput,
                        onValueChange = {
                            confirmPinInput = if (isPasswordMethod) it.take(maxLen) else it.filter { ch -> ch.isDigit() }.take(maxLen)
                            pinDialogError = null
                        },
                        label = { Text(if (isPasswordMethod) "Confirm password" else stringResource(R.string.privacy_confirm_pin_label)) },
                        keyboardOptions = KeyboardOptions(keyboardType = kbType),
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
                                pinDialogError = if (isPasswordMethod) {
                                    "Password must be at least 4 characters."
                                } else {
                                    context.getString(R.string.privacy_pin_min_len)
                                }
                            }
                            newPinInput != confirmPinInput -> {
                                pinDialogError = if (isPasswordMethod) {
                                    "Passwords do not match."
                                } else {
                                    context.getString(R.string.privacy_pin_mismatch)
                                }
                            }
                            else -> {
                                val ok = if (isPasswordMethod) {
                                    onChangeAppLockCredential(AppLockAuthMethod.PASSWORD, currentPinInput, newPinInput)
                                } else {
                                    onChangePin(currentPinInput, newPinInput)
                                }
                                if (ok) {
                                    showPinChangeDialog = false
                                    onShowMessage(
                                        if (isPasswordMethod) "Master password saved."
                                        else context.getString(R.string.privacy_pin_saved)
                                    )
                                } else {
                                    pinDialogError = if (isPasswordMethod) {
                                        "Current password is incorrect."
                                    } else {
                                        context.getString(R.string.privacy_pin_incorrect)
                                    }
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
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NotificationsSettingsPage(
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit = {},
    appSettings: AppSettings = AppSettings(),
    onToggleMaster: (Boolean) -> Unit = {},
    onToggleTasks: (Boolean) -> Unit = {},
    onToggleFileTransfers: (Boolean) -> Unit = {},
    onToggleRemoteShare: (Boolean) -> Unit = {},
    onToggleLowStorage: (Boolean) -> Unit = {},
    onToggleSubscription: (Boolean) -> Unit = {},
    onToggleAppUpdates: (Boolean) -> Unit = {},
    onToggleSecurityAlerts: (Boolean) -> Unit = {},
    onToggleJunkSuggestions: (Boolean) -> Unit = {},
    onToggleSound: (Boolean) -> Unit = {},
    onToggleVibrate: (Boolean) -> Unit = {},
    onSelectSoundId: (String) -> Unit = {},
    onSendTestNotification: () -> Unit = {},
    onPermissionUpdated: () -> Unit = {}
) {
    val context = LocalContext.current
    val isDark = com.example.ui.theme.LocalIsDarkTheme.current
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
            onShowMessage(context.getString(R.string.notif_turned_on))
        } else {
            onShowMessage(context.getString(R.string.notif_denied_msg))
        }
    }

    ToolPageLayout(
        title = stringResource(R.string.subpage_notifications_title),
        icon = Icons.Default.Notifications,
        iconBg = Color(0xFF8B5CF6),
        subtitle = stringResource(R.string.notif_subtitle),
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
                                Text(stringResource(R.string.notif_sys_perm_title), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                Text(
                                    stringResource(R.string.notif_sys_perm_desc),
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
                                text = stringResource(R.string.notif_allow_push_desc),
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
                                    onShowMessage(if (enabled) context.getString(R.string.notif_turned_on) else context.getString(R.string.notif_muted_msg))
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
                            stringResource(R.string.notif_tasks_title),
                            stringResource(R.string.notif_tasks_desc),
                            appSettings.notifyTasks,
                            appSettings.notificationsEnabled,
                            primaryColor,
                            onToggleTasks,
                            switchTag = "notif_toggle_tasks"
                        )
                        NotificationToggleRow(
                            stringResource(R.string.notif_transfers_title),
                            stringResource(R.string.notif_transfers_desc),
                            appSettings.notifyFileTransfers,
                            appSettings.notificationsEnabled,
                            primaryColor,
                            onToggleFileTransfers,
                            switchTag = "notif_toggle_transfers"
                        )
                        NotificationToggleRow(
                            stringResource(R.string.notif_remote_share_title),
                            stringResource(R.string.notif_remote_share_desc),
                            appSettings.notifyRemoteShare,
                            appSettings.notificationsEnabled,
                            primaryColor,
                            onToggleRemoteShare,
                            switchTag = "notif_toggle_remote_share"
                        )
                        NotificationToggleRow(
                            stringResource(R.string.notif_low_storage_title),
                            stringResource(R.string.notif_low_storage_desc),
                            appSettings.notifyLowStorage,
                            appSettings.notificationsEnabled,
                            primaryColor,
                            onToggleLowStorage,
                            switchTag = "notif_toggle_storage"
                        )
                        NotificationToggleRow(
                            stringResource(R.string.notif_subscription_title),
                            stringResource(R.string.notif_subscription_desc),
                            appSettings.notifySubscription,
                            appSettings.notificationsEnabled,
                            primaryColor,
                            onToggleSubscription,
                            switchTag = "notif_toggle_subscription"
                        )
                        NotificationToggleRow(
                            stringResource(R.string.notif_app_updates_title),
                            stringResource(R.string.notif_app_updates_desc),
                            appSettings.notifyAppUpdates,
                            appSettings.notificationsEnabled,
                            primaryColor,
                            onToggleAppUpdates,
                            switchTag = "notif_toggle_app_updates"
                        )
                        NotificationToggleRow(
                            stringResource(R.string.notif_security_title),
                            stringResource(R.string.notif_security_desc),
                            appSettings.notifySecurityAlerts,
                            appSettings.notificationsEnabled,
                            primaryColor,
                            onToggleSecurityAlerts,
                            switchTag = "notif_toggle_security"
                        )
                        NotificationToggleRow(
                            stringResource(R.string.notif_junk_title),
                            stringResource(R.string.notif_junk_desc),
                            appSettings.notifyJunkSuggestions,
                            appSettings.notificationsEnabled,
                            primaryColor,
                            onToggleJunkSuggestions,
                            switchTag = "notif_toggle_junk"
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
                            stringResource(R.string.notif_chime_title),
                            stringResource(R.string.notif_chime_desc),
                            appSettings.notificationSoundEnabled,
                            appSettings.notificationsEnabled,
                            primaryColor,
                            onToggleSound,
                            switchTag = "notif_toggle_sound"
                        )
                        NotificationToggleRow(
                            stringResource(R.string.notif_vibrate_title),
                            stringResource(R.string.notif_vibrate_desc),
                            appSettings.notificationVibrateEnabled,
                            appSettings.notificationsEnabled,
                            primaryColor,
                            onToggleVibrate,
                            switchTag = "notif_toggle_vibrate"
                        )

                        Text(
                            text = stringResource(R.string.notif_alert_sound_label),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            TaskNotificationSound.entries.forEach { sound ->
                                val selected = appSettings.notificationSoundId.equals(sound.id, ignoreCase = true)
                                FilterChip(
                                    selected = selected,
                                    enabled = appSettings.notificationsEnabled && appSettings.notificationSoundEnabled,
                                    onClick = {
                                        onSelectSoundId(sound.id)
                                        if (sound != TaskNotificationSound.SILENT) {
                                            TaskSoundPlayer.playSound(context, sound)
                                        }
                                    },
                                    label = {
                                        Text(
                                            text = stringResource(sound.labelRes),
                                            fontSize = 12.sp,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                        )
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = primaryColor.copy(alpha = 0.2f),
                                        selectedLabelColor = primaryColor
                                    ),
                                    modifier = Modifier.testTag("notif_sound_${sound.id}")
                                )
                            }
                        }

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
    onCheckedChange: (Boolean) -> Unit,
    switchTag: String = ""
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
            colors = SwitchDefaults.colors(checkedThumbColor = accentColor),
            modifier = if (switchTag.isNotBlank()) Modifier.testTag(switchTag) else Modifier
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
    onToggleAnimations: (Boolean) -> Unit = {},
    isVipActive: Boolean = false,
    onOpenPremium: () -> Unit = {}
) {
    val context = LocalContext.current
    val isDark = com.example.ui.theme.LocalIsDarkTheme.current
    val isGolden = com.example.ui.theme.LocalIsGoldenTheme.current
    val primaryColor = LocalAppPreferences.current.accentColor
    var showGoldenVipUpgradeDialog by remember { mutableStateOf(false) }

    val fontScales = listOf(
        0.85f to stringResource(R.string.appearance_scale_compact),
        1.0f to stringResource(R.string.appearance_scale_standard),
        1.15f to stringResource(R.string.appearance_scale_large)
    )

    ToolPageLayout(
        title = stringResource(R.string.subpage_appearance_title),
        icon = Icons.Default.Palette,
        iconBg = Color(0xFFF59E0B),
        subtitle = stringResource(R.string.appearance_subtitle),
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
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (isGolden) Modifier.border(0.8.dp, com.example.ui.theme.GoldenDivider, RoundedCornerShape(16.dp))
                            else Modifier
                        )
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
                            title = stringResource(R.string.appearance_theme_dark),
                            subtitle = stringResource(R.string.appearance_theme_dark_desc),
                            isSelected = currentTheme == AppThemeMode.BLACK,
                            accentColor = primaryColor,
                            onClick = {
                                onThemeChange(AppThemeMode.BLACK)
                                onShowMessage(context.getString(R.string.appearance_theme_dark_msg))
                            }
                        )

                        ThemeCardOption(
                            title = stringResource(R.string.appearance_theme_light),
                            subtitle = stringResource(R.string.appearance_theme_light_desc),
                            isSelected = currentTheme == AppThemeMode.LIGHT,
                            accentColor = primaryColor,
                            onClick = {
                                onThemeChange(AppThemeMode.LIGHT)
                                onShowMessage(context.getString(R.string.appearance_theme_light_msg))
                            }
                        )

                        ThemeCardOption(
                            title = stringResource(R.string.appearance_theme_system),
                            subtitle = stringResource(R.string.appearance_theme_system_desc),
                            isSelected = currentTheme == AppThemeMode.SYSTEM,
                            accentColor = primaryColor,
                            onClick = {
                                onThemeChange(AppThemeMode.SYSTEM)
                                onShowMessage(context.getString(R.string.appearance_theme_system_msg))
                            }
                        )

                        // Golden Theme (Exclusive VIP Theme — previewable by all, selectable only by active VIP)
                        val isGoldenSelected = currentTheme == AppThemeMode.GOLDEN && isVipActive
                        val goldenCardBorder = when {
                            isGoldenSelected -> com.example.ui.theme.GoldenMetallicLight
                            isVipActive -> com.example.ui.theme.GoldenPrimary.copy(alpha = 0.72f)
                            else -> com.example.ui.theme.GoldenPrimary.copy(alpha = 0.45f)
                        }
                        val goldenCardBg = Brush.linearGradient(
                            colors = if (isDark) {
                                listOf(
                                    com.example.ui.theme.GoldenSecondaryBackground,
                                    Color(0xFF1F1A0D),
                                    com.example.ui.theme.GoldenPrimaryBackground
                                )
                            } else {
                                listOf(
                                    Color(0xFFFFFBEB),
                                    Color(0xFFFEF3C7).copy(alpha = 0.85f),
                                    Color(0xFFFFF7D6)
                                )
                            }
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("appearance_golden_vip_theme_card")
                                .clip(RoundedCornerShape(14.dp))
                                .background(goldenCardBg)
                                .border(
                                    width = if (isGoldenSelected) 2.dp else 1.dp,
                                    color = goldenCardBorder,
                                    shape = RoundedCornerShape(14.dp)
                                )
                                .clickable {
                                    if (isVipActive) {
                                        onThemeChange(AppThemeMode.GOLDEN)
                                        onShowMessage("Golden Theme activated")
                                    } else {
                                        showGoldenVipUpgradeDialog = true
                                    }
                                }
                                .padding(horizontal = 14.dp, vertical = 12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                // Mini luxury obsidian-and-gold swatch preview
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(
                                            Brush.linearGradient(
                                                listOf(
                                                    com.example.ui.theme.GoldenPrimaryBackground,
                                                    com.example.ui.theme.GoldenElevatedSurface
                                                )
                                            )
                                        )
                                        .border(
                                            width = 1.dp,
                                            color = com.example.ui.theme.GoldenPrimary.copy(alpha = 0.8f),
                                            shape = RoundedCornerShape(10.dp)
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        painter = androidx.compose.ui.res.painterResource(id = R.drawable.ic_crown),
                                        contentDescription = stringResource(R.string.theme_golden_title),
                                        tint = com.example.ui.theme.GoldenMetallicLight,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = stringResource(R.string.theme_golden_title),
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (isDark) com.example.ui.theme.GoldenText else Color(0xFF3F2E07)
                                        )
                                        com.example.ui.screens.premium.VipCrownBadge(
                                            label = "VIP",
                                            compact = true,
                                            glowing = true,
                                            modifier = Modifier.testTag("appearance_golden_vip_theme_badge")
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = if (isVipActive) {
                                            stringResource(R.string.theme_golden_desc_active)
                                        } else {
                                            stringResource(R.string.theme_golden_desc_locked)
                                        },
                                        fontSize = 11.sp,
                                        color = if (isDark) com.example.ui.theme.GoldenSoftText.copy(alpha = 0.88f) else Color(0xFF78530A)
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    // Subtle palette preview dots
                                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                        listOf(
                                            com.example.ui.theme.GoldenPrimaryBackground,
                                            com.example.ui.theme.GoldenSurface,
                                            com.example.ui.theme.GoldenBurnished,
                                            com.example.ui.theme.GoldenPrimary,
                                            com.example.ui.theme.GoldenMetallicLight
                                        ).forEach { swatch ->
                                            Box(
                                                modifier = Modifier
                                                    .size(10.dp)
                                                    .clip(CircleShape)
                                                    .background(swatch)
                                                    .border(0.5.dp, Color.White.copy(alpha = 0.35f), CircleShape)
                                            )
                                        }
                                    }
                                }
                                if (!isVipActive) {
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(CircleShape)
                                            .background(com.example.ui.theme.GoldenPrimary.copy(alpha = 0.18f))
                                            .border(1.dp, com.example.ui.theme.GoldenPrimary.copy(alpha = 0.65f), CircleShape)
                                            .testTag("appearance_golden_vip_lock_icon"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Lock,
                                            contentDescription = stringResource(R.string.theme_golden_locked_desc),
                                            tint = if (isDark) com.example.ui.theme.GoldenMetallicLight else Color(0xFF92400E),
                                            modifier = Modifier.size(17.dp)
                                        )
                                    }
                                } else if (isGoldenSelected) {
                                    Box(
                                        modifier = Modifier
                                            .size(30.dp)
                                            .clip(CircleShape)
                                            .background(com.example.ui.theme.goldenGradientBrush())
                                            .testTag("appearance_golden_vip_selected_icon"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Check,
                                            contentDescription = stringResource(R.string.appearance_selected_desc),
                                            tint = com.example.ui.theme.GoldenOnPrimary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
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
                                            onShowMessage(context.getString(R.string.appearance_accent_set_msg, name))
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
                                Text(stringResource(R.string.appearance_frosted_title), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                Text(stringResource(R.string.appearance_frosted_desc), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                                Text(stringResource(R.string.appearance_waves_title), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                Text(stringResource(R.string.appearance_waves_desc), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                                Text(stringResource(R.string.appearance_transitions_title), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                Text(stringResource(R.string.appearance_transitions_desc), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Switch(
                                checked = appSettings.animationsEnabled,
                                onCheckedChange = onToggleAnimations,
                                colors = SwitchDefaults.colors(checkedThumbColor = primaryColor)
                            )
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(stringResource(R.string.appearance_typography_scale), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                fontScales.forEach { (scale, label) ->
                                    val selected = kotlin.math.abs(appSettings.fontScale - scale) < 0.05f
                                    OutlinedButton(
                                        onClick = {
                                            onFontScaleChange(scale)
                                            onShowMessage(context.getString(R.string.appearance_font_set_msg, label))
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

    if (showGoldenVipUpgradeDialog) {
        AlertDialog(
            onDismissRequest = { showGoldenVipUpgradeDialog = false },
            containerColor = com.example.ui.theme.GoldenSecondaryBackground,
            shape = RoundedCornerShape(22.dp),
            modifier = Modifier
                .border(
                    width = 1.dp,
                    color = com.example.ui.theme.GoldenBorderStrong,
                    shape = RoundedCornerShape(22.dp)
                )
                .testTag("golden_theme_vip_upgrade_dialog"),
            icon = {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(com.example.ui.theme.goldenGradientBrush()),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = androidx.compose.ui.res.painterResource(id = R.drawable.ic_crown),
                        contentDescription = stringResource(R.string.vip_crown_desc),
                        tint = com.example.ui.theme.GoldenOnPrimary,
                        modifier = Modifier.size(30.dp)
                    )
                }
            },
            title = {
                Text(
                    text = stringResource(R.string.theme_golden_unlock_title),
                    fontSize = 19.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = com.example.ui.theme.GoldenMetallicLight
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Transform every screen of LinkUp with deep luxury black, dark charcoal surfaces, metallic gold accents, and champagne highlights.",
                        fontSize = 13.sp,
                        color = com.example.ui.theme.GoldenText.copy(alpha = 0.92f)
                    )
                    Text(
                        text = "Golden Theme is included exclusively with an active LinkUp VIP Membership.",
                        fontSize = 12.sp,
                        color = com.example.ui.theme.GoldenSoftText
                    )
                }
            },
            confirmButton = {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(com.example.ui.theme.goldenGradientBrush())
                        .clickable {
                            showGoldenVipUpgradeDialog = false
                            onOpenPremium()
                        }
                        .defaultMinSize(minHeight = 48.dp)
                        .padding(horizontal = 18.dp, vertical = 10.dp)
                        .testTag("golden_theme_vip_upgrade_cta"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Become a VIP Member",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = com.example.ui.theme.GoldenOnPrimary
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showGoldenVipUpgradeDialog = false },
                    modifier = Modifier.testTag("golden_theme_vip_upgrade_dismiss")
                ) {
                    Text(
                        text = "Not Now",
                        color = com.example.ui.theme.GoldenSoftText,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        )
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
                Icon(Icons.Default.Check, contentDescription = stringResource(R.string.appearance_selected_desc), tint = accentColor, modifier = Modifier.size(20.dp))
            }
        }
    }
}
