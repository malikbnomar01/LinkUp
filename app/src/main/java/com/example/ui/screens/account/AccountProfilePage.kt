package com.example.ui.screens.account

import android.content.Intent
import android.os.Build
import androidx.activity.compose.BackHandler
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Diamond
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.local.VaultManager
import com.example.data.model.FileCategory
import com.example.data.model.StorageDevice
import com.example.ui.components.GlassmorphicBadge
import com.example.ui.screens.toolpages.ToolPageLayout
import com.example.ui.theme.DarkPrimaryBackground
import com.example.util.LocalAppPreferences
import kotlin.math.abs

@Composable
fun AccountProfilePage(
    vaultManager: VaultManager,
    storageDevices: List<StorageDevice>,
    categoryBreakdown: Map<FileCategory, Long> = emptyMap(),
    onCleanCache: () -> Unit = {},
    onOpenStorageAnalyzer: () -> Unit = {},
    onOpenPremium: () -> Unit = {},
    authManager: com.example.data.local.AuthManager? = null,
    onOpenLogin: () -> Unit = {},
    onOpenSignUp: () -> Unit = {},
    onLogout: () -> Unit = {},
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit = {},
    twoFactorEnabled: Boolean = true,
    onToggleTwoFactor: (Boolean) -> Unit = {},
    connectedExternalCount: Int = 0
) {
    val context = LocalContext.current
    val isDark = MaterialTheme.colorScheme.background == DarkPrimaryBackground
    val primaryColor = LocalAppPreferences.current.accentColor

    BackHandler { onBack() }

    val user = authManager?.currentUser?.collectAsState()?.value
    var fullName by remember(user) { mutableStateOf(user?.fullName ?: "Guest User") }
    var email by remember(user) { mutableStateOf(user?.email ?: "Not signed in") }
    var username by remember(user) { mutableStateOf(user?.username ?: "guest") }
    val dateJoined = user?.dateJoined ?: "Not registered"
    val userUid = remember(user?.email) {
        user?.email?.let { "LK-${abs(it.hashCode()).toString().take(6)}" } ?: "GUEST"
    }
    var isEditingProfile by remember { mutableStateOf(false) }
    var showChangePasswordDialog by remember { mutableStateOf(false) }
    var currentPwInput by remember { mutableStateOf("") }
    var newPwInput by remember { mutableStateOf("") }
    var confirmPwInput by remember { mutableStateOf("") }
    var pwDialogError by remember { mutableStateOf<String?>(null) }

    var currentSelectedPlan by remember { mutableStateOf(vaultManager.getSelectedPlanId()) }
    var activeDeviceSlots by remember { mutableStateOf(vaultManager.getDeviceSlotCount()) }
    var isTimeOfferActive by remember { mutableStateOf(vaultManager.isTimeOfferActive()) }
    var activeOfferId by remember { mutableStateOf(vaultManager.getActiveOfferId()) }
    var remainingFormatted by remember { mutableStateOf(vaultManager.getOfferRemainingFormatted()) }
    var renewalFormatted by remember { mutableStateOf(vaultManager.getFormattedExpiryDate()) }

    var isPremiumActive by remember { mutableStateOf(vaultManager.isPremiumActive()) }
    var isExpired by remember { mutableStateOf(vaultManager.isSubscriptionExpired()) }

    val refreshAccountSubState = {
        isPremiumActive = vaultManager.isPremiumActive()
        isExpired = vaultManager.isSubscriptionExpired()
        isTimeOfferActive = vaultManager.isTimeOfferActive()
        activeOfferId = vaultManager.getActiveOfferId()
        currentSelectedPlan = vaultManager.getSelectedPlanId()
        activeDeviceSlots = vaultManager.getDeviceSlotCount()
        remainingFormatted = vaultManager.getOfferRemainingFormatted()
        renewalFormatted = vaultManager.getFormattedExpiryDate()
    }

    // Storage calculation from actual StorageDevice
    val primaryDevice = storageDevices.firstOrNull()
    val totalBytes = primaryDevice?.totalBytes ?: 0L
    val freeBytes = primaryDevice?.freeBytes ?: 0L
    val usedBytes = (totalBytes - freeBytes).coerceAtLeast(0L)
    val usedPercent = if (totalBytes > 0) ((usedBytes.toFloat() / totalBytes.toFloat()) * 100).toInt() else 0

    ToolPageLayout(
        title = "Account & Profile",
        subtitle = "Personal details, subscription & storage analysis",
        icon = Icons.Default.Person,
        iconBg = Color(0xFF0284C7),
        onBack = onBack
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("account_profile_page"),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            contentPadding = PaddingValues(bottom = 32.dp)
        ) {
            // 1. PROFILE HERO CARD
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = if (isDark) Color(0xFF0F1E36).copy(alpha = 0.90f) else Color.White.copy(alpha = 0.95f)
                    ),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, if (isDark) Color(0xFF1E3A8A).copy(alpha = 0.5f) else Color(0xFFE2E8F0), RoundedCornerShape(16.dp))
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
                            // Avatar Box
                            Box(
                                modifier = Modifier
                                    .size(68.dp)
                                    .clip(CircleShape)
                                    .border(2.dp, primaryColor, CircleShape)
                                    .clickable { onShowMessage("Avatar picker launched") },
                                contentAlignment = Alignment.Center
                            ) {
                                AsyncImage(
                                    model = R.drawable.img_pic_mountain,
                                    contentDescription = "User Avatar",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }

                            Spacer(modifier = Modifier.width(14.dp))

                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = fullName,
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Icon(
                                        imageVector = Icons.Default.CheckCircle,
                                        contentDescription = "Verified",
                                        tint = Color(0xFF10B981),
                                        modifier = Modifier.size(16.dp)
                                    )
                                }

                                Text(
                                    text = email,
                                    fontSize = 12.sp,
                                    color = primaryColor,
                                    fontWeight = FontWeight.Medium
                                )

                                Text(
                                    text = "@$username • UID: $userUid",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )

                                Spacer(modifier = Modifier.height(2.dp))

                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(
                                                if (isPremiumActive) Color(0xFF10B981).copy(alpha = 0.15f)
                                                else Color(0xFF0284C7).copy(alpha = 0.15f)
                                            )
                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = if (isPremiumActive) "PRO ACTIVE" else "FREE TIER",
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (isPremiumActive) Color(0xFF10B981) else Color(0xFF0284C7)
                                        )
                                    }

                                    Spacer(modifier = Modifier.width(6.dp))

                                    Text(
                                        text = if (user != null) "Joined $dateJoined" else "Sign in or create account",
                                        fontSize = 10.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            if (user != null) {
                                OutlinedButton(
                                    onClick = { isEditingProfile = !isEditingProfile },
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(14.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(if (isEditingProfile) "Done" else "Edit", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                            } else {
                                Button(
                                    onClick = onOpenLogin,
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = primaryColor),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    Text("Sign In", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }

                        // Inline Profile Edit Fields
                        if (isEditingProfile) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(primaryColor.copy(alpha = 0.06f))
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = fullName,
                                    onValueChange = { fullName = it },
                                    label = { Text("Full Name", fontSize = 11.sp) },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(8.dp)
                                )
                                OutlinedTextField(
                                    value = email,
                                    onValueChange = { email = it },
                                    label = { Text("Email", fontSize = 11.sp) },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(8.dp)
                                )
                                Button(
                                    onClick = {
                                        val res = authManager?.updateProfile(fullName, email, username)
                                        if (res == null || res.isSuccess) {
                                            isEditingProfile = false
                                            onShowMessage("Profile updated successfully")
                                        } else {
                                            onShowMessage(res.exceptionOrNull()?.message ?: "Profile update failed")
                                        }
                                    },
                                    shape = RoundedCornerShape(8.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = primaryColor),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Save Changes", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }

                        // 4 Mini Key Metrics
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
                                .padding(10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            AccountMetricItem("Date Joined", dateJoined)
                            AccountMetricItem("Account", if (user != null) "Verified ✓" else "Guest")
                            AccountMetricItem("Security", if (twoFactorEnabled) "2FA Active" else "2FA Off")
                            AccountMetricItem("Storage", "${storageDevices.size + connectedExternalCount} Sources")
                        }
                    }
                }
            }

            // 2. SUBSCRIPTION & PREMIUM SITUATIONS CARD
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = if (isDark) Color(0xFF0F1E36).copy(alpha = 0.90f) else Color.White.copy(alpha = 0.95f)
                    ),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(
                            1.dp,
                            if (isPremiumActive) Color(0xFF2563EB).copy(alpha = 0.6f) else Color(0xFFE2E8F0),
                            RoundedCornerShape(16.dp)
                        )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(Brush.linearGradient(listOf(Color(0xFF2563EB), Color(0xFF7C3AED)))),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Default.Diamond, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                                }
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text("Subscription Status", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                    Text(
                                        text = if (isExpired) "Expired Plan" else if (isPremiumActive) "LinkUp Pro Suite" else "Free Plan",
                                        fontSize = 11.sp,
                                        color = if (isPremiumActive) Color(0xFF10B981) else primaryColor,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }

                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(
                                        if (isExpired) Color(0xFFF59E0B)
                                        else if (isPremiumActive) Color(0xFF10B981)
                                        else Color(0xFF0284C7)
                                    )
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    text = if (isExpired) "EXPIRED" else if (isPremiumActive) "ACTIVE" else "FREE",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Black,
                                    color = Color.White
                                )
                            }
                        }

                        // Subscription Situation Details
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(primaryColor.copy(alpha = 0.05f))
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            // 7 Days Free Trial Highlight Banner
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(
                                        if (isTimeOfferActive) Color(0xFF10B981).copy(alpha = 0.12f)
                                        else Color(0xFFF59E0B).copy(alpha = 0.12f)
                                    )
                                    .border(
                                        1.dp,
                                        if (isTimeOfferActive) Color(0xFF10B981).copy(alpha = 0.3f)
                                        else Color(0xFFF59E0B).copy(alpha = 0.3f),
                                        RoundedCornerShape(8.dp)
                                    )
                                    .padding(horizontal = 8.dp, vertical = 6.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        if (isTimeOfferActive) Icons.Default.CheckCircle else Icons.Default.Lock,
                                        contentDescription = null,
                                        tint = if (isTimeOfferActive) Color(0xFF10B981) else Color(0xFFF59E0B),
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = if (isTimeOfferActive)
                                            "Default 7-Day Free Trial Active • $remainingFormatted"
                                        else
                                            "Offer Expired • All Subscription Offers Reopened",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isTimeOfferActive) Color(0xFF10B981) else Color(0xFFF59E0B)
                                    )
                                }
                            }

                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Current Active Plan", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(vaultManager.getSelectedPlanTitle(), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Subscription Price", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(vaultManager.getSelectedPlanPrice(), fontSize = 11.sp, fontWeight = FontWeight.Bold, color = primaryColor)
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Time Remaining", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(
                                    text = remainingFormatted,
                                    fontSize = 11.sp,
                                    color = if (isTimeOfferActive) Color(0xFF10B981) else Color(0xFFF59E0B),
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Next Expiry / Renewal", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(renewalFormatted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Other Offers Status", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(
                                    text = if (isTimeOfferActive) "Locked until current offer expires" else "Reopened & Available",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isTimeOfferActive) Color(0xFFF59E0B) else Color(0xFF10B981)
                                )
                            }
                        }

                        // Subscription Plans Selection Cards
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Subscription Plans", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            Text(
                                text = if (isTimeOfferActive) "Active offer running" else "Offers reopened",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isTimeOfferActive) primaryColor else Color(0xFF10B981)
                            )
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            // Plan 1: 1 Month for $4.99
                            val isP1Active = isTimeOfferActive && (activeOfferId == "PLAN_1_MONTH")
                            val isP1Locked = isTimeOfferActive && (activeOfferId != "PLAN_1_MONTH")
                            ProfilePlanOptionCard(
                                title = "1 Month",
                                price = "$4.99",
                                duration = "Standard monthly subscription",
                                trialNote = "First 7 Days Free",
                                savingsBadge = null,
                                isSelected = currentSelectedPlan == "PLAN_1_MONTH",
                                isCurrentActive = isP1Active,
                                isLocked = isP1Locked,
                                lockNotice = "Unavailable until current offer expires",
                                onClick = {
                                    if (isP1Locked) {
                                        onShowMessage("Unavailable: Other time offers are locked until your current offer expires. (Exception: Multi-Device Offer is always open)")
                                    } else if (!isTimeOfferActive) {
                                        vaultManager.activateOffer("PLAN_1_MONTH")
                                        refreshAccountSubState()
                                        onShowMessage("Activated 1 Month ($4.99). Other plans are now locked.")
                                    } else {
                                        onShowMessage("1 Month is your current active offer ($remainingFormatted).")
                                    }
                                }
                            )

                            // Plan 2: 2 Months + 1 Free Month for $9.99
                            val isP2Active = isTimeOfferActive && (activeOfferId == "PLAN_3_MONTHS")
                            val isP2Locked = isTimeOfferActive && (activeOfferId != "PLAN_3_MONTHS")
                            ProfilePlanOptionCard(
                                title = "2 Months + 1 Month FREE",
                                price = "$9.99",
                                duration = "3 Months Total Access ($3.33/mo)",
                                trialNote = "First 7 Days Free",
                                savingsBadge = "BUY 2 GET 1 FREE (33% OFF)",
                                isSelected = currentSelectedPlan == "PLAN_3_MONTHS",
                                isCurrentActive = isP2Active,
                                isLocked = isP2Locked,
                                lockNotice = "Unavailable until current offer expires",
                                onClick = {
                                    if (isP2Locked) {
                                        onShowMessage("Unavailable: Other time offers are locked until your current offer expires. (Exception: Multi-Device Offer is always open)")
                                    } else if (!isTimeOfferActive) {
                                        vaultManager.activateOffer("PLAN_3_MONTHS")
                                        refreshAccountSubState()
                                        onShowMessage("Activated 2 Months + 1 Free Month ($9.99). Other plans are now locked.")
                                    } else {
                                        onShowMessage("2 Months + 1 Free Month is your current active offer ($remainingFormatted).")
                                    }
                                }
                            )

                            // Plan 3: 6 Months for $19.99
                            val isP3Active = isTimeOfferActive && (activeOfferId == "PLAN_6_MONTHS")
                            val isP3Locked = isTimeOfferActive && (activeOfferId != "PLAN_6_MONTHS")
                            ProfilePlanOptionCard(
                                title = "6 Months",
                                price = "$19.99",
                                duration = "Half-year pass ($3.33/mo)",
                                trialNote = "First 7 Days Free",
                                savingsBadge = "SAVE 33%",
                                isSelected = currentSelectedPlan == "PLAN_6_MONTHS",
                                isCurrentActive = isP3Active,
                                isLocked = isP3Locked,
                                lockNotice = "Unavailable until current offer expires",
                                onClick = {
                                    if (isP3Locked) {
                                        onShowMessage("Unavailable: Other time offers are locked until your current offer expires. (Exception: Multi-Device Offer is always open)")
                                    } else if (!isTimeOfferActive) {
                                        vaultManager.activateOffer("PLAN_6_MONTHS")
                                        refreshAccountSubState()
                                        onShowMessage("Activated 6 Months ($19.99). Other plans are now locked.")
                                    } else {
                                        onShowMessage("6 Months is your current active offer ($remainingFormatted).")
                                    }
                                }
                            )

                            // Plan 4: 1 Year for $39.99
                            val isP4Active = isTimeOfferActive && (activeOfferId == "PLAN_1_YEAR")
                            val isP4Locked = isTimeOfferActive && (activeOfferId != "PLAN_1_YEAR")
                            ProfilePlanOptionCard(
                                title = "1 Year (Annual)",
                                price = "$39.99",
                                duration = "12 Months Full Pro ($3.33/mo)",
                                trialNote = "First 7 Days Free",
                                savingsBadge = "BEST VALUE (SAVE 33%)",
                                isSelected = currentSelectedPlan == "PLAN_1_YEAR",
                                isCurrentActive = isP4Active,
                                isLocked = isP4Locked,
                                lockNotice = "Unavailable until current offer expires",
                                onClick = {
                                    if (isP4Locked) {
                                        onShowMessage("Unavailable: Other time offers are locked until your current offer expires. (Exception: Multi-Device Offer is always open)")
                                    } else if (!isTimeOfferActive) {
                                        vaultManager.activateOffer("PLAN_1_YEAR")
                                        refreshAccountSubState()
                                        onShowMessage("Activated 1 Year ($39.99). Other plans are now locked.")
                                    } else {
                                        onShowMessage("1 Year is your current active offer ($remainingFormatted).")
                                    }
                                }
                            )

                            // Special Offer: Multi-Device (THE EXCEPTION: ALWAYS AVAILABLE)
                            ProfilePlanOptionCard(
                                title = "Multi-Device Pass",
                                price = "$24.99",
                                duration = "Open account in different devices",
                                trialNote = "Per new device license",
                                savingsBadge = "EXCEPTION: ALWAYS AVAILABLE",
                                isSelected = currentSelectedPlan == "PLAN_MULTI_DEVICE",
                                isCurrentActive = false,
                                isLocked = false,
                                lockNotice = null,
                                onClick = {
                                    currentSelectedPlan = "PLAN_MULTI_DEVICE"
                                    vaultManager.addDeviceSlot()
                                    refreshAccountSubState()
                                    onShowMessage("Purchased device pass ($24.99). Account can now be opened on ${vaultManager.getDeviceSlotCount()} devices!")
                                }
                            )
                        }

                        // Premium Situations & Unlocked Capabilities
                        Text("Active Premium Features", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            PremiumSituationRow("Scan & Convert", "OCR paper documents & export to PDF/DOCX", isPremiumActive)
                            PremiumSituationRow("Private Vault Plus", "AES-256 encrypted hardware file safe", isPremiumActive)
                            PremiumSituationRow("Remote Cloud Sharing", "Internet file exchange with link expiry", isPremiumActive)
                            PremiumSituationRow("Audio/Video & Image Studio", "Lossless format transcoder & precision trimmer", isPremiumActive)
                            PremiumSituationRow("Block Note Full Sync", "Digital notebooks with collaborative task list", isPremiumActive)
                        }

                        Button(
                            onClick = onOpenPremium,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = primaryColor),
                            contentPadding = PaddingValues(vertical = 10.dp)
                        ) {
                            Icon(Icons.Default.Diamond, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Open LinkUp Pro Subscription Page", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            // 3. GENERAL STORAGE ANALYSIS CARD
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = if (isDark) Color(0xFF0F1E36).copy(alpha = 0.90f) else Color.White.copy(alpha = 0.95f)
                    ),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, if (isDark) Color(0xFF1E3A8A).copy(alpha = 0.5f) else Color(0xFFE2E8F0), RoundedCornerShape(16.dp))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(Color(0xFF0EA5E9).copy(alpha = 0.2f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Default.PieChart, contentDescription = null, tint = Color(0xFF0EA5E9), modifier = Modifier.size(20.dp))
                                }
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text("General Storage Analysis", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                    Text("Internal disk & category distribution", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }

                            Text("$usedPercent% Used", fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, color = primaryColor)
                        }

                        // Progress Bar
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("${StorageDevice.formatBytes(usedBytes)} Used", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                Text(
                                    "${StorageDevice.formatBytes(totalBytes)} Total (${StorageDevice.formatBytes(freeBytes)} Free)",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            LinearProgressIndicator(
                                progress = { (usedPercent / 100f).coerceIn(0f, 1f) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(8.dp)
                                    .clip(RoundedCornerShape(4.dp)),
                                color = primaryColor,
                                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                                strokeCap = StrokeCap.Round
                            )
                        }

                        val imgBytes = categoryBreakdown[FileCategory.IMAGES] ?: 0L
                        val vidBytes = categoryBreakdown[FileCategory.VIDEOS] ?: 0L
                        val audBytes = categoryBreakdown[FileCategory.AUDIO] ?: 0L
                        val docBytes = (categoryBreakdown[FileCategory.DOCUMENTS] ?: 0L) + (categoryBreakdown[FileCategory.PDF] ?: 0L)
                        val arcBytes = categoryBreakdown[FileCategory.ARCHIVES] ?: 0L
                        val appOtherBytes = (categoryBreakdown[FileCategory.APK] ?: 0L) +
                            (categoryBreakdown[FileCategory.APPLICATIONS] ?: 0L) +
                            (categoryBreakdown[FileCategory.DOWNLOADS] ?: 0L) +
                            (categoryBreakdown[FileCategory.OTHER] ?: 0L)
                        val barTotal = (imgBytes + vidBytes + audBytes + docBytes + arcBytes + appOtherBytes).coerceAtLeast(1L).toFloat()

                        // Visual multi-color category bar
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp))
                        ) {
                            Box(modifier = Modifier.weight((imgBytes / barTotal).coerceAtLeast(0.02f)).fillMaxSize().background(Color(0xFF10B981))) // Photos
                            Box(modifier = Modifier.weight((vidBytes / barTotal).coerceAtLeast(0.02f)).fillMaxSize().background(Color(0xFF8B5CF6))) // Videos
                            Box(modifier = Modifier.weight((audBytes / barTotal).coerceAtLeast(0.02f)).fillMaxSize().background(Color(0xFFF97316))) // Music
                            Box(modifier = Modifier.weight((docBytes / barTotal).coerceAtLeast(0.02f)).fillMaxSize().background(Color(0xFFEF4444))) // Docs
                            Box(modifier = Modifier.weight((arcBytes / barTotal).coerceAtLeast(0.02f)).fillMaxSize().background(Color(0xFF0284C7))) // Archives
                            Box(modifier = Modifier.weight((appOtherBytes / barTotal).coerceAtLeast(0.02f)).fillMaxSize().background(Color(0xFF64748B))) // Other
                        }

                        // Category items breakdown
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            StorageCategoryItem("Photos & Images", StorageDevice.formatBytes(imgBytes), Color(0xFF10B981), Icons.Default.Image)
                            StorageCategoryItem("Videos & Movies", StorageDevice.formatBytes(vidBytes), Color(0xFF8B5CF6), Icons.Default.VideoLibrary)
                            StorageCategoryItem("Music & Audio", StorageDevice.formatBytes(audBytes), Color(0xFFF97316), Icons.Default.MusicNote)
                            StorageCategoryItem("Documents & PDFs", StorageDevice.formatBytes(docBytes), Color(0xFFEF4444), Icons.Default.PictureAsPdf)
                            StorageCategoryItem("Archives & Backups", StorageDevice.formatBytes(arcBytes), Color(0xFF0284C7), Icons.Default.FolderZip)
                            StorageCategoryItem("Apps, Downloads & Other", StorageDevice.formatBytes(appOtherBytes), Color(0xFF64748B), Icons.Default.Storage)
                        }

                        // Mounted & External Storage Summary (live stats)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0xFF2563EB).copy(alpha = 0.08f))
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Cloud, contentDescription = null, tint = primaryColor, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Storage & External Connections", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                Text(
                                    "${storageDevices.size} local volume(s) mounted • $connectedExternalCount external source(s) linked",
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            // 4. SECURITY & LINKED DEVICES CARD
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = if (isDark) Color(0xFF0F1E36).copy(alpha = 0.90f) else Color.White.copy(alpha = 0.95f)
                    ),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, if (isDark) Color(0xFF1E3A8A).copy(alpha = 0.5f) else Color(0xFFE2E8F0), RoundedCornerShape(16.dp))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("Account Security & Devices", fontSize = 13.sp, fontWeight = FontWeight.Bold)

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Two-Factor Authentication", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                Text("Secure login verification on new devices", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Switch(
                                checked = twoFactorEnabled,
                                onCheckedChange = { enabled ->
                                    onToggleTwoFactor(enabled)
                                    onShowMessage(if (enabled) "2FA security enabled" else "2FA security disabled")
                                },
                                colors = SwitchDefaults.colors(checkedThumbColor = primaryColor, checkedTrackColor = primaryColor.copy(alpha = 0.4f))
                            )
                        }

                        // Multi-device Offer & device slots ($24.99 per device)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0xFF8B5CF6).copy(alpha = 0.08f))
                                .border(1.dp, Color(0xFF8B5CF6).copy(alpha = 0.25f), RoundedCornerShape(10.dp))
                                .padding(10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Multi-Device License ($24.99/device)", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color(0xFF8B5CF6))
                                Text(
                                    "Open account on different devices ($activeDeviceSlots slots authorized)",
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Button(
                                onClick = {
                                    vaultManager.addDeviceSlot()
                                    activeDeviceSlots = vaultManager.getDeviceSlotCount()
                                    onShowMessage("Added device slot! Account can now be opened on $activeDeviceSlots devices ($24.99).")
                                },
                                shape = RoundedCornerShape(8.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF8B5CF6)),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(12.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Add ($24.99)", fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            }
                        }

                        // Current Physical Device (Real Hardware Metadata)
                        val deviceName = remember {
                            val mfg = Build.MANUFACTURER.orEmpty().replaceFirstChar { it.uppercase() }
                            val mdl = Build.MODEL.orEmpty()
                            if (mdl.startsWith(mfg, ignoreCase = true)) mdl else "$mfg $mdl".trim().ifBlank { "Android Device" }
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            LinkedDeviceRow(
                                "$deviceName (This device)",
                                "Active now • Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT}) • $activeDeviceSlots slot(s) licensed",
                                true
                            )
                        }

                        if (user != null) {
                            OutlinedButton(
                                onClick = {
                                    currentPwInput = ""
                                    newPwInput = ""
                                    confirmPwInput = ""
                                    pwDialogError = null
                                    showChangePasswordDialog = true
                                },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Change Account Password", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = onOpenLogin,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(if (user != null) "Switch Account" else "Sign In", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                            if (user != null) {
                                Button(
                                    onClick = {
                                        authManager?.logout()
                                        onLogout()
                                        onShowMessage("Logged out successfully.")
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444)),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Log Out", fontSize = 11.sp, color = Color.White, fontWeight = FontWeight.Bold)
                                }
                            } else {
                                Button(
                                    onClick = onOpenSignUp,
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = primaryColor),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Create Account", fontSize = 11.sp, color = Color.White, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showChangePasswordDialog) {
        AlertDialog(
            onDismissRequest = { showChangePasswordDialog = false },
            title = { Text("Change Password", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = currentPwInput,
                        onValueChange = { currentPwInput = it },
                        label = { Text("Current Password") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = newPwInput,
                        onValueChange = { newPwInput = it },
                        label = { Text("New Password (min 6 chars)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = confirmPwInput,
                        onValueChange = { confirmPwInput = it },
                        label = { Text("Confirm New Password") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (pwDialogError != null) {
                        Text(
                            text = pwDialogError ?: "",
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
                            newPwInput.length < 6 -> pwDialogError = "New password must be at least 6 characters."
                            newPwInput != confirmPwInput -> pwDialogError = "New passwords do not match."
                            else -> {
                                val res = authManager?.changePassword(currentPwInput, newPwInput)
                                if (res == null || res.isSuccess) {
                                    showChangePasswordDialog = false
                                    onShowMessage("Password updated securely")
                                } else {
                                    pwDialogError = res.exceptionOrNull()?.message ?: "Could not update password"
                                }
                            }
                        }
                    }
                ) {
                    Text("Save", color = primaryColor, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showChangePasswordDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun AccountMetricItem(label: String, value: String) {
    Column {
        Text(label, fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, fontSize = 11.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun PremiumSituationRow(title: String, desc: String, isUnlocked: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (isUnlocked) Icons.Default.CheckCircle else Icons.Default.Lock,
            contentDescription = null,
            tint = if (isUnlocked) Color(0xFF10B981) else Color(0xFFF59E0B),
            modifier = Modifier.size(15.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Text(desc, fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(
            text = if (isUnlocked) "UNLOCKED" else "LOCKED",
            fontSize = 8.sp,
            fontWeight = FontWeight.Black,
            color = if (isUnlocked) Color(0xFF10B981) else Color(0xFFF59E0B)
        )
    }
}

@Composable
private fun StorageCategoryItem(title: String, size: String, color: Color, icon: ImageVector) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(24.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(color.copy(alpha = 0.15f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(14.dp))
        }
        Spacer(modifier = Modifier.width(8.dp))
        Text(title, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
        Text(size, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = color)
    }
}

@Composable
private fun LinkedDeviceRow(name: String, details: String, isCurrent: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Default.PhoneAndroid, contentDescription = null, tint = Color.Gray, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(name, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Text(details, fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (isCurrent) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color(0xFF10B981).copy(alpha = 0.15f))
                    .padding(horizontal = 5.dp, vertical = 2.dp)
            ) {
                Text("CURRENT", fontSize = 7.sp, fontWeight = FontWeight.Bold, color = Color(0xFF10B981))
            }
        }
    }
}

@Composable
private fun ProfilePlanOptionCard(
    title: String,
    price: String,
    duration: String,
    trialNote: String,
    savingsBadge: String?,
    isSelected: Boolean,
    isCurrentActive: Boolean = false,
    isLocked: Boolean = false,
    lockNotice: String? = null,
    onClick: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isCurrentActive) Color(0xFF10B981).copy(alpha = 0.14f)
            else if (isLocked) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f)
            else if (isSelected) Color(0xFF2563EB).copy(alpha = 0.12f)
            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (isLocked) 0.55f else 1.0f)
            .clickable { onClick() }
            .border(
                width = if (isCurrentActive) 2.dp else if (isSelected) 1.5.dp else 1.dp,
                color = if (isCurrentActive) Color(0xFF10B981)
                else if (isLocked) MaterialTheme.colorScheme.outline.copy(alpha = 0.15f)
                else if (isSelected) Color(0xFF2563EB)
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
                            .border(
                                2.dp,
                                if (isCurrentActive) Color(0xFF10B981)
                                else if (isLocked) Color.Gray.copy(alpha = 0.4f)
                                else Color(0xFF2563EB),
                                CircleShape
                            )
                            .background(
                                if (isCurrentActive) Color(0xFF10B981)
                                else if (isSelected && !isLocked) Color(0xFF2563EB)
                                else Color.Transparent
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isCurrentActive || (isSelected && !isLocked)) {
                            Icon(Icons.Default.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(12.dp))
                        } else if (isLocked) {
                            Icon(Icons.Default.Lock, contentDescription = null, tint = Color.Gray, modifier = Modifier.size(10.dp))
                        }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = title,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        color = if (isCurrentActive) Color(0xFF10B981)
                        else if (isLocked) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                        else if (isSelected) Color(0xFF2563EB)
                        else MaterialTheme.colorScheme.onSurface
                    )
                }

                Text(
                    text = price,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 14.sp,
                    color = if (isCurrentActive) Color(0xFF10B981)
                    else if (isLocked) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                    else if (isSelected) Color(0xFF2563EB)
                    else MaterialTheme.colorScheme.onSurface
                )
            }

            Spacer(modifier = Modifier.height(3.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(duration, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)

                if (savingsBadge != null) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(if (savingsBadge.contains("MULTI-DEVICE")) Color(0xFF8B5CF6) else Color(0xFF10B981))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(savingsBadge, fontSize = 8.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    }
                }
            }

            if (isCurrentActive) {
                Text(
                    text = "• CURRENT ACTIVE OFFER ($trialNote)",
                    fontSize = 9.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color(0xFF10B981),
                    modifier = Modifier.padding(top = 2.dp)
                )
            } else if (isLocked) {
                Text(
                    text = "• ${lockNotice ?: "Unavailable until current offer expires"}",
                    fontSize = 9.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xFFF59E0B),
                    modifier = Modifier.padding(top = 2.dp)
                )
            } else {
                Text(
                    text = "• $trialNote",
                    fontSize = 9.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (savingsBadge?.contains("MULTI-DEVICE") == true) Color(0xFF8B5CF6) else Color(0xFF10B981),
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
        }
    }
}
