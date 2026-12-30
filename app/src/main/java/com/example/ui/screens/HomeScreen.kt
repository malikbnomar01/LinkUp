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
import androidx.compose.material.icons.filled.Apps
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
import com.example.data.cloud.CloudConnectionStatus
import com.example.data.cloud.CloudProvider
import com.example.data.local.RecentFileEntity
import com.example.data.local.RecentFilesRepository
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.data.model.StorageDashboardStats
import com.example.data.model.StorageDevice
import com.example.data.model.StorageScanState
import com.example.data.model.StorageSource
import com.example.ui.screens.toolpages.HomeRecentItemRow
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
    onOpenRecentFiles: () -> Unit = {},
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
    recentEntries: List<RecentFileEntity> = emptyList(),
    onRecentEntryClick: (RecentFileEntity) -> Unit = { entry -> onFileClick(entry.toFileItem()) },
    modifier: Modifier = Modifier
) {
    val isDark = com.example.ui.theme.LocalIsDarkTheme.current
    val primaryAccent = LocalAppPreferences.current.accentColor
    val isSearchFiltering = externalSearchQuery.isNotBlank() || externalTypeFilter != UnifiedSearchTypeFilter.ALL

    val quickShortcuts = listOf(
        ShortcutData("quick_music", stringResource(R.string.home_shortcut_music), Icons.Default.MusicNote, Color(0xFFF97316)),
        ShortcutData("quick_videos", stringResource(R.string.home_shortcut_videos), Icons.Default.Movie, Color(0xFFEC4899)),
        ShortcutData("quick_photos", stringResource(R.string.home_shortcut_images), Icons.Default.Image, Color(0xFF8B5CF6)),
        ShortcutData("quick_documents", stringResource(R.string.home_shortcut_documents), Icons.Default.Description, Color(0xFF0284C7)),
        ShortcutData("quick_downloads", stringResource(R.string.home_shortcut_downloads), Icons.Default.Download, Color(0xFF14B8A6)),
        ShortcutData("quick_applications", stringResource(R.string.home_shortcut_applications), Icons.Default.Apps, Color(0xFF10B981)),
        ShortcutData("quick_favorite", stringResource(R.string.home_shortcut_favorites), Icons.Default.Star, Color(0xFFF59E0B)),
        ShortcutData("quick_cloud_storage", stringResource(R.string.home_shortcut_cloud_storage), Icons.Default.CloudQueue, Color(0xFF06B6D4)),
        ShortcutData("quick_trash", stringResource(R.string.home_shortcut_trash), Icons.Default.Delete, Color(0xFFEF4444))
    )
    val matchingRecentEntries = if (isSearchFiltering) {
        recentEntries.filter { UnifiedSearchMatcher.matchesFileItem(it.toFileItem(), externalSearchQuery, externalTypeFilter) }
    } else {
        recentEntries.take(RecentFilesRepository.HOME_WIDGET_LIMIT)
    }
    val matchingRecentFiles = if (isSearchFiltering) {
        recentFiles.filter { UnifiedSearchMatcher.matchesFileItem(it, externalSearchQuery, externalTypeFilter) }
    } else {
        recentFiles.take(RecentFilesRepository.HOME_WIDGET_LIMIT)
    }
    val matchingQuickShortcuts = if (isSearchFiltering && externalTypeFilter == UnifiedSearchTypeFilter.ALL) {
        quickShortcuts.filter { UnifiedSearchMatcher.matchesQuery(it.name, externalSearchQuery) }
    } else if (!isSearchFiltering) {
        quickShortcuts
    } else {
        emptyList()
    }
    val connectedPhysicalDevices = devices.filter { dev ->
        dev.isConnected &&
            dev.totalBytes > 0 &&
            dev.source != StorageSource.GOOGLE_DRIVE &&
            dev.source != StorageSource.ADD_STORAGE
    }
    val connectedCloudAccounts = cloudAccounts.filter { acc ->
        acc.status == CloudConnectionStatus.CONNECTED ||
            acc.status == CloudConnectionStatus.REFRESHING
    }
    val cloudStorageEntries = if (connectedCloudAccounts.isNotEmpty()) {
        connectedCloudAccounts.map { acc ->
            HomeStorageEntry(
                device = StorageDevice(
                    source = when (acc.provider) {
                        CloudProvider.GOOGLE_DRIVE -> StorageSource.GOOGLE_DRIVE
                    },
                    totalBytes = acc.quotaTotalBytes,
                    freeBytes = (acc.quotaTotalBytes - acc.quotaUsedBytes).coerceAtLeast(0L),
                    isConnected = true,
                    mountPath = acc.id,
                    statusText = acc.status.label,
                    volumeLabel = acc.emailOrUsername.ifBlank { acc.displayName }
                ),
                cloudAccount = acc
            )
        }
    } else {
        devices
            .filter { it.isConnected && it.source == StorageSource.GOOGLE_DRIVE }
            .map { HomeStorageEntry(device = it, cloudAccount = null) }
    }
    val availableStorageEntries = connectedPhysicalDevices.map { HomeStorageEntry(it) } + cloudStorageEntries

    val matchingStorageEntries = if (isSearchFiltering && externalTypeFilter == UnifiedSearchTypeFilter.ALL) {
        availableStorageEntries.filter { entry ->
            val dev = entry.device
            UnifiedSearchMatcher.matchesAnyField(
                externalSearchQuery,
                dev.volumeLabel,
                dev.source.displayName,
                dev.mountPath,
                entry.cloudAccount?.storageName.orEmpty(),
                entry.cloudAccount?.displayName.orEmpty()
            )
        }
    } else if (!isSearchFiltering) {
        availableStorageEntries
    } else {
        emptyList()
    }

    val onStorageEntryClick: (HomeStorageEntry) -> Unit = { entry ->
        val acc = entry.cloudAccount
        if (acc != null) {
            onCloudAccountClick(acc)
        }
        onStorageClick(entry.device)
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
                                    text = if (!hasStoragePermission) stringResource(R.string.home_read_phone_storage) else stringResource(R.string.home_enable_linkup_folder),
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = linkupStorageStatus?.permissionMessage
                                        ?: stringResource(R.string.home_permission_message_default),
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
                val hasAnyMatch = matchingStorageEntries.isNotEmpty() ||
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
                    if (matchingStorageEntries.isNotEmpty()) {
                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable(onClick = onOpenStorageAnalyzer)
                                    .padding(vertical = 4.dp)
                                    .testTag("home_search_local_storage_header"),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = stringResource(R.string.home_local_storage),
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                        items(
                            matchingStorageEntries,
                            key = {
                                val dev = it.device
                                "${dev.source.name}_${dev.mountPath}_${dev.volumeLabel}"
                            }
                        ) { entry ->
                            StorageCard(
                                device = entry.device,
                                onClick = { onStorageEntryClick(entry) },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }

                    if (matchingQuickShortcuts.isNotEmpty()) {
                        item {
                            Text(
                                text = stringResource(R.string.home_quick_access),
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
                                text = stringResource(R.string.home_recent_files_count, matchingRecentFiles.size),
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
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(onClick = onOpenStorageAnalyzer)
                                .padding(vertical = 4.dp)
                                .testTag("home_local_storage_header"),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.home_local_storage),
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = stringResource(R.string.home_files_folders_count, dashboardStats.totalFilesCount, dashboardStats.totalFoldersCount),
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(
                                onClick = onRescan,
                                modifier = Modifier.testTag("home_rescan_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Refresh,
                                    contentDescription = stringResource(R.string.home_rescan_storage),
                                    tint = primaryAccent,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        if (availableStorageEntries.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f))
                                    .clickable(onClick = onOpenStorageAnalyzer)
                                    .padding(16.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = stringResource(R.string.home_no_readable_storage),
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        } else if (availableStorageEntries.size == 1) {
                            StorageCard(
                                device = availableStorageEntries[0].device,
                                onClick = { onStorageEntryClick(availableStorageEntries[0]) },
                                modifier = Modifier.fillMaxWidth()
                            )
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                val chunked = availableStorageEntries.chunked(2)
                                for (row in chunked) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        for (entry in row) {
                                            StorageCard(
                                                device = entry.device,
                                                onClick = { onStorageEntryClick(entry) },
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
                                text = stringResource(R.string.home_quick_access),
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Icon(
                                imageVector = Icons.Default.ChevronRight,
                                contentDescription = stringResource(R.string.home_quick_access),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(12.dp))

                        Column(
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("quick_access_grid")
                        ) {
                            quickShortcuts.chunked(4).forEach { rowShortcuts ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    rowShortcuts.forEach { shortcut ->
                                        QuickAccessSquircleItem(
                                            data = shortcut,
                                            isDark = isDark,
                                            onClick = { onQuickAccessClick(shortcut.id) },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    if (rowShortcuts.size < 4) {
                                        repeat(4 - rowShortcuts.size) {
                                            Spacer(modifier = Modifier.weight(1f))
                                        }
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
                                text = stringResource(R.string.home_see_all),
                                modifier = Modifier.testTag("home_recent_see_all"),
                                accentColor = primaryAccent,
                                shape = RoundedCornerShape(8.dp),
                                fontSize = 12.sp,
                                horizontalPadding = 8.dp,
                                verticalPadding = 3.dp,
                                onClick = { onOpenRecentFiles() }
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                }

                if (matchingRecentEntries.isEmpty() && matchingRecentFiles.isEmpty()) {
                    item {
                        Surface(
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.6f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("home_recent_empty")
                        ) {
                            Box(
                                modifier = Modifier.padding(24.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = stringResource(R.string.home_recent_empty_desc),
                                    fontSize = 13.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                } else if (recentEntries.isNotEmpty()) {
                    items(
                        items = matchingRecentEntries,
                        key = { "home_recent_${it.normalizedPath}" }
                    ) { entry ->
                        HomeRecentItemRow(
                            entry = entry,
                            onClick = { onRecentEntryClick(entry) }
                        )
                    }
                } else {
                    items(matchingRecentFiles) { file ->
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

private data class HomeStorageEntry(
    val device: StorageDevice,
    val cloudAccount: CloudAccount? = null
)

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
                    color = if (com.example.ui.theme.LocalIsGoldenTheme.current) com.example.ui.theme.GoldenDivider else if (isDark) Color(0xFF1E3A8A).copy(alpha = 0.7f) else Color(0xFFFFFFFF).copy(alpha = 0.85f),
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

