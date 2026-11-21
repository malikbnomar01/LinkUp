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
import androidx.compose.material.icons.filled.Search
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.VaultManager
import com.example.data.model.ExternalStorageAccount
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.data.model.NoteItem
import com.example.data.model.NotificationItem
import com.example.data.model.StorageDevice
import com.example.ui.components.FileItemRow
import com.example.ui.components.GlobalSearchResultRow
import com.example.ui.theme.DarkCyan
import com.example.ui.theme.DarkElectricBlue
import com.example.ui.theme.DarkPrimaryBackground
import com.example.ui.theme.LightCyan
import com.example.ui.theme.LightPrimaryBlue
import kotlinx.coroutines.launch
import java.io.File

// 1. Search Modal
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchModal(
    files: List<FileItem>,
    notes: List<NoteItem>,
    externalAccounts: List<ExternalStorageAccount> = emptyList(),
    onDismiss: () -> Unit,
    onFileClick: (FileItem) -> Unit,
    onNoteClick: (NoteItem) -> Unit
) {
    var query by remember { mutableStateOf("") }
    val isDark = MaterialTheme.colorScheme.background == DarkPrimaryBackground
    val primaryAccent = if (isDark) DarkElectricBlue else LightPrimaryBlue

    val allSearchableFiles = remember(files, externalAccounts) {
        val cloudFiles = externalAccounts.flatMap { it.files }
        (files + cloudFiles).distinctBy { it.path }
    }

    val matchingFiles = remember(query, allSearchableFiles) {
        if (query.isBlank()) emptyList()
        else allSearchableFiles.filter { it.name.contains(query, ignoreCase = true) }
    }
    val matchingNotes = remember(query, notes) {
        if (query.isBlank()) emptyList()
        else notes.filter { it.title.contains(query, ignoreCase = true) || it.content.contains(query, ignoreCase = true) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.fillMaxWidth().fillMaxHeight(0.85f),
        title = {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search local & cloud files, notes...") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = primaryAccent) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) {
                            Icon(Icons.Default.Close, contentDescription = "Clear")
                        }
                    }
                },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        text = {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (query.isBlank()) {
                    item {
                        Text(
                            text = "Type to search your local files, connected cloud drives, documents, and notes.",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else if (matchingFiles.isEmpty() && matchingNotes.isEmpty()) {
                    item {
                        Text(
                            text = "No items found matching \"$query\"",
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (matchingFiles.isNotEmpty()) {
                    item {
                        Text("Files (${matchingFiles.size})", fontWeight = FontWeight.Bold, color = primaryAccent, fontSize = 14.sp)
                    }
                    items(matchingFiles) { file ->
                        GlobalSearchResultRow(
                            item = file,
                            onClick = { onDismiss(); onFileClick(file) }
                        )
                    }
                }

                if (matchingNotes.isNotEmpty()) {
                    item {
                        Text("Notes (${matchingNotes.size})", fontWeight = FontWeight.Bold, color = primaryAccent, fontSize = 14.sp)
                    }
                    items(matchingNotes) { note ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onDismiss(); onNoteClick(note) }
                                .padding(vertical = 4.dp)
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text(note.title, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                Text(note.content, fontSize = 11.sp, maxLines = 2, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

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
                Text("Notification Center", fontWeight = FontWeight.Bold)
            }
        },
        text = {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().height(320.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (notifications.isEmpty()) {
                    item {
                        Text("No notifications right now.", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

// 3. User Profile Modal
@Composable
fun UserProfileModal(onDismiss: () -> Unit) {
    val isDark = MaterialTheme.colorScheme.background == DarkPrimaryBackground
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
                Text("Account & Subscription", fontWeight = FontWeight.ExtraBold, fontSize = 18.sp)
                IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.Close, contentDescription = "Close")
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
                            .border(0.5.dp, if (isDark) Color(0xFF1E3A8A) else Color(0xFFD4E9F8), RoundedCornerShape(16.dp))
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
                                        Text("• Active", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = Color(0xFF10B981))
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(12.dp))

                            // 4 Mini Stats Row
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                MiniStatItem("Joined", "Jan 2024")
                                MiniStatItem("Email verified", "Yes")
                                MiniStatItem("Security", "Good")
                                MiniStatItem("Last login", "Today, 09:12")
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
                                    Text("LinkUp Premium", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                }
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(Color(0xFF10B981).copy(alpha = 0.2f))
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    Text("• Active Paid Plan", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = Color(0xFF10B981))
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
                                        Text("days left", fontSize = 8.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }

                                Column {
                                    Text("Next renewal: Sep 15, 2025", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text("Price: $4.99 / month", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text("Auto-renewal: ON", fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF10B981))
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
                            .border(0.5.dp, if (isDark) Color(0xFF1E3A8A) else Color(0xFFD4E9F8), RoundedCornerShape(16.dp))
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Storage Usage", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                Text("Manage Storage >", fontSize = 11.sp, color = primaryAccent)
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            Text("15.2 GB / 40 GB (38% Used)", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
            TextButton(onClick = onDismiss) { Text("Done") }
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
    var selectedPlanId by remember { mutableStateOf(vaultManager?.getSelectedPlanId() ?: "PLAN_3_MONTHS") }

    val plans = listOf(
        SubscriptionPlanItem(
            id = "PLAN_1_MONTH",
            title = "1 Month",
            durationText = "Standard monthly subscription",
            price = "$4.99",
            trialNote = "First 7 Days Free",
            savingsBadge = null
        ),
        SubscriptionPlanItem(
            id = "PLAN_3_MONTHS",
            title = "2 Months + 1 Month FREE",
            durationText = "3 Months Full Access ($3.33/mo)",
            price = "$9.99",
            trialNote = "First 7 Days Free",
            savingsBadge = "BUY 2 GET 1 FREE (33% OFF)",
            isPopular = true
        ),
        SubscriptionPlanItem(
            id = "PLAN_6_MONTHS",
            title = "6 Months",
            durationText = "Half-year Pro pass ($3.33/mo)",
            price = "$19.99",
            trialNote = "First 7 Days Free",
            savingsBadge = "SAVE 33%"
        ),
        SubscriptionPlanItem(
            id = "PLAN_1_YEAR",
            title = "1 Year (Annual)",
            durationText = "12 Months Unrestricted ($3.33/mo)",
            price = "$39.99",
            trialNote = "First 7 Days Free",
            savingsBadge = "BEST VALUE (SAVE 33%)",
            isBestValue = true
        ),
        SubscriptionPlanItem(
            id = "PLAN_MULTI_DEVICE",
            title = "Multi-Device Pass",
            durationText = "Open account in different devices",
            price = "$24.99",
            trialNote = "Per new device license",
            savingsBadge = "CROSS-DEVICE PASS",
            isDeviceOffer = true
        )
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Brush.linearGradient(listOf(Color(0xFF2563EB), Color(0xFF7C3AED)))),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.Diamond, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text("LinkUp Pro Subscription", fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                    Text("First 7 days are free • Cancel anytime", fontSize = 11.sp, color = Color(0xFF10B981), fontWeight = FontWeight.Bold)
                }
            }
        },
        text = {
            LazyColumn(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    // Free Trial Banner
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF10B981).copy(alpha = 0.12f))
                            .border(1.dp, Color(0xFF10B981).copy(alpha = 0.3f), RoundedCornerShape(10.dp))
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Check, contentDescription = null, tint = Color(0xFF10B981), modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                "First 7 Days FREE on all subscription plans. No commitment.",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF10B981)
                            )
                        }
                    }
                }

                item {
                    Text("Select Your Plan", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                }

                items(plans) { plan ->
                    val isSelected = selectedPlanId == plan.id
                    Card(
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (isSelected) Color(0xFF2563EB).copy(alpha = 0.10f)
                            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { selectedPlanId = plan.id }
                            .border(
                                width = if (isSelected) 2.dp else 1.dp,
                                color = if (isSelected) Color(0xFF2563EB)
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
                                            .border(2.dp, if (isSelected) Color(0xFF2563EB) else Color.Gray, CircleShape)
                                            .background(if (isSelected) Color(0xFF2563EB) else Color.Transparent),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (isSelected) {
                                            Icon(Icons.Default.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(12.dp))
                                        }
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = plan.title,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                        color = if (isSelected) Color(0xFF2563EB) else MaterialTheme.colorScheme.onSurface
                                    )
                                }

                                Text(
                                    text = plan.price,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 15.sp,
                                    color = if (isSelected) Color(0xFF2563EB) else MaterialTheme.colorScheme.onSurface
                                )
                            }

                            Spacer(modifier = Modifier.height(4.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = plan.durationText,
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )

                                if (plan.savingsBadge != null) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(if (plan.isDeviceOffer) Color(0xFF8B5CF6) else Color(0xFF10B981))
                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = plan.savingsBadge,
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White
                                        )
                                    }
                                }
                            }

                            Text(
                                text = "• " + plan.trialNote,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (plan.isDeviceOffer) Color(0xFF8B5CF6) else Color(0xFF10B981),
                                modifier = Modifier.padding(top = 2.dp)
                            )
                        }
                    }
                }

                item {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text("Included Pro Benefits", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.padding(top = 2.dp)) {
                        ProBenefitItem("Scan & Convert: Camera OCR paper docs to PDF/DOCX")
                        ProBenefitItem("Private Vault: 256-Bit Hardware AES encryption")
                        ProBenefitItem("Remote Share: Fast internet file transfers with expiry")
                        ProBenefitItem("Audio/Video & Image Studio: Lossless transcoding")
                        ProBenefitItem("Block Note: Sync tasks and digital notebooks")
                        ProBenefitItem("Multi-device access support for connected accounts")
                    }
                }
            }
        },
        confirmButton = {
            val selectedPlan = plans.firstOrNull { it.id == selectedPlanId } ?: plans[1]
            Button(
                onClick = {
                    if (selectedPlan.isDeviceOffer) {
                        vaultManager?.addDeviceSlot()
                        onPlanSelected?.invoke("Multi-Device Slot ($24.99)")
                    } else {
                        vaultManager?.setSelectedPlan(selectedPlan.id)
                        vaultManager?.setSubscriptionStatus("PREMIUM")
                        onPlanSelected?.invoke(selectedPlan.title)
                    }
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2563EB)),
                shape = RoundedCornerShape(10.dp)
            ) {
                Text(
                    text = if (selectedPlan.isDeviceOffer) "Buy Device Pass ($24.99)" else "Start 7-Day Free Trial",
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Later") }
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
                Text(if (isUnlocked) "Private Vault (Unlocked)" else "Private Vault Security", fontWeight = FontWeight.Bold)
            }
        },
        text = {
            if (!isUnlocked) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = if (isPinConfigured) "Enter your 4-digit PIN to access private vault" else "Create a 4-digit PIN to secure your vault",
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

                    if (errorMessage != null) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(errorMessage!!, color = MaterialTheme.colorScheme.error, fontSize = 11.sp)
                    }

                    if (vaultManager.isBiometricsEnabled()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        IconButton(
                            onClick = { isUnlocked = true },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(Icons.Default.Fingerprint, contentDescription = "Biometric Unlock", tint = Color(0xFF0BAF83), modifier = Modifier.size(32.dp))
                        }
                        Text("Tap for Biometric Unlock", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            } else {
                Column(modifier = Modifier.fillMaxWidth().height(280.dp)) {
                    Text("Encrypted Files (${vaultFiles.size})", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    Spacer(modifier = Modifier.height(8.dp))

                    if (vaultFiles.isEmpty()) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text("Vault is empty. Move files here to hide & encrypt them.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                                            Text("Restore", fontSize = 11.sp, color = Color(0xFF7857FF))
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
                                errorMessage = "PIN must be 4 digits"
                            }
                        } else {
                            if (vaultManager.verifyPin(pinInput)) {
                                isUnlocked = true
                                errorMessage = null
                            } else {
                                errorMessage = "Incorrect PIN. Try again."
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF7857FF))
                ) {
                    Text(if (isPinConfigured) "Unlock" else "Set PIN & Open")
                }
            } else {
                TextButton(onClick = onDismiss) { Text("Close") }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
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
        val initialText = if (fileItem != null && File(fileItem.path).exists()) {
            try { File(fileItem.path).readText() } catch (_: Exception) { "" }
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
                label = { Text("File Name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        text = {
            OutlinedTextField(
                value = content,
                onValueChange = { content = it },
                placeholder = { Text("Write content here...") },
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
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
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
                Text("Storage Breakdown", fontWeight = FontWeight.Bold)
            }
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth().height(320.dp)) {
                if (storageDevice != null) {
                    Text(
                        text = "Used: ${storageDevice.formattedUsed} of ${storageDevice.formattedTotal}",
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

                Text("Categories", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(modifier = Modifier.height(8.dp))

                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(breakdown.entries.toList()) { entry ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(entry.key.displayName, fontSize = 13.sp, fontWeight = FontWeight.Medium)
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
                Text("Clean 340 MB Junk")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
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
                Text("Nearby Devices", fontWeight = FontWeight.Bold)
            }
        },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                Text("Scanning local WiFi and Bluetooth for LinkUp peers...", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                        Text("Discovered Peers (1)", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text("• Pixel 9 Pro (LinkUp Desktop Hub)", fontSize = 11.sp, color = Color(0xFF0BAF83))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Done") }
        }
    )
}
