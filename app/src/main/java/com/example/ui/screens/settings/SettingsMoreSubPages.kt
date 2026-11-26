package com.example.ui.screens.settings

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Environment
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddToHomeScreen
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.R
import com.example.data.local.AppSettings
import com.example.data.local.DiagnosticReport
import com.example.data.local.SettingsRepository
import com.example.data.local.StorageScannerEngine
import com.example.data.model.StorageDashboardStats
import com.example.data.model.StorageDevice
import com.example.data.model.StorageScanState
import com.example.data.model.StorageSource
import com.example.ui.components.GlassmorphicBadge
import com.example.ui.screens.toolpages.ToolPageLayout
import com.example.ui.theme.DarkPrimaryBackground
import com.example.ui.viewmodel.FileSortBy
import com.example.ui.viewmodel.ViewMode
import com.example.util.LocalAppPreferences
import kotlinx.coroutines.launch
import java.io.File

/**
 * 5. DATA & STORAGE PAGE
 */
@Composable
fun DataStorageSettingsPage(
    onCleanCache: () -> Unit,
    onOpenStorageAnalyzer: () -> Unit,
    onOpenCleaner: () -> Unit,
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit = {},
    appSettings: AppSettings = AppSettings(),
    storageDevices: List<StorageDevice> = emptyList(),
    cacheSizeBytes: Long = 0L,
    dashboardStats: StorageDashboardStats = StorageDashboardStats(),
    scanState: StorageScanState = StorageScanState(),
    onCleanCacheAndMeasure: (suspend () -> Long)? = null,
    onDefaultDownloadPathChange: (String) -> Unit = {},
    onToggleWifiOnlyTransfers: (Boolean) -> Unit = {},
    onToggleCompressBeforeShare: (Boolean) -> Unit = {},
    onDefaultOpenLocationChange: (String) -> Unit = {},
    onViewModeChange: (ViewMode) -> Unit = {},
    onSortChange: (FileSortBy, Boolean) -> Unit = { _, _ -> },
    onToggleFolderFirst: (Boolean) -> Unit = {},
    onToggleShowHidden: (Boolean) -> Unit = {},
    onToggleShowExtensions: (Boolean) -> Unit = {},
    onToggleDisplaySizes: (Boolean) -> Unit = {},
    onToggleConfirmDelete: (Boolean) -> Unit = {},
    onToggleAutoScanStartup: (Boolean) -> Unit = {},
    onToggleBackgroundScan: (Boolean) -> Unit = {},
    onManualRescan: () -> Unit = {},
    onDefaultHomeTabChange: (Int) -> Unit = {},
    onToggleTrackRecentFiles: (Boolean) -> Unit = {},
    onToggleOpenTextInApp: (Boolean) -> Unit = {},
    onToggleHapticFeedback: (Boolean) -> Unit = {},
    onClearSearchHistory: () -> Unit = {},
    onResetOnboarding: () -> Unit = {},
    onResetAllPreferences: () -> Unit = {}
) {
    val context = LocalContext.current
    val isDark = MaterialTheme.colorScheme.background == DarkPrimaryBackground
    val primaryColor = LocalAppPreferences.current.accentColor
    val coroutineScope = rememberCoroutineScope()

    val primaryStorage = storageDevices.firstOrNull { it.source == StorageSource.LOCAL } ?: storageDevices.firstOrNull()
    val totalBytes = primaryStorage?.totalBytes ?: 0L
    val freeBytes = primaryStorage?.freeBytes ?: 0L
    val usedBytes = (totalBytes - freeBytes).coerceAtLeast(0L)
    val usedFraction = if (totalBytes > 0L) (usedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f

    var isCleaning by remember { mutableStateOf(false) }
    var downloadPathDraft by remember(appSettings.defaultDownloadPath) {
        mutableStateOf(appSettings.defaultDownloadPath)
    }
    var showResetConfirm by remember { mutableStateOf(false) }

    val storageRootPath = remember(context) {
        StorageScannerEngine(context).getPrimaryStorageRoot().absolutePath
    }
    val openLocationPresets = remember(storageRootPath) {
        listOf(
            "" to "Root",
            File(storageRootPath, Environment.DIRECTORY_DOWNLOADS).absolutePath to "Downloads",
            File(storageRootPath, Environment.DIRECTORY_DOCUMENTS).absolutePath to "Documents",
            File(storageRootPath, Environment.DIRECTORY_PICTURES).absolutePath to "Pictures"
        )
    }
    val homeTabs = listOf(
        0 to "Explore",
        1 to "Files",
        2 to "Home",
        3 to "Tools"
    )

    ToolPageLayout(
        title = stringResource(R.string.subpage_data_storage_title),
        icon = Icons.Default.Storage,
        iconBg = Color(0xFF0284C7),
        subtitle = "Disk overview, file manager defaults, indexing & behavior",
        onBack = onBack
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("data_storage_settings_page"),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Storage Overview Card (Live Device Stats)
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.75f else 0.85f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Internal Storage",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            GlassmorphicBadge(
                                text = if (totalBytes > 0L) {
                                    "${StorageDevice.formatBytes(usedBytes)} / ${StorageDevice.formatBytes(totalBytes)}"
                                } else {
                                    "Scanning..."
                                },
                                badgeColor = primaryColor
                            )
                        }

                        LinearProgressIndicator(
                            progress = { usedFraction },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(4.dp)),
                            color = primaryColor,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant
                        )

                        Text(
                            text = "${StorageDevice.formatBytes(freeBytes)} available • ${dashboardStats.totalFilesCount} files across ${dashboardStats.totalFoldersCount} folders",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Spacer(modifier = Modifier.height(4.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = onOpenStorageAnalyzer,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("storage_analyzer_btn"),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = primaryColor)
                            ) {
                                Icon(Icons.Default.PieChart, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Storage Donut", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }

                            OutlinedButton(
                                onClick = onOpenCleaner,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("clean_duplicates_btn"),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Default.CleaningServices, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Junk Cleaner", fontSize = 12.sp)
                            }
                        }
                    }
                }
            }

            // Real App Cache Cleaning Card
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.75f else 0.85f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Temporary Cache & Thumbnails",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = primaryColor
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("App Cache & Temporary Files", fontSize = 13.sp)
                                Text("Safely removes internal cache without touching user files", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text(
                                text = StorageDevice.formatBytes(cacheSizeBytes),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = if (cacheSizeBytes > 0L) Color(0xFFEF4444) else Color(0xFF10B981)
                            )
                        }

                        Button(
                            onClick = {
                                if (!isCleaning) {
                                    isCleaning = true
                                    coroutineScope.launch {
                                        val freed = if (onCleanCacheAndMeasure != null) {
                                            onCleanCacheAndMeasure.invoke()
                                        } else {
                                            onCleanCache()
                                            0L
                                        }
                                        isCleaning = false
                                        val msg = if (freed > 0L) {
                                            "Cleared ${StorageDevice.formatBytes(freed)} of app cache successfully"
                                        } else {
                                            "App cache is clean"
                                        }
                                        onShowMessage(msg)
                                    }
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("clean_cache_action_button"),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (cacheSizeBytes > 0L) primaryColor else Color(0xFF10B981)
                            ),
                            enabled = !isCleaning
                        ) {
                            if (isCleaning) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), color = Color.White, strokeWidth = 2.dp)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Cleaning Cache...", fontWeight = FontWeight.Bold)
                            } else {
                                Icon(Icons.Default.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    if (cacheSizeBytes > 0L) "Clear App Cache Now" else "Clear App Cache",
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }

            // Storage Scanning & Indexing Card
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.75f else 0.85f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Storage Scanning & Indexing",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = primaryColor
                        )

                        SettingSwitchRow(
                            title = "Auto-Scan on Startup",
                            subtitle = "Automatically index storage folders when LinkUp opens",
                            checked = appSettings.autoScanOnStartup,
                            accentColor = primaryColor,
                            onCheckedChange = onToggleAutoScanStartup
                        )

                        SettingSwitchRow(
                            title = "Background Periodic Indexing",
                            subtitle = "Keep search & category counts updated via WorkManager",
                            checked = appSettings.backgroundScanEnabled,
                            accentColor = primaryColor,
                            onCheckedChange = onToggleBackgroundScan
                        )

                        if (scanState.isScanning) {
                            LinearProgressIndicator(
                                progress = { scanState.progressFraction.coerceIn(0f, 1f) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(5.dp)
                                    .clip(RoundedCornerShape(3.dp)),
                                color = primaryColor
                            )
                            Text(
                                text = "${scanState.statusMessage} (${scanState.discoveredFilesCount} files)",
                                fontSize = 11.sp,
                                color = primaryColor
                            )
                        }

                        OutlinedButton(
                            onClick = {
                                onManualRescan()
                                onShowMessage("Storage rescan started")
                            },
                            enabled = !scanState.isScanning,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_manual_rescan_btn"),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(if (scanState.isScanning) "Scanning Storage..." else "Rescan All Storage Now", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            // File Manager Preferences Card
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.75f else 0.85f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "File Manager Preferences",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = primaryColor
                        )

                        Text("Default Opening Location", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            openLocationPresets.forEach { (path, label) ->
                                val selected = appSettings.defaultOpenLocation == path ||
                                    (path.isEmpty() && appSettings.defaultOpenLocation.isEmpty())
                                OutlinedButton(
                                    onClick = {
                                        onDefaultOpenLocationChange(path)
                                        onShowMessage("Default folder set to $label")
                                    },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
                                    colors = if (selected) ButtonDefaults.outlinedButtonColors(
                                        containerColor = primaryColor.copy(alpha = 0.16f)
                                    ) else ButtonDefaults.outlinedButtonColors()
                                ) {
                                    Text(
                                        text = label,
                                        fontSize = 10.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                        maxLines = 1
                                    )
                                }
                            }
                        }

                        Text("Default View Layout", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ViewMode.entries.forEach { mode ->
                                val selected = appSettings.viewMode == mode
                                OutlinedButton(
                                    onClick = { onViewModeChange(mode) },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(10.dp),
                                    colors = if (selected) ButtonDefaults.outlinedButtonColors(
                                        containerColor = primaryColor.copy(alpha = 0.16f)
                                    ) else ButtonDefaults.outlinedButtonColors()
                                ) {
                                    Text(
                                        text = if (mode == ViewMode.LIST) "List View" else "Grid View",
                                        fontSize = 11.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                                    )
                                }
                            }
                        }

                        Text("Default Sorting", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            FileSortBy.entries.forEach { sort ->
                                val selected = appSettings.sortBy == sort
                                OutlinedButton(
                                    onClick = { onSortChange(sort, appSettings.sortAscending) },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
                                    colors = if (selected) ButtonDefaults.outlinedButtonColors(
                                        containerColor = primaryColor.copy(alpha = 0.16f)
                                    ) else ButtonDefaults.outlinedButtonColors()
                                ) {
                                    Text(
                                        text = sort.name.lowercase().replaceFirstChar { it.uppercase() },
                                        fontSize = 10.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(true to "Ascending", false to "Descending").forEach { (asc, label) ->
                                val selected = appSettings.sortAscending == asc
                                OutlinedButton(
                                    onClick = { onSortChange(appSettings.sortBy, asc) },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(10.dp),
                                    colors = if (selected) ButtonDefaults.outlinedButtonColors(
                                        containerColor = primaryColor.copy(alpha = 0.16f)
                                    ) else ButtonDefaults.outlinedButtonColors()
                                ) {
                                    Text(label, fontSize = 11.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
                                }
                            }
                        }

                        SettingSwitchRow(
                            title = "Folder-First Sorting",
                            subtitle = "Keep directories listed above files",
                            checked = appSettings.folderFirstSorting,
                            accentColor = primaryColor,
                            onCheckedChange = onToggleFolderFirst
                        )
                        SettingSwitchRow(
                            title = "Show Hidden Files",
                            subtitle = "Display dotfiles and hidden system directories",
                            checked = appSettings.showHiddenFiles,
                            accentColor = primaryColor,
                            onCheckedChange = onToggleShowHidden
                        )
                        SettingSwitchRow(
                            title = "Show File Extensions",
                            subtitle = "Display .pdf, .jpg, .zip extensions on file names",
                            checked = appSettings.showFileExtensions,
                            accentColor = primaryColor,
                            onCheckedChange = onToggleShowExtensions
                        )
                        SettingSwitchRow(
                            title = "Display File Sizes",
                            subtitle = "Show file size details in browser & search rows",
                            checked = appSettings.displayFileSizes,
                            accentColor = primaryColor,
                            onCheckedChange = onToggleDisplaySizes
                        )
                        SettingSwitchRow(
                            title = "Confirm Before Delete",
                            subtitle = "Show confirmation prompt before removing files",
                            checked = appSettings.confirmBeforeDelete,
                            accentColor = primaryColor,
                            onCheckedChange = onToggleConfirmDelete
                        )
                    }
                }
            }

            // Transfer Rules Card
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.75f else 0.85f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Download & Network Preferences",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = primaryColor
                        )

                        OutlinedTextField(
                            value = downloadPathDraft,
                            onValueChange = {
                                downloadPathDraft = it
                                onDefaultDownloadPathChange(it)
                            },
                            label = { Text("Default Download Path") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp)
                        )

                        SettingSwitchRow(
                            title = "Wi-Fi Only File Transfers",
                            subtitle = "Require active Wi-Fi before uploading files to external storages",
                            checked = appSettings.wifiOnlyTransfers,
                            accentColor = primaryColor,
                            onCheckedChange = onToggleWifiOnlyTransfers
                        )

                        SettingSwitchRow(
                            title = "Pre-compress Shared Archives",
                            subtitle = "Compress folders to .zip before export",
                            checked = appSettings.compressBeforeShare,
                            accentColor = primaryColor,
                            onCheckedChange = onToggleCompressBeforeShare
                        )
                    }
                }
            }

            // Application Behavior & Reset Card
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.75f else 0.85f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Application Behavior",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = primaryColor
                        )

                        Text("Default Home Screen Tab", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            homeTabs.forEach { (tabIdx, label) ->
                                val selected = appSettings.defaultHomeTab == tabIdx
                                OutlinedButton(
                                    onClick = {
                                        onDefaultHomeTabChange(tabIdx)
                                        onShowMessage("Startup tab set to $label")
                                    },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
                                    colors = if (selected) ButtonDefaults.outlinedButtonColors(
                                        containerColor = primaryColor.copy(alpha = 0.16f)
                                    ) else ButtonDefaults.outlinedButtonColors()
                                ) {
                                    Text(label, fontSize = 10.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
                                }
                            }
                        }

                        SettingSwitchRow(
                            title = "Track Recent Files",
                            subtitle = "Populate Recent Files list from device storage",
                            checked = appSettings.trackRecentFiles,
                            accentColor = primaryColor,
                            onCheckedChange = onToggleTrackRecentFiles
                        )
                        SettingSwitchRow(
                            title = "Open Text & Code In-App",
                            subtitle = "Open .txt, .json, .md, and code files inside LinkUp editor",
                            checked = appSettings.openTextFilesInApp,
                            accentColor = primaryColor,
                            onCheckedChange = onToggleOpenTextInApp
                        )
                        SettingSwitchRow(
                            title = "Haptic Feedback",
                            subtitle = "Tactile feedback on long-press and key actions",
                            checked = appSettings.hapticFeedbackEnabled,
                            accentColor = primaryColor,
                            onCheckedChange = onToggleHapticFeedback
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = onClearSearchHistory,
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text("Clear Search History", fontSize = 11.sp)
                            }
                            OutlinedButton(
                                onClick = onResetOnboarding,
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text("Reset Intro", fontSize = 11.sp)
                            }
                        }

                        Button(
                            onClick = { showResetConfirm = true },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("reset_all_preferences_btn"),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                        ) {
                            Text("Reset All Settings to Defaults", fontWeight = FontWeight.Bold, color = Color.White)
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(40.dp)) }
        }
    }

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            title = { Text("Reset All Settings?", fontWeight = FontWeight.Bold) },
            text = { Text("Restore theme, language, file manager sorting, notification and privacy preferences back to defaults?") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showResetConfirm = false
                        onResetAllPreferences()
                    }
                ) {
                    Text(stringResource(R.string.action_reset), color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirm = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    accentColor: Color,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(checkedThumbColor = accentColor)
        )
    }
}

