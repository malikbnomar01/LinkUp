package com.example.ui.screens.apps

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.data.local.InstalledAppsRepository
import com.example.data.model.InstalledAppFilter
import com.example.data.model.InstalledAppInfo
import com.example.data.model.InstalledAppPermissionInfo
import com.example.data.model.InstalledAppSort
import com.example.data.model.InstalledAppsCatalogUtils
import com.example.data.model.StorageDevice
import com.example.ui.components.BrowseIconGridTile
import com.example.ui.components.BrowseViewMode
import com.example.ui.components.BrowseViewModePage
import com.example.ui.components.LocalUnifiedShareHandler
import com.example.ui.components.ViewModeSwitchButton
import com.example.ui.components.rememberBrowseViewMode
import com.example.ui.components.responsiveIconGridColumns
import com.example.ui.screens.toolpages.ToolPageLayout
import com.example.ui.theme.DarkPrimaryBackground
import com.example.util.AppFormatting
import com.example.util.LocalAppPreferences

private val AppsEmerald = Color(0xFF10B981)
private val AppsSystemSlate = Color(0xFF64748B)
private val AppsUpdatedBlue = Color(0xFF0284C7)

@Composable
fun ApplicationsManagerScreen(
    repository: InstalledAppsRepository,
    apps: List<InstalledAppInfo>,
    isLoading: Boolean,
    onRefreshApps: (forceReload: Boolean) -> Unit,
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit,
    externalSearchQuery: String = "",
    onClearExternalSearch: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val isDark = com.example.ui.theme.LocalIsDarkTheme.current
    val accentColor = LocalAppPreferences.current.accentColor

    var selectedFilter by rememberSaveable { mutableStateOf(InstalledAppFilter.ALL) }
    var selectedSort by rememberSaveable { mutableStateOf(InstalledAppSort.NAME_ASC) }
    var showSortMenu by remember { mutableStateOf(false) }
    var selectedPackageName by rememberSaveable { mutableStateOf<String?>(null) }
    val (viewMode, setViewMode) = rememberBrowseViewMode(BrowseViewModePage.APPLICATIONS)

    LaunchedEffect(Unit) {
        onRefreshApps(false)
    }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                onRefreshApps(true)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        val receiver = runCatching {
            repository.registerPackageReceiver(context) {
                onRefreshApps(true)
            }
        }.getOrNull()
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            if (receiver != null) {
                runCatching { context.unregisterReceiver(receiver) }
            }
        }
    }

    val filteredApps = remember(apps, selectedFilter, selectedSort, externalSearchQuery) {
        InstalledAppsCatalogUtils.filterAndSort(
            apps = apps,
            filter = selectedFilter,
            sort = selectedSort,
            query = externalSearchQuery
        )
    }

    val userAppsCount = remember(apps) { apps.count { it.isUserApp } }
    val systemAppsCount = remember(apps) { apps.count { it.isSystemApp } }
    val selectedApp = remember(apps, selectedPackageName) {
        selectedPackageName?.let { pkg -> apps.firstOrNull { it.packageName == pkg } }
    }

    if (selectedApp != null) {
        BackHandler {
            selectedPackageName = null
        }
        InstalledAppDetailsScreen(
            app = selectedApp,
            repository = repository,
            onBack = { selectedPackageName = null },
            onShowMessage = onShowMessage,
            modifier = modifier
        )
        return
    }

    BackHandler {
        onBack()
    }

    ToolPageLayout(
        title = stringResource(R.string.tool_applications),
        icon = Icons.Default.Apps,
        iconBg = AppsEmerald,
        subtitle = stringResource(R.string.apps_subtitle_fmt, filteredApps.size, apps.size),
        onBack = onBack,
        pageTagKey = "applications_manager",
        modifier = modifier.testTag("applications_manager_screen"),
        actions = {
            ViewModeSwitchButton(
                currentMode = viewMode,
                onSelectMode = setViewMode,
                tint = MaterialTheme.colorScheme.onSurface,
                testTag = "apps_view_mode_button"
            )
            IconButton(
                onClick = { onRefreshApps(true) },
                modifier = Modifier
                    .size(48.dp)
                    .testTag("apps_refresh_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = stringResource(R.string.apps_refresh_desc),
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Filter Pills
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(horizontal = 2.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("apps_filter_row")
            ) {
                items(InstalledAppFilter.entries, key = { it.name }) { filter ->
                    val isSelected = selectedFilter == filter
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = if (isSelected) {
                            accentColor
                        } else if (isDark) {
                            Color(0xFF0F1E36).copy(alpha = 0.85f)
                        } else {
                            Color.White.copy(alpha = 0.82f)
                        },
                        modifier = Modifier
                            .heightIn(min = 36.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .border(
                                width = 1.dp,
                                color = if (isSelected) accentColor
                                else if (com.example.ui.theme.LocalIsGoldenTheme.current) com.example.ui.theme.GoldenDivider else if (isDark) Color(0xFF1E3A8A).copy(alpha = 0.55f)
                                else Color(0xFFE2E8F0),
                                shape = RoundedCornerShape(20.dp)
                            )
                            .clickable {
                                selectedFilter = filter
                                when (filter) {
                                    InstalledAppFilter.RECENTLY_INSTALLED -> {
                                        selectedSort = InstalledAppSort.RECENTLY_INSTALLED
                                    }
                                    InstalledAppFilter.RECENTLY_UPDATED -> {
                                        selectedSort = InstalledAppSort.RECENTLY_UPDATED
                                    }
                                    else -> Unit
                                }
                            }
                            .testTag("apps_filter_${filter.name.lowercase()}")
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                        ) {
                            Text(
                                text = stringResource(filter.labelRes),
                                fontSize = 12.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                color = if (isSelected) Color.White else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            // Summary & Sort Bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(
                        R.string.apps_summary_user_system_fmt,
                        userAppsCount,
                        systemAppsCount
                    ),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Box {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (com.example.ui.theme.LocalIsGoldenTheme.current) com.example.ui.theme.GoldenSurface else if (isDark) Color(0xFF0F1E36).copy(alpha = 0.9f) else Color.White.copy(alpha = 0.85f),
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .border(
                                1.dp,
                                if (com.example.ui.theme.LocalIsGoldenTheme.current) com.example.ui.theme.GoldenDivider else if (isDark) Color(0xFF1E3A8A).copy(alpha = 0.55f) else Color(0xFFE2E8F0),
                                RoundedCornerShape(10.dp)
                            )
                            .clickable { showSortMenu = true }
                            .testTag("apps_sort_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Sort,
                                contentDescription = stringResource(R.string.apps_sort_label, stringResource(selectedSort.labelRes)),
                                tint = accentColor,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = stringResource(selectedSort.labelRes),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1
                            )
                        }
                    }

                    DropdownMenu(
                        expanded = showSortMenu,
                        onDismissRequest = { showSortMenu = false }
                    ) {
                        InstalledAppSort.entries.forEach { sortOption ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = stringResource(sortOption.labelRes),
                                        fontWeight = if (sortOption == selectedSort) FontWeight.Bold else FontWeight.Normal,
                                        color = if (sortOption == selectedSort) accentColor else MaterialTheme.colorScheme.onSurface
                                    )
                                },
                                onClick = {
                                    selectedSort = sortOption
                                    showSortMenu = false
                                },
                                modifier = Modifier.testTag("apps_sort_option_${sortOption.name.lowercase()}")
                            )
                        }
                    }
                }
            }

            // Main Content List / Loading / Empty
            when {
                isLoading && apps.isEmpty() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("apps_loading_indicator"),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CircularProgressIndicator(color = accentColor)
                            Text(
                                text = stringResource(R.string.apps_loading_message),
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                filteredApps.isEmpty() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("apps_empty_state"),
                        contentAlignment = Alignment.Center
                    ) {
                        Card(
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = if (com.example.ui.theme.LocalIsGoldenTheme.current) com.example.ui.theme.GoldenSurface else if (isDark) Color(0xFF0F1E36).copy(alpha = 0.85f) else Color.White.copy(alpha = 0.88f)
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Apps,
                                    contentDescription = null,
                                    tint = accentColor,
                                    modifier = Modifier.size(38.dp)
                                )
                                Text(
                                    text = stringResource(R.string.apps_empty_title),
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = stringResource(R.string.apps_empty_desc),
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (selectedFilter != InstalledAppFilter.ALL || externalSearchQuery.isNotBlank()) {
                                    Button(
                                        onClick = {
                                            selectedFilter = InstalledAppFilter.ALL
                                            onClearExternalSearch()
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = accentColor),
                                        modifier = Modifier.testTag("apps_reset_filters_button")
                                    ) {
                                        Text(stringResource(R.string.apps_reset_filters))
                                    }
                                }
                            }
                        }
                    }
                }

                viewMode == BrowseViewMode.ICON -> {
                    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                        val columns = responsiveIconGridColumns(maxWidth.value)
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(columns),
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("applications_grid"),
                            contentPadding = PaddingValues(bottom = 84.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            gridItems(filteredApps, key = { it.packageName }) { app ->
                                val sizeText = if (app.sizeBytes > 0L) {
                                    StorageDevice.formatBytes(app.sizeBytes)
                                } else {
                                    stringResource(R.string.apps_size_unavailable)
                                }
                                BrowseIconGridTile(
                                    title = app.appName,
                                    subtitle = sizeText,
                                    icon = Icons.Default.Android,
                                    iconTint = if (app.isSystemApp) AppsSystemSlate else AppsEmerald,
                                    accentColor = accentColor,
                                    testTag = "app_item_${app.packageName}",
                                    onClick = { selectedPackageName = app.packageName },
                                    thumbnailSlot = {
                                        AppIconThumbnail(
                                            packageName = app.packageName,
                                            appName = app.appName,
                                            repository = repository,
                                            size = 48.dp
                                        )
                                    }
                                )
                            }
                        }
                    }
                }

                else -> {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("applications_list"),
                        contentPadding = PaddingValues(bottom = 84.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(filteredApps, key = { it.packageName }) { app ->
                            InstalledAppListRow(
                                app = app,
                                repository = repository,
                                isDark = isDark,
                                onClick = { selectedPackageName = app.packageName }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InstalledAppListRow(
    app: InstalledAppInfo,
    repository: InstalledAppsRepository,
    isDark: Boolean,
    onClick: () -> Unit
) {
    val sizeText = if (app.sizeBytes > 0L) {
        StorageDevice.formatBytes(app.sizeBytes)
    } else {
        stringResource(R.string.apps_size_unavailable)
    }

    val badgeLabel = when {
        app.isUpdatedSystemApp -> stringResource(R.string.apps_badge_updated_system)
        app.isSystemApp -> stringResource(R.string.apps_badge_system)
        else -> stringResource(R.string.apps_badge_user)
    }
    val badgeColor = when {
        app.isUpdatedSystemApp -> AppsUpdatedBlue
        app.isSystemApp -> AppsSystemSlate
        else -> AppsEmerald
    }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (com.example.ui.theme.LocalIsGoldenTheme.current) com.example.ui.theme.GoldenSurface else if (isDark) Color(0xFF0F1E36).copy(alpha = 0.85f) else Color.White.copy(alpha = 0.90f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                1.dp,
                if (com.example.ui.theme.LocalIsGoldenTheme.current) com.example.ui.theme.GoldenDivider else if (isDark) Color(0xFF1E3A8A).copy(alpha = 0.45f) else Color(0xFFE2E8F0),
                RoundedCornerShape(16.dp)
            )
            .clickable(onClick = onClick)
            .testTag("app_item_${app.packageName}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AppIconThumbnail(
                packageName = app.packageName,
                appName = app.appName,
                repository = repository,
                size = 44.dp
            )

            Spacer(modifier = Modifier.width(12.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = app.appName,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = app.packageName,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = badgeColor.copy(alpha = 0.16f)
                    ) {
                        Text(
                            text = badgeLabel,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = badgeColor,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    Text(
                        text = sizeText,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
            }

            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = app.appName,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
fun InstalledAppDetailsScreen(
    app: InstalledAppInfo,
    repository: InstalledAppsRepository,
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val prefs = LocalAppPreferences.current
    val isDark = com.example.ui.theme.LocalIsDarkTheme.current
    val accentColor = prefs.accentColor

    var permissions by remember(app.packageName) { mutableStateOf<List<InstalledAppPermissionInfo>?>(null) }
    var showPermissionsDialog by remember(app.packageName) { mutableStateOf(false) }

    LaunchedEffect(app.packageName) {
        permissions = repository.loadPermissions(app.packageName)
    }

    val formattedSize = if (app.sizeBytes > 0L) {
        StorageDevice.formatBytes(app.sizeBytes)
    } else {
        stringResource(R.string.apps_size_unavailable)
    }
    val formattedApkSize = if (app.apkSizeBytes > 0L) {
        StorageDevice.formatBytes(app.apkSizeBytes)
    } else {
        stringResource(R.string.apps_size_unavailable)
    }
    val installedDate = remember(app.firstInstallTimeMs, prefs.dateFormatPattern, prefs.is24HourTime, prefs.languageTag) {
        if (app.firstInstallTimeMs > 0L) {
            AppFormatting.formatDateTime(app.firstInstallTimeMs, prefs.dateFormatPattern, prefs.is24HourTime, prefs.languageTag)
        } else {
            null
        }
    } ?: stringResource(R.string.apps_value_unknown)

    val updatedDate = remember(app.lastUpdateTimeMs, prefs.dateFormatPattern, prefs.is24HourTime, prefs.languageTag) {
        if (app.lastUpdateTimeMs > 0L) {
            AppFormatting.formatDateTime(app.lastUpdateTimeMs, prefs.dateFormatPattern, prefs.is24HourTime, prefs.languageTag)
        } else {
            null
        }
    } ?: stringResource(R.string.apps_value_unknown)

    val typeLabel = when {
        app.isUpdatedSystemApp -> stringResource(R.string.apps_badge_updated_system)
        app.isSystemApp -> stringResource(R.string.apps_badge_system)
        else -> stringResource(R.string.apps_badge_user)
    }

    val openUnavailableMsg = stringResource(R.string.apps_open_unavailable_msg)
    val infoUnavailableMsg = stringResource(R.string.apps_info_unavailable_msg)
    val uninstallProtectedMsg = stringResource(R.string.apps_uninstall_protected_msg)
    val uninstallLaunchedMsg = stringResource(R.string.apps_uninstall_launched_msg)
    val shareUnavailableMsg = stringResource(R.string.apps_share_unavailable_msg)
    val shareApkUnavailableMsg = stringResource(R.string.apps_share_apk_unavailable_msg)
    val unifiedShareHandler = LocalUnifiedShareHandler.current

    ToolPageLayout(
        title = app.appName,
        icon = Icons.Default.Apps,
        iconBg = AppsEmerald,
        subtitle = app.packageName,
        onBack = onBack,
        pageTagKey = "application_details",
        modifier = modifier.testTag("application_details_screen")
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 84.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Hero Header Card
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = if (com.example.ui.theme.LocalIsGoldenTheme.current) com.example.ui.theme.GoldenSurface else if (isDark) Color(0xFF0F1E36).copy(alpha = 0.88f) else Color.White.copy(alpha = 0.92f)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(
                            1.dp,
                            if (com.example.ui.theme.LocalIsGoldenTheme.current) com.example.ui.theme.GoldenDivider else if (isDark) Color(0xFF1E3A8A).copy(alpha = 0.55f) else Color(0xFFE2E8F0),
                            RoundedCornerShape(18.dp)
                        )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AppIconThumbnail(
                            packageName = app.packageName,
                            appName = app.appName,
                            repository = repository,
                            size = 64.dp
                        )
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = app.appName,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = app.packageName,
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = (if (app.isSystemApp) AppsSystemSlate else AppsEmerald).copy(alpha = 0.16f)
                                ) {
                                    Text(
                                        text = typeLabel,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (app.isSystemApp) AppsSystemSlate else AppsEmerald,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                                Text(
                                    text = stringResource(R.string.apps_detail_version_fmt, app.versionName, app.versionCode),
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            // Action Grid Card
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = if (com.example.ui.theme.LocalIsGoldenTheme.current) com.example.ui.theme.GoldenSurface else if (isDark) Color(0xFF0F1E36).copy(alpha = 0.85f) else Color.White.copy(alpha = 0.90f)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(
                            1.dp,
                            if (com.example.ui.theme.LocalIsGoldenTheme.current) com.example.ui.theme.GoldenDivider else if (isDark) Color(0xFF1E3A8A).copy(alpha = 0.45f) else Color(0xFFE2E8F0),
                            RoundedCornerShape(18.dp)
                        )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            AppDetailActionTile(
                                label = stringResource(R.string.apps_action_open),
                                icon = Icons.AutoMirrored.Filled.OpenInNew,
                                color = accentColor,
                                enabled = app.isLaunchable && app.isEnabled,
                                onClick = {
                                    if (!repository.openApplication(context, app)) {
                                        onShowMessage(openUnavailableMsg)
                                    }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("app_detail_open_btn")
                            )
                            AppDetailActionTile(
                                label = stringResource(R.string.apps_action_app_info),
                                icon = Icons.Default.Info,
                                color = Color(0xFF0EA5E9),
                                enabled = true,
                                onClick = {
                                    if (!repository.openSystemAppInfo(context, app.packageName)) {
                                        onShowMessage(infoUnavailableMsg)
                                    }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("app_detail_info_btn")
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            AppDetailActionTile(
                                label = stringResource(R.string.apps_action_share),
                                icon = Icons.Default.Share,
                                color = AppsEmerald,
                                enabled = true,
                                onClick = {
                                    val apkItem = repository.toShareableApkFileItem(app)
                                    when {
                                        apkItem == null -> onShowMessage(shareApkUnavailableMsg)
                                        unifiedShareHandler != null -> unifiedShareHandler(listOf(apkItem))
                                        else -> onShowMessage(shareUnavailableMsg)
                                    }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("app_detail_share_btn")
                            )
                            AppDetailActionTile(
                                label = stringResource(R.string.apps_action_uninstall),
                                icon = if (app.canUninstall) Icons.Default.DeleteOutline else Icons.Default.Lock,
                                color = if (app.canUninstall) Color(0xFFEF4444) else AppsSystemSlate,
                                enabled = app.canUninstall,
                                onClick = {
                                    if (!app.canUninstall) {
                                        onShowMessage(uninstallProtectedMsg)
                                    } else if (repository.requestUninstall(context, app)) {
                                        onShowMessage(uninstallLaunchedMsg)
                                    } else {
                                        onShowMessage(uninstallProtectedMsg)
                                    }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("app_detail_uninstall_btn")
                            )
                        }

                        if (!app.canUninstall) {
                            Text(
                                text = stringResource(
                                    if (app.isSelfApp) R.string.apps_self_notice else R.string.apps_protected_notice
                                ),
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.testTag("app_detail_protected_notice")
                            )
                        }
                    }
                }
            }

            // Permissions Card
            item {
                val permList = permissions
                val grantedCount = permList?.count { it.isGranted } ?: 0
                val totalPerms = permList?.size ?: 0
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = if (com.example.ui.theme.LocalIsGoldenTheme.current) com.example.ui.theme.GoldenSurface else if (isDark) Color(0xFF0F1E36).copy(alpha = 0.85f) else Color.White.copy(alpha = 0.90f)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(
                            1.dp,
                            if (com.example.ui.theme.LocalIsGoldenTheme.current) com.example.ui.theme.GoldenDivider else if (isDark) Color(0xFF1E3A8A).copy(alpha = 0.45f) else Color(0xFFE2E8F0),
                            RoundedCornerShape(18.dp)
                        )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(accentColor.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Security,
                                contentDescription = null,
                                tint = accentColor,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.apps_permissions_section_title),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (permList == null) {
                                    stringResource(R.string.data_scanning_badge)
                                } else {
                                    stringResource(R.string.apps_permissions_summary_fmt, totalPerms, grantedCount)
                                },
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        OutlinedButton(
                            onClick = { showPermissionsDialog = true },
                            modifier = Modifier.testTag("app_detail_permissions_btn")
                        ) {
                            Text(
                                text = stringResource(R.string.apps_action_view_permissions),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }

            // Metadata Card
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = if (com.example.ui.theme.LocalIsGoldenTheme.current) com.example.ui.theme.GoldenSurface else if (isDark) Color(0xFF0F1E36).copy(alpha = 0.85f) else Color.White.copy(alpha = 0.90f)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(
                            1.dp,
                            if (com.example.ui.theme.LocalIsGoldenTheme.current) com.example.ui.theme.GoldenDivider else if (isDark) Color(0xFF1E3A8A).copy(alpha = 0.45f) else Color(0xFFE2E8F0),
                            RoundedCornerShape(18.dp)
                        )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.apps_info_section_title),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        AppMetadataRow(stringResource(R.string.apps_meta_package_name), app.packageName)
                        AppMetadataRow(stringResource(R.string.apps_meta_version), "${app.versionName} (${app.versionCode})")
                        AppMetadataRow(stringResource(R.string.apps_meta_app_type), typeLabel)
                        AppMetadataRow(stringResource(R.string.apps_meta_size), formattedSize)
                        AppMetadataRow(stringResource(R.string.apps_meta_apk_size), formattedApkSize)
                        AppMetadataRow(stringResource(R.string.apps_meta_installed), installedDate)
                        AppMetadataRow(stringResource(R.string.apps_meta_updated), updatedDate)
                        AppMetadataRow(
                            stringResource(R.string.apps_meta_sdk_levels),
                            stringResource(R.string.apps_meta_sdk_fmt, app.targetSdkVersion, app.minSdkVersion)
                        )
                        AppMetadataRow(
                            stringResource(R.string.apps_meta_launchable),
                            stringResource(if (app.isLaunchable) R.string.apps_value_available else R.string.apps_value_none)
                        )
                        if (app.sourceDir.isNotBlank()) {
                            AppMetadataRow(stringResource(R.string.apps_meta_source_dir), app.sourceDir)
                        }
                    }
                }
            }
        }
    }

    if (showPermissionsDialog) {
        val permList = permissions.orEmpty()
        AlertDialog(
            onDismissRequest = { showPermissionsDialog = false },
            title = {
                Text(
                    text = stringResource(R.string.apps_permissions_dialog_title),
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                if (permList.isEmpty()) {
                    Text(
                        text = stringResource(R.string.apps_permissions_empty),
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 360.dp)
                            .testTag("app_permissions_list"),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(permList, key = { it.permissionName }) { perm ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = perm.label,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        if (perm.isRuntimeDangerous) {
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = Color(0xFFF59E0B).copy(alpha = 0.18f)
                                            ) {
                                                Text(
                                                    text = stringResource(R.string.apps_permission_runtime_tag),
                                                    fontSize = 9.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = Color(0xFFD97706),
                                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                        Icon(
                                            imageVector = if (perm.isGranted) Icons.Default.CheckCircle else Icons.Default.Lock,
                                            contentDescription = stringResource(
                                                if (perm.isGranted) R.string.apps_permission_granted else R.string.apps_permission_not_granted
                                            ),
                                            tint = if (perm.isGranted) AppsEmerald else AppsSystemSlate,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = perm.permissionName,
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (perm.description.isNotBlank()) {
                                    Text(
                                        text = perm.description,
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showPermissionsDialog = false }) {
                    Text(stringResource(R.string.action_close))
                }
            },
            modifier = Modifier.testTag("app_permissions_dialog")
        )
    }
}

@Composable
private fun AppDetailActionTile(
    label: String,
    icon: ImageVector,
    color: Color,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val effectiveColor = if (enabled) color else color.copy(alpha = 0.45f)
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = effectiveColor.copy(alpha = if (enabled) 0.12f else 0.06f),
        modifier = modifier
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(14.dp))
            .border(1.dp, effectiveColor.copy(alpha = if (enabled) 0.35f else 0.18f), RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = effectiveColor,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = label,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun AppMetadataRow(
    label: String,
    value: String
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun AppIconThumbnail(
    packageName: String,
    appName: String,
    repository: InstalledAppsRepository,
    size: Dp
) {
    val initialBitmap = remember(packageName) { repository.getCachedIcon(packageName) }
    val loadedBitmap by produceState<ImageBitmap?>(initialValue = initialBitmap, packageName) {
        if (value == null) {
            value = repository.loadAppIcon(packageName)
        }
    }

    val bitmap = loadedBitmap
    if (bitmap != null) {
        Image(
            bitmap = bitmap,
            contentDescription = appName,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(size)
                .clip(RoundedCornerShape(12.dp))
        )
    } else {
        Box(
            modifier = Modifier
                .size(size)
                .clip(RoundedCornerShape(12.dp))
                .background(AppsEmerald.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Android,
                contentDescription = appName,
                tint = AppsEmerald,
                modifier = Modifier.size(size * 0.56f)
            )
        }
    }
}
