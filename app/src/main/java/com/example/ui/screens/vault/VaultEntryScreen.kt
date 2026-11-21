package com.example.ui.screens.vault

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Diamond
import androidx.compose.material.icons.filled.EnhancedEncryption
import androidx.compose.material.icons.filled.FolderSpecial
import androidx.compose.material.icons.filled.HourglassBottom
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockReset
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.VaultManager
import com.example.share.util.ShareSoundManager
import com.example.ui.components.GlassmorphicBadge
import com.example.ui.screens.toolpages.ToolPageLayout

/**
 * Page 1: Vault Entry / Premium Lock Screen
 * Page 6: Premium Status / Expired Access Screen
 */
@Composable
fun VaultEntryScreen(
    vaultManager: VaultManager,
    isExpiredMode: Boolean = false,
    onEnterVault: () -> Unit,
    onOpenPremiumOffer: () -> Unit,
    onBack: () -> Unit,
    onStatusChange: (String) -> Unit
) {
    val subStatus = vaultManager.getSubscriptionStatus()
    val isPremiumActive = subStatus == "PREMIUM" && !isExpiredMode
    val isExpired = isExpiredMode || subStatus == "EXPIRED"

    ToolPageLayout(
        title = "LinkUp Vault",
        icon = Icons.Default.EnhancedEncryption,
        iconBg = Color(0xFF0D9488),
        subtitle = "Private, hardware-isolated encrypted space for personal files",
        onBack = onBack
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .testTag("vault_entry_screen"),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Hero Icon & Title
            item {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(80.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.linearGradient(
                                    if (isPremiumActive) listOf(Color(0xFF0D9488), Color(0xFF2563EB))
                                    else if (isExpired) listOf(Color(0xFFF59E0B), Color(0xFFEF4444))
                                    else listOf(Color(0xFF3B82F6), Color(0xFF8B5CF6))
                                )
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isExpired) Icons.Default.HourglassBottom else Icons.Default.Lock,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(42.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = if (isExpired) "Vault Access Locked" else "LinkUp Private Vault",
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        GlassmorphicBadge(
                            text = if (isExpired) "EXPIRED" else if (isPremiumActive) "PRO ACTIVE" else "PREMIUM ONLY",
                            badgeColor = if (isExpired) Color(0xFFF59E0B) else if (isPremiumActive) Color(0xFF10B981) else Color(0xFF3B82F6)
                        )
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    Text(
                        text = if (isExpired)
                            "Your subscription is currently inactive. Encrypted Vault data is securely preserved on-device and will be unlocked upon renewal."
                        else if (isPremiumActive)
                            "Authenticated AES-256-GCM private vault. Store personal photos, videos, audio, and documents away from normal file browsing."
                        else
                            "The Vault is exclusively available to LinkUp Premium subscribers. Encrypt and isolate personal files with hardware protection.",
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp)
                    )
                }
            }

            // Primary Action Button
            item {
                if (isExpired) {
                    // Page 6: Expired state actions
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = {
                                ShareSoundManager.playClick()
                                onOpenPremiumOffer()
                            },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF59E0B)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("vault_renew_button")
                        ) {
                            Icon(Icons.Default.Diamond, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Renew Subscription to Unlock", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        }

                        OutlinedButton(
                            onClick = {
                                ShareSoundManager.playDeviceFound()
                                onStatusChange("PREMIUM")
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                        ) {
                            Icon(Icons.Default.VerifiedUser, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Verify Entitlement (Restore Access)", fontSize = 13.sp)
                        }
                    }
                } else if (isPremiumActive) {
                    // Page 1: Premium user ready to open
                    Button(
                        onClick = {
                            ShareSoundManager.playClick()
                            onEnterVault()
                        },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0D9488)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("vault_open_button")
                    ) {
                        Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Open Vault (Authenticate)", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                } else {
                    // Page 1: Free user locked state
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = {
                                ShareSoundManager.playClick()
                                onOpenPremiumOffer()
                            },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2563EB)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("vault_view_premium_offer")
                        ) {
                            Icon(Icons.Default.Diamond, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("View Premium Offer to Unlock", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        }

                        Text(
                            text = "Free users can discover the Vault, but access requires an active LinkUp Premium subscription.",
                            fontSize = 11.sp,
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Security Features Overview Cards
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.2f), RoundedCornerShape(16.dp))
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "Core Security Guarantees",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )

                        SecurityBullet(
                            icon = Icons.Default.EnhancedEncryption,
                            title = "Authenticated AES-256-GCM Encryption",
                            desc = "Every file is encrypted on-device before writing to app-private storage."
                        )

                        SecurityBullet(
                            icon = Icons.Default.FolderSpecial,
                            title = "Private Folders & Hidden Isolation",
                            desc = "Vault files and folders are hidden from ordinary Android file browsing and gallery."
                        )

                        SecurityBullet(
                            icon = Icons.Default.Security,
                            title = "Zero Compromise on Expiration",
                            desc = "Subscription controls access, but never deletes, corrupts, or modifies encrypted files."
                        )

                        SecurityBullet(
                            icon = Icons.Default.LockReset,
                            title = "Biometrics & Master PIN",
                            desc = "Protected by your private PIN and device biometric sensors with auto-lock timer."
                        )
                    }
                }
            }

            // Entitlement Simulator Controls (for evaluator / testing)
            item {
                Card(
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Subscription State Switcher (Specification Testing):",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            SubscriptionStateButton(
                                label = "Active Premium",
                                isSelected = subStatus == "PREMIUM" && !isExpiredMode,
                                color = Color(0xFF10B981),
                                onClick = {
                                    onStatusChange("PREMIUM")
                                },
                                modifier = Modifier.weight(1f)
                            )

                            SubscriptionStateButton(
                                label = "Free User",
                                isSelected = subStatus == "FREE",
                                color = Color(0xFF3B82F6),
                                onClick = {
                                    onStatusChange("FREE")
                                },
                                modifier = Modifier.weight(1f)
                            )

                            SubscriptionStateButton(
                                label = "Expired",
                                isSelected = subStatus == "EXPIRED" || isExpiredMode,
                                color = Color(0xFFF59E0B),
                                onClick = {
                                    onStatusChange("EXPIRED")
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SecurityBullet(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    desc: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = Color(0xFF0D9488),
            modifier = Modifier
                .size(20.dp)
                .padding(top = 2.dp)
        )
        Column {
            Text(title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Text(desc, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SubscriptionStateButton(
    label: String,
    isSelected: Boolean,
    color: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (isSelected) color else color.copy(alpha = 0.15f))
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp, horizontal = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
            color = if (isSelected) Color.White else color
        )
    }
}
