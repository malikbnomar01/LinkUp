package com.example.ui.modals

import android.content.Intent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Diamond
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SheetState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.local.VaultManager
import com.example.data.model.ExternalStorageAccount
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.data.model.NoteItem
import com.example.data.model.NotificationItem
import com.example.data.model.StorageDevice
import com.example.ui.components.FileItemRow
import com.example.ui.theme.DarkCyan
import com.example.ui.theme.DarkElectricBlue
import com.example.ui.theme.DarkPrimaryBackground
import com.example.ui.theme.LightCyan
import com.example.ui.theme.LightPrimaryBlue
import kotlinx.coroutines.launch
import java.io.File

// 2. Notification Center Modal
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotificationCenterModal(
    notifications: List<NotificationItem>,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.modal_notif_center_title), fontWeight = FontWeight.Bold)
            }
        },
        text = {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().height(320.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (notifications.isEmpty()) {
                    item {
                        Text(stringResource(R.string.modal_notif_empty), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                } else {
                    items(notifications) { notif ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(notif.title, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                    Text(notif.timeFormatted, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(notif.message, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) }
        }
    )
}

// 3. User Profile Modal
@Composable
fun UserProfileModal(onDismiss: () -> Unit) {
    val isDark = com.example.ui.theme.LocalIsDarkTheme.current
    val primaryAccent = if (isDark) DarkElectricBlue else LightPrimaryBlue

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight(0.92f),
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(stringResource(R.string.modal_account_sub_title), fontWeight = FontWeight.ExtraBold, fontSize = 18.sp)
                IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.Close, contentDescription = stringResource(R.string.action_close))
                }
            }
        },
        text = {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Profile Card from screenshot 6
                item {
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(0.5.dp, if (com.example.ui.theme.LocalIsGoldenTheme.current) com.example.ui.theme.GoldenDivider else if (isDark) Color(0xFF1E3A8A) else Color(0xFFD4E9F8), RoundedCornerShape(16.dp))
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(54.dp)
                                        .clip(CircleShape)
                                        .background(Brush.linearGradient(listOf(Color(0xFF0284C7), Color(0xFF0D9488)))),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("MA", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color.White)
                                }

                                Spacer(modifier = Modifier.width(12.dp))

                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Malik Abidi", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                                    Text("@malik.abidi", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text("malik.abidi@gmail.com", fontSize = 11.sp, color = primaryAccent)
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(Color(0xFF10B981).copy(alpha = 0.15f))
                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                    ) {
                                        Text(stringResource(R.string.modal_status_active), fontSize = 9.sp, fontWeight = FontWeight.Bold, color = Color(0xFF10B981))
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(12.dp))

                            // 4 Mini Stats Row
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                MiniStatItem(stringResource(R.string.modal_stat_joined), stringResource(R.string.modal_stat_joined_val))
                                MiniStatItem(stringResource(R.string.modal_stat_email_verified), stringResource(R.string.comp_yes))
                                MiniStatItem(stringResource(R.string.modal_stat_security), stringResource(R.string.modal_stat_security_good))
                                MiniStatItem(stringResource(R.string.modal_stat_last_login), stringResource(R.string.modal_stat_last_login_val))
                            }
                        }
                    }
                }

                // LinkUp Premium Card from screenshot 6
                item {
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, Color(0xFF2563EB).copy(alpha = 0.5f), RoundedCornerShape(16.dp))
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.Diamond, contentDescription = null, tint = Color(0xFF2563EB), modifier = Modifier.size(20.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(stringResource(R.string.modal_linkup_premium), fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                }
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(Color(0xFF10B981).copy(alpha = 0.2f))
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    Text(stringResource(R.string.modal_active_paid_plan), fontSize = 9.sp, fontWeight = FontWeight.Bold, color = Color(0xFF10B981))
                                }
                            }

                            Spacer(modifier = Modifier.height(10.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(60.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFF0284C7).copy(alpha = 0.15f))
                                        .border(2.dp, Color(0xFF0284C7), CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Text("18", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = primaryAccent)
                                        Text(stringResource(R.string.modal_days_left), fontSize = 8.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }

                                Column {
                                    Text(stringResource(R.string.modal_next_renewal_fmt, "Sep 15, 2025"), fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(stringResource(R.string.modal_price_month_fmt, "$4.99"), fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(stringResource(R.string.modal_auto_renewal_on), fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF10B981))
                                }
                            }
                        }
                    }
                }

                // Storage Usage breakdown from screenshot 6
                item {
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(0.5.dp, if (com.example.ui.theme.LocalIsGoldenTheme.current) com.example.ui.theme.GoldenDivider else if (isDark) Color(0xFF1E3A8A) else Color(0xFFD4E9F8), RoundedCornerShape(16.dp))
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(stringResource(R.string.modal_storage_usage), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                Text(stringResource(R.string.modal_manage_storage_link), fontSize = 11.sp, color = primaryAccent)
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(stringResource(R.string.modal_storage_usage_fmt), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(modifier = Modifier.height(6.dp))
                            LinearProgressIndicator(
                                progress = { 0.38f },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(3.dp)),
                                color = Color(0xFF0284C7),
                                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                                strokeCap = StrokeCap.Round
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_done)) }
        }
    )
}