/**
 * 6. LANGUAGE & REGION PAGE
 */
@Composable
fun LanguageSettingsPage(
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit = {},
    appSettings: AppSettings = AppSettings(),
    onLanguageChange: (String) -> Unit = {},
    onToggle24HourTime: (Boolean) -> Unit = {},
    onDateFormatChange: (String) -> Unit = {}
) {
    val isDark = MaterialTheme.colorScheme.background == DarkPrimaryBackground
    val primaryColor = LocalAppPreferences.current.accentColor

    ToolPageLayout(
        title = stringResource(R.string.subpage_language_title),
        icon = Icons.Default.Language,
        iconBg = Color(0xFF0D9488),
        subtitle = "Display language, time format & regional units",
        onBack = onBack
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("language_settings_page"),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Language Selection Card
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.75f else 0.85f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.lang_select_header),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = primaryColor
                        )

                        AppSettings.SUPPORTED_LANGUAGES.forEach { (tag, displayName, nativeLabel) ->
                            val isSelected = appSettings.languageTag.equals(tag, ignoreCase = true)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onLanguageChange(tag)
                                        onShowMessage("Language set to $displayName")
                                    }
                                    .padding(vertical = 6.dp)
                                    .testTag("lang_option_$tag"),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = isSelected,
                                    onClick = {
                                        onLanguageChange(tag)
                                        onShowMessage("Language set to $displayName")
                                    },
                                    colors = RadioButtonDefaults.colors(selectedColor = primaryColor)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(displayName, fontSize = 13.sp, fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal)
                                    Text(nativeLabel, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                if (isSelected) {
                                    GlassmorphicBadge(text = "CURRENT", badgeColor = primaryColor)
                                }
                            }
                        }
                    }
                }
            }

            // Date & Time Format Card
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.75f else 0.85f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.lang_time_date_header),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = primaryColor
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(stringResource(R.string.lang_24_hour), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                Text("e.g., 14:30 instead of 2:30 PM", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Switch(
                                checked = appSettings.is24HourTime,
                                onCheckedChange = onToggle24HourTime,
                                colors = SwitchDefaults.colors(checkedThumbColor = primaryColor),
                                modifier = Modifier.testTag("switch_24h_time")
                            )
                        }

                        Text(stringResource(R.string.lang_date_pattern), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf("YYYY-MM-DD", "DD/MM/YYYY", "MM/DD/YYYY").forEach { pattern ->
                                val selected = appSettings.dateFormatPattern == pattern
                                OutlinedButton(
                                    onClick = { onDateFormatChange(pattern) },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(10.dp),
                                    colors = if (selected) ButtonDefaults.outlinedButtonColors(containerColor = primaryColor.copy(alpha = 0.15f)) else ButtonDefaults.outlinedButtonColors()
                                ) {
                                    Text(pattern, fontSize = 10.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
                                }
                            }
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(40.dp)) }
        }
    }
}

