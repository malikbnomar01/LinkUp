package com.example.ui.screens.premium

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.CastConnected
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shortcut
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.model.SubscriptionTier
import com.example.data.vip.VipConstants
import com.example.ui.screens.toolpages.ToolPageLayout
import com.example.ui.theme.DarkPrimaryBackground
import com.example.ui.theme.VipDarkCardSurface
import com.example.ui.theme.VipGold
import com.example.ui.theme.VipGoldBorder
import com.example.ui.theme.VipGoldBright
import com.example.ui.theme.VipGoldDark
import com.example.ui.theme.VipGoldLight

private data class OfficialVipToolRow(
    val id: String,
    val title: String,
    val description: String,
    val icon: ImageVector,
    val accent: Color
)

@Composable
fun PremiumDashboardPage(
    currentTier: SubscriptionTier = SubscriptionTier.FREE,
    onOpenTool: (String) -> Unit,
    onManageSubscription: () -> Unit,
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit = {}
) {
    val isDark = com.example.ui.theme.LocalIsDarkTheme.current
    val isVip = currentTier == SubscriptionTier.VIP

    val officialTools = listOf(
        OfficialVipToolRow("tasks_tool", "Tasks", "Smart reminders, recurrence & interactive widget", Icons.Default.TaskAlt, Color(0xFF0284C7)),
        OfficialVipToolRow("hidden_files", "Hidden Items", "Protect private files & folders safely", Icons.Default.VisibilityOff, Color(0xFF64748B)),
        OfficialVipToolRow("app_lock", "App Lock", "Protect LinkUp with fingerprint & face biometrics", Icons.Default.Security, Color(0xFF1E40AF)),
        OfficialVipToolRow("cast_tool", "Cast", "Cast videos, pictures & music to Smart TVs", Icons.Default.Cast, Color(0xFFD4AF37)),
        OfficialVipToolRow("premium_converter", "Files Converter", "Multi-format image, audio & document converter", Icons.Default.Sync, Color(0xFFF59E0B)),
        OfficialVipToolRow("remote_sharing", "Remote Share", "Internet file sharing with access controls", Icons.Default.Public, Color(0xFF3B82F6)),
        OfficialVipToolRow("block_note", "Block Note", "Rich notebooks, mind maps, sketches & backups", Icons.Default.EditNote, Color(0xFF10B981)),
        OfficialVipToolRow("scan_convert", "Scan & Convert", "Camera document scan, OCR & PDF/DOCX export", Icons.Default.DocumentScanner, Color(0xFF0EA5E9))
    )

    ToolPageLayout(
        title = "VIP Tools Dashboard",
        subtitle = "8 official LinkUp VIP tools & benefits",
        icon = Icons.Default.WorkspacePremium,
        iconBg = VipGold,
        onBack = onBack
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("vip_tools_dashboard"),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 32.dp)
        ) {
            item {
                val isGolden = com.example.ui.theme.LocalIsGoldenTheme.current
                val heroSheen = rememberVipShimmerProgress(enabled = true)
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = if (isGolden) com.example.ui.theme.GoldenSecondaryBackground else Color(0xFF0A1D3D),
                    border = BorderStroke(1.25.dp, vipBorderBrush(isProminent = true)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.horizontalGradient(
                                    if (isGolden) {
                                        listOf(com.example.ui.theme.GoldenPrimaryBackground, Color(0xFF1D1910))
                                    } else {
                                        listOf(Color(0xFF06152B), Color(0xFF10284F))
                                    }
                                )
                            )
                            .background(vipGoldSheenBrush(heroSheen))
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_crown),
                                contentDescription = "VIP",
                                tint = VipGoldBright,
                                modifier = Modifier.size(28.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (isVip) "VIP Membership Active" else "LinkUp VIP Membership",
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.Black,
                                    color = VipGoldBright
                                )
                                Text(
                                    text = if (isVip) "All VIP tools, Casting, Background Play & Theme unlocked" else "Become a VIP Member to unlock all VIP tools & benefits",
                                    fontSize = 12.sp,
                                    color = Color(0xFFE2E8F0)
                                )
                            }
                            VipCrownBadge(if (isVip) "VIP" else "LOCKED", glowing = isVip)
                        }

                        VipGoldPrimaryButton(
                            text = if (isVip) "Manage VIP Membership" else "Become a VIP Member",
                            onClick = onManageSubscription,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("vip_dashboard_manage_button")
                        )
                    }
                }
            }

            item {
                Text(
                    text = "Official VIP Tools (6)",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            items(officialTools.size) { index ->
                val tool = officialTools[index]
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = if (isDark) VipDarkCardSurface else Color.White
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(
                            1.dp,
                            if (isVip) tool.accent.copy(alpha = 0.45f) else VipGoldBorder,
                            RoundedCornerShape(14.dp)
                        )
                        .clip(RoundedCornerShape(14.dp))
                        .clickable {
                            if (isVip) {
                                onOpenTool(tool.id)
                            } else {
                                onShowMessage("${tool.title} requires a LinkUp VIP Membership.")
                                onManageSubscription()
                            }
                        }
                        .testTag("vip_dashboard_tool_${tool.id}")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(tool.accent.copy(alpha = 0.18f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(tool.icon, contentDescription = tool.title, tint = tool.accent, modifier = Modifier.size(22.dp))
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(tool.title, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                VipCrownBadge("VIP")
                            }
                            Text(tool.description, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Icon(
                            imageVector = if (isVip) Icons.Default.ChevronRight else Icons.Default.Lock,
                            contentDescription = null,
                            tint = if (isVip) MaterialTheme.colorScheme.onSurfaceVariant else VipGoldDark,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            item {
                Text(
                    text = "Exclusive VIP Benefits",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    VipBenefitRow("Background Video Playback", "Play video in background & screen-off with media controls", Icons.Default.PlayCircle, isVip, badge = "VIP")
                    VipBenefitRow("Video Casting to TV", "Cast local videos to Google Cast & Android TV on same Wi-Fi", Icons.Default.CastConnected, isVip, badge = "VIP")
                    VipBenefitRow("Golden VIP Theme", "Exclusive deep black & metallic gold theme in Appearance", Icons.Default.Palette, isVip, badge = "VIP")
                    VipBenefitRow("Extended Music Playlists", "Unlimited playlists (Free max ${VipConstants.FREE_MAX_MUSIC_PLAYLISTS})", Icons.Default.LibraryMusic, isVip)
                    VipBenefitRow("Google Drive Accounts", "Up to ${VipConstants.VIP_MAX_GOOGLE_DRIVE_ACCOUNTS} active accounts (Free max ${VipConstants.FREE_MAX_GOOGLE_DRIVE_ACCOUNTS})", Icons.Default.Cloud, isVip)
                    VipBenefitRow("Exclusive Shortcuts & Widgets", "Android 13+ VIP quick shortcuts & interactive widgets", Icons.Default.Widgets, isVip)
                }
            }
        }
    }
}