@Composable
private fun MiniStatItem(label: String, value: String) {
    Column {
        Text(label, fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, fontSize = 10.sp, fontWeight = FontWeight.Bold)
    }
}

// 4. Premium Paywall Modal
data class SubscriptionPlanItem(
    val id: String,
    val title: String,
    val durationText: String,
    val price: String,
    val trialNote: String,
    val savingsBadge: String? = null,
    val isBestValue: Boolean = false,
    val isPopular: Boolean = false,
    val isDeviceOffer: Boolean = false
)

@Composable
fun PremiumPaywallModal(
    onDismiss: () -> Unit,
    vaultManager: VaultManager? = null,
    onPlanSelected: ((String) -> Unit)? = null
) {
    val currency = remember { com.example.data.vip.VipRegionCurrency.detectFromLocale() }
    val offers = com.example.data.vip.VipOffer.ALL_OFFERS
    var selectedPlanId by remember {
        mutableStateOf(
            com.example.data.vip.VipOffer.fromId(vaultManager?.getSelectedPlanId())?.id
                ?: com.example.data.vip.VipOffer.VIP_6_MONTHS.id
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    com.example.ui.theme.VipGoldDark,
                                    com.example.ui.theme.VipGold,
                                    com.example.ui.theme.VipGoldLight
                                )
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = androidx.compose.ui.res.painterResource(com.example.R.drawable.ic_crown),
                        contentDescription = null,
                        tint = Color(0xFF0A1628),
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(stringResource(R.string.modal_pro_sub_title), fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                    Text(stringResource(R.string.modal_pro_sub_subtitle), fontSize = 11.sp, color = com.example.ui.theme.VipGold, fontWeight = FontWeight.Bold)
                }
            }
        },
        text = {
            LazyColumn(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    Text(stringResource(R.string.modal_select_plan), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                }

                items(offers) { offer ->
                    val isSelected = selectedPlanId == offer.id
                    Card(
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (isSelected) com.example.ui.theme.VipGold.copy(alpha = 0.12f)
                            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { selectedPlanId = offer.id }
                            .border(
                                width = if (isSelected) 2.dp else 1.dp,
                                color = if (isSelected) com.example.ui.theme.VipGold
                                else MaterialTheme.colorScheme.outline.copy(alpha = 0.2f),
                                shape = RoundedCornerShape(12.dp)
                            )
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier = Modifier
                                            .size(18.dp)
                                            .clip(CircleShape)
                                            .border(2.dp, if (isSelected) com.example.ui.theme.VipGold else Color.Gray, CircleShape)
                                            .background(if (isSelected) com.example.ui.theme.VipGold else Color.Transparent),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (isSelected) {
                                            Icon(Icons.Default.Check, contentDescription = null, tint = Color(0xFF0A1628), modifier = Modifier.size(12.dp))
                                        }
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = offer.title,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                        color = if (isSelected) com.example.ui.theme.VipGold else MaterialTheme.colorScheme.onSurface
                                    )
                                }

                                Text(
                                    text = offer.formattedPrice(currency),
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 15.sp,
                                    color = if (isSelected) com.example.ui.theme.VipGold else MaterialTheme.colorScheme.onSurface
                                )
                            }

                            Spacer(modifier = Modifier.height(4.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = offer.shortTitle,
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )

                                if (offer.badgeLabel != null) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(com.example.ui.theme.VipGold)
                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = offer.badgeLabel,
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color(0xFF0A1628)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                item {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(stringResource(R.string.modal_included_benefits), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.padding(top = 2.dp)) {
                        ProBenefitItem(stringResource(R.string.modal_benefit_scan))
                        ProBenefitItem(stringResource(R.string.modal_benefit_vault))
                        ProBenefitItem(stringResource(R.string.modal_benefit_remote))
                        ProBenefitItem(stringResource(R.string.modal_benefit_studio))
                        ProBenefitItem(stringResource(R.string.modal_benefit_blocknote))
                        ProBenefitItem(stringResource(R.string.modal_benefit_multidevice))
                    }
                }
            }
        },
        confirmButton = {
            val selectedOffer = offers.firstOrNull { it.id == selectedPlanId } ?: com.example.data.vip.VipOffer.VIP_6_MONTHS
            Button(
                onClick = {
                    vaultManager?.setSelectedPlan(selectedOffer.id)
                    onPlanSelected?.invoke(selectedOffer.id)
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(containerColor = com.example.ui.theme.VipGold),
                shape = RoundedCornerShape(10.dp)
            ) {
                Text(
                    text = stringResource(R.string.modal_start_free_trial),
                    color = Color(0xFF0A1628),
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.modal_later)) }
        }
    )
}

