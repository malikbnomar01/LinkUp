package com.example.ui.screens

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForwardIos
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.FolderOff
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SdStorage
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material.icons.filled.Update
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.ads.ExploreAd
import com.example.data.ads.ExploreAdRepository
import com.example.data.local.VaultManager
import com.example.ui.screens.explore.ExploreAdvertisementWidget
import com.example.data.model.CloudStorageInsight
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.data.model.InternalStorageInsight
import com.example.data.model.NoteItem
import com.example.data.model.SdCardStorageInsight
import com.example.data.model.StorageDevice
import com.example.data.model.StorageInsightsSummary
import com.example.data.model.TaskDateTimeHelper
import com.example.data.model.TaskItem
import com.example.data.model.TaskPriority
import com.example.data.model.TaskRepeatRule
import com.example.data.music.MusicUiState
import com.example.ui.screens.music.MusicArtworkImage
import com.example.ui.screens.music.formatMusicDuration
import com.example.ui.screens.tasks.CompletedTasksDialog
import com.example.ui.screens.tasks.DailyTaskStatsDialog
import com.example.ui.screens.tasks.TaskDateNavigatorBar
import com.example.ui.screens.tasks.TaskEditorDialog
import com.example.share.util.ShareSoundManager
import com.example.ui.search.UnifiedSearchEmptyState
import com.example.ui.search.UnifiedSearchMatcher
import com.example.ui.search.UnifiedSearchTypeFilter
import com.example.ui.theme.DarkPrimaryBackground
import com.example.util.LocalAppPreferences
import com.example.util.LocaleHelper
import com.example.util.rememberReducedMotion
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.util.Date
import java.util.Locale

private data class SmartDiscoveryEntry(
    val id: String,
    @androidx.annotation.StringRes val titleRes: Int,
    @androidx.annotation.StringRes val descriptionRes: Int,
    val icon: ImageVector,
    val badgeColor: Color,
    val testTag: String,
    val onClick: () -> Unit
)

/**
 * LinkUp Explore Page
 *
 * Exact widget order:
 * 1. Tasks
 * 2. Music Player (standalone)
 * 3. LinkUp Share (Send / Receive shortcuts)
 * 4. Storage Insights (Internal Storage, SD Card, Cloud Storage — separate sources)
 * 5. Smart File Discovery (5 dedicated tool entry points)
 */
