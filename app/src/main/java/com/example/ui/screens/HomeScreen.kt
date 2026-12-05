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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Diamond
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.cloud.CloudAccount
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.data.model.StorageDashboardStats
import com.example.data.model.StorageDevice
import com.example.data.model.StorageScanState
import com.example.data.model.StorageSource
import com.example.ui.components.FileItemRow
import com.example.ui.components.GlassmorphicBadge
import com.example.ui.components.GlassmorphicLabel
import com.example.ui.components.StorageCard
import com.example.ui.components.glassmorphicSurface
import com.example.ui.search.UnifiedSearchEmptyState
import com.example.ui.search.UnifiedSearchMatcher
import com.example.ui.search.UnifiedSearchTypeFilter
import com.example.ui.theme.DarkElectricBlue
import com.example.ui.theme.DarkPrimaryBackground
import com.example.ui.theme.LightPrimaryBlue
import com.example.util.LocalAppPreferences

@Composable
fun HomeScreen(
    devices: List<StorageDevice>,
    recentFiles: List<FileItem>,
    onStorageClick: (StorageDevice) -> Unit,
    onQuickAccessClick: (String) -> Unit,
    onFileClick: (FileItem) -> Unit,
    onFileFavoriteToggle: (FileItem) -> Unit,
    onFileMoreClick: (FileItem) -> Unit,
    onOpenStorageAnalyzer: () -> Unit,
    onOpenLargeFiles: () -> Unit,
    onOpenVault: () -> Unit,
    onOpenConverter: () -> Unit = {},
    onOpenWifiTransfer: () -> Unit = {},
    onOpenAiAssistant: () -> Unit = {},
    onSeeAllTools: () -> Unit,
    hasStoragePermission: Boolean = true,
    linkupStorageStatus: com.example.data.local.LinkupStorageStatus? = null,
    onRequestStoragePermission: () -> Unit = {},
    scanState: StorageScanState = StorageScanState(),
    dashboardStats: StorageDashboardStats = StorageDashboardStats(),
    onRescan: () -> Unit = {},
    cloudAccounts: List<CloudAccount> = emptyList(),
    onCloudAccountClick: (CloudAccount) -> Unit = {},
    onOpenCloudStorage: () -> Unit = { onQuickAccessClick("quick_cloud_storage") },
    externalSearchQuery: String = "",
    externalTypeFilter: UnifiedSearchTypeFilter = UnifiedSearchTypeFilter.ALL,
    onClearExternalSearch: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val isDark = MaterialTheme.colorScheme.background == DarkPrimaryBackground
    val primaryAccent = LocalAppPreferences.current.accentColor
    val isSearchFiltering = externalSearchQuery.isNotBlank() || externalTypeFilter != UnifiedSearchTypeFilter.ALL

    val quickShortcuts = listOf(
        ShortcutData("quick_music", "Music", Icons.Default.MusicNote, Color(0xFFF97316)),
        ShortcutData("quick_videos", "Videos", Icons.Default.Movie, Color(0xFFEC4899)),
        ShortcutData("quick_photos", "Images", Icons.Default.Image, Color(0xFF8B5CF6)),
        ShortcutData("quick_documents", "Documents", Icons.Default.Description, Color(0xFF0284C7)),
        ShortcutData("quick_downloads", "Downloads", Icons.Default.Download, Color(0xFF10B981)),
        ShortcutData("quick_favorite", "Favorites", Icons.Default.Star, Color(0xFFF59E0B)),
        ShortcutData("quick_cloud_storage", "Cloud Storage", Icons.Default.CloudQueue, Color(0xFF06B6D4)),
        ShortcutData("quick_trash", "Trash", Icons.Default.Delete, Color(0xFFEF4444))
    )
    val matchingRecentFiles = if (isSearchFiltering) {
        recentFiles.filter { UnifiedSearchMatcher.matchesFileItem(it, externalSearchQuery, externalTypeFilter) }
    } else {
        recentFiles.take(4)
    }
    val matchingQuickShortcuts = if (isSearchFiltering && externalTypeFilter == UnifiedSearchTypeFilter.ALL) {
        quickShortcuts.filter { UnifiedSearchMatcher.matchesQuery(it.name, externalSearchQuery) }
    } else if (!isSearchFiltering) {
        quickShortcuts
    } else {
        emptyList()
    }
    val localReadableDevices = devices.filter { dev ->
        dev.isConnected &&
            dev.totalBytes > 0 &&
            dev.source != StorageSource.GOOGLE_DRIVE &&
            dev.source != StorageSource.ADD_STORAGE
    }
    val matchingDevices = if (isSearchFiltering && externalTypeFilter == UnifiedSearchTypeFilter.ALL) {
        localReadableDevices.filter { dev ->
            UnifiedSearchMatcher.matchesAnyField(
                externalSearchQuery,
                dev.volumeLabel,
                dev.source.displayName,
                dev.mountPath
            )
        }
    } else if (!isSearchFiltering) {
        localReadableDevices
    } else {
        emptyList()
    }

    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("home_screen"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            // A. Header
            item {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = stringResource(R.string.nav_home),
                        fontSize = 28.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        letterSpacing = (-0.5).sp
                    )
                }
            }

            // Real Phone Storage & Linkup Folder Permission Banner (when restricted)
            if (!hasStoragePermission || linkupStorageStatus?.needsStoragePermission == true) {
                item {
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = primaryAccent.copy(alpha = if (isDark) 0.16f else 0.10f)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, primaryAccent.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .background(primaryAccent.copy(alpha = 0.20f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Default.Storage,
                                    contentDescription = null,
                                    tint = primaryAccent,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (!hasStoragePermission) "Read Phone Storage" else "Enable Internal Storage/Linkup/",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = linkupStorageStatus?.permissionMessage
                                        ?: "Allow storage access to view and manage your phone's real files, photos, downloads & documents.",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    lineHeight = 15.sp
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Button(
                                onClick = onRequestStoragePermission,
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = primaryAccent),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                            ) {
                                Text(stringResource(R.string.action_grant), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            if (isSearchFiltering) {
                val hasAnyMatch = matchingDevices.isNotEmpty() ||
                    matchingQuickShortcuts.isNotEmpty() ||
                    matchingRecentFiles.isNotEmpty()

                if (!hasAnyMatch) {
                    item {
                        UnifiedSearchEmptyState(
                            query = externalSearchQuery,
                            onClearSearch = onClearExternalSearch,
                            testTag = "home_search_empty_state"
                        )
                    }
                } else {
                    if (matchingDevices.isNotEmpty()) {
                        item {
                            Text(
                                text = "Local Storage",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        items(matchingDevices, key = { it.source.name + it.mountPath + it.volumeLabel }) { dev ->
                            StorageCard(
                                device = dev,
                                onClick = {
                                    if (!hasStoragePermission) onRequestStoragePermission()
                                    else onStorageClick(dev)
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }

                    if (matchingQuickShortcuts.isNotEmpty()) {
                        item {
                            Text(
                                text = "Quick access",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        item {
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                items(matchingQuickShortcuts, key = { it.id }) { shortcut ->
                                    QuickAccessSquircleItem(
                                        data = shortcut,
                                        isDark = isDark,
                                        onClick = { onQuickAccessClick(shortcut.id) },
                                        modifier = Modifier.width(76.dp)
                                    )
                                }
                            }
                        }
                    }

                    if (matchingRecentFiles.isNotEmpty()) {
                        item {
                            Text(
                                text = "Recent files (${matchingRecentFiles.size})",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        items(matchingRecentFiles, key = { it.id }) { file ->
                            FileItemRow(
                                item = file,
                                isMultiSelectMode = false,
                                isSelected = false,
                                onClick = { onFileClick(file) },
                                onLongClick = { onFileMoreClick(file) },
                                onFavoriteToggle = { onFileFavoriteToggle(file) },
                                onMoreClick = { onFileMoreClick(file) }
                            )
                        }
                    }
                }
            } else {
                // B. Local Storage Section
                item {
                    Column(modifier = Modifier.fillMaxWidth().testTag("home_local_storage_section")) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = "Local Storage",
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "${dashboardStats.totalFilesCount} files • ${dashboardStats.totalFoldersCount} folders indexed",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                IconButton(
                                    onClick = onRescan,
                                    modifier = Modifier.size(32.dp).testTag("home_rescan_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Refresh,
                                        contentDescription = "Rescan Storage",
                                        tint = primaryAccent,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                GlassmorphicLabel(
                                    text = "Manage",
                                    accentColor = primaryAccent,
                                    shape = RoundedCornerShape(8.dp),
                                    fontSize = 12.sp,
                                    horizontalPadding = 8.dp,
                                    verticalPadding = 3.dp,
                                    onClick = { onOpenStorageAnalyzer() }
                                )
                            }
                        }

                        if (scanState.isScanning) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "${scanState.statusMessage} (${scanState.discoveredFilesCount} files)",
                                fontSize = 10.sp,
                                color = primaryAccent,
                                fontWeight = FontWeight.Medium
                            )
                            Spacer(modifier = Modifier.height(3.dp))
                            LinearProgressIndicator(
                                progress = { scanState.progressFraction.coerceIn(0f, 1f) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(2.dp)),
                                color = primaryAccent
                            )
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        val onDeviceClick: (StorageDevice) -> Unit = { dev ->
                            if (!hasStoragePermission) {
                                onRequestStoragePermission()
                            } else {
                                onStorageClick(dev)
                            }
                        }

                        if (localReadableDevices.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f))
                                    .padding(16.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "No readable local storage available",
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        } else if (localReadableDevices.size == 1) {
                            StorageCard(
                                device = localReadableDevices[0],
                                onClick = { onDeviceClick(localReadableDevices[0]) },
                                modifier = Modifier.fillMaxWidth()
                            )
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                val chunked = localReadableDevices.chunked(2)
                                for (row in chunked) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        for (dev in row) {
                                            StorageCard(
                                                device = dev,
                                                onClick = { onDeviceClick(dev) },
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                        if (row.size == 1) {
                                            Spacer(modifier = Modifier.weight(1f))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // C. Quick Access Grid
                item {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Quick access",
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Icon(
                                imageVector = Icons.Default.ChevronRight,
                                contentDescription = "Quick access",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(12.dp))

                        val topRow = quickShortcuts.take(4)
                        val bottomRow = quickShortcuts.drop(4)

                        Column(
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("quick_access_grid")
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                topRow.forEach { shortcut ->
                                    QuickAccessSquircleItem(
                                        data = shortcut,
                                        isDark = isDark,
                                        onClick = { onQuickAccessClick(shortcut.id) },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                bottomRow.forEach { shortcut ->
                                    QuickAccessSquircleItem(
                                        data = shortcut,
                                        isDark = isDark,
                                        onClick = { onQuickAccessClick(shortcut.id) },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                if (bottomRow.size < 4) {
                                    repeat(4 - bottomRow.size) {
                                        Spacer(modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }
                }

                // E. Recent files
                item {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.home_recent_files),
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            GlassmorphicLabel(
                                text = "See all",
                                accentColor = primaryAccent,
                                shape = RoundedCornerShape(8.dp),
                                fontSize = 12.sp,
                                horizontalPadding = 8.dp,
                                verticalPadding = 3.dp,
                                onClick = { onSeeAllTools() }
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                }

                if (recentFiles.isEmpty()) {
                    item {
                        Surface(
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.6f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Box(
                                modifier = Modifier.padding(24.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "No recent files",
                                    fontSize = 13.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else {
                    items(recentFiles.take(4)) { file ->
                        FileItemRow(
                            item = file,
                            isMultiSelectMode = false,
                            isSelected = false,
                            onClick = { onFileClick(file) },
                            onLongClick = { onFileMoreClick(file) },
                            onFavoriteToggle = { onFileFavoriteToggle(file) },
                            onMoreClick = { onFileMoreClick(file) }
                        )
                    }
                }
            }
        }
    }
}

private data class ShortcutData(
    val id: String,
    val name: String,
    val icon: ImageVector,
    val color: Color
)

@Composable
private fun QuickAccessSquircleItem(
    data: ShortcutData,
    isDark: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp, horizontal = 2.dp)
            .testTag("quick_access_${data.id}")
    ) {
        Box(
            modifier = Modifier
                .size(52.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(if (isDark) Color(0xFF0A1D37).copy(alpha = 0.85f) else Color(0xFFFFFFFF).copy(alpha = 0.30f))
                .border(
                    width = 1.dp,
                    color = if (isDark) Color(0xFF1E3A8A).copy(alpha = 0.7f) else Color(0xFFFFFFFF).copy(alpha = 0.85f),
                    shape = RoundedCornerShape(16.dp)
                ),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(data.color.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = data.icon,
                    contentDescription = data.name,
                    tint = data.color,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = data.name,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}