@Composable
private fun ProBenefitItem(text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 3.dp)) {
        Icon(Icons.Default.Check, contentDescription = null, tint = Color(0xFF10B981), modifier = Modifier.size(15.dp))
        Spacer(modifier = Modifier.width(8.dp))
        Text(text, fontSize = 11.sp, fontWeight = FontWeight.Medium)
    }
}

// 5. Private Vault Dialog
@Composable
fun PrivateVaultDialog(
    vaultManager: VaultManager,
    onDismiss: () -> Unit,
    onRestoreFile: (FileItem) -> Unit
) {
    val context = LocalContext.current
    var isUnlocked by remember { mutableStateOf(false) }
    var pinInput by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var vaultFiles by remember { mutableStateOf<List<FileItem>>(emptyList()) }

    LaunchedEffect(isUnlocked) {
        if (isUnlocked) {
            vaultFiles = vaultManager.getVaultFiles()
        }
    }

    val isPinConfigured = vaultManager.isPinSet()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = if (isUnlocked) Icons.Default.LockOpen else Icons.Default.Lock,
                    contentDescription = null,
                    tint = Color(0xFF7857FF),
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    stringResource(if (isUnlocked) R.string.modal_vault_unlocked else R.string.modal_vault_security),
                    fontWeight = FontWeight.Bold
                )
            }
        },
        text = {
            if (!isUnlocked) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = stringResource(if (isPinConfigured) R.string.modal_vault_enter_pin else R.string.modal_vault_create_pin),
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    OutlinedTextField(
                        value = pinInput,
                        onValueChange = { if (it.length <= 4 && it.all { ch -> ch.isDigit() }) pinInput = it },
                        placeholder = { Text("••••") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.width(140.dp)
                    )

                    val curError = errorMessage
                    if (curError != null) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(curError, color = MaterialTheme.colorScheme.error, fontSize = 11.sp)
                    }

                    if (vaultManager.isBiometricsEnabled()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        IconButton(
                            onClick = { isUnlocked = true },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(Icons.Default.Fingerprint, contentDescription = stringResource(R.string.comp_biometric_unlock), tint = Color(0xFF0BAF83), modifier = Modifier.size(32.dp))
                        }
                        Text(stringResource(R.string.modal_vault_tap_biometric), fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            } else {
                Column(modifier = Modifier.fillMaxWidth().height(280.dp)) {
                    Text(stringResource(R.string.modal_vault_encrypted_files_fmt, vaultFiles.size), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    Spacer(modifier = Modifier.height(8.dp))

                    if (vaultFiles.isEmpty()) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(stringResource(R.string.modal_vault_empty_msg), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    } else {
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(vaultFiles) { file ->
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(file.name, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                            Text(file.formattedSize, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        TextButton(onClick = {
                                            onRestoreFile(file)
                                            vaultFiles = vaultManager.getVaultFiles()
                                        }) {
                                            Text(stringResource(R.string.trash_restore), fontSize = 11.sp, color = Color(0xFF7857FF))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (!isUnlocked) {
                Button(
                    onClick = {
                        if (!isPinConfigured) {
                            if (vaultManager.setPin(pinInput)) {
                                isUnlocked = true
                            } else {
                                errorMessage = context.getString(R.string.modal_vault_pin_4_digits)
                            }
                        } else {
                            if (vaultManager.verifyPin(pinInput)) {
                                isUnlocked = true
                                errorMessage = null
                            } else {
                                errorMessage = context.getString(R.string.modal_vault_incorrect_pin)
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF7857FF))
                ) {
                    Text(stringResource(if (isPinConfigured) R.string.modal_vault_unlock else R.string.modal_vault_set_pin_open))
                }
            } else {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        }
    )
}

// 6. Text Editor Modal
@Composable
fun TextEditorModal(
    fileItem: FileItem?,
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit
) {
    var fileName by remember { mutableStateOf(fileItem?.name ?: "New_Note.txt") }
    var content by remember {
        val initialText = if (fileItem != null) {
            com.example.util.SafeTextLoader.readBoundedText(File(fileItem.path), maxChars = 256 * 1024).text
        } else ""
        mutableStateOf(initialText)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.fillMaxWidth().fillMaxHeight(0.85f),
        title = {
            OutlinedTextField(
                value = fileName,
                onValueChange = { fileName = it },
                label = { Text(stringResource(R.string.modal_editor_file_name)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        text = {
            OutlinedTextField(
                value = content,
                onValueChange = { content = it },
                placeholder = { Text(stringResource(R.string.modal_editor_placeholder)) },
                modifier = Modifier.fillMaxSize()
            )
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(fileName, content)
                    onDismiss()
                }
            ) {
                Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        }
    )
}

// 7. Storage Analyzer Modal
@Composable
fun StorageAnalyzerModal(
    breakdown: Map<FileCategory, Long>,
    storageDevice: StorageDevice?,
    onCleanCache: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.PieChart, contentDescription = null, tint = Color(0xFF00A8FF))
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.modal_storage_breakdown), fontWeight = FontWeight.Bold)
            }
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth().height(320.dp)) {
                if (storageDevice != null) {
                    Text(
                        text = stringResource(R.string.modal_storage_used_of_fmt, storageDevice.formattedUsed, storageDevice.formattedTotal),
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    LinearProgressIndicator(
                        progress = { storageDevice.usedRatio },
                        modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                        color = Color(0xFF00A8FF),
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        strokeCap = StrokeCap.Round
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                }

                Text(stringResource(R.string.modal_storage_categories), fontWeight = FontWeight.Bold, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(modifier = Modifier.height(8.dp))

                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(breakdown.entries.toList()) { entry ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(stringResource(entry.key.displayNameRes), fontSize = 13.sp, fontWeight = FontWeight.Medium)
                            Text(StorageDevice.formatBytes(entry.value), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onCleanCache()
                    onDismiss()
                }
            ) {
                Text(stringResource(R.string.modal_clean_junk_btn))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) }
        }
    )
}

// 8. Nearby Devices Radar Modal
@Composable
fun NearbyDevicesModal(onDismiss: () -> Unit) {
    val transition = rememberInfiniteTransition(label = "radar")
    val pulse by transition.animateFloat(
        initialValue = 0.2f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(tween(2000, easing = LinearEasing), RepeatMode.Restart),
        label = "pulse"
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Devices, contentDescription = null, tint = Color(0xFF13C9F5))
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.modal_nearby_devices), fontWeight = FontWeight.Bold)
            }
        },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.modal_nearby_scanning), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(modifier = Modifier.height(16.dp))

                Box(
                    modifier = Modifier.size(140.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        drawCircle(
                            color = Color(0xFF13C9F5).copy(alpha = (1f - pulse).coerceIn(0f, 1f)),
                            radius = size.minDimension / 2f * pulse
                        )
                        drawCircle(
                            color = Color(0xFF00A8FF).copy(alpha = 0.4f),
                            radius = size.minDimension / 4f
                        )
                    }

                    Icon(
                        imageVector = Icons.Default.Devices,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(36.dp)
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text(stringResource(R.string.modal_nearby_peers_fmt, 1), fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text("• Pixel 9 Pro (LinkUp Desktop Hub)", fontSize = 11.sp, color = Color(0xFF0BAF83))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_done)) }
        }
    )
}