/**
 * 7. HELP & SUPPORT PAGE
 */
@Composable
fun HelpSupportSettingsPage(
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit = {},
    onRunDiagnostics: (suspend () -> DiagnosticReport)? = null
) {
    val context = LocalContext.current
    val isDark = MaterialTheme.colorScheme.background == DarkPrimaryBackground
    val primaryColor = LocalAppPreferences.current.accentColor

    var issueText by remember { mutableStateOf("") }
    var expandedFaqIndex by remember { mutableStateOf<Int?>(0) }
    var isRunningDiag by remember { mutableStateOf(false) }
    var diagReport by remember { mutableStateOf<DiagnosticReport?>(null) }
    val coroutineScope = rememberCoroutineScope()

    val faqs = listOf(
        "How does the Encrypted Vault secure my files?" to "The Private Vault encrypts both binary files and secret notes into a local Room database table using AES-256-GCM hardware keys managed via Android Keystore.",
        "How do I scan for duplicate files?" to "Navigate to Tools > Storage Cleaner or Cleaner Utility. LinkUp computes SHA-256 hashes to find identical content across directories.",
        "Can I restore deleted files?" to "Files moved to the Private Vault can be restored at any time. Deleted items placed in Trash can also be restored until emptied.",
        "How to transfer files to my PC?" to "Use LinkUp Share or Wi-Fi Transfer over your local network, or copy to an attached USB / external storage location.",
        "How to change themes and accent colors?" to "Open Settings > Appearance and choose OLED Black Cyber, Light Azure, System mode, and your preferred accent highlight."
    )

    ToolPageLayout(
        title = stringResource(R.string.subpage_help_title),
        icon = Icons.Default.HelpOutline,
        iconBg = Color(0xFF10B981),
        subtitle = "Frequently asked questions, real diagnostics & support",
        onBack = onBack
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("help_support_settings_page"),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Interactive Expandable FAQs
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.75f else 0.85f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Frequently Asked Questions",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = primaryColor
                        )

                        faqs.forEachIndexed { index, (q, a) ->
                            val isExpanded = expandedFaqIndex == index
                            Card(
                                shape = RoundedCornerShape(12.dp),
                                colors = CardDefaults.cardColors(
                                    containerColor = if (isDark) Color(0xFF0F2644) else Color(0xFFF1F5F9)
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        expandedFaqIndex = if (isExpanded) null else index
                                    }
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(q, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                        Icon(
                                            imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                            contentDescription = null,
                                            tint = primaryColor
                                        )
                                    }
                                    AnimatedVisibility(visible = isExpanded) {
                                        Column {
                                            Spacer(modifier = Modifier.height(6.dp))
                                            Text(a, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Real System Diagnostics Runner
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.75f else 0.85f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Hardware & Engine Diagnostics",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = primaryColor
                        )

                        Text(
                            text = "Run live checks on storage read/write access, AES-256-GCM cryptography, Room DB health, and device memory.",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        val report = diagReport
                        if (report != null) {
                            Text(
                                text = report.summaryText,
                                fontSize = 12.sp,
                                color = if (report.allPassed) Color(0xFF10B981) else Color(0xFFF59E0B),
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        Button(
                            onClick = {
                                isRunningDiag = true
                                coroutineScope.launch {
                                    val reportResult = onRunDiagnostics?.invoke()
                                        ?: SettingsRepository(context).runRealDiagnostics(0)
                                    diagReport = reportResult
                                    isRunningDiag = false
                                    onShowMessage(
                                        if (reportResult.allPassed) "Diagnostics passed"
                                        else "Diagnostics completed with warnings"
                                    )
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("run_diagnostics_btn"),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = primaryColor),
                            enabled = !isRunningDiag
                        ) {
                            if (isRunningDiag) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), color = Color.White, strokeWidth = 2.dp)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Running Live Checks...", fontWeight = FontWeight.Bold)
                            } else {
                                Icon(Icons.Default.Build, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Run Diagnostic Check", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            // Contact & Submit Issue via Real Email Intent
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.75f else 0.85f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Contact Support / Report a Bug",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = primaryColor
                        )

                        OutlinedTextField(
                            value = issueText,
                            onValueChange = { issueText = it },
                            label = { Text("Describe your feedback or question...") },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(100.dp),
                            shape = RoundedCornerShape(12.dp)
                        )

                        Button(
                            onClick = {
                                val messageBody = issueText.trim()
                                if (messageBody.isEmpty()) {
                                    onShowMessage("Please enter your message first.")
                                } else {
                                    val emailIntent = Intent(Intent.ACTION_SENDTO).apply {
                                        data = Uri.parse("mailto:support@linkup.io")
                                        putExtra(Intent.EXTRA_SUBJECT, "LinkUp Support (v${BuildConfig.VERSION_NAME})")
                                        putExtra(
                                            Intent.EXTRA_TEXT,
                                            buildString {
                                                appendLine(messageBody)
                                                appendLine()
                                                appendLine("--- Device Info ---")
                                                appendLine("App Version: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
                                                diagReport?.let { appendLine("Diagnostics: ${it.summaryText}") }
                                            }
                                        )
                                    }
                                    try {
                                        context.startActivity(Intent.createChooser(emailIntent, "Send Support Email"))
                                        issueText = ""
                                    } catch (_: ActivityNotFoundException) {
                                        onShowMessage("No email app installed. Write to support@linkup.io")
                                    } catch (_: Exception) {
                                        onShowMessage("No email app installed. Write to support@linkup.io")
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = primaryColor)
                        ) {
                            Icon(Icons.Default.Email, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Send Message to Team", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(40.dp)) }
        }
    }
}

/**
 * 8. ABOUT APP PAGE
 */
@Composable
fun AboutSettingsPage(
    onOpenIntro: () -> Unit = {},
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val isDark = MaterialTheme.colorScheme.background == DarkPrimaryBackground
    val primaryColor = LocalAppPreferences.current.accentColor
    val versionDisplay = "Version ${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})"

    var legalDialogTitle by remember { mutableStateOf<String?>(null) }
    var legalDialogBody by remember { mutableStateOf("") }

    ToolPageLayout(
        title = stringResource(R.string.subpage_about_title),
        icon = Icons.Default.Info,
        iconBg = Color(0xFF0284C7),
        subtitle = "App version, changelog and legal notices",
        onBack = onBack
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("about_settings_page"),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Hero Brand Card
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.75f else 0.85f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .size(64.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .background(primaryColor),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.Storage, contentDescription = null, tint = Color.White, modifier = Modifier.size(36.dp))
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        Text(
                            text = "LinkUp File Manager",
                            fontSize = 20.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )

                        Text(
                            text = versionDisplay,
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Spacer(modifier = Modifier.height(6.dp))

                        GlassmorphicBadge(text = "INSTALLED BUILD", badgeColor = Color(0xFF10B981))

                        Spacer(modifier = Modifier.height(12.dp))

                        OutlinedButton(
                            onClick = {
                                onShowMessage("Installed build: v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
                            },
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Default.SystemUpdate, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Verify App Build", fontSize = 12.sp)
                        }
                    }
                }
            }

            // What's New Changelog
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.75f else 0.85f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Capabilities in v${BuildConfig.VERSION_NAME}",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = primaryColor
                        )

                        ChangelogItem("Full Storage Indexing", "Recursive scanner and WorkManager indexing across shared & external volumes.")
                        ChangelogItem("Encrypted Room Vault", "AES-256-GCM local authenticated storage for confidential documents and notes.")
                        ChangelogItem("PDF, Media & Archive Engines", "Real PDF merging/splitting, image resizing, audio/video metadata & ZIP compression.")
                        ChangelogItem("Persistent Settings & Localization", "Instant dark/light themes, 10-language UI, app lock & granular notification control.")
                    }
                }
            }

            // Walkthrough Card
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.75f else 0.85f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Walkthrough & App Tour",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = primaryColor
                        )

                        OutlinedButton(
                            onClick = onOpenIntro,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Replay Intro Walkthrough Pages", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            // Legal & Terms
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.75f else 0.85f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Legal & Privacy Policy",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = primaryColor
                        )

                        LegalRow("Open Source Licenses", "Apache 2.0, MIT, Jetpack Compose") {
                            legalDialogTitle = "Open Source Licenses"
                            legalDialogBody = """
LinkUp File Manager uses open-source libraries under permissive licenses:

• AndroidX (Core KTX, Activity Compose, Lifecycle, DataStore, WorkManager, Biometric, Room) — Apache License 2.0
• Jetpack Compose & Material 3 — Apache License 2.0
• Kotlin Coroutines — Apache License 2.0
• PDFBox-Android — Apache License 2.0
• Zip4j — Apache License 2.0
• Coil Compose — Apache License 2.0
• Retrofit, OkHttp, Moshi — Apache License 2.0
• Media3 ExoPlayer — Apache License 2.0
                            """.trimIndent()
                        }
                        LegalRow("Privacy Policy", "On-device indexing, zero background telemetry") {
                            legalDialogTitle = "Privacy Policy"
                            legalDialogBody = """
Your privacy is central to LinkUp:

1. Local File Indexing: Directory scans run locally on your device. LinkUp does not upload your personal files to external servers unless you explicitly initiate a share or transfer action.
2. Private Vault Security: Confidential vault entries are encrypted using AES-256-GCM keys protected by Android Keystore.
3. Incognito Mode: When Incognito Browsing is enabled, LinkUp suspends recent file tracking and search query history storage.
4. Permissions: Storage, Biometric, and Notification permissions are requested solely for user-initiated features and can be audited or revoked at any time in Privacy & Security or Android Settings.
                            """.trimIndent()
                        }
                        LegalRow("Terms of Service", "LinkUp standard end-user software terms") {
                            legalDialogTitle = "Terms of Service"
                            legalDialogBody = """
By using LinkUp File Manager (v${BuildConfig.VERSION_NAME}):

• You retain full ownership and responsibility for all files processed, converted, compressed, or shared through the application.
• File deletions (including permanent Trash removal) act directly on accessible device storage.
• Always keep backups of critical data before batch move or deletion operations.
                            """.trimIndent()
                        }
                    }
                }
            }

            // Share & Rate Actions (Real Intents)
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = {
                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(
                                    Intent.EXTRA_TEXT,
                                    "Manage files, PDFs, media, and encrypted vault items on Android with LinkUp File Manager."
                                )
                            }
                            try {
                                context.startActivity(Intent.createChooser(shareIntent, "Share LinkUp"))
                            } catch (_: Exception) {
                                onShowMessage("Unable to open share sheet")
                            }
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = primaryColor)
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Share App", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }

                    OutlinedButton(
                        onClick = {
                            val pkg = context.packageName
                            val marketIntent = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$pkg"))
                            val webIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$pkg"))
                            try {
                                context.startActivity(marketIntent)
                            } catch (_: ActivityNotFoundException) {
                                try {
                                    context.startActivity(webIntent)
                                } catch (_: Exception) {
                                    onShowMessage("Play Store is unavailable on this device")
                                }
                            } catch (_: Exception) {
                                onShowMessage("Unable to open Play Store")
                            }
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Default.Star, contentDescription = null, tint = Color(0xFFF59E0B), modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Rate Us", fontSize = 13.sp)
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(40.dp)) }
        }
    }

    if (legalDialogTitle != null) {
        AlertDialog(
            onDismissRequest = { legalDialogTitle = null },
            title = { Text(legalDialogTitle ?: "", fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    modifier = Modifier
                        .heightIn(max = 320.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    Text(legalDialogBody, fontSize = 12.sp, lineHeight = 18.sp)
                }
            },
            confirmButton = {
                TextButton(onClick = { legalDialogTitle = null }) {
                    Text(stringResource(R.string.action_ok), color = primaryColor, fontWeight = FontWeight.Bold)
                }
            }
        )
    }
}