@Composable
fun ExploreScreen(
    storageDevice: StorageDevice?,
    recentFiles: List<FileItem>,
    notes: List<NoteItem>,
    isPlayingAudio: Boolean,
    onFreeUpSpace: () -> Unit,
    onFindDuplicates: () -> Unit,
    onOrganizeDownloads: () -> Unit,
    onProtectFiles: () -> Unit,
    onCategoryClick: (FileCategory) -> Unit,
    onToggleAudio: () -> Unit,
    onOpenNote: (NoteItem) -> Unit,
    onNewNote: () -> Unit,
    onToggleNoteDone: (NoteItem) -> Unit,
    onFileClick: (FileItem) -> Unit,
    onOpenStorageDashboard: () -> Unit = onFreeUpSpace,
    onOpenTool: ((String) -> Unit)? = null,
    onOpenPremium: (() -> Unit)? = null,
    vaultManager: VaultManager? = null,
    musicUiState: MusicUiState? = null,
    onMusicPrevious: (() -> Unit)? = null,
    onMusicNext: (() -> Unit)? = null,
    storageInsights: StorageInsightsSummary? = null,
    onRefreshStorageInsights: (() -> Unit)? = null,
    onAddTask: ((String, String) -> Unit)? = null,
    tasks: List<TaskItem> = emptyList(),
    onOpenTasksPage: () -> Unit = { onOpenTool?.invoke("tasks_tool") },
    onOpenUpcomingTasks: () -> Unit = { onOpenTasksPage() },
    onOpenTaskDetails: (TaskItem) -> Unit = { _ -> onOpenTasksPage() },
    onToggleTaskComplete: ((TaskItem) -> Unit)? = null,
    onCreateTask: (
        (
            title: String,
            description: String,
            dueAtMillis: Long,
            hasDueTime: Boolean,
            priority: TaskPriority,
            reminderEnabled: Boolean,
            reminderAtMillis: Long?,
            repeatRule: TaskRepeatRule
        ) -> Unit
    )? = null,
    onOpenLargeFiles: () -> Unit = { onOpenTool?.invoke("discovery_large_files") ?: onFreeUpSpace() },
    onOpenDuplicateFiles: () -> Unit = { onOpenTool?.invoke("discovery_duplicates") ?: onFindDuplicates() },
    onOpenEmptyFolders: () -> Unit = { onOpenTool?.invoke("discovery_empty_folders") },
    onOpenOldDownloads: () -> Unit = { onOpenTool?.invoke("discovery_old_downloads") ?: onOrganizeDownloads() },
    onOpenRecentlyModified: () -> Unit = { onOpenTool?.invoke("discovery_recently_modified") },
    externalSearchQuery: String = "",
    externalTypeFilter: UnifiedSearchTypeFilter = UnifiedSearchTypeFilter.ALL,
    onClearExternalSearch: () -> Unit = {},
    onCreateTaskFull: ((TaskItem) -> Unit)? = null,
    exploreAds: List<ExploreAd>? = null,
    onExploreAdUnavailable: ((String) -> Unit)? = null,
    onExploreAdClick: ((ExploreAd) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val activeLocale = LocaleHelper.toLocale(LocalAppPreferences.current.languageTag)
    val isDark = com.example.ui.theme.LocalIsDarkTheme.current
    val reducedMotion = rememberReducedMotion()

    val actualVaultManager = remember(vaultManager) { vaultManager ?: VaultManager(context) }
    val entitlementVersion by VaultManager.entitlementVersion.collectAsState()
    val isPremiumActive = remember(actualVaultManager, entitlementVersion) {
        actualVaultManager.isPremiumActive()
    }
    val isSubscriptionExpired = !isPremiumActive
    val isFreeSubscription = remember(actualVaultManager, entitlementVersion) {
        actualVaultManager.getSubscriptionStatus() == "FREE"
    }

    // Dynamic remote Advertisement feed (strictly observed only for non-VIP members)
    val density = LocalDensity.current
    val adRepository = remember(context, exploreAds) {
        if (exploreAds == null) ExploreAdRepository.getInstance(context) else null
    }
    DisposableEffect(adRepository, isPremiumActive) {
        if (adRepository != null) {
            adRepository.startObserving(isVip = isPremiumActive)
        }
        onDispose {
            adRepository?.stopObserving()
        }
    }
    val emptyAdsFlow = remember { kotlinx.coroutines.flow.MutableStateFlow<List<ExploreAd>>(emptyList()) }
    val emptyFailedAdsFlow = remember { kotlinx.coroutines.flow.MutableStateFlow<Set<String>>(emptySet()) }
    val remoteAds by (adRepository?.ads ?: emptyAdsFlow).collectAsState()
    val remoteFailedAdIds by (adRepository?.failedAdIds ?: emptyFailedAdsFlow).collectAsState()
    var localFailedAdIds by remember(exploreAds) { mutableStateOf(emptySet<String>()) }
    var tasksWidgetHeightPx by remember { mutableIntStateOf(0) }
    val matchedTasksHeightDp = remember(tasksWidgetHeightPx, density) {
        if (tasksWidgetHeightPx > 0) with(density) { tasksWidgetHeightPx.toDp() } else null
    }

    // Theme tokens matching LinkUp Glassmorphism / Modern Design
    val cardBg = if (isDark) Color(0xFF071426).copy(alpha = 0.94f) else Color(0xFFFFFFFF)
    val innerTileBg = if (isDark) Color(0xFF0F2038) else Color(0xFFF8FAFC)
    val cardBorder = if (isDark) Color(0xFF142B4E) else Color(0xFFE2E8F0)
    val innerBorder = if (com.example.ui.theme.LocalIsGoldenTheme.current) com.example.ui.theme.GoldenDivider else if (isDark) Color(0xFF1E3A8A).copy(alpha = 0.65f) else Color(0xFFE2E8F0)
    val sectionHeaderColor = if (isDark) Color.White else Color(0xFF0F172A)
    val subtextColor = if (isDark) Color(0xFF94A3B8) else Color(0xFF64748B)
    val brandBlue = Color(0xFF0284C7)
    val proEmerald = Color(0xFF10B981)
    val warnAmber = Color(0xFFF59E0B)

    var selectedTaskDate by remember { mutableStateOf(LocalDate.now()) }
    var showCreateTaskDialog by remember { mutableStateOf(false) }
    var showDailyStatsDialog by remember { mutableStateOf(false) }
    var showCompletedTasksDialog by remember { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(isPremiumActive) {
        if (!isPremiumActive) {
            showCreateTaskDialog = false
            showDailyStatsDialog = false
            showCompletedTasksDialog = false
        }
    }

    // Effective Storage Insights (use live Summary if provided, or derive Internal only if null)
    val resolvedInsights = remember(storageInsights, storageDevice, recentFiles) {
        storageInsights ?: StorageInsightsSummary(
            internalStorage = if (storageDevice != null) {
                InternalStorageInsight(
                    isAvailable = storageDevice.isConnected && storageDevice.totalBytes > 0L,
                    volumeLabel = storageDevice.volumeLabel,
                    mountPath = storageDevice.mountPath,
                    totalBytes = storageDevice.totalBytes,
                    usedBytes = storageDevice.usedBytes,
                    availableBytes = storageDevice.freeBytes,
                    indexedFilesCount = recentFiles.size,
                    categoryBreakdown = emptyMap(),
                    categoryCounts = emptyMap()
                )
            } else {
                InternalStorageInsight()
            },
            sdCard = SdCardStorageInsight(),
            cloudAccounts = emptyList(),
            hasStoragePermission = true
        )
    }

    // Active music details
    val activeTrack = musicUiState?.currentTrack ?: musicUiState?.allTracks?.firstOrNull()
    val effectiveMusicPlaying = musicUiState?.isPlaying ?: isPlayingAudio
    val activeMusicTitle = activeTrack?.title ?: stringResource(R.string.explore_no_track_playing)
    val activeMusicArtist = activeTrack?.artist ?: stringResource(R.string.explore_tap_browse_songs)

    // Discovery entries (5 independent dedicated tools)
    val discoveryEntries = remember(
        onOpenLargeFiles,
        onOpenDuplicateFiles,
        onOpenEmptyFolders,
        onOpenOldDownloads,
        onOpenRecentlyModified
    ) {
        listOf(
            SmartDiscoveryEntry(
                id = "large_files",
                titleRes = R.string.explore_large_files_title,
                descriptionRes = R.string.explore_large_files_desc,
                icon = Icons.Default.Storage,
                badgeColor = Color(0xFFF59E0B),
                testTag = "explore_discovery_large_files",
                onClick = onOpenLargeFiles
            ),
            SmartDiscoveryEntry(
                id = "duplicate_files",
                titleRes = R.string.explore_duplicate_files_title,
                descriptionRes = R.string.explore_duplicate_files_desc,
                icon = Icons.Default.ContentCopy,
                badgeColor = Color(0xFF06B6D4),
                testTag = "explore_discovery_duplicate_files",
                onClick = onOpenDuplicateFiles
            ),
            SmartDiscoveryEntry(
                id = "empty_folders",
                titleRes = R.string.explore_empty_folders_title,
                descriptionRes = R.string.explore_empty_folders_desc,
                icon = Icons.Default.FolderOff,
                badgeColor = Color(0xFF8B5CF6),
                testTag = "explore_discovery_empty_folders",
                onClick = onOpenEmptyFolders
            ),
            SmartDiscoveryEntry(
                id = "old_downloads",
                titleRes = R.string.explore_old_downloads_title,
                descriptionRes = R.string.explore_old_downloads_desc,
                icon = Icons.Default.Download,
                badgeColor = Color(0xFF14B8A6),
                testTag = "explore_discovery_old_downloads",
                onClick = onOpenOldDownloads
            ),
            SmartDiscoveryEntry(
                id = "recently_modified",
                titleRes = R.string.explore_recently_modified_title,
                descriptionRes = R.string.explore_recently_modified_desc,
                icon = Icons.Default.Update,
                badgeColor = Color(0xFF3B82F6),
                testTag = "explore_discovery_recently_modified",
                onClick = onOpenRecentlyModified
            )
        )
    }

    // Unified Search filtering across the 4 widgets
    val isSearchFiltering = externalSearchQuery.isNotBlank() || externalTypeFilter != UnifiedSearchTypeFilter.ALL

    val matchingTasks = remember(tasks, externalSearchQuery, externalTypeFilter, isSearchFiltering) {
        if (!isSearchFiltering) tasks
        else if (externalTypeFilter == UnifiedSearchTypeFilter.ALL || externalTypeFilter == UnifiedSearchTypeFilter.DOCUMENTS) {
            tasks.filter { UnifiedSearchMatcher.matchesAnyField(externalSearchQuery, it.title, it.description) }
        } else {
            emptyList()
        }
    }
    val nowMillis = remember(matchingTasks, entitlementVersion) { System.currentTimeMillis() }
    val taskSummary = remember(matchingTasks, nowMillis) {
        TaskDateTimeHelper.summarize(matchingTasks, nowMillis)
    }
    val selectedDateStats = remember(matchingTasks, selectedTaskDate, nowMillis) {
        TaskDateTimeHelper.summarizeForDate(matchingTasks, selectedTaskDate, nowMillis)
    }
    val selectedDateTasks = remember(matchingTasks, selectedTaskDate) {
        TaskDateTimeHelper.selectTasksForDate(matchingTasks, selectedTaskDate)
    }
    val upcomingPreviewTasks = remember(matchingTasks, nowMillis) {
        TaskDateTimeHelper.selectUpcomingPreviewTasks(matchingTasks, maxItems = 2, nowMillis = nowMillis)
    }
    val tasksTitleStr = stringResource(R.string.tasks_title)
    val showTasksCard = !isSearchFiltering || matchingTasks.isNotEmpty() ||
        (externalTypeFilter == UnifiedSearchTypeFilter.ALL && UnifiedSearchMatcher.matchesQuery(tasksTitleStr, externalSearchQuery))

    val musicPlayerStr = stringResource(R.string.tool_music_player)
    val showMusicCard = !isSearchFiltering || (
        (externalTypeFilter == UnifiedSearchTypeFilter.ALL || externalTypeFilter == UnifiedSearchTypeFilter.MUSIC) &&
            UnifiedSearchMatcher.matchesAnyField(externalSearchQuery, activeMusicTitle, activeMusicArtist, musicPlayerStr)
        )

    val linkUpShareTitleStr = stringResource(R.string.tool_linkup_share)
    val linkUpSendStr = stringResource(R.string.sec_nearby_send_btn)
    val linkUpReceiveStr = stringResource(R.string.share_receive_btn)
    val showLinkUpShareCard = !isSearchFiltering || (
        externalTypeFilter == UnifiedSearchTypeFilter.ALL &&
            UnifiedSearchMatcher.matchesAnyField(
                externalSearchQuery,
                linkUpShareTitleStr,
                linkUpSendStr,
                linkUpReceiveStr,
                "Share"
            )
        )

    val storageInsightsStr = stringResource(R.string.explore_storage_insights_title)
    val internalStorageStr = stringResource(R.string.explore_internal_storage)
    val sdCardStr = stringResource(R.string.explore_sd_card)
    val cloudStorageStr = stringResource(R.string.explore_cloud_storage)
    val showStorageInsightsCard = !isSearchFiltering || (
        externalTypeFilter == UnifiedSearchTypeFilter.ALL &&
            UnifiedSearchMatcher.matchesAnyField(
                externalSearchQuery,
                storageInsightsStr,
                internalStorageStr,
                sdCardStr,
                cloudStorageStr,
                "Google Drive"
            )
        )

    val smartDiscoveryStr = stringResource(R.string.explore_smart_discovery_title)
    val discoveryResolved = discoveryEntries.associate { e ->
        e.id to (stringResource(e.titleRes) to stringResource(e.descriptionRes))
    }
    val matchingDiscovery = remember(discoveryEntries, discoveryResolved, externalSearchQuery, externalTypeFilter, isSearchFiltering, smartDiscoveryStr) {
        if (!isSearchFiltering) discoveryEntries
        else if (externalTypeFilter == UnifiedSearchTypeFilter.ALL) {
            discoveryEntries.filter { entry ->
                val (t, d) = discoveryResolved[entry.id] ?: ("" to "")
                UnifiedSearchMatcher.matchesAnyField(externalSearchQuery, t, d, smartDiscoveryStr)
            }
        } else emptyList()
    }
    val showSmartDiscoveryCard = !isSearchFiltering || matchingDiscovery.isNotEmpty()

    val hasAnySearchMatch = showTasksCard || showMusicCard || showLinkUpShareCard || showStorageInsightsCard || showSmartDiscoveryCard

    val visibleAds = remember(isPremiumActive, isSearchFiltering, exploreAds, remoteAds, remoteFailedAdIds, localFailedAdIds) {
        if (isPremiumActive || isSearchFiltering) {
            emptyList()
        } else {
            val now = System.currentTimeMillis()
            val source = exploreAds ?: remoteAds
            val failed = if (exploreAds != null) localFailedAdIds else remoteFailedAdIds
            source.filter { it.id !in failed && it.isEligibleAt(now) }
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("explore_screen"),
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        if (isSearchFiltering && !hasAnySearchMatch) {
            item(key = "explore_search_empty") {
                UnifiedSearchEmptyState(
                    query = externalSearchQuery,
                    onClearSearch = onClearExternalSearch,
                    testTag = "explore_search_empty_state"
                )
            }
        }

        // =========================================================================
        // 0. ADVERTISEMENT WIDGET (Non-VIP members only — hidden with zero gap for VIP)
        // =========================================================================
        if (visibleAds.isNotEmpty()) {
            item(key = "explore_advertisement_widget") {
                ExploreAdvertisementWidget(
                    ads = visibleAds,
                    matchedHeightDp = matchedTasksHeightDp,
                    cardBg = cardBg,
                    innerTileBg = innerTileBg,
                    cardBorder = cardBorder,
                    innerBorder = innerBorder,
                    sectionHeaderColor = sectionHeaderColor,
                    subtextColor = subtextColor,
                    accentColor = brandBlue,
                    isDark = isDark,
                    onAdUnavailable = { adId ->
                        if (exploreAds != null) {
                            localFailedAdIds = localFailedAdIds + adId
                        } else {
                            adRepository?.markAdUnavailable(adId)
                        }
                        onExploreAdUnavailable?.invoke(adId)
                    },
                    onAdClick = { ad -> onExploreAdClick?.invoke(ad) }
                )
            }
        }

        // =========================================================================
        // 1. TASKS DASHBOARD WIDGET (Interactive Today + Progress + Upcoming)
        // =========================================================================
        if (showTasksCard) {
            item(key = "explore_tasks_widget") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .onSizeChanged { size ->
                            if (size.height > 0 && size.height != tasksWidgetHeightPx) {
                                tasksWidgetHeightPx = size.height
                            }
                        }
                ) {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = cardBg),
                    border = CardDefaults.outlinedCardBorder().copy(
                        brush = Brush.linearGradient(listOf(cardBorder, cardBorder.copy(alpha = 0.6f)))
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .clickable {
                            ShareSoundManager.playClick()
                            if (!actualVaultManager.isPremiumActive() && onOpenPremium != null) {
                                onOpenPremium()
                            } else {
                                onOpenTasksPage()
                            }
                        }
                        .testTag("explore_tasks_card")
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        // Header Row: Branding + Today's Date + Daily % + Pending Badge + All Done + Quick Add
                        val isSelectedDateToday = selectedTaskDate == LocalDate.now()
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(30.dp)
                                        .clip(RoundedCornerShape(9.dp))
                                        .background(brandBlue),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.TaskAlt,
                                        contentDescription = stringResource(R.string.tasks_title),
                                        tint = Color.White,
                                        modifier = Modifier.size(17.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Column {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = stringResource(R.string.tasks_title),
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = sectionHeaderColor
                                        )
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(999.dp))
                                                .background(
                                                    if (isSubscriptionExpired) warnAmber.copy(alpha = 0.16f)
                                                    else proEmerald.copy(alpha = 0.14f)
                                                )
                                                .padding(horizontal = 6.dp, vertical = 2.dp)
                                        ) {
                                            Text(
                                                text = "${selectedDateStats.completionPercent}%",
                                                fontSize = 10.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = if (isSubscriptionExpired) warnAmber else proEmerald,
                                                modifier = Modifier.testTag("explore_tasks_daily_percent")
                                            )
                                        }
                                        Text(
                                            text = stringResource(R.string.explore_tasks_pending, selectedDateStats.remainingCount),
                                            fontSize = 11.sp,
                                            color = subtextColor,
                                            modifier = Modifier.testTag("explore_tasks_pending_count")
                                        )
                                    }
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = TaskDateTimeHelper.formatTodayHeader(nowMillis, activeLocale),
                                            fontSize = 11.sp,
                                            color = subtextColor,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.testTag("explore_tasks_today_date")
                                        )
                                        if (taskSummary.overdueCount > 0) {
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(999.dp))
                                                    .background(Color(0xFFEF4444).copy(alpha = 0.16f))
                                                    .padding(horizontal = 5.dp, vertical = 1.dp)
                                                    .testTag("explore_tasks_overdue_badge")
                                            ) {
                                                Text(
                                                    text = stringResource(R.string.tasks_overdue_count_fmt, taskSummary.overdueCount),
                                                    fontSize = 9.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = Color(0xFFEF4444)
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (selectedDateStats.isAllDone) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(proEmerald.copy(alpha = 0.16f))
                                            .clickable {
                                                ShareSoundManager.playClick()
                                                if (!actualVaultManager.isPremiumActive()) {
                                                    onOpenPremium?.invoke()
                                                } else {
                                                    showCompletedTasksDialog = true
                                                }
                                            }
                                            .padding(horizontal = 7.dp, vertical = 4.dp)
                                            .testTag("explore_tasks_all_done_chip")
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(
                                                imageVector = Icons.Default.CheckCircle,
                                                contentDescription = null,
                                                tint = proEmerald,
                                                modifier = Modifier.size(12.dp)
                                            )
                                            Spacer(modifier = Modifier.width(3.dp))
                                            Text(
                                                text = stringResource(R.string.tasks_all_done_badge),
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = proEmerald
                                            )
                                        }
                                    }
                                }

                                IconButton(
                                    enabled = isPremiumActive,
                                    onClick = {
                                        ShareSoundManager.playClick()
                                        if (!actualVaultManager.isPremiumActive()) {
                                            onOpenPremium?.invoke()
                                        } else if (onCreateTask != null || onAddTask != null) {
                                            showCreateTaskDialog = true
                                        } else {
                                            onNewNote()
                                        }
                                    },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .alpha(if (isPremiumActive) 1f else 0.45f)
                                        .testTag("explore_add_task_button")
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(32.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (isPremiumActive) brandBlue.copy(alpha = 0.16f)
                                                else warnAmber.copy(alpha = 0.18f)
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = if (isPremiumActive) Icons.Default.Add else Icons.Default.Lock,
                                            contentDescription = if (isPremiumActive) stringResource(R.string.tasks_add_task) else stringResource(R.string.explore_premium_locked),
                                            tint = if (isPremiumActive) brandBlue else warnAmber,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }

                        // Pinned Date Selector directly below Tasks header
                        TaskDateNavigatorBar(
                            selectedDate = selectedTaskDate,
                            locale = activeLocale,
                            isDark = isDark,
                            brandBlue = brandBlue,
                            titleColor = sectionHeaderColor,
                            subtextColor = subtextColor,
                            borderColor = innerBorder,
                            onPreviousDay = { selectedTaskDate = selectedTaskDate.minusDays(1) },
                            onNextDay = { selectedTaskDate = selectedTaskDate.plusDays(1) },
                            onSelectDate = { selectedTaskDate = it },
                            onJumpToToday = { selectedTaskDate = LocalDate.now() },
                            tagPrefix = "explore_tasks"
                        )

                        // Daily Progress Bar (clickable -> Daily Statistics) + Completed & Remaining Counts
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    ShareSoundManager.playClick()
                                    if (!actualVaultManager.isPremiumActive()) {
                                        onOpenPremium?.invoke()
                                    } else {
                                        showDailyStatsDialog = true
                                    }
                                }
                                .padding(vertical = 2.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            LinearProgressIndicator(
                                progress = { selectedDateStats.completionProgress },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(CircleShape)
                                    .testTag("explore_tasks_progress_bar"),
                                color = if (isSubscriptionExpired) warnAmber else proEmerald,
                                trackColor = cardBorder.copy(alpha = 0.6f)
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (isSelectedDateToday) {
                                        stringResource(R.string.explore_tasks_today_counts, selectedDateStats.completedCount, selectedDateStats.remainingCount)
                                    } else {
                                        stringResource(R.string.tasks_widget_done_left, selectedDateStats.completedCount, selectedDateStats.remainingCount)
                                    },
                                    fontSize = 11.sp,
                                    color = subtextColor,
                                    modifier = Modifier.testTag("explore_tasks_today_counts")
                                )
                                Text(
                                    text = "${selectedDateStats.completedCount}/${selectedDateStats.totalCount}",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = subtextColor,
                                    modifier = Modifier.testTag("explore_tasks_progress_count")
                                )
                            }
                        }

                        // Premium Expired Banner (keeps saved tasks intact)
                        if (isSubscriptionExpired) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(warnAmber.copy(alpha = 0.14f))
                                    .border(0.8.dp, warnAmber.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                                    .clickable {
                                        ShareSoundManager.playClick()
                                        onOpenPremium?.invoke()
                                    }
                                    .padding(horizontal = 12.dp, vertical = 9.dp)
                                    .testTag("explore_tasks_locked_banner"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Lock,
                                        contentDescription = null,
                                        tint = warnAmber,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = if (isFreeSubscription) {
                                            stringResource(R.string.explore_pro_required_tasks)
                                        } else {
                                            stringResource(R.string.explore_pro_expired_tasks)
                                        },
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = sectionHeaderColor
                                    )
                                }
                                Text(
                                    text = if (isFreeSubscription) stringResource(R.string.explore_upgrade) else stringResource(R.string.explore_renew),
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = warnAmber
                                )
                            }
                        }

                        // Selected Date Scrollable Tasks Section (NO display limit)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("explore_today_tasks_section"),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = TaskDateTimeHelper.formatSelectedDateShort(context, selectedTaskDate, LocalDate.now(), activeLocale),
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = subtextColor
                                )
                                Text(
                                    text = "${selectedDateTasks.size}",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = brandBlue
                                )
                            }

                            if (selectedDateTasks.isEmpty()) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(innerTileBg)
                                        .border(0.8.dp, innerBorder, RoundedCornerShape(12.dp))
                                        .padding(horizontal = 12.dp, vertical = 10.dp)
                                ) {
                                    Text(
                                        text = if (isSelectedDateToday) {
                                            stringResource(R.string.explore_no_tasks_today)
                                        } else {
                                            stringResource(R.string.tasks_empty_for_date)
                                        },
                                        fontSize = 12.sp,
                                        color = subtextColor
                                    )
                                }
                            } else {
                                LazyColumn(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 52.dp, max = 310.dp)
                                        .testTag("explore_tasks_list"),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    items(selectedDateTasks, key = { it.id }) { task ->
                                        val isOverdue = TaskDateTimeHelper.isOverdue(task, nowMillis)
                                        val dotColor = when (task.priority) {
                                            TaskPriority.HIGH -> Color(0xFFEF4444)
                                            TaskPriority.MEDIUM -> warnAmber
                                            TaskPriority.LOW -> proEmerald
                                        }
                                        val animModifier = if (reducedMotion) {
                                            Modifier
                                        } else {
                                            Modifier.animateItem(
                                                placementSpec = spring(
                                                    dampingRatio = Spring.DampingRatioNoBouncy,
                                                    stiffness = Spring.StiffnessMediumLow
                                                )
                                            )
                                        }
                                        val rowAlpha = when {
                                            !isPremiumActive -> 0.65f
                                            task.isCompleted -> 0.72f
                                            else -> 1f
                                        }
                                        Row(
                                            modifier = animModifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(innerTileBg)
                                                .border(
                                                    0.8.dp,
                                                    if (isOverdue) Color(0xFFEF4444).copy(alpha = 0.5f) else innerBorder,
                                                    RoundedCornerShape(12.dp)
                                                )
                                                .clickable {
                                                    ShareSoundManager.playClick()
                                                    if (!actualVaultManager.isPremiumActive()) {
                                                        onOpenPremium?.invoke()
                                                    } else {
                                                        onOpenTaskDetails(task)
                                                    }
                                                }
                                                .padding(end = 10.dp, top = 4.dp, bottom = 4.dp)
                                                .alpha(rowAlpha)
                                                .testTag("explore_task_row_${task.id}"),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            IconButton(
                                                enabled = isPremiumActive,
                                                onClick = {
                                                    ShareSoundManager.playClick()
                                                    if (!actualVaultManager.isPremiumActive()) {
                                                        onOpenPremium?.invoke()
                                                    } else {
                                                        onToggleTaskComplete?.invoke(task)
                                                    }
                                                },
                                                modifier = Modifier
                                                    .size(48.dp)
                                                    .testTag("explore_task_checkbox_${task.id}")
                                            ) {
                                                Icon(
                                                    imageVector = if (task.isCompleted) {
                                                        Icons.Default.CheckBox
                                                    } else {
                                                        Icons.Default.CheckBoxOutlineBlank
                                                    },
                                                    contentDescription = if (task.isCompleted) {
                                                        stringResource(R.string.explore_mark_task_incomplete)
                                                    } else {
                                                        stringResource(R.string.explore_mark_task_complete)
                                                    },
                                                    tint = if (task.isCompleted) proEmerald else brandBlue,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            }

                                            Box(
                                                modifier = Modifier
                                                    .size(7.dp)
                                                    .clip(CircleShape)
                                                    .background(dotColor)
                                                    .testTag("explore_task_priority_${task.id}")
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))

                                            Text(
                                                text = task.title,
                                                fontSize = 12.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (task.isCompleted) subtextColor else sectionHeaderColor,
                                                textDecoration = if (task.isCompleted) {
                                                    TextDecoration.LineThrough
                                                } else {
                                                    TextDecoration.None
                                                },
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )

                                            Spacer(modifier = Modifier.width(6.dp))
                                            val timeLabel = TaskDateTimeHelper.formatTimeOnly(context, task, activeLocale)
                                            Text(
                                                text = if (isOverdue) {
                                                    stringResource(R.string.explore_overdue_time, timeLabel)
                                                } else {
                                                    timeLabel
                                                },
                                                fontSize = 10.5.sp,
                                                fontWeight = if (isOverdue) FontWeight.SemiBold else FontWeight.Normal,
                                                color = if (isOverdue) Color(0xFFEF4444) else subtextColor,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }

                                if (selectedDateStats.isAllDone) {
                                    Text(
                                        text = stringResource(R.string.explore_all_tasks_completed),
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = proEmerald,
                                        modifier = Modifier
                                            .clickable {
                                                ShareSoundManager.playClick()
                                                if (actualVaultManager.isPremiumActive()) {
                                                    showCompletedTasksDialog = true
                                                }
                                            }
                                            .padding(top = 2.dp)
                                    )
                                }
                            }
                        }

                        // Upcoming Tasks Preview (clickable -> opens Upcoming tab in TasksScreen)
                        val upcomingPreviewFirst = upcomingPreviewTasks.firstOrNull()
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(innerTileBg)
                                .border(0.8.dp, innerBorder, RoundedCornerShape(12.dp))
                                .clickable {
                                    ShareSoundManager.playClick()
                                    if (!actualVaultManager.isPremiumActive() && onOpenPremium != null) {
                                        onOpenPremium()
                                    } else {
                                        onOpenUpcomingTasks()
                                    }
                                }
                                .padding(horizontal = 12.dp, vertical = 9.dp)
                                .testTag("explore_upcoming_tasks_section"),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = stringResource(R.string.explore_upcoming),
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = brandBlue
                                    )
                                    if (taskSummary.upcomingCount > 0) {
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = "${taskSummary.upcomingCount}",
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = subtextColor
                                        )
                                    }
                                }
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowForwardIos,
                                    contentDescription = stringResource(R.string.explore_open_upcoming_tasks),
                                    tint = subtextColor,
                                    modifier = Modifier.size(12.dp)
                                )
                            }

                            if (upcomingPreviewFirst != null) {
                                upcomingPreviewTasks.forEach { upcoming ->
                                    val dotColor = when (upcoming.priority) {
                                        TaskPriority.HIGH -> Color(0xFFEF4444)
                                        TaskPriority.MEDIUM -> warnAmber
                                        TaskPriority.LOW -> proEmerald
                                    }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("explore_upcoming_item_${upcoming.id}"),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(6.dp)
                                                .clip(CircleShape)
                                                .background(dotColor)
                                        )
                                        Spacer(modifier = Modifier.width(7.dp))
                                        Text(
                                            text = upcoming.title,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = sectionHeaderColor,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = TaskDateTimeHelper.formatDueSummary(upcoming, nowMillis, activeLocale),
                                            fontSize = 10.5.sp,
                                            color = subtextColor,
                                            maxLines = 1
                                        )
                                    }
                                }
                            } else {
                                Text(
                                    text = stringResource(R.string.explore_no_upcoming_tasks),
                                    fontSize = 11.5.sp,
                                    color = subtextColor
                                )
                            }
                        }
                    }
                }
                }
            }
        }

        // =========================================================================
        // 2. MUSIC PLAYER (Standalone — Video Player & Latest Pictures removed)
        // =========================================================================
        if (showMusicCard) {
            item(key = "explore_music_player_widget") {
                val effectiveProgress = if (musicUiState != null && musicUiState.durationMs > 0L) {
                    musicUiState.progressFraction
                } else 0f
                val posLabel = if (musicUiState != null && musicUiState.currentTrack != null) {
                    formatMusicDuration(musicUiState.positionMs)
                } else "0:00"
                val durLabel = if (activeTrack != null && (musicUiState?.durationMs ?: activeTrack.durationMs) > 0L) {
                    formatMusicDuration(
                        musicUiState?.durationMs?.takeIf { it > 0L } ?: activeTrack.durationMs
                    )
                } else "0:00"

                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = cardBg),
                    border = CardDefaults.outlinedCardBorder().copy(
                        brush = Brush.linearGradient(listOf(cardBorder, cardBorder.copy(alpha = 0.6f)))
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("explore_music_player_card")
                        .clickable {
                            ShareSoundManager.playClick()
                            onOpenTool?.invoke("music_player")
                        }
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(26.dp)
                                        .clip(CircleShape)
                                        .background(brandBlue),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.MusicNote,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = stringResource(R.string.tool_music_player),
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = sectionHeaderColor
                                )
                            }

                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                                contentDescription = if (effectiveMusicPlaying) stringResource(R.string.explore_music_playing) else stringResource(R.string.explore_music_idle),
                                tint = if (effectiveMusicPlaying) proEmerald else brandBlue,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            MusicArtworkImage(
                                artworkPath = activeTrack?.artworkCachePath,
                                contentDescription = activeMusicTitle,
                                size = 50.dp,
                                cornerRadius = 10.dp
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = activeMusicTitle,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = sectionHeaderColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = activeMusicArtist,
                                    fontSize = 11.sp,
                                    color = subtextColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                IconButton(
                                    onClick = {
                                        ShareSoundManager.playClick()
                                        onMusicPrevious?.invoke()
                                    },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("explore_music_prev_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.SkipPrevious,
                                        contentDescription = stringResource(R.string.explore_prev_track),
                                        tint = sectionHeaderColor,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }

                                Box(
                                    modifier = Modifier
                                        .size(42.dp)
                                        .clip(CircleShape)
                                        .background(brandBlue)
                                        .clickable {
                                            ShareSoundManager.playClick()
                                            onToggleAudio()
                                        }
                                        .testTag("explore_music_play_button"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = if (effectiveMusicPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                        contentDescription = if (effectiveMusicPlaying) stringResource(R.string.explore_pause_music) else stringResource(R.string.explore_play_music),
                                        tint = Color.White,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }

                                IconButton(
                                    onClick = {
                                        ShareSoundManager.playClick()
                                        onMusicNext?.invoke()
                                    },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("explore_music_next_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.SkipNext,
                                        contentDescription = stringResource(R.string.explore_next_track),
                                        tint = sectionHeaderColor,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        LinearProgressIndicator(
                            progress = { effectiveProgress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(CircleShape),
                            color = brandBlue,
                            trackColor = cardBorder.copy(alpha = 0.6f)
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(posLabel, fontSize = 10.sp, color = subtextColor)
                            Text(durLabel, fontSize = 10.sp, color = subtextColor)
                        }
                    }
                }
            }
        }

        // =========================================================================
        // 2b. LINKUP SHARE (Compact Send / Receive shortcuts)
        // =========================================================================
        if (showLinkUpShareCard) {
            item(key = "explore_linkup_share_widget") {
                val isGolden = com.example.ui.theme.LocalIsGoldenTheme.current
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = cardBg),
                    border = CardDefaults.outlinedCardBorder().copy(
                        brush = Brush.linearGradient(listOf(cardBorder, cardBorder.copy(alpha = 0.6f)))
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("explore_linkup_share_card")
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(CircleShape)
                                    .background(if (isGolden) com.example.ui.theme.GoldenPrimary else brandBlue),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Share,
                                    contentDescription = linkUpShareTitleStr,
                                    tint = if (isGolden) Color(0xFF111111) else Color.White,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                            Text(
                                text = linkUpShareTitleStr,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = sectionHeaderColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = {
                                    ShareSoundManager.playClick()
                                    onOpenTool?.invoke("linkup_share_send")
                                },
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (isGolden) com.example.ui.theme.GoldenPrimary else Color(0xFF2563EB),
                                    contentColor = if (isGolden) Color(0xFF111111) else Color.White
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("explore_linkup_share_send_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.Send,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = linkUpSendStr,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            Button(
                                onClick = {
                                    ShareSoundManager.playClick()
                                    onOpenTool?.invoke("linkup_share_receive")
                                },
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (isGolden) Color(0xFF1F2937) else proEmerald,
                                    contentColor = if (isGolden) com.example.ui.theme.GoldenPrimary else Color.White
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("explore_linkup_share_receive_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Download,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = linkUpReceiveStr,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        // =========================================================================
        // 3. STORAGE INSIGHTS (Internal, SD Card, Cloud Storage — NEVER combined)
        // =========================================================================
        if (showStorageInsightsCard) {
            item(key = "explore_storage_insights_widget") {
                StorageInsightsWidgetCard(
                    insights = resolvedInsights,
                    cardBg = cardBg,
                    cardBorder = cardBorder,
                    innerTileBg = innerTileBg,
                    innerBorder = innerBorder,
                    sectionHeaderColor = sectionHeaderColor,
                    subtextColor = subtextColor,
                    brandBlue = brandBlue,
                    proEmerald = proEmerald,
                    warnAmber = warnAmber,
                    onOpenStorageAnalyzer = {
                        ShareSoundManager.playClick()
                        onOpenStorageDashboard()
                    },
                    onOpenCloudAccounts = {
                        ShareSoundManager.playClick()
                        onOpenTool?.invoke("quick_cloud_storage")
                    },
                    onRefresh = onRefreshStorageInsights
                )
            }
        }

        // =========================================================================
        // 4. SMART FILE DISCOVERY (5 Independent Pages)
        // =========================================================================
        if (showSmartDiscoveryCard) {
            item(key = "explore_smart_discovery_widget") {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = cardBg),
                    border = CardDefaults.outlinedCardBorder().copy(
                        brush = Brush.linearGradient(listOf(cardBorder, cardBorder.copy(alpha = 0.6f)))
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("explore_smart_discovery_card")
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(RoundedCornerShape(7.dp))
                                    .background(brandBlue),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Explore,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = stringResource(R.string.explore_smart_discovery_title),
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = sectionHeaderColor
                                )
                                Text(
                                    text = stringResource(R.string.explore_smart_discovery_subtitle),
                                    fontSize = 11.sp,
                                    color = subtextColor
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            matchingDiscovery.forEach { entry ->
                                val entryTitle = stringResource(entry.titleRes)
                                val entryDesc = stringResource(entry.descriptionRes)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(innerTileBg)
                                        .border(0.8.dp, innerBorder, RoundedCornerShape(14.dp))
                                        .clickable {
                                            ShareSoundManager.playClick()
                                            entry.onClick()
                                        }
                                        .padding(horizontal = 12.dp, vertical = 10.dp)
                                        .testTag(entry.testTag),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(38.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(entry.badgeColor.copy(alpha = 0.16f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = entry.icon,
                                            contentDescription = entryTitle,
                                            tint = entry.badgeColor,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }

                                    Spacer(modifier = Modifier.width(12.dp))

                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = entryTitle,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = sectionHeaderColor,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = entryDesc,
                                            fontSize = 11.sp,
                                            color = subtextColor,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }

                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.ArrowForwardIos,
                                        contentDescription = stringResource(R.string.explore_open_tool_desc, entryTitle),
                                        tint = subtextColor,
                                        modifier = Modifier.size(13.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // =========================================================================
    // DIALOG: QUICK CREATE TASK + DAILY STATS + COMPLETED VIEW
    // =========================================================================
    if (showCreateTaskDialog) {
        TaskEditorDialog(
            initialTask = null,
            initialDate = selectedTaskDate,
            onDismiss = { showCreateTaskDialog = false },
            onSave = { title, description, dueAtMillis, hasDueTime, priority, reminderEnabled, reminderAtMillis, repeatRule ->
                if (onCreateTask != null) {
                    onCreateTask(
                        title,
                        description,
                        dueAtMillis,
                        hasDueTime,
                        priority,
                        reminderEnabled,
                        reminderAtMillis,
                        repeatRule
                    )
                } else {
                    onAddTask?.invoke(title, description)
                }
                showCreateTaskDialog = false
            },
            onSaveFull = { item ->
                if (onCreateTaskFull != null) {
                    onCreateTaskFull(item)
                } else if (onCreateTask != null) {
                    onCreateTask(
                        item.title,
                        item.description,
                        item.dueAtMillis,
                        item.hasDueTime,
                        item.priority,
                        item.reminderEnabled,
                        item.reminderAtMillis,
                        item.repeatRule
                    )
                } else {
                    onAddTask?.invoke(item.title, item.description)
                }
                showCreateTaskDialog = false
            }
        )
    }

    if (showDailyStatsDialog) {
        DailyTaskStatsDialog(
            stats = selectedDateStats,
            locale = activeLocale,
            onDismiss = { showDailyStatsDialog = false }
        )
    }

    if (showCompletedTasksDialog) {
        CompletedTasksDialog(
            selectedDate = selectedTaskDate,
            completedTasks = selectedDateTasks.filter { it.isCompleted },
            locale = activeLocale,
            onDismiss = { showCompletedTasksDialog = false },
            onToggleComplete = { target -> onToggleTaskComplete?.invoke(target) },
            onOpenTask = { target -> onOpenTaskDetails(target) }
        )
    }
}

@Composable
private fun StorageInsightsWidgetCard(
    insights: StorageInsightsSummary,
    cardBg: Color,
    cardBorder: Color,
    innerTileBg: Color,
    innerBorder: Color,
    sectionHeaderColor: Color,
    subtextColor: Color,
    brandBlue: Color,
    proEmerald: Color,
    warnAmber: Color,
    onOpenStorageAnalyzer: () -> Unit,
    onOpenCloudAccounts: () -> Unit,
    onRefresh: (() -> Unit)?
) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = cardBg),
        border = CardDefaults.outlinedCardBorder().copy(
            brush = Brush.linearGradient(listOf(cardBorder, cardBorder.copy(alpha = 0.6f)))
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("explore_storage_insights_card")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Card Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(RoundedCornerShape(7.dp))
                            .background(brandBlue),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.PieChart,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = stringResource(R.string.explore_storage_insights_title),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = sectionHeaderColor
                        )
                        Text(
                            text = stringResource(R.string.explore_storage_insights_subtitle),
                            fontSize = 11.sp,
                            color = subtextColor
                        )
                    }
                }

                if (onRefresh != null) {
                    IconButton(
                        onClick = {
                            ShareSoundManager.playClick()
                            onRefresh()
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("explore_storage_refresh_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = stringResource(R.string.explore_refresh_storage_insights),
                            tint = brandBlue,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            // 1. INTERNAL STORAGE SECTION
            val internal = insights.internalStorage
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(innerTileBg)
                    .border(0.8.dp, innerBorder, RoundedCornerShape(14.dp))
                    .clickable(onClick = onOpenStorageAnalyzer)
                    .padding(12.dp)
                    .testTag("explore_storage_internal_section"),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.PhoneAndroid,
                            contentDescription = null,
                            tint = brandBlue,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.explore_internal_storage),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = sectionHeaderColor
                        )
                    }
                    if (internal.isAvailable && internal.totalBytes > 0L) {
                        Text(
                            text = stringResource(R.string.explore_percent_used, (internal.usedRatio * 100f).toInt()),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = brandBlue
                        )
                    }
                }

                if (internal.isAvailable && internal.totalBytes > 0L) {
                    LinearProgressIndicator(
                        progress = { internal.usedRatio },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(CircleShape),
                        color = brandBlue,
                        trackColor = cardBorder.copy(alpha = 0.6f)
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = stringResource(R.string.explore_used_bytes, StorageDevice.formatBytes(internal.usedBytes)),
                            fontSize = 11.sp,
                            color = sectionHeaderColor,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = stringResource(
                                R.string.explore_free_total_bytes,
                                StorageDevice.formatBytes(internal.availableBytes),
                                StorageDevice.formatBytes(internal.totalBytes)
                            ),
                            fontSize = 11.sp,
                            color = subtextColor
                        )
                    }

                    val nonZeroCategories = internal.categoryBreakdown.entries
                        .filter { it.value > 0L }
                        .sortedByDescending { it.value }
                        .take(5)
                    if (nonZeroCategories.isNotEmpty()) {
                        HorizontalDivider(color = cardBorder.copy(alpha = 0.5f))
                        CategoryBreakdownWrap(
                            breakdown = nonZeroCategories,
                            counts = internal.categoryCounts,
                            textColor = sectionHeaderColor,
                            subtextColor = subtextColor
                        )
                    } else {
                        Text(
                            text = if (insights.hasStoragePermission) stringResource(R.string.explore_no_indexed_categories)
                            else stringResource(R.string.explore_grant_perm_analyze),
                            fontSize = 10.sp,
                            color = subtextColor
                        )
                    }
                } else {
                    Text(
                        text = stringResource(R.string.explore_internal_metrics_unavailable),
                        fontSize = 11.sp,
                        color = subtextColor
                    )
                }
            }

            // 2. SD CARD SECTION
            val sd = insights.sdCard
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(innerTileBg)
                    .border(0.8.dp, innerBorder, RoundedCornerShape(14.dp))
                    .padding(12.dp)
                    .testTag("explore_storage_sdcard_section"),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.SdStorage,
                            contentDescription = null,
                            tint = if (sd.isDetected && sd.isMounted) proEmerald else subtextColor,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = sd.volumeLabel.ifBlank { stringResource(R.string.explore_sd_card) },
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = sectionHeaderColor
                        )
                    }
                    Text(
                        text = when {
                            sd.isDetected && sd.isMounted && sd.totalBytes > 0L -> stringResource(R.string.explore_percent_used, (sd.usedRatio * 100f).toInt())
                            sd.isDetected && !sd.isMounted -> stringResource(R.string.explore_status_unmounted)
                            sd.isDetected && !sd.isReadable -> stringResource(R.string.explore_status_restricted)
                            else -> stringResource(R.string.explore_status_absent)
                        },
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (sd.isDetected && sd.isMounted) proEmerald else subtextColor
                    )
                }

                if (sd.isDetected && sd.isMounted && sd.totalBytes > 0L) {
                    LinearProgressIndicator(
                        progress = { sd.usedRatio },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(CircleShape),
                        color = proEmerald,
                        trackColor = cardBorder.copy(alpha = 0.6f)
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = stringResource(R.string.explore_used_bytes, StorageDevice.formatBytes(sd.usedBytes)),
                            fontSize = 11.sp,
                            color = sectionHeaderColor,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = stringResource(
                                R.string.explore_free_total_bytes,
                                StorageDevice.formatBytes(sd.availableBytes),
                                StorageDevice.formatBytes(sd.totalBytes)
                            ),
                            fontSize = 11.sp,
                            color = subtextColor
                        )
                    }
                    val sdCategories = sd.categoryBreakdown.entries
                        .filter { it.value > 0L }
                        .sortedByDescending { it.value }
                        .take(4)
                    if (sdCategories.isNotEmpty()) {
                        HorizontalDivider(color = cardBorder.copy(alpha = 0.5f))
                        CategoryBreakdownWrap(
                            breakdown = sdCategories,
                            counts = sd.categoryCounts,
                            textColor = sectionHeaderColor,
                            subtextColor = subtextColor
                        )
                    }
                } else {
                    Text(
                        text = sd.statusMessage,
                        fontSize = 11.sp,
                        color = subtextColor
                    )
                }
            }

            // 3. CLOUD STORAGE SECTION (Connected Accounts Only)
            val connectedCloudAccounts = remember(insights.cloudAccounts) {
                insights.cloudAccounts.filter { it.isConnected }
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(innerTileBg)
                    .border(0.8.dp, innerBorder, RoundedCornerShape(14.dp))
                    .clickable(onClick = onOpenCloudAccounts)
                    .padding(12.dp)
                    .testTag("explore_storage_cloud_section"),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = if (connectedCloudAccounts.isNotEmpty()) Icons.Default.Cloud else Icons.Default.CloudOff,
                            contentDescription = null,
                            tint = if (connectedCloudAccounts.isNotEmpty()) brandBlue else subtextColor,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.explore_cloud_storage),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = sectionHeaderColor
                        )
                    }
                    Text(
                        text = if (connectedCloudAccounts.isEmpty()) stringResource(R.string.explore_cloud_not_connected)
                        else stringResource(R.string.explore_cloud_connected_count, connectedCloudAccounts.size),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (connectedCloudAccounts.isEmpty()) subtextColor else proEmerald
                    )
                }

                if (connectedCloudAccounts.isEmpty()) {
                    Text(
                        text = stringResource(R.string.explore_no_cloud_accounts),
                        fontSize = 11.sp,
                        color = subtextColor
                    )
                } else {
                    connectedCloudAccounts.forEachIndexed { idx, cloud ->
                        CloudAccountInsightRow(
                            cloud = cloud,
                            sectionHeaderColor = sectionHeaderColor,
                            subtextColor = subtextColor,
                            cardBorder = cardBorder,
                            proEmerald = proEmerald,
                            warnAmber = warnAmber
                        )
                        if (idx < connectedCloudAccounts.lastIndex) {
                            HorizontalDivider(color = cardBorder.copy(alpha = 0.45f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CloudAccountInsightRow(
    cloud: CloudStorageInsight,
    sectionHeaderColor: Color,
    subtextColor: Color,
    cardBorder: Color,
    proEmerald: Color,
    warnAmber: Color
) {
    val providerColor = Color(cloud.provider.brandColorHex)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("explore_cloud_account_${cloud.id}"),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(providerColor)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Column {
                    Text(
                        text = "${cloud.provider.displayName} • ${cloud.accountName}",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = sectionHeaderColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val subtitle = buildString {
                        if (cloud.accountEmail.isNotBlank()) {
                            append(cloud.accountEmail)
                            append(" • ")
                        }
                        append(cloud.statusLabel)
                        if (cloud.lastSyncLabel.isNotBlank()) {
                            append(" (${cloud.lastSyncLabel})")
                        }
                    }
                    Text(
                        text = subtitle,
                        fontSize = 10.sp,
                        color = subtextColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (cloud.hasQuotaMetadata && cloud.totalQuotaBytes > 0L) {
                Text(
                    text = "${(cloud.usedRatio * 100f).toInt()}%",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = providerColor
                )
            }
        }

        if (cloud.hasQuotaMetadata && cloud.totalQuotaBytes > 0L) {
            LinearProgressIndicator(
                progress = { cloud.usedRatio },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .clip(CircleShape),
                color = providerColor,
                trackColor = cardBorder.copy(alpha = 0.55f)
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = stringResource(R.string.explore_used_bytes, StorageDevice.formatBytes(cloud.usedBytes)),
                    fontSize = 10.sp,
                    color = sectionHeaderColor
                )
                Text(
                    text = stringResource(
                        R.string.explore_free_quota_bytes,
                        StorageDevice.formatBytes(cloud.availableBytes),
                        StorageDevice.formatBytes(cloud.totalQuotaBytes)
                    ),
                    fontSize = 10.sp,
                    color = subtextColor
                )
            }
        } else {
            Text(
                text = stringResource(R.string.explore_connected_no_quota),
                fontSize = 10.sp,
                color = if (cloud.isConnected) proEmerald else warnAmber
            )
        }
    }
}

@Composable
private fun CategoryBreakdownWrap(
    breakdown: List<Map.Entry<FileCategory, Long>>,
    counts: Map<FileCategory, Int>,
    textColor: Color,
    subtextColor: Color
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        breakdown.forEach { (category, bytes) ->
            val count = counts[category] ?: 0
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(categoryColor(category))
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = category.displayName,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = textColor
                    )
                    if (count > 0) {
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "($count)",
                            fontSize = 10.sp,
                            color = subtextColor
                        )
                    }
                }
                Text(
                    text = StorageDevice.formatBytes(bytes),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = subtextColor
                )
            }
        }
    }
}

