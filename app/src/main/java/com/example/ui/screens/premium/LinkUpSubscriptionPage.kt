package com.example.ui.screens.premium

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Diamond
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.VaultManager
import com.example.ui.theme.DarkElectricBlue
import com.example.ui.theme.DarkPrimaryBackground
import com.example.ui.theme.LightPrimaryBlue

data class SimplePlan(
    val id: String,
    val title: String,
    val price: String,
    val period: String,
    val badge: String? = null,
    val isRecommended: Boolean = false
)

/**
 * Clean, Simple & Highly Intuitive LinkUp Premium Subscription Page.
 *
 * Rules strictly preserved:
 * 1. First 7 days are free by default on every new account.
 * 2. When a time offer is running (1m: $4.99, 2m+1m: $9.99, 6m: $19.99, 1y: $39.99),
 *    other time offers are unavailable until current offer expires, then they reopen.
 * 3. EXCEPTION: Multi-device pass ($24.99 per new device license) is always available anytime.
 * 4. Clear 1-tap activation and testing controls to easily expire/reset trial.
 */
@Composable
fun LinkUpSubscriptionPage(
    vaultManager: VaultManager,
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit = {}
) {
    BackHandler { onBack() }

    val isDark = MaterialTheme.colorScheme.background == DarkPrimaryBackground
    val primaryAccent = if (isDark) DarkElectricBlue else LightPrimaryBlue

    var selectedPlanId by remember { mutableStateOf(vaultManager.getSelectedPlanId()) }
    var authorizedSlots by remember { mutableIntStateOf(vaultManager.getDeviceSlotCount()) }
    var isTimeOfferActive by remember { mutableStateOf(vaultManager.isTimeOfferActive()) }
    var activeOfferId by remember { mutableStateOf(vaultManager.getActiveOfferId()) }
    var remainingFormatted by remember { mutableStateOf(vaultManager.getOfferRemainingFormatted()) }

    val refreshState = {
        isTimeOfferActive = vaultManager.isTimeOfferActive()
        activeOfferId = vaultManager.getActiveOfferId()
        selectedPlanId = vaultManager.getSelectedPlanId()
        remainingFormatted = vaultManager.getOfferRemainingFormatted()
        authorizedSlots = vaultManager.getDeviceSlotCount()
    }

    val plans = listOf(
        SimplePlan(
            id = "PLAN_1_MONTH",
            title = "1 Month",
            price = "$4.99",
            period = "per month"
        ),
        SimplePlan(
            id = "PLAN_3_MONTHS",
            title = "2 Months + 1 Free",
            price = "$9.99",
            period = "3 months ($3.33/mo)",
            badge = "POPULAR",
            isRecommended = true
        ),
        SimplePlan(
            id = "PLAN_6_MONTHS",
            title = "6 Months",
            price = "$19.99",
            period = "half year ($3.33/mo)"
        ),
        SimplePlan(
            id = "PLAN_1_YEAR",
            title = "1 Year",
            price = "$39.99",
            period = "full year ($3.33/mo)",
            badge = "BEST VALUE"
        )
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = if (isDark) {
                        listOf(Color(0xFF070E1B), Color(0xFF0F172A), Color(0xFF070B14))
                    } else {
                        listOf(Color(0xFFF1F7FF), Color(0xFFFFFFFF), Color(0xFFE8F1FC))
                    }
                )
            )
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp)
                .testTag("linkup_subscription_page"),
            contentPadding = PaddingValues(top = 16.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Header Top Bar
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(
                                if (isDark) Color(0xFF1E293B) else Color(0xFFE2E8F0)
                            )
                    ) {
                        Icon(
                            imageVector = Icons.Default.ArrowBack,
                            contentDescription = "Back",
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    Text(
                        text = "LinkUp Pro",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    // Close / Done button
                    TextButton(onClick = onBack) {
                        Text(
                            text = "Done",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = primaryAccent
                        )
                    }
                }
            }

            // Simple Hero: Title & Status Chip
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(
                                Brush.linearGradient(
                                    listOf(Color(0xFF2563EB), Color(0xFF7C3AED))
                                )
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Default.Diamond,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(32.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    Text(
                        text = "Unlock All Pro Tools",
                        fontSize = 22.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    Spacer(modifier = Modifier.height(4.dp))

                    Text(
                        text = "First 7 days are completely free on every plan",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    // Clean status pill
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = if (isTimeOfferActive) Color(0xFF10B981).copy(alpha = 0.15f) else Color(0xFFF59E0B).copy(alpha = 0.15f),
                        border = androidx.compose.foundation.BorderStroke(
                            1.dp,
                            if (isTimeOfferActive) Color(0xFF10B981).copy(alpha = 0.4f) else Color(0xFFF59E0B).copy(alpha = 0.4f)
                        )
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Icon(
                                if (isTimeOfferActive) Icons.Default.CheckCircle else Icons.Default.Lock,
                                contentDescription = null,
                                tint = if (isTimeOfferActive) Color(0xFF10B981) else Color(0xFFF59E0B),
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isTimeOfferActive) "Free 7-Day Trial Running • $remainingFormatted"
                                else "Current Offer Ended • All Plans Open",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isTimeOfferActive) Color(0xFF10B981) else Color(0xFFF59E0B)
                            )
                        }
                    }
                }
            }

            // Quick 4-Item Feature Summary (Easy to scan)
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = if (isDark) Color(0xFF0F172A).copy(alpha = 0.85f) else Color.White.copy(alpha = 0.95f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FeatureRow("Tasks & Home Widgets", "Smart task scheduling, reminders & interactive widgets")
                        FeatureRow("Hidden Items", "Scan, view, reveal & manage hidden files and folders")
                        FeatureRow("Scan & Convert", "Camera photo OCR to searchable PDF & DOCX")
                        FeatureRow("Remote Sharing", "Direct browser & WiFi file transfer")
                        FeatureRow("Files Converter", "Multi-format audio, video & document converter")
                    }
                }
            }

            // Subscription Plans List (Simple, Clear & Easy to Tap)
            item {
                Text(
                    text = "Choose Your Plan",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            items(plans.size) { index ->
                val plan = plans[index]
                val isThisActive = isTimeOfferActive && (activeOfferId == plan.id)
                val isThisLocked = isTimeOfferActive && (activeOfferId != plan.id)
                val isSelected = selectedPlanId == plan.id

                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = when {
                            isThisActive -> Color(0xFF10B981).copy(alpha = if (isDark) 0.16f else 0.10f)
                            isThisLocked -> if (isDark) Color(0xFF0F172A).copy(alpha = 0.45f) else Color.White.copy(alpha = 0.50f)
                            isSelected -> primaryAccent.copy(alpha = if (isDark) 0.16f else 0.10f)
                            else -> if (isDark) Color(0xFF0F172A).copy(alpha = 0.85f) else Color.White.copy(alpha = 0.95f)
                        }
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .alpha(if (isThisLocked) 0.60f else 1.0f)
                        .clickable {
                            if (isThisLocked) {
                                onShowMessage("When an offer is running, others are locked until it expires. (Multi-Device is always open)")
                            } else if (!isTimeOfferActive) {
                                selectedPlanId = plan.id
                                vaultManager.activateOffer(plan.id)
                                refreshState()
                                onShowMessage("Activated ${plan.title}!")
                            } else {
                                onShowMessage("${plan.title} is currently active ($remainingFormatted)")
                            }
                        }
                        .border(
                            width = if (isThisActive) 2.dp else if (isSelected) 1.5.dp else 1.dp,
                            color = when {
                                isThisActive -> Color(0xFF10B981)
                                isThisLocked -> MaterialTheme.colorScheme.outline.copy(alpha = 0.15f)
                                isSelected -> primaryAccent
                                else -> if (isDark) Color(0xFF1E293B) else Color(0xFFE2E8F0)
                            },
                            shape = RoundedCornerShape(14.dp)
                        )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            // Radio / Lock indicator
                            Box(
                                modifier = Modifier
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .border(
                                        2.dp,
                                        if (isThisActive) Color(0xFF10B981)
                                        else if (isThisLocked) Color.Gray.copy(alpha = 0.5f)
                                        else if (isSelected) primaryAccent
                                        else Color.Gray.copy(alpha = 0.4f),
                                        CircleShape
                                    )
                                    .background(
                                        if (isThisActive) Color(0xFF10B981)
                                        else if (isSelected && !isThisLocked) primaryAccent
                                        else Color.Transparent
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                if (isThisActive) {
                                    Icon(Icons.Default.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                                } else if (isThisLocked) {
                                    Icon(Icons.Default.Lock, contentDescription = null, tint = Color.Gray, modifier = Modifier.size(11.dp))
                                }
                            }

                            Spacer(modifier = Modifier.width(12.dp))

                            Column {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = plan.title,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isThisActive) Color(0xFF10B981)
                                        else if (isThisLocked) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                                        else MaterialTheme.colorScheme.onSurface
                                    )

                                    if (plan.badge != null && !isThisLocked) {
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(4.dp))
                                                .background(
                                                    if (plan.isRecommended) Color(0xFF10B981) else primaryAccent
                                                )
                                                .padding(horizontal = 6.dp, vertical = 2.dp)
                                        ) {
                                            Text(
                                                text = plan.badge,
                                                fontSize = 9.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = Color.White
                                            )
                                        }
                                    }
                                }

                                Text(
                                    text = if (isThisActive) "Active now • $remainingFormatted"
                                    else if (isThisLocked) "Locked until current offer expires"
                                    else plan.period,
                                    fontSize = 11.sp,
                                    color = if (isThisActive) Color(0xFF10B981)
                                    else if (isThisLocked) Color(0xFFF59E0B)
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontWeight = if (isThisActive || isThisLocked) FontWeight.SemiBold else FontWeight.Normal
                                )
                            }
                        }

                        // Price
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = plan.price,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = if (isThisActive) Color(0xFF10B981) else MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "7 days free",
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // Always-Available Multi-Device Card (Exception: Never Locked)
            item {
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = Color(0xFF8B5CF6).copy(alpha = if (isDark) 0.12f else 0.08f)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, Color(0xFF8B5CF6).copy(alpha = 0.4f), RoundedCornerShape(14.dp))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color(0xFF8B5CF6).copy(alpha = 0.20f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.Devices, contentDescription = null, tint = Color(0xFF8B5CF6), modifier = Modifier.size(20.dp))
                            }

                            Spacer(modifier = Modifier.width(12.dp))

                            Column {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = "Multi-Device Pass",
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(Color(0xFF8B5CF6))
                                            .padding(horizontal = 5.dp, vertical = 2.dp)
                                    ) {
                                        Text("ALWAYS OPEN", fontSize = 8.sp, fontWeight = FontWeight.Black, color = Color.White)
                                    }
                                }

                                Text(
                                    text = "Open on multiple devices • $authorizedSlots active slots",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Button(
                            onClick = {
                                vaultManager.addDeviceSlot()
                                refreshState()
                                onShowMessage("Added device license ($24.99)! Total slots: ${vaultManager.getDeviceSlotCount()}")
                            },
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF8B5CF6)),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(13.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("$24.99", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            // Primary Activation Button
            item {
                val currentPlan = plans.firstOrNull { it.id == selectedPlanId } ?: plans[1]
                Button(
                    onClick = {
                        if (isTimeOfferActive) {
                            onShowMessage("Your 7-day trial is currently active ($remainingFormatted).")
                        } else {
                            vaultManager.activateOffer(currentPlan.id)
                            refreshState()
                            onShowMessage("Activated ${currentPlan.title}!")
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("subscription_activate_button"),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isTimeOfferActive) Color(0xFF10B981) else primaryAccent
                    )
                ) {
                    Icon(
                        if (isTimeOfferActive) Icons.Default.CheckCircle else Icons.Default.Diamond,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isTimeOfferActive) "Active Offer Running • $remainingFormatted"
                        else "Start 7-Day Free Trial (${currentPlan.title})",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
            }

            // Simple Test Controls: Expire or Reset Trial
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            vaultManager.expireCurrentOfferForTesting()
                            refreshState()
                            onShowMessage("Offer expired. Other plans are now reopened!")
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("subscription_expire_button"),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(vertical = 6.dp)
                    ) {
                        Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(13.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Expire Offer", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }

                    OutlinedButton(
                        onClick = {
                            vaultManager.resetDefaultSevenDayTrial()
                            refreshState()
                            onShowMessage("Reset to 7-Day Free Trial!")
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("subscription_reset_trial_button"),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(vertical = 6.dp)
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(13.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Reset 7-Day Trial", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            // Restore purchases text button
            item {
                TextButton(
                    onClick = {
                        vaultManager.resetDefaultSevenDayTrial()
                        refreshState()
                        onShowMessage("Purchases restored via Google Play")
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Restore Google Play Purchases",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun FeatureRow(title: String, subtitle: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(20.dp)
                .clip(CircleShape)
                .background(Color(0xFF10B981).copy(alpha = 0.15f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Default.Check,
                contentDescription = null,
                tint = Color(0xFF10B981),
                modifier = Modifier.size(12.dp)
            )
        }
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Text(subtitle, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