@Composable
private fun ChangelogItem(title: String, desc: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top
    ) {
        Icon(Icons.Default.Check, contentDescription = null, tint = Color(0xFF10B981), modifier = Modifier.size(16.dp))
        Spacer(modifier = Modifier.width(8.dp))
        Column {
            Text(title, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Text(desc, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun LegalRow(title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        GlassmorphicBadge(text = "VIEW", badgeColor = LocalAppPreferences.current.accentColor)
    }
}

/**
 * ANDROID HOME SCREEN SHORTCUTS SETTINGS PAGE
 */
@Composable
fun HomeShortcutsSettingsPage(
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val primaryColor = LocalAppPreferences.current.accentColor
    val isDark = MaterialTheme.colorScheme.background == DarkPrimaryBackground

    val isPinSupported = remember(context) {
        com.example.shortcuts.LinkUpShortcutManager.isRequestPinShortcutSupported(context)
    }
    var pinnedIds by remember {
        mutableStateOf(com.example.shortcuts.LinkUpShortcutManager.getPinnedShortcutIds(context))
    }

    LaunchedEffect(Unit) {
        com.example.shortcuts.PinnedShortcutEvents.events.collect { event ->
            pinnedIds = pinnedIds + event.shortcutId +
                com.example.shortcuts.LinkUpShortcutManager.getPinnedShortcutIds(context)
            val display = event.label.ifBlank { "Shortcut" }
            onShowMessage("$display added to your Android Home screen.")
        }
    }

    ToolPageLayout(
        title = stringResource(R.string.subpage_home_shortcuts_title),
        icon = Icons.Default.AddToHomeScreen,
        iconBg = primaryColor,
        subtitle = "Pin separate icons to your phone's Android Home screen",
        onBack = onBack
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("home_shortcuts_settings_page"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.78f else 0.92f)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(
                            0.5.dp,
                            primaryColor.copy(alpha = 0.25f),
                            RoundedCornerShape(16.dp)
                        )
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = if (isPinSupported) {
                                "System Confirmation Required"
                            } else {
                                "Launcher Pinning Unavailable"
                            },
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (isPinSupported) {
                                "Tap Add next to any category below and confirm Android's 'Add to Home screen' prompt. You can also drag all 7 shortcuts directly from your phone's Home screen Widgets drawer under LinkUp."
                            } else {
                                "Your current Android launcher does not support programmatic shortcut pinning. Open your phone's Home screen Widgets drawer under LinkUp (or long-press the LinkUp icon) to drag shortcuts onto your Home screen."
                            },
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            lineHeight = 17.sp
                        )
                    }
                }
            }

            items(
                items = com.example.shortcuts.LinkUpShortcutManager.shortcuts,
                key = { it.id }
            ) { spec ->
                val isPinned = spec.id in pinnedIds
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.78f else 0.92f)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("shortcut_install_card_${spec.id}")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Image(
                            painter = painterResource(id = spec.iconResId),
                            contentDescription = spec.shortLabel,
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = spec.shortLabel,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                if (isPinned) {
                                    GlassmorphicBadge(
                                        text = "PINNED",
                                        badgeColor = Color(0xFF10B981)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = spec.description,
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        if (isPinned) {
                            OutlinedButton(
                                onClick = {
                                    when (val result = com.example.shortcuts.LinkUpShortcutManager.requestPinShortcut(context, spec)) {
                                        is com.example.shortcuts.ShortcutPinRequestResult.ConfirmationPrompted -> {
                                            onShowMessage("Confirm Android's prompt to add ${spec.shortLabel} to your Home screen.")
                                        }
                                        is com.example.shortcuts.ShortcutPinRequestResult.UnsupportedLauncher -> {
                                            onShowMessage("Launcher pinning is not supported on this Home screen.")
                                        }
                                        is com.example.shortcuts.ShortcutPinRequestResult.Failed -> {
                                            onShowMessage(result.reason)
                                        }
                                    }
                                },
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("shortcut_add_button_${spec.id}")
                            ) {
                                Text("Add Again", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        } else {
                            Button(
                                onClick = {
                                    when (val result = com.example.shortcuts.LinkUpShortcutManager.requestPinShortcut(context, spec)) {
                                        is com.example.shortcuts.ShortcutPinRequestResult.ConfirmationPrompted -> {
                                            onShowMessage("Confirm Android's prompt to add ${spec.shortLabel} to your Home screen.")
                                        }
                                        is com.example.shortcuts.ShortcutPinRequestResult.UnsupportedLauncher -> {
                                            onShowMessage("Your launcher does not support pinning shortcuts automatically. Long-press the LinkUp icon or check your launcher shortcuts tray.")
                                        }
                                        is com.example.shortcuts.ShortcutPinRequestResult.Failed -> {
                                            onShowMessage(result.reason)
                                        }
                                    }
                                },
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = primaryColor),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("shortcut_add_button_${spec.id}")
                            ) {
                                Text("Add", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(36.dp)) }
        }
    }
}