private fun categoryColor(category: FileCategory): Color {
    return when (category) {
        FileCategory.VIDEOS -> Color(0xFFF43F5E)
        FileCategory.IMAGES -> Color(0xFF06B6D4)
        FileCategory.AUDIO -> Color(0xFF8B5CF6)
        FileCategory.DOCUMENTS -> Color(0xFF3B82F6)
        FileCategory.PDF -> Color(0xFFEF4444)
        FileCategory.ARCHIVES -> Color(0xFFF59E0B)
        FileCategory.APK, FileCategory.APPLICATIONS -> Color(0xFF10B981)
        FileCategory.DOWNLOADS -> Color(0xFF14B8A6)
        else -> Color(0xFF64748B)
    }
}

private fun formatTimestamp(millis: Long): String {
    val now = System.currentTimeMillis()
    val diff = now - millis
    val oneHour = 60 * 60 * 1000L
    val oneDay = 24 * oneHour
    return when {
        diff < 60 * 1000L -> "Just now"
        diff < oneHour -> "${diff / (60 * 1000L)}m ago"
        diff < oneDay -> {
            val sdf = SimpleDateFormat("h:mm a", Locale.getDefault())
            "Today, ${sdf.format(Date(millis))}"
        }
        diff < 2 * oneDay -> "Yesterday"
        else -> {
            val sdf = SimpleDateFormat("MMM d", Locale.getDefault())
            sdf.format(Date(millis))
        }
    }
}
