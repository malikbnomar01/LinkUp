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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.local.VaultManager
import com.example.ui.search.UnifiedSearchEmptyState
import com.example.ui.search.UnifiedSearchMatcher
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
    showHiddenSpace: Boolean = false,
    externalSearchQuery: String = "",
    onClearExternalSearch: () -> Unit = {},
    vaultManager: VaultManager? = null,
    selectedCategoryTab: ToolCategoryTab? = null,
    onCategoryTabChange: ((ToolCategoryTab) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val isDark = MaterialTheme.colorScheme.background == DarkPrimaryBackground
    val accentColor = LocalAppPreferences.current.accentColor
    var localSelectedTab by remember { mutableStateOf(ToolCategoryTab.NORMAL) }
    val selectedTab = selectedCategoryTab ?: localSelectedTab
    val setSelectedTab: (ToolCategoryTab) -> Unit = { newTab ->
        localSelectedTab = newTab
        onCategoryTabChange?.invoke(newTab)
    }
    val entitlementVersion by VaultManager.entitlementVersion.collectAsState()
    val effectivePremiumActive = remember(isPremiumActive, vaultManager, entitlementVersion) {
        vaultManager?.isPremiumActive() ?: isPremiumActive
    }

    val freeTools = remember {
        listOf(
            ToolDefinitionItem("storage_cleaner", "Storage", Icons.Default.CleaningServices, Color(0xFF0284C7)),
            ToolDefinitionItem("storage_analyzer", "Storage Analyse", Icons.Default.PieChart, Color(0xFF0EA5E9)),
            ToolDefinitionItem("music_player", "Music Player", Icons.Default.MusicNote, Color(0xFFF97316)),
            ToolDefinitionItem("video_player", "Video Player", Icons.Default.PlayArrow, Color(0xFF8B5CF6)),
            ToolDefinitionItem("gallery", "Photo Gallery", Icons.Default.Image, Color(0xFF10B981)),
            ToolDefinitionItem("app_lock", "App Lock", Icons.Default.Security, Color(0xFF1E40AF)),
            ToolDefinitionItem("linkup_share", "LinkUp Share", Icons.Default.Share, Color(0xFF2563EB)),
            ToolDefinitionItem("documents_reader", "Documents Reader", Icons.AutoMirrored.Filled.MenuBook, Color(0xFF0284C7)),
            ToolDefinitionItem("compress_zip", "ZIP & Archive", Icons.Default.FolderZip, Color(0xFF7C3AED))
        )
    }

    val premiumTools = remember {
        listOf(
            ToolDefinitionItem("tasks_tool", "Tasks", Icons.Default.TaskAlt, Color(0xFF0284C7)),
            ToolDefinitionItem("hidden_files", "Hidden Items", Icons.Default.VisibilityOff, Color(0xFF64748B)),
            ToolDefinitionItem("premium_converter", "Files Converter", Icons.Default.Sync, Color(0xFFF59E0B)),
            ToolDefinitionItem("remote_sharing", "Remote Share", Icons.Default.Public, Color(0xFF3B82F6)),
            ToolDefinitionItem("block_note", "Block Note", Icons.Default.EditNote, Color(0xFF10B981)),
            ToolDefinitionItem("scan_convert", "Scan & Convert", Icons.Default.DocumentScanner, Color(0xFF0EA5E9))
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
                        .height(48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            if (selectedTab == ToolCategoryTab.NORMAL) accentColor else Color.Transparent
                        )
                        .clickable { setSelectedTab(ToolCategoryTab.NORMAL) }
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
                        .height(48.dp)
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
                        .clickable { setSelectedTab(ToolCategoryTab.PREMIUM) }
                        .testTag("tool_tab_premium"),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_crown),
                            contentDescription = "Premium",
                            tint = if (selectedTab == ToolCategoryTab.PREMIUM) Color(0xFFFBBF24) else Color(0xFFF59E0B),
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Premium",
                            fontSize = 13.sp,
                            fontWeight = if (selectedTab == ToolCategoryTab.PREMIUM) FontWeight.Bold else FontWeight.SemiBold,
                            color = if (selectedTab == ToolCategoryTab.PREMIUM) Color.White else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }

        val activeToolsList = if (selectedTab == ToolCategoryTab.NORMAL) freeTools else premiumTools
        val isPremiumTab = selectedTab == ToolCategoryTab.PREMIUM
        val displayedTools = if (externalSearchQuery.isBlank()) {
            activeToolsList
        } else {
            activeToolsList.filter {
                UnifiedSearchMatcher.matchesAnyField(externalSearchQuery, it.title, it.id)
            }
        }

        if (displayedTools.isEmpty() && externalSearchQuery.isNotBlank()) {
            item {
                UnifiedSearchEmptyState(
                    query = externalSearchQuery,
                    onClearSearch = onClearExternalSearch,
                    testTag = "tools_search_empty_state"
                )
            }
        } else {
            items(displayedTools.chunked(2)) { rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    rowItems.forEach { tool ->
                        ToolCardItem(
                            tool = tool,
                            isPremium = isPremiumTab,
                            isPremiumActive = effectivePremiumActive,
                            onClick = {
                                val unlocked = !isPremiumTab || (vaultManager?.isPremiumActive() ?: effectivePremiumActive)
                                if (!unlocked) {
                                    onOpenPremiumPaywall()
                                } else {
                                    onToolClick(tool.id)
                                }
                            },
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
    val premiumAmber = Color(0xFFF59E0B)
    val premiumAmberDark = Color(0xFFD97706)

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isDark) Color(0xFF0F1E36).copy(alpha = 0.85f) else Color.White.copy(alpha = 0.90f)
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = modifier
            .heightIn(min = 68.dp)
            .border(
                1.dp,
                if (isDark) {
                    if (isLocked) premiumAmberDark.copy(alpha = 0.45f)
                    else if (isPremium) tool.iconBg.copy(alpha = 0.45f)
                    else Color(0xFF1E3A8A).copy(alpha = 0.45f)
                } else {
                    if (isLocked) premiumAmber.copy(alpha = 0.45f) else Color(0xFFE2E8F0)
                },
                RoundedCornerShape(16.dp)
            )
            .clickable {
                if (isLocked) {
                    onOpenPremiumPaywall()
                } else {
                    onClick()
                }
            }
            .testTag(if (isPremium) "premium_tool_card_${tool.id}" else "tool_card_${tool.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (isLocked) premiumAmber.copy(alpha = 0.14f)
                        else tool.iconBg.copy(alpha = if (isDark) 0.25f else 0.15f)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = tool.icon,
                    contentDescription = tool.title,
                    tint = if (isLocked) premiumAmberDark else tool.iconBg,
                    modifier = Modifier.size(22.dp)
                )
            }

            Spacer(modifier = Modifier.width(10.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = tool.title,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                if (isPremium) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(
                                if (isLocked) premiumAmber.copy(alpha = 0.16f)
                                else premiumAmber.copy(alpha = 0.22f)
                            )
                            .padding(horizontal = 5.dp, vertical = 2.dp)
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_crown),
                            contentDescription = "Premium Crown",
                            tint = if (isDark) Color(0xFFFBBF24) else premiumAmberDark,
                            modifier = Modifier
                                .size(11.dp)
                                .testTag("tool_premium_crown_${tool.id}")
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = "Premium",
                            fontSize = 9.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (isDark) Color(0xFFFBBF24) else premiumAmberDark,
                            modifier = Modifier.testTag("tool_premium_label_${tool.id}")
                        )
                    }
                }
            }

            if (isLocked) {
                Spacer(modifier = Modifier.width(4.dp))
                Icon(
                    imageVector = Icons.Default.Lock,
                    contentDescription = "Locked",
                    tint = premiumAmberDark,
                    modifier = Modifier
                        .size(15.dp)
                        .testTag("tool_locked_icon_${tool.id}")
                )
            }
        }
    }
}
