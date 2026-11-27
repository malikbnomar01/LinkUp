package com.example.ui.screens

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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Diamond
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.DarkPrimaryBackground
import com.example.util.LocalAppPreferences

enum class ToolCategoryTab {
    NORMAL,
    PREMIUM
}

data class ToolDefinitionItem(
    val id: String,
    val title: String,
    val icon: ImageVector,
    val iconBg: Color
)

@Composable
fun ToolsScreen(
    onToolClick: (String) -> Unit,
    isPremiumActive: Boolean = true,
    onOpenPremiumPaywall: () -> Unit = {},
    isPrivateVaultEnabled: Boolean = true,
    modifier: Modifier = Modifier
) {
    val isDark = MaterialTheme.colorScheme.background == DarkPrimaryBackground
    val accentColor = LocalAppPreferences.current.accentColor
    var selectedTab by remember { mutableStateOf(ToolCategoryTab.NORMAL) }

    val freeTools = remember {
        listOf(
            ToolDefinitionItem("storage_cleaner", "Storage", Icons.Default.CleaningServices, Color(0xFF0284C7)),
            ToolDefinitionItem("storage_analyzer", "Storage Analyse", Icons.Default.PieChart, Color(0xFF0EA5E9)),
            ToolDefinitionItem("music_player", "Music Player", Icons.Default.MusicNote, Color(0xFFF97316)),
            ToolDefinitionItem("video_player", "Video Player", Icons.Default.PlayArrow, Color(0xFF8B5CF6)),
            ToolDefinitionItem("gallery", "Photo Gallery", Icons.Default.Image, Color(0xFF10B981)),
            ToolDefinitionItem("app_lock", "App Lock", Icons.Default.Security, Color(0xFF1E40AF)),
            ToolDefinitionItem("hidden_files", "Hidden Files", Icons.Default.VisibilityOff, Color(0xFF64748B)),
            ToolDefinitionItem("linkup_share", "LinkUp Share", Icons.Default.Share, Color(0xFF2563EB)),
            ToolDefinitionItem("documents_reader", "Documents Reader", Icons.AutoMirrored.Filled.MenuBook, Color(0xFF0284C7)),
            ToolDefinitionItem("compress_zip", "ZIP & Archive", Icons.Default.FolderZip, Color(0xFF7C3AED))
        )
    }

    val premiumTools = remember(isPrivateVaultEnabled) {
        listOfNotNull(
            ToolDefinitionItem("premium_converter", "Files Converter", Icons.Default.Sync, Color(0xFFF59E0B)),
            ToolDefinitionItem("remote_sharing", "Remote Share", Icons.Default.Public, Color(0xFF3B82F6)),
            if (isPrivateVaultEnabled) ToolDefinitionItem("private_vault", "Vault", Icons.Default.Lock, Color(0xFF2563EB)) else null,
            ToolDefinitionItem("block_note", "Block Note", Icons.Default.EditNote, Color(0xFF10B981)),
            ToolDefinitionItem("scan_convert", "Scan & Convert", Icons.Default.DocumentScanner, Color(0xFF0284C7)),
            ToolDefinitionItem("audio_video_studio", "Audio/Videos Studio", Icons.Default.VideoLibrary, Color(0xFF8B5CF6)),
            ToolDefinitionItem("image_studio", "Image Studio", Icons.Default.PhotoLibrary, Color(0xFFEC4899)),
            ToolDefinitionItem("advanced_storage_analyzer", "Storage Map", Icons.Default.Storage, Color(0xFF0D9488))
        )
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("tools_screen"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Minimal Top Header
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.tools_title),
                    fontSize = 26.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    letterSpacing = (-0.5).sp
                )
            }
        }

        // Two Segmented Tabs: Free & Premium
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        if (isDark) Color(0xFF0F1E36).copy(alpha = 0.85f)
                        else Color(0xFFE2EDF8).copy(alpha = 0.75f)
                    )
                    .border(
                        1.dp,
                        if (isDark) Color(0xFF1E3A8A).copy(alpha = 0.6f)
                        else Color(0xFFFFFFFF).copy(alpha = 0.85f),
                        RoundedCornerShape(14.dp)
                    )
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // Free Tools Tab
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(42.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            if (selectedTab == ToolCategoryTab.NORMAL) accentColor else Color.Transparent
                        )
                        .clickable { selectedTab = ToolCategoryTab.NORMAL }
                        .testTag("tool_tab_normal"),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.GridView,
                            contentDescription = "Free",
                            tint = if (selectedTab == ToolCategoryTab.NORMAL) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Free",
                            fontSize = 13.sp,
                            fontWeight = if (selectedTab == ToolCategoryTab.NORMAL) FontWeight.Bold else FontWeight.SemiBold,
                            color = if (selectedTab == ToolCategoryTab.NORMAL) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Premium Tools Tab
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(42.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .then(
                            if (selectedTab == ToolCategoryTab.PREMIUM) {
                                Modifier.background(
                                    Brush.horizontalGradient(
                                        listOf(Color(0xFF2563EB), Color(0xFF7C3AED))
                                    )
                                )
                            } else {
                                Modifier.background(Color.Transparent)
                            }
                        )
                        .clickable { selectedTab = ToolCategoryTab.PREMIUM }
                        .testTag("tool_tab_premium"),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Diamond,
                            contentDescription = "Premium",
                            tint = if (selectedTab == ToolCategoryTab.PREMIUM) Color.White else Color(0xFF3B82F6),
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Premium",
                            fontSize = 13.sp,
                            fontWeight = if (selectedTab == ToolCategoryTab.PREMIUM) FontWeight.Bold else FontWeight.SemiBold,
                            color = if (selectedTab == ToolCategoryTab.PREMIUM) Color.White else MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(
                                    if (selectedTab == ToolCategoryTab.PREMIUM) Color(0xFFF59E0B)
                                    else Color(0xFFF59E0B).copy(alpha = 0.2f)
                                )
                                .padding(horizontal = 5.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = "PRO",
                                fontSize = 8.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = if (selectedTab == ToolCategoryTab.PREMIUM) Color.Black else Color(0xFFD97706)
                            )
                        }
                    }
                }
            }
        }

        if (selectedTab == ToolCategoryTab.NORMAL) {
            // TAB 1: FREE TOOLS
            items(freeTools.chunked(2)) { rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    rowItems.forEach { tool ->
                        ToolCardItem(
                            tool = tool,
                            isPremium = false,
                            isPremiumActive = isPremiumActive,
                            onClick = { onToolClick(tool.id) },
                            onOpenPremiumPaywall = onOpenPremiumPaywall,
                            isDark = isDark,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (rowItems.size == 1) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        } else {
            // TAB 2: PREMIUM TOOLS
            items(premiumTools.chunked(2)) { rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    rowItems.forEach { tool ->
                        ToolCardItem(
                            tool = tool,
                            isPremium = true,
                            isPremiumActive = isPremiumActive,
                            onClick = { onToolClick(tool.id) },
                            onOpenPremiumPaywall = onOpenPremiumPaywall,
                            isDark = isDark,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (rowItems.size == 1) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun ToolCardItem(
    tool: ToolDefinitionItem,
    isPremium: Boolean,
    isPremiumActive: Boolean,
    onClick: () -> Unit,
    onOpenPremiumPaywall: () -> Unit,
    isDark: Boolean,
    modifier: Modifier = Modifier
) {
    val isLocked = isPremium && !isPremiumActive

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isDark) Color(0xFF0F1E36).copy(alpha = 0.85f) else Color.White.copy(alpha = 0.90f)
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = modifier
            .border(
                1.dp,
                if (isDark) {
                    if (isLocked) Color(0xFFD97706).copy(alpha = 0.35f)
                    else if (isPremium) tool.iconBg.copy(alpha = 0.40f)
                    else Color(0xFF1E3A8A).copy(alpha = 0.45f)
                } else Color(0xFFE2E8F0),
                RoundedCornerShape(16.dp)
            )
            .clickable {
                if (isLocked) {
                    onOpenPremiumPaywall()
                } else {
                    onClick()
                }
            }
            .testTag(if (isPremium) "premium_tool_card_${tool.title}" else "tool_card_${tool.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (isLocked) Color(0xFFF59E0B).copy(alpha = 0.15f)
                        else tool.iconBg.copy(alpha = if (isDark) 0.25f else 0.15f)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isLocked) Icons.Default.Lock else tool.icon,
                    contentDescription = tool.title,
                    tint = if (isLocked) Color(0xFFF59E0B) else tool.iconBg,
                    modifier = Modifier.size(22.dp)
                )
            }

            Spacer(modifier = Modifier.width(10.dp))

            Text(
                text = tool.title,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )

            if (isPremium) {
                if (isLocked) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color(0xFFF59E0B).copy(alpha = 0.2f))
                            .padding(horizontal = 4.dp, vertical = 2.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Lock, contentDescription = "Locked", tint = Color(0xFFD97706), modifier = Modifier.size(10.dp))
                            Spacer(modifier = Modifier.width(2.dp))
                            Text(
                                text = "LOCKED",
                                fontSize = 7.sp,
                                fontWeight = FontWeight.Black,
                                color = Color(0xFFD97706)
                            )
                        }
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color(0xFFF59E0B))
                            .padding(horizontal = 4.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "PRO",
                            fontSize = 8.sp,
                            fontWeight = FontWeight.Black,
                            color = Color.Black
                        )
                    }
                }
            }
        }
    }
}
