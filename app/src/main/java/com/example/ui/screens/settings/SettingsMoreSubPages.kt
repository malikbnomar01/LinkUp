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
import androidx.compose.foundation.layout.defaultMinSize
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
    val isDark = com.example.ui.theme.LocalIsDarkTheme.current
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
    val openLocationPresets = listOf(
        "" to stringResource(R.string.data_loc_root),
        File(storageRootPath, Environment.DIRECTORY_DOWNLOADS).absolutePath to stringResource(R.string.home_shortcut_downloads),
        File(storageRootPath, Environment.DIRECTORY_DOCUMENTS).absolutePath to stringResource(R.string.home_shortcut_documents),
        File(storageRootPath, Environment.DIRECTORY_PICTURES).absolutePath to stringResource(R.string.data_loc_pictures)
    )
    val homeTabs = listOf(
        0 to stringResource(R.string.nav_explore),
        1 to stringResource(R.string.nav_files),
        2 to stringResource(R.string.nav_home),
        3 to stringResource(R.string.nav_tools)
    )

    ToolPageLayout(
        title = stringResource(R.string.subpage_data_storage_title),
        icon = Icons.Default.Storage,
        iconBg = Color(0xFF0284C7),
        subtitle = stringResource(R.string.data_storage_subtitle),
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
                                text = stringResource(R.string.explore_internal_storage),
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            GlassmorphicBadge(
                                text = if (totalBytes > 0L) {
                                    "${StorageDevice.formatBytes(usedBytes)} / ${StorageDevice.formatBytes(totalBytes)}"
                                } else {
                                    stringResource(R.string.data_scanning_badge)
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
                            text = stringResource(
                                R.string.data_avail_files_folders,
                                StorageDevice.formatBytes(freeBytes),
                                dashboardStats.totalFilesCount,
                                dashboardStats.totalFoldersCount
                            ),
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
                                Text(stringResource(R.string.data_storage_donut), fontSize = 12.sp, fontWeight = FontWeight.Bold)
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
                                Text(stringResource(R.string.data_junk_cleaner), fontSize = 12.sp)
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
                            text = stringResource(R.string.data_temp_cache_header),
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
                                Text(stringResource(R.string.data_app_cache_title), fontSize = 13.sp)
                                Text(stringResource(R.string.data_app_cache_desc), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                                            context.getString(R.string.data_cache_cleared_msg, StorageDevice.formatBytes(freed))
                                        } else {
                                            context.getString(R.string.data_cache_clean_msg)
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
                                Text(stringResource(R.string.data_cleaning_cache), fontWeight = FontWeight.Bold)
                            } else {
                                Icon(Icons.Default.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    if (cacheSizeBytes > 0L) stringResource(R.string.data_clear_cache_now) else stringResource(R.string.data_clear_cache),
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
                            text = stringResource(R.string.data_scanning_indexing),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = primaryColor
                        )

                        SettingSwitchRow(
                            title = stringResource(R.string.data_auto_scan_title),
                            subtitle = stringResource(R.string.data_auto_scan_desc),
                            checked = appSettings.autoScanOnStartup,
                            accentColor = primaryColor,
                            onCheckedChange = onToggleAutoScanStartup
                        )

                        SettingSwitchRow(
                            title = stringResource(R.string.data_bg_scan_title),
                            subtitle = stringResource(R.string.data_bg_scan_desc),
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
                                text = "${scanState.statusMessage} (${scanState.discoveredFilesCount})",
                                fontSize = 11.sp,
                                color = primaryColor
                            )
                        }

                        OutlinedButton(
                            onClick = {
                                onManualRescan()
                                onShowMessage(context.getString(R.string.data_rescan_started))
                            },
                            enabled = !scanState.isScanning,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_manual_rescan_btn"),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                if (scanState.isScanning) stringResource(R.string.data_scanning_storage) else stringResource(R.string.data_rescan_all_now),
                                fontWeight = FontWeight.Bold
                            )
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
                            text = stringResource(R.string.data_file_mgr_prefs),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = primaryColor
                        )

                        Text(stringResource(R.string.data_default_open_loc), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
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
                                        onShowMessage(context.getString(R.string.data_default_folder_msg, label))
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

                        Text(stringResource(R.string.data_default_view_layout), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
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
                                        text = if (mode == ViewMode.LIST) stringResource(R.string.data_view_list) else stringResource(R.string.data_view_grid),
                                        fontSize = 11.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                                    )
                                }
                            }
                        }

                        Text(stringResource(R.string.data_default_sorting), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            FileSortBy.entries.forEach { sort ->
                                val selected = appSettings.sortBy == sort
                                val sortLabelRes = when (sort) {
                                    FileSortBy.NAME -> R.string.files_sort_name
                                    FileSortBy.DATE -> R.string.files_sort_date
                                    FileSortBy.SIZE -> R.string.files_sort_size
                                    FileSortBy.TYPE -> R.string.files_sort_type
                                }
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
                                        text = stringResource(sortLabelRes),
                                        fontSize = 10.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                        maxLines = 1
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(true to stringResource(R.string.data_sort_asc), false to stringResource(R.string.data_sort_desc)).forEach { (asc, label) ->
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
                            title = stringResource(R.string.data_folder_first_title),
                            subtitle = stringResource(R.string.data_folder_first_desc),
                            checked = appSettings.folderFirstSorting,
                            accentColor = primaryColor,
                            onCheckedChange = onToggleFolderFirst
                        )
                        SettingSwitchRow(
                            title = stringResource(R.string.data_show_hidden_title),
                            subtitle = stringResource(R.string.data_show_hidden_desc),
                            checked = appSettings.showHiddenFiles,
                            accentColor = primaryColor,
                            onCheckedChange = onToggleShowHidden
                        )
                        SettingSwitchRow(
                            title = stringResource(R.string.data_show_ext_title),
                            subtitle = stringResource(R.string.data_show_ext_desc),
                            checked = appSettings.showFileExtensions,
                            accentColor = primaryColor,
                            onCheckedChange = onToggleShowExtensions
                        )
                        SettingSwitchRow(
                            title = stringResource(R.string.data_display_sizes_title),
                            subtitle = stringResource(R.string.data_display_sizes_desc),
                            checked = appSettings.displayFileSizes,
                            accentColor = primaryColor,
                            onCheckedChange = onToggleDisplaySizes
                        )
                        SettingSwitchRow(
                            title = stringResource(R.string.data_confirm_delete_title),
                            subtitle = stringResource(R.string.data_confirm_delete_desc),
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
                            text = stringResource(R.string.data_download_net_prefs),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = primaryColor
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = downloadPathDraft,
                                onValueChange = { downloadPathDraft = it },
                                label = { Text(stringResource(R.string.data_default_download_path)) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("download_path_input"),
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp)
                            )
                            Button(
                                onClick = {
                                    val cleaned = downloadPathDraft.trim()
                                    if (cleaned.isBlank()) {
                                        onDefaultDownloadPathChange("")
                                        onShowMessage("Restored default LinkUp Downloads folder")
                                    } else {
                                        val dir = File(cleaned)
                                        val ok = dir.exists() && dir.isDirectory || dir.mkdirs()
                                        if (ok) {
                                            onDefaultDownloadPathChange(dir.absolutePath)
                                            onShowMessage("Download folder updated")
                                        } else {
                                            onShowMessage("Cannot access or create that folder path")
                                        }
                                    }
                                },
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = primaryColor),
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("save_download_path_btn")
                            ) {
                                Text(stringResource(R.string.action_save), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }

                        SettingSwitchRow(
                            title = stringResource(R.string.data_wifi_only_title),
                            subtitle = stringResource(R.string.data_wifi_only_desc),
                            checked = appSettings.wifiOnlyTransfers,
                            accentColor = primaryColor,
                            onCheckedChange = onToggleWifiOnlyTransfers
                        )

                        SettingSwitchRow(
                            title = stringResource(R.string.data_precompress_title),
                            subtitle = stringResource(R.string.data_precompress_desc),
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
                            text = stringResource(R.string.data_app_behavior),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = primaryColor
                        )

                        Text(stringResource(R.string.data_default_home_tab), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            homeTabs.forEach { (tabIdx, label) ->
                                val selected = appSettings.defaultHomeTab == tabIdx
                                OutlinedButton(
                                    onClick = {
                                        onDefaultHomeTabChange(tabIdx)
                                        onShowMessage(context.getString(R.string.data_startup_tab_msg, label))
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
                            title = stringResource(R.string.data_track_recent_title),
                            subtitle = stringResource(R.string.data_track_recent_desc),
                            checked = appSettings.trackRecentFiles,
                            accentColor = primaryColor,
                            onCheckedChange = onToggleTrackRecentFiles
                        )
                        SettingSwitchRow(
                            title = stringResource(R.string.data_open_text_title),
                            subtitle = stringResource(R.string.data_open_text_desc),
                            checked = appSettings.openTextFilesInApp,
                            accentColor = primaryColor,
                            onCheckedChange = onToggleOpenTextInApp
                        )
                        SettingSwitchRow(
                            title = stringResource(R.string.data_haptic_title),
                            subtitle = stringResource(R.string.data_haptic_desc),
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
                                Text(stringResource(R.string.data_clear_search_history), fontSize = 11.sp)
                            }
                            OutlinedButton(
                                onClick = onResetOnboarding,
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text(stringResource(R.string.data_reset_intro), fontSize = 11.sp)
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
                            Text(stringResource(R.string.data_reset_all_btn), fontWeight = FontWeight.Bold, color = Color.White)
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
            title = { Text(stringResource(R.string.data_reset_all_title), fontWeight = FontWeight.Bold) },
            text = { Text(stringResource(R.string.data_reset_all_msg)) },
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
    val isDark = com.example.ui.theme.LocalIsDarkTheme.current
    val primaryColor = LocalAppPreferences.current.accentColor

    val langSettingsSubtitle = stringResource(R.string.lang_settings_subtitle)
    val langSetTemplate = stringResource(R.string.lang_set_message)
    val currentBadgeLabel = stringResource(R.string.lang_current_badge)

    ToolPageLayout(
        title = stringResource(R.string.subpage_language_title),
        icon = Icons.Default.Language,
        iconBg = Color(0xFF0D9488),
        subtitle = langSettingsSubtitle,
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

                        AppSettings.SUPPORTED_LANGUAGES.forEach { (tag, nativeName, englishName) ->
                            val isSelected = com.example.util.LocaleHelper.normalizeLanguageTag(appSettings.languageTag)
                                .equals(tag, ignoreCase = true)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onLanguageChange(tag)
                                        onShowMessage(String.format(langSetTemplate, nativeName))
                                    }
                                    .padding(vertical = 6.dp)
                                    .testTag("lang_option_$tag"),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = isSelected,
                                    onClick = {
                                        onLanguageChange(tag)
                                        onShowMessage(String.format(langSetTemplate, nativeName))
                                    },
                                    colors = RadioButtonDefaults.colors(selectedColor = primaryColor)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(nativeName, fontSize = 14.sp, fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal)
                                    if (!nativeName.equals(englishName, ignoreCase = true)) {
                                        Text(englishName, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                                if (isSelected) {
                                    GlassmorphicBadge(text = currentBadgeLabel, badgeColor = primaryColor)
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
                                Text(stringResource(R.string.lang_24_hour_desc), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
    val isDark = com.example.ui.theme.LocalIsDarkTheme.current
    val primaryColor = LocalAppPreferences.current.accentColor

    var issueText by remember { mutableStateOf("") }
    var expandedFaqIndex by remember { mutableStateOf<Int?>(0) }
    var isRunningDiag by remember { mutableStateOf(false) }
    var diagReport by remember { mutableStateOf<DiagnosticReport?>(null) }
    val coroutineScope = rememberCoroutineScope()

    val faqs = listOf(
        stringResource(R.string.help_faq_1_q) to stringResource(R.string.help_faq_1_a),
        stringResource(R.string.help_faq_2_q) to stringResource(R.string.help_faq_2_a),
        stringResource(R.string.help_faq_3_q) to stringResource(R.string.help_faq_3_a),
        stringResource(R.string.help_faq_4_q) to stringResource(R.string.help_faq_4_a),
        stringResource(R.string.help_faq_5_q) to stringResource(R.string.help_faq_5_a)
    )

    ToolPageLayout(
        title = stringResource(R.string.subpage_help_title),
        icon = Icons.Default.HelpOutline,
        iconBg = Color(0xFF10B981),
        subtitle = stringResource(R.string.help_subtitle),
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
                            text = stringResource(R.string.help_faq_header),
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
                            text = stringResource(R.string.help_diag_header),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = primaryColor
                        )

                        Text(
                            text = stringResource(R.string.help_diag_desc),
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
                                        if (reportResult.allPassed) context.getString(R.string.help_diag_passed)
                                        else context.getString(R.string.help_diag_warnings)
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
                                Text(stringResource(R.string.help_diag_running), fontWeight = FontWeight.Bold)
                            } else {
                                Icon(Icons.Default.Build, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(stringResource(R.string.help_diag_run_btn), fontWeight = FontWeight.Bold)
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
                            text = stringResource(R.string.help_contact_header),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = primaryColor
                        )

                        OutlinedTextField(
                            value = issueText,
                            onValueChange = { issueText = it },
                            label = { Text(stringResource(R.string.help_feedback_hint)) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(100.dp),
                            shape = RoundedCornerShape(12.dp)
                        )

                        Button(
                            onClick = {
                                val messageBody = issueText.trim()
                                if (messageBody.isEmpty()) {
                                    onShowMessage(context.getString(R.string.help_enter_message_first))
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
                                        context.startActivity(Intent.createChooser(emailIntent, context.getString(R.string.help_send_email_chooser)))
                                        issueText = ""
                                    } catch (_: ActivityNotFoundException) {
                                        onShowMessage(context.getString(R.string.help_no_email_app))
                                    } catch (_: Exception) {
                                        onShowMessage(context.getString(R.string.help_no_email_app))
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = primaryColor)
                        ) {
                            Icon(Icons.Default.Email, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.help_send_to_team), fontWeight = FontWeight.Bold)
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
    onOpenWhatsNew: () -> Unit = {},
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val isDark = com.example.ui.theme.LocalIsDarkTheme.current
    val primaryColor = LocalAppPreferences.current.accentColor
    val versionDisplay = stringResource(R.string.about_version_display, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE)

    var legalDialogTitle by remember { mutableStateOf<String?>(null) }
    var legalDialogBody by remember { mutableStateOf("") }

    ToolPageLayout(
        title = stringResource(R.string.subpage_about_title),
        icon = Icons.Default.Info,
        iconBg = Color(0xFF0284C7),
        subtitle = stringResource(R.string.about_subtitle),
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
                            text = stringResource(R.string.about_app_title),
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

                        GlassmorphicBadge(text = stringResource(R.string.about_installed_badge), badgeColor = Color(0xFF10B981))

                        Spacer(modifier = Modifier.height(12.dp))

                        OutlinedButton(
                            onClick = {
                                onShowMessage(
                                    context.getString(
                                        R.string.about_installed_build_msg,
                                        BuildConfig.VERSION_NAME,
                                        BuildConfig.VERSION_CODE
                                    )
                                )
                            },
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Default.SystemUpdate, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.about_verify_build), fontSize = 12.sp)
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
                            text = stringResource(R.string.about_capabilities_header, BuildConfig.VERSION_NAME),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = primaryColor
                        )

                        ChangelogItem(stringResource(R.string.about_cap_1_title), stringResource(R.string.about_cap_1_desc))
                        ChangelogItem(stringResource(R.string.about_cap_2_title), stringResource(R.string.about_cap_2_desc))
                        ChangelogItem(stringResource(R.string.about_cap_3_title), stringResource(R.string.about_cap_3_desc))
                        ChangelogItem(stringResource(R.string.about_cap_4_title), stringResource(R.string.about_cap_4_desc))

                        Spacer(modifier = Modifier.height(6.dp))

                        OutlinedButton(
                            onClick = onOpenWhatsNew,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("about_open_whats_new_btn"),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Default.SystemUpdate, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.about_open_whats_new),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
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
                            text = stringResource(R.string.about_walkthrough_header),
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
                            Text(stringResource(R.string.about_replay_intro), fontSize = 12.sp, fontWeight = FontWeight.Bold)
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
                            text = stringResource(R.string.about_legal_header),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = primaryColor
                        )

                        LegalRow(stringResource(R.string.about_oss_title), stringResource(R.string.about_oss_sub)) {
                            legalDialogTitle = context.getString(R.string.about_oss_title)
                            legalDialogBody = context.getString(R.string.about_oss_body)
                        }
                        LegalRow(stringResource(R.string.about_privacy_title), stringResource(R.string.about_privacy_sub)) {
                            legalDialogTitle = context.getString(R.string.about_privacy_title)
                            legalDialogBody = context.getString(R.string.about_privacy_body)
                        }
                        LegalRow(stringResource(R.string.about_terms_title), stringResource(R.string.about_terms_sub)) {
                            legalDialogTitle = context.getString(R.string.about_terms_title)
                            legalDialogBody = context.getString(R.string.about_terms_body, BuildConfig.VERSION_NAME)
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
                                    context.getString(R.string.about_share_text)
                                )
                            }
                            try {
                                context.startActivity(Intent.createChooser(shareIntent, context.getString(R.string.about_share_chooser)))
                            } catch (_: Exception) {
                                onShowMessage(context.getString(R.string.about_share_error))
                            }
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = primaryColor)
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.about_share_app), fontSize = 13.sp, fontWeight = FontWeight.Bold)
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
                                    onShowMessage(context.getString(R.string.about_play_unavailable))
                                }
                            } catch (_: Exception) {
                                onShowMessage(context.getString(R.string.about_play_error))
                            }
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Default.Star, contentDescription = null, tint = Color(0xFFF59E0B), modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.about_rate_us), fontSize = 13.sp)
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
        GlassmorphicBadge(text = stringResource(R.string.about_view_badge), badgeColor = LocalAppPreferences.current.accentColor)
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
    val isDark = com.example.ui.theme.LocalIsDarkTheme.current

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
            val display = event.label.ifBlank { context.getString(R.string.home_shortcuts_fallback_label) }
            onShowMessage(context.getString(R.string.home_shortcuts_added_msg, display))
        }
    }

    ToolPageLayout(
        title = stringResource(R.string.subpage_home_shortcuts_title),
        icon = Icons.Default.AddToHomeScreen,
        iconBg = primaryColor,
        subtitle = stringResource(R.string.home_shortcuts_subtitle),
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
                                stringResource(R.string.home_shortcuts_confirm_title)
                            } else {
                                stringResource(R.string.home_shortcuts_unavailable_title)
                            },
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (isPinSupported) {
                                stringResource(R.string.home_shortcuts_confirm_desc)
                            } else {
                                stringResource(R.string.home_shortcuts_unavailable_desc)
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
                val isVipActive = remember { com.example.data.local.VaultManager(context).isVipActive() }
                val isLockedVipShortcut = spec.isVipOnly && !isVipActive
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
                        val localizedShortLabel = if (spec.shortLabelRes != 0) stringResource(spec.shortLabelRes) else spec.shortLabel
                        val localizedDescription = if (spec.descriptionRes != 0) stringResource(spec.descriptionRes) else spec.description
                        Image(
                            painter = painterResource(id = spec.iconResId),
                            contentDescription = localizedShortLabel,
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
                                    text = localizedShortLabel,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                if (spec.isVipOnly) {
                                    GlassmorphicBadge(
                                        text = "VIP",
                                        badgeColor = Color(0xFFF59E0B)
                                    )
                                }
                                if (isPinned) {
                                    GlassmorphicBadge(
                                        text = stringResource(R.string.home_shortcuts_pinned_badge),
                                        badgeColor = Color(0xFF10B981)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = localizedDescription,
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        if (isPinned) {
                            OutlinedButton(
                                onClick = {
                                    if (isLockedVipShortcut) {
                                        onShowMessage("This exclusive home-screen shortcut requires a LinkUp VIP Membership.")
                                        return@OutlinedButton
                                    }
                                    when (val result = com.example.shortcuts.LinkUpShortcutManager.requestPinShortcut(context, spec)) {
                                        is com.example.shortcuts.ShortcutPinRequestResult.ConfirmationPrompted -> {
                                            onShowMessage(context.getString(R.string.home_shortcuts_prompt_msg, localizedShortLabel))
                                        }
                                        is com.example.shortcuts.ShortcutPinRequestResult.UnsupportedLauncher -> {
                                            onShowMessage(context.getString(R.string.home_shortcuts_unsupported_short))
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
                                Text(
                                    if (isLockedVipShortcut) "VIP" else stringResource(R.string.home_shortcuts_add_again),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        } else {
                            Button(
                                onClick = {
                                    if (isLockedVipShortcut) {
                                        onShowMessage("This exclusive home-screen shortcut requires a LinkUp VIP Membership.")
                                        return@Button
                                    }
                                    when (val result = com.example.shortcuts.LinkUpShortcutManager.requestPinShortcut(context, spec)) {
                                        is com.example.shortcuts.ShortcutPinRequestResult.ConfirmationPrompted -> {
                                            onShowMessage(context.getString(R.string.home_shortcuts_prompt_msg, localizedShortLabel))
                                        }
                                        is com.example.shortcuts.ShortcutPinRequestResult.UnsupportedLauncher -> {
                                            onShowMessage(context.getString(R.string.home_shortcuts_unsupported_msg))
                                        }
                                        is com.example.shortcuts.ShortcutPinRequestResult.Failed -> {
                                            onShowMessage(result.reason)
                                        }
                                    }
                                },
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (isLockedVipShortcut) Color(0xFFF59E0B) else primaryColor
                                ),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("shortcut_add_button_${spec.id}")
                            ) {
                                Text(
                                    if (isLockedVipShortcut) "VIP" else stringResource(R.string.action_add),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isLockedVipShortcut) Color(0xFF0A1428) else Color.White
                                )
                            }
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(36.dp)) }
        }
    }
}

