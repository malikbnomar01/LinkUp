package com.example.ui.screens

import android.content.Context
import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.material.icons.automirrored.filled.ArrowForwardIos
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Assignment
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Diamond
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.EventNote
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import coil.compose.AsyncImage
import com.example.R
import com.example.data.local.ExploreRepository
import com.example.data.local.VaultManager
import com.example.data.model.DailyProverb
import com.example.data.model.DailyProverbsCatalog
import com.example.data.model.ExploreActivityRecord
import com.example.data.model.ExploreShortcutConfig
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.data.model.NoteItem
import com.example.data.model.StorageDevice
import com.example.share.util.ShareSoundManager
import com.example.ui.search.UnifiedSearchEmptyState
import com.example.ui.search.UnifiedSearchMatcher
import com.example.ui.search.UnifiedSearchTypeFilter
import com.example.ui.theme.DarkPrimaryBackground
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class ExplorePictureItem(
    val id: String,
    val title: String,
    val drawableRes: Int? = null,
    val fileItem: FileItem? = null
)

/**
 * LinkUp — Explore Page (Complete Architecture & Specification Implementation)
 *
 * Ordered sections:
 * 1. Daily Proverbs (Replaces old advertisement area, displays 365 offline daily wisdoms)
 * 2. My Shortcuts (Analyzer, ZIP, Vault, Add — customizable, persistent, respects expiration)
 * 3. Side-by-Side Dual Media: Music Player (with progress & track info) & Video Player (exactly 4 controls)
 * 4. Latest Pictures (Horizontal swipeable gallery, full-screen viewer)
 * 5. Block Note Tasks (Premium-only: Hidden for Free, Locked for Expired, Synced for Active Premium)
 * 6. Recent Activity (Real LinkUp operations with Done/Failed status, Free 24h vs Pro 7d limits)
 */
@OptIn(ExperimentalMaterial3Api::class)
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
    musicUiState: com.example.data.music.MusicUiState? = null,
    onMusicPrevious: (() -> Unit)? = null,
    onMusicNext: (() -> Unit)? = null,
    externalSearchQuery: String = "",
    externalTypeFilter: UnifiedSearchTypeFilter = UnifiedSearchTypeFilter.ALL,
    onClearExternalSearch: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val isDark = MaterialTheme.colorScheme.background == DarkPrimaryBackground

    // Central Vault/Subscription State: "PREMIUM", "FREE", "EXPIRED"
    val actualVaultManager = remember { vaultManager ?: VaultManager(context) }
    val subscriptionStatus = actualVaultManager.getSubscriptionStatus()
    val isPremiumActive = subscriptionStatus == "PREMIUM"
    val isSubscriptionExpired = subscriptionStatus == "EXPIRED"
    val isFreeUser = subscriptionStatus == "FREE"

    // Explore Repository
    val exploreRepo = remember { ExploreRepository(context) }
    var currentShortcuts by remember { mutableStateOf(exploreRepo.getSavedShortcuts()) }
    val activities = remember(subscriptionStatus) { exploreRepo.getActivities(isPremiumActive) }

    // Colors matching LinkUp Glassmorphism / Modern Design
    val cardBg = if (isDark) Color(0xFF071426).copy(alpha = 0.92f) else Color(0xFFFFFFFF)
    val cardBorder = if (isDark) Color(0xFF142B4E) else Color(0xFFE2E8F0)
    val sectionHeaderColor = if (isDark) Color.White else Color(0xFF0F172A)
    val subtextColor = if (isDark) Color(0xFF94A3B8) else Color(0xFF64748B)
    val brandBlue = Color(0xFF0284C7)
    val proEmerald = Color(0xFF10B981)

    // Daily Proverb Data (Offline, 365 Days)
    val todayProverb = remember { DailyProverbsCatalog.getToday() }

    // Active Modals State
    var showProverbsDialog by remember { mutableStateOf(false) }
    var showShortcutsSheet by remember { mutableStateOf(false) }
    var selectedPictureForViewer by remember { mutableStateOf<ExplorePictureItem?>(null) }
    var showAllActivitySheet by remember { mutableStateOf(false) }
    var selectedActivityDetail by remember { mutableStateOf<ExploreActivityRecord?>(null) }

    // Media states
    var isMusicPlaying by remember { mutableStateOf(isPlayingAudio) }
    var musicProgress by remember { mutableStateOf(0.42f) }
    var isVideoPlaying by remember { mutableStateOf(false) }
    var isVideoMuted by remember { mutableStateOf(false) }

    // Pictures Data (Accessible storage + bundled high-res images)
    val accessibleImages = remember(recentFiles) {
        val storagePics = recentFiles.filter { it.category == FileCategory.IMAGES }.take(3).mapIndexed { idx, file ->
            ExplorePictureItem(id = "stored_$idx", title = file.name, fileItem = file)
        }
        val fallbackPics = listOf(
            ExplorePictureItem("p1", "Mountain Summit", R.drawable.img_pic_mountain),
            ExplorePictureItem("p2", "Santorini Vista", R.drawable.img_pic_santorini),
            ExplorePictureItem("p3", "Sunset Horizon", R.drawable.img_pic_sunset_beach)
        )
        if (storagePics.isNotEmpty()) storagePics + fallbackPics else fallbackPics
    }
    var pictureIndex by remember { mutableIntStateOf(0) }

    // Tasks Data (Synchronized with real Notes from repository)
    val displayTasks = remember(notes) {
        if (notes.isNotEmpty()) {
            notes.take(4).map { note ->
                ExploreTaskItem(
                    id = note.id.toString(),
                    title = note.title,
                    dateOrStatus = formatTimestamp(note.createdTimestamp),
                    isCompleted = note.isDone,
                    isCalendar = false,
                    originalNote = note
                )
            }
        } else {
            listOf(
                ExploreTaskItem("1", "Finish project documentation", "Oct 30, 2026", false, isCalendar = true),
                ExploreTaskItem("2", "Review important notes", "Nov 10, 2026", false),
                ExploreTaskItem("3", "Prepare upcoming tasks", "Nov 5, 2026", false),
                ExploreTaskItem("4", "Buy groceries & equipment", "Today", true)
            )
        }
    }
    val tasksState = remember(displayTasks) { mutableStateListOf(*displayTasks.toTypedArray()) }

    val isSearchFiltering = externalSearchQuery.isNotBlank() || externalTypeFilter != UnifiedSearchTypeFilter.ALL
    val showProverbCard = !isSearchFiltering || (
        externalTypeFilter == UnifiedSearchTypeFilter.ALL &&
            UnifiedSearchMatcher.matchesAnyField(externalSearchQuery, todayProverb.proverb, todayProverb.meaning, "Daily Wisdom")
        )
    val matchingShortcuts = if (!isSearchFiltering) currentShortcuts
    else if (externalTypeFilter == UnifiedSearchTypeFilter.ALL) currentShortcuts.filter {
        UnifiedSearchMatcher.matchesAnyField(externalSearchQuery, it.title, it.toolId)
    } else emptyList()
    val showShortcutsCard = !isSearchFiltering || matchingShortcuts.isNotEmpty() ||
        (externalTypeFilter == UnifiedSearchTypeFilter.ALL && UnifiedSearchMatcher.matchesQuery("My Shortcuts", externalSearchQuery))

    val activeMusicTrackTitle = musicUiState?.currentTrack?.title ?: musicUiState?.allTracks?.firstOrNull()?.title ?: "Music Player"
    val activeMusicArtist = musicUiState?.currentTrack?.artist ?: "Music"
    val showMusicCard = !isSearchFiltering || (
        (externalTypeFilter == UnifiedSearchTypeFilter.ALL || externalTypeFilter == UnifiedSearchTypeFilter.MUSIC) &&
            UnifiedSearchMatcher.matchesAnyField(externalSearchQuery, activeMusicTrackTitle, activeMusicArtist, "Music Player")
        )
    val showVideoCard = !isSearchFiltering || (
        (externalTypeFilter == UnifiedSearchTypeFilter.ALL || externalTypeFilter == UnifiedSearchTypeFilter.VIDEOS) &&
            UnifiedSearchMatcher.matchesAnyField(externalSearchQuery, "Video Player", "Nature Wonders", "Travel Channel")
        )
    val showMediaRow = showMusicCard || showVideoCard

    val matchingPictures = if (!isSearchFiltering) accessibleImages
    else if (externalTypeFilter == UnifiedSearchTypeFilter.ALL || externalTypeFilter == UnifiedSearchTypeFilter.IMAGES) {
        accessibleImages.filter { UnifiedSearchMatcher.matchesQuery(it.title, externalSearchQuery) }
    } else emptyList()
    val showPicturesCard = !isSearchFiltering || matchingPictures.isNotEmpty()

    val matchingTasks = if (!isSearchFiltering) tasksState
    else if (externalTypeFilter == UnifiedSearchTypeFilter.ALL || externalTypeFilter == UnifiedSearchTypeFilter.DOCUMENTS) {
        tasksState.filter { UnifiedSearchMatcher.matchesAnyField(externalSearchQuery, it.title, it.dateOrStatus) }
    } else emptyList()
    val showTasksCard = !isFreeUser && (!isSearchFiltering || matchingTasks.isNotEmpty())

    val matchingActivities = if (!isSearchFiltering) activities
    else if (externalTypeFilter == UnifiedSearchTypeFilter.ALL) {
        activities.filter { UnifiedSearchMatcher.matchesAnyField(externalSearchQuery, it.action, it.fileName) }
    } else {
        activities.filter { act ->
            val ext = act.fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
            val matchesFilter = when (externalTypeFilter) {
                UnifiedSearchTypeFilter.MUSIC -> ext in setOf("mp3", "m4a", "aac", "flac", "wav", "ogg")
                UnifiedSearchTypeFilter.VIDEOS -> ext in setOf("mp4", "mkv", "avi", "mov", "webm")
                UnifiedSearchTypeFilter.IMAGES -> ext in setOf("jpg", "jpeg", "png", "gif", "webp")
                UnifiedSearchTypeFilter.DOCUMENTS -> ext in setOf("pdf", "doc", "docx", "txt", "rtf")
                UnifiedSearchTypeFilter.FOLDERS -> ext.isEmpty()
                UnifiedSearchTypeFilter.ALL -> true
            }
            matchesFilter && UnifiedSearchMatcher.matchesAnyField(externalSearchQuery, act.action, act.fileName)
        }
    }
    val showActivityCard = !isSearchFiltering || matchingActivities.isNotEmpty()

    val hasAnySearchMatch = showProverbCard || showShortcutsCard || showMediaRow || showPicturesCard || showTasksCard || showActivityCard

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("explore_screen"),
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (isSearchFiltering && !hasAnySearchMatch) {
            item {
                UnifiedSearchEmptyState(
                    query = externalSearchQuery,
                    onClearSearch = onClearExternalSearch,
                    testTag = "explore_search_empty_state"
                )
            }
        }
        // =========================================================================
        // 1. DAILY PROVERBS WIDGET (Replaces old advertisement area)
        // Keeps original background gradient, size, shape, and position.
        // =========================================================================
        if (showProverbCard) {
            item {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = Color.Transparent),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("explore_daily_proverbs_widget")
                    .clickable {
                        ShareSoundManager.playClick()
                        showProverbsDialog = true
                    }
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.horizontalGradient(
                                if (isDark) {
                                    listOf(Color(0xFF082245), Color(0xFF0A3B74), Color(0xFF0369A1))
                                } else {
                                    listOf(Color(0xFF0284C7), Color(0xFF0091EA), Color(0xFF00B4D8))
                                }
                            )
                        )
                        .border(
                            width = 1.dp,
                            color = if (isDark) Color(0xFF00D4FF).copy(alpha = 0.35f) else Color.White.copy(alpha = 0.45f),
                            shape = RoundedCornerShape(20.dp)
                        )
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                ) {
                    Column {
                        // Top Row: ☀️ DAILY WISDOM pill & DAY 001 / 365
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color.White.copy(alpha = 0.22f))
                                    .border(0.5.dp, Color.White.copy(alpha = 0.5f), RoundedCornerShape(6.dp))
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Default.WbSunny,
                                        contentDescription = null,
                                        tint = Color(0xFFFBBF24),
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "DAILY WISDOM",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = Color.White,
                                        letterSpacing = 0.5.sp
                                    )
                                }
                            }

                            // Day counter pill matching original banner
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color.White.copy(alpha = 0.18f))
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = "DAY %03d / 365".format(todayProverb.dayOfYear),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(6.dp))

                        // Main body row: Proverb on left, 3D Illustration on right
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 8.dp)
                            ) {
                                Text(
                                    text = "${todayProverb.emoji} ${todayProverb.proverb}",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    lineHeight = 19.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(
                                    text = todayProverb.meaning,
                                    fontSize = 11.sp,
                                    color = Color.White.copy(alpha = 0.9f),
                                    lineHeight = 15.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.height(10.dp))

                                // "Read Reflection" pill button matching original banner "Learn More"
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(Color.White.copy(alpha = 0.22f))
                                        .border(1.dp, Color.White.copy(alpha = 0.6f), RoundedCornerShape(16.dp))
                                        .clickable {
                                            ShareSoundManager.playClick()
                                            showProverbsDialog = true
                                        }
                                        .padding(horizontal = 14.dp, vertical = 6.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = "Read Reflection",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.ArrowForwardIos,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(9.dp)
                                        )
                                    }
                                }
                            }

                            // 3D Graphic matching original banner
                            AsyncImage(
                                model = R.drawable.img_promo_megaphone,
                                contentDescription = "Daily Inspiration Graphic",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .size(76.dp)
                                    .clip(RoundedCornerShape(12.dp))
                            )
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        // Carousel indicator dots from original banner
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            repeat(3) { index ->
                                val isActive = index == 0
                                Box(
                                    modifier = Modifier
                                        .padding(horizontal = 2.dp)
                                        .size(width = if (isActive) 12.dp else 5.dp, height = 5.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (isActive) Color.White else Color.White.copy(alpha = 0.4f)
                                        )
                                )
                            }
                        }
                    }
                }
            }
        }
        }

        // =========================================================================
        // 2. MY SHORTCUTS WIDGET
        // Analyzer | ZIP | Vault | Add
        // Customizable, saves user configuration, expired premium shortcuts locked.
        // Background click opens Shortcut Management.
        // =========================================================================
        if (showShortcutsCard) {
            item {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = cardBg),
                border = CardDefaults.outlinedCardBorder().copy(
                    brush = Brush.linearGradient(listOf(cardBorder, cardBorder.copy(alpha = 0.6f)))
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("explore_my_shortcuts_widget")
                    .clickable {
                        ShareSoundManager.playClick()
                        showShortcutsSheet = true
                    }
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    // Header
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(24.dp)
                                    .clip(CircleShape)
                                    .background(brandBlue),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Shield,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "My Shortcuts",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = sectionHeaderColor
                            )
                        }

                        // Customize / Premium Pill
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(brandBlue.copy(alpha = 0.12f))
                                .clickable {
                                    ShareSoundManager.playClick()
                                    showShortcutsSheet = true
                                }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Icon(
                                imageVector = if (isPremiumActive) Icons.Default.AutoFixHigh else Icons.Default.Diamond,
                                contentDescription = null,
                                tint = brandBlue,
                                modifier = Modifier.size(12.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = if (isPremiumActive) "Customize" else "Premium",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = brandBlue
                            )
                            Spacer(modifier = Modifier.width(2.dp))
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowForwardIos,
                                contentDescription = null,
                                tint = brandBlue,
                                modifier = Modifier.size(9.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Shortcuts Horizontal Row (including + Add button)
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(horizontal = 2.dp)
                    ) {
                        items(matchingShortcuts) { shortcut ->
                            val isLocked = shortcut.isPremium && isSubscriptionExpired
                            val itemCardBg = if (isDark) Color(0xFF0F2038) else Color(0xFFF8FAFC)
                            val itemBorder = if (isDark) Color(0xFF1E3A8A) else Color(0xFFE2E8F0)
                            val iconVector = getIconForShortcut(shortcut.iconName)

                            Column(
                                modifier = Modifier
                                    .width(68.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(itemCardBg)
                                    .border(0.8.dp, itemBorder, RoundedCornerShape(14.dp))
                                    .clickable {
                                        ShareSoundManager.playClick()
                                        if (isLocked) {
                                            onOpenPremium?.invoke()
                                        } else {
                                            onOpenTool?.invoke(shortcut.toolId)
                                        }
                                    }
                                    .padding(vertical = 10.dp, horizontal = 4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(Color(shortcut.badgeColorHex)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = iconVector,
                                        contentDescription = shortcut.title,
                                        tint = Color.White,
                                        modifier = Modifier.size(19.dp)
                                    )

                                    if (isLocked) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .background(Color.Black.copy(alpha = 0.5f)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Lock,
                                                contentDescription = "Locked",
                                                tint = Color(0xFFF59E0B),
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.height(6.dp))

                                Text(
                                    text = shortcut.title,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (isLocked) subtextColor else sectionHeaderColor,
                                    textAlign = TextAlign.Center,
                                    lineHeight = 12.sp,
                                    maxLines = 2
                                )
                            }
                        }

                        // Add Shortcut Button
                        item {
                            val itemCardBg = if (isDark) Color(0xFF0F2038).copy(alpha = 0.6f) else Color(0xFFF1F5F9)
                            val itemBorder = if (isDark) Color(0xFF1E3A8A).copy(alpha = 0.5f) else Color(0xFFCBD5E1)

                            Column(
                                modifier = Modifier
                                    .width(68.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(itemCardBg)
                                    .border(1.dp, itemBorder, RoundedCornerShape(14.dp))
                                    .clickable {
                                        ShareSoundManager.playClick()
                                        showShortcutsSheet = true
                                    }
                                    .padding(vertical = 10.dp, horizontal = 4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(brandBlue.copy(alpha = 0.15f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Add,
                                        contentDescription = "Add shortcut",
                                        tint = brandBlue,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = "Add\nTool",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = brandBlue,
                                    textAlign = TextAlign.Center,
                                    lineHeight = 12.sp,
                                    maxLines = 2
                                )
                            }
                        }
                    }
                }
            }
        }
        }

        // =========================================================================
        // 3. MEDIA ROW: Side-by-Side Dual Players
        // Left: Music Player (Track, Artist, Progress, Previous/Play/Next) -> opens Full Music Player
        // Right: Video Player (Video Name, Channel, exactly 4 controls: Prev, Play, Next, Mute) -> opens Full Video Player
        // =========================================================================
        if (showMediaRow) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (showMusicCard) {
                    // Left: Music Player Card
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = cardBg),
                    border = CardDefaults.outlinedCardBorder().copy(
                        brush = Brush.linearGradient(listOf(cardBorder, cardBorder.copy(alpha = 0.6f)))
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("explore_music_player_card")
                        .clickable {
                            ShareSoundManager.playClick()
                            onOpenTool?.invoke("music_player")
                        }
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        // Header
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(22.dp)
                                        .clip(CircleShape)
                                        .background(brandBlue),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.MusicNote,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(13.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Music Player",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = sectionHeaderColor
                                )
                            }

                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                                contentDescription = "Active Session",
                                tint = if (isMusicPlaying) proEmerald else brandBlue,
                                modifier = Modifier.size(15.dp)
                            )
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        // Artwork & Track info
                        val activeTrack = musicUiState?.currentTrack ?: musicUiState?.allTracks?.firstOrNull()
                        val effectivePlaying = musicUiState?.isPlaying ?: isMusicPlaying
                        val effectiveProgress = if (musicUiState != null && musicUiState.durationMs > 0L) {
                            musicUiState.progressFraction
                        } else {
                            musicProgress
                        }
                        val posLabel = if (musicUiState != null && musicUiState.currentTrack != null) {
                            com.example.ui.screens.music.formatMusicDuration(musicUiState.positionMs)
                        } else {
                            "0:00"
                        }
                        val durLabel = if (activeTrack != null && (musicUiState?.durationMs ?: activeTrack.durationMs) > 0L) {
                            com.example.ui.screens.music.formatMusicDuration(
                                musicUiState?.durationMs?.takeIf { it > 0L } ?: activeTrack.durationMs
                            )
                        } else {
                            "0:00"
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            com.example.ui.screens.music.MusicArtworkImage(
                                artworkPath = activeTrack?.artworkCachePath,
                                contentDescription = activeTrack?.title ?: "Music Artwork",
                                size = 44.dp,
                                cornerRadius = 8.dp
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = activeTrack?.title ?: "No Track Playing",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = sectionHeaderColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = activeTrack?.artist ?: "Tap to browse songs",
                                    fontSize = 10.sp,
                                    color = subtextColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(6.dp))

                        // Playback Progress Bar (Shares session progress)
                        Column(modifier = Modifier.fillMaxWidth()) {
                            LinearProgressIndicator(
                                progress = { effectiveProgress },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(3.dp)
                                    .clip(CircleShape),
                                color = brandBlue,
                                trackColor = cardBorder.copy(alpha = 0.5f)
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(posLabel, fontSize = 8.sp, color = subtextColor)
                                Text(durLabel, fontSize = 8.sp, color = subtextColor)
                            }
                        }

                        Spacer(modifier = Modifier.height(6.dp))

                        // Exactly 3 Controls: Previous, Play/Pause, Next
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = {
                                    ShareSoundManager.playClick()
                                    if (onMusicPrevious != null) onMusicPrevious()
                                    else musicProgress = (musicProgress - 0.1f).coerceAtLeast(0f)
                                },
                                modifier = Modifier.size(24.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.SkipPrevious,
                                    contentDescription = "Previous Track",
                                    tint = sectionHeaderColor,
                                    modifier = Modifier.size(18.dp)
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(brandBlue)
                                    .clickable {
                                        ShareSoundManager.playClick()
                                        isMusicPlaying = !isMusicPlaying
                                        onToggleAudio()
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (effectivePlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                    contentDescription = "Play/Pause",
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                            }

                            IconButton(
                                onClick = {
                                    ShareSoundManager.playClick()
                                    if (onMusicNext != null) onMusicNext()
                                    else musicProgress = (musicProgress + 0.1f).coerceAtMost(1f)
                                },
                                modifier = Modifier.size(24.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.SkipNext,
                                    contentDescription = "Next Track",
                                    tint = sectionHeaderColor,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
                }

                if (showVideoCard) {
                // Right: Video Player Card (Exactly 4 controls: Previous, Play/Pause, Next, Mute/Unmute)
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = cardBg),
                    border = CardDefaults.outlinedCardBorder().copy(
                        brush = Brush.linearGradient(listOf(cardBorder, cardBorder.copy(alpha = 0.6f)))
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("explore_video_player_card")
                        .clickable {
                            ShareSoundManager.playClick()
                            onOpenTool?.invoke("video_player")
                        }
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        // Header
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(22.dp)
                                        .clip(CircleShape)
                                        .background(brandBlue),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.PlayArrow,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Video Player",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = sectionHeaderColor
                                )
                            }

                            // 4th control: Mute/Unmute in top corner
                            IconButton(
                                onClick = {
                                    ShareSoundManager.playClick()
                                    isVideoMuted = !isVideoMuted
                                },
                                modifier = Modifier.size(20.dp)
                            ) {
                                Icon(
                                    imageVector = if (isVideoMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                                    contentDescription = "Mute/Unmute",
                                    tint = if (isVideoMuted) Color(0xFFEF4444) else brandBlue,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        // Video Thumbnail & Channel info
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AsyncImage(
                                model = R.drawable.img_pic_mountain,
                                contentDescription = "Nature Wonders Video",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(8.dp))
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Nature Wonders",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = sectionHeaderColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Travel Channel",
                                    fontSize = 10.sp,
                                    color = subtextColor,
                                    maxLines = 1
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        // Controls: Exactly Previous, Play/Pause, Next (and Mute above totals 4 controls)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = { ShareSoundManager.playClick() },
                                modifier = Modifier.size(24.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.SkipPrevious,
                                    contentDescription = "Previous Video",
                                    tint = sectionHeaderColor,
                                    modifier = Modifier.size(18.dp)
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(brandBlue)
                                    .clickable {
                                        ShareSoundManager.playClick()
                                        isVideoPlaying = !isVideoPlaying
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (isVideoPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                    contentDescription = "Play/Pause Video",
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                            }

                            IconButton(
                                onClick = { ShareSoundManager.playClick() },
                                modifier = Modifier.size(24.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.SkipNext,
                                    contentDescription = "Next Video",
                                    tint = sectionHeaderColor,
                                    modifier = Modifier.size(18.dp)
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
        // 4. LATEST PICTURES
        // Horizontal swipeable browsing, opens photo viewer dialog, View All opens gallery.
        // Background click opens Image Gallery.
        // =========================================================================
        if (showPicturesCard) {
            item {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = cardBg),
                border = CardDefaults.outlinedCardBorder().copy(
                    brush = Brush.linearGradient(listOf(cardBorder, cardBorder.copy(alpha = 0.6f)))
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("explore_latest_pictures_card")
                    .clickable {
                        ShareSoundManager.playClick()
                        onOpenTool?.invoke("gallery")
                    }
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    // Header
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(24.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(brandBlue),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Image,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Latest Pictures",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = sectionHeaderColor
                            )
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.clickable {
                                ShareSoundManager.playClick()
                                onOpenTool?.invoke("gallery")
                            }
                        ) {
                            Text(
                                text = "View All",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = brandBlue
                            )
                            Spacer(modifier = Modifier.width(2.dp))
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowForwardIos,
                                contentDescription = null,
                                tint = brandBlue,
                                modifier = Modifier.size(10.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Swipeable Pictures Horizontal Row
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(horizontal = 2.dp)
                    ) {
                        items(matchingPictures) { pic ->
                            Box(
                                modifier = Modifier
                                    .width(105.dp)
                                    .height(76.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .border(1.dp, cardBorder, RoundedCornerShape(12.dp))
                                    .clickable {
                                        ShareSoundManager.playClick()
                                        selectedPictureForViewer = pic
                                    }
                            ) {
                                if (pic.drawableRes != null) {
                                    AsyncImage(
                                        model = pic.drawableRes,
                                        contentDescription = pic.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    // Stored picture item
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(Color(0xFF0F2038)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Image,
                                            contentDescription = pic.title,
                                            tint = brandBlue,
                                            modifier = Modifier.size(32.dp)
                                        )
                                    }
                                }

                                // Bottom label overlay
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .align(Alignment.BottomCenter)
                                        .background(Color.Black.copy(alpha = 0.55f))
                                        .padding(horizontal = 4.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = pic.title,
                                        fontSize = 9.sp,
                                        color = Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    // Swipe hint
                    Text(
                        text = "Swipe horizontally to browse • Tap to preview",
                        fontSize = 10.sp,
                        color = subtextColor,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
        }

        // =========================================================================
        // 5. BLOCK NOTE TASKS (Premium-only widget)
        // Hidden for Free users
        // Visible but locked when Premium expires
        // Available and synchronized with Block Note tool for Active Premium
        // Background click or View All Tasks opens Block Note tool
        // =========================================================================
        if (showTasksCard) {
            item {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = cardBg),
                    border = CardDefaults.outlinedCardBorder().copy(
                        brush = Brush.linearGradient(listOf(cardBorder, cardBorder.copy(alpha = 0.6f)))
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("explore_block_note_tasks_card")
                        .clickable {
                            ShareSoundManager.playClick()
                            if (isSubscriptionExpired) {
                                onOpenPremium?.invoke()
                            } else {
                                onOpenTool?.invoke("block_note")
                            }
                        }
                ) {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            // Header
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier = Modifier
                                            .size(24.dp)
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(brandBlue),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Assignment,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "Block Note Tasks",
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = sectionHeaderColor
                                    )
                                }

                                // Premium Tag / View All
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(
                                            if (isSubscriptionExpired) Color(0xFFF59E0B).copy(alpha = 0.15f)
                                            else proEmerald.copy(alpha = 0.15f)
                                        )
                                        .clickable {
                                            ShareSoundManager.playClick()
                                            if (isSubscriptionExpired) onOpenPremium?.invoke()
                                            else onOpenTool?.invoke("block_note")
                                        }
                                        .padding(horizontal = 8.dp, vertical = 4.dp)
                                ) {
                                    Icon(
                                        imageVector = if (isSubscriptionExpired) Icons.Default.Lock else Icons.Default.Diamond,
                                        contentDescription = null,
                                        tint = if (isSubscriptionExpired) Color(0xFFF59E0B) else proEmerald,
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = if (isSubscriptionExpired) "Expired" else "Premium",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isSubscriptionExpired) Color(0xFFF59E0B) else proEmerald
                                    )
                                    Spacer(modifier = Modifier.width(2.dp))
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.ArrowForwardIos,
                                        contentDescription = null,
                                        tint = if (isSubscriptionExpired) Color(0xFFF59E0B) else proEmerald,
                                        modifier = Modifier.size(9.dp)
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(12.dp))

                            // 2x2 Grid Layout for Tasks
                            val itemCardBg = if (isDark) Color(0xFF0C1D34) else Color(0xFFF8FAFC)
                            val itemBorder = if (isDark) Color(0xFF1B3860) else Color(0xFFE2E8F0)

                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (tasksState.size >= 2) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        TaskCardItem(
                                            task = tasksState[0],
                                            itemCardBg = itemCardBg,
                                            itemBorder = itemBorder,
                                            sectionHeaderColor = sectionHeaderColor,
                                            brandBlue = brandBlue,
                                            subtextColor = subtextColor,
                                            isDark = isDark,
                                            isLocked = isSubscriptionExpired,
                                            onToggle = {
                                                if (!isSubscriptionExpired) {
                                                    ShareSoundManager.playClick()
                                                    val updated = tasksState[0].copy(isCompleted = !tasksState[0].isCompleted)
                                                    tasksState[0] = updated
                                                    tasksState[0].originalNote?.let { onToggleNoteDone(it) }
                                                } else {
                                                    onOpenPremium?.invoke()
                                                }
                                            },
                                            modifier = Modifier.weight(1f)
                                        )

                                        TaskCardItem(
                                            task = tasksState[1],
                                            itemCardBg = itemCardBg,
                                            itemBorder = itemBorder,
                                            sectionHeaderColor = sectionHeaderColor,
                                            brandBlue = brandBlue,
                                            subtextColor = subtextColor,
                                            isDark = isDark,
                                            isLocked = isSubscriptionExpired,
                                            onToggle = {
                                                if (!isSubscriptionExpired) {
                                                    ShareSoundManager.playClick()
                                                    val updated = tasksState[1].copy(isCompleted = !tasksState[1].isCompleted)
                                                    tasksState[1] = updated
                                                    tasksState[1].originalNote?.let { onToggleNoteDone(it) }
                                                } else {
                                                    onOpenPremium?.invoke()
                                                }
                                            },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }

                                if (tasksState.size >= 4) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        TaskCardItem(
                                            task = tasksState[2],
                                            itemCardBg = itemCardBg,
                                            itemBorder = itemBorder,
                                            sectionHeaderColor = sectionHeaderColor,
                                            brandBlue = brandBlue,
                                            subtextColor = subtextColor,
                                            isDark = isDark,
                                            isLocked = isSubscriptionExpired,
                                            onToggle = {
                                                if (!isSubscriptionExpired) {
                                                    ShareSoundManager.playClick()
                                                    val updated = tasksState[2].copy(isCompleted = !tasksState[2].isCompleted)
                                                    tasksState[2] = updated
                                                    tasksState[2].originalNote?.let { onToggleNoteDone(it) }
                                                } else {
                                                    onOpenPremium?.invoke()
                                                }
                                            },
                                            modifier = Modifier.weight(1f)
                                        )

                                        TaskCardItem(
                                            task = tasksState[3],
                                            itemCardBg = itemCardBg,
                                            itemBorder = itemBorder,
                                            sectionHeaderColor = sectionHeaderColor,
                                            brandBlue = brandBlue,
                                            subtextColor = subtextColor,
                                            isDark = isDark,
                                            isLocked = isSubscriptionExpired,
                                            onToggle = {
                                                if (!isSubscriptionExpired) {
                                                    ShareSoundManager.playClick()
                                                    val updated = tasksState[3].copy(isCompleted = !tasksState[3].isCompleted)
                                                    tasksState[3] = updated
                                                    tasksState[3].originalNote?.let { onToggleNoteDone(it) }
                                                } else {
                                                    onOpenPremium?.invoke()
                                                }
                                            },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(10.dp))

                            // View All Tasks → Action
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        ShareSoundManager.playClick()
                                        if (isSubscriptionExpired) onOpenPremium?.invoke()
                                        else onOpenTool?.invoke("block_note")
                                    },
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "View All Tasks",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = brandBlue
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowForwardIos,
                                    contentDescription = null,
                                    tint = brandBlue,
                                    modifier = Modifier.size(10.dp)
                                )
                            }
                        }

                        // Expired Premium Overlay: Visible but locked
                        if (isSubscriptionExpired) {
                            Box(
                                modifier = Modifier
                                    .matchParentSize()
                                    .background(Color.Black.copy(alpha = 0.65f))
                                    .clickable {
                                        ShareSoundManager.playClick()
                                        onOpenPremium?.invoke()
                                    }
                                    .padding(16.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Icon(
                                        imageVector = Icons.Default.Lock,
                                        contentDescription = "Locked",
                                        tint = Color(0xFFF59E0B),
                                        modifier = Modifier.size(28.dp)
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = "Premium Expired",
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White
                                    )
                                    Text(
                                        text = "Renew subscription to manage Block Note tasks",
                                        fontSize = 11.sp,
                                        color = Color(0xFFCBD5E1),
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // =========================================================================
        // 6. RECENT ACTIVITY
        // Records actual operations across LinkUp with Done/Failed status.
        // Free/Expired limits to 24h, Premium extended to 7 days.
        // Clicking an event opens details and location.
        // Background click or View All Activity opens complete activity history.
        // =========================================================================
        if (showActivityCard) {
            item {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = cardBg),
                border = CardDefaults.outlinedCardBorder().copy(
                    brush = Brush.linearGradient(listOf(cardBorder, cardBorder.copy(alpha = 0.6f)))
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("explore_recent_activity_card")
                    .clickable {
                        ShareSoundManager.playClick()
                        showAllActivitySheet = true
                    }
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    // Header
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(24.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(brandBlue),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.History,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Recent Activity",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = sectionHeaderColor
                            )
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.clickable {
                                ShareSoundManager.playClick()
                                showAllActivitySheet = true
                            }
                        ) {
                            Text(
                                text = "View All",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = brandBlue
                            )
                            Spacer(modifier = Modifier.width(2.dp))
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowForwardIos,
                                contentDescription = null,
                                tint = brandBlue,
                                modifier = Modifier.size(10.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // Real activity events
                    val displayActivities = matchingActivities.take(3)
                    displayActivities.forEachIndexed { idx, activity ->
                        val itemIcon = getActivityIcon(activity.iconType)
                        val formattedTime = formatTimestamp(activity.timestampMillis)

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    ShareSoundManager.playClick()
                                    selectedActivityDetail = activity
                                }
                                .padding(vertical = 8.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // Square Blue Icon
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (activity.isSuccess) brandBlue else Color(0xFFEF4444)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = itemIcon,
                                    contentDescription = activity.action,
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                            }

                            Spacer(modifier = Modifier.width(10.dp))

                            // Action & filename
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = activity.action,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = sectionHeaderColor
                                )
                                Text(
                                    text = activity.fileName,
                                    fontSize = 11.sp,
                                    color = brandBlue,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            Spacer(modifier = Modifier.width(8.dp))

                            // Timestamp and Status Badge ("Done" or "Failed")
                            Column(horizontalAlignment = Alignment.End) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(
                                                if (activity.isSuccess) proEmerald.copy(alpha = 0.15f)
                                                else Color(0xFFEF4444).copy(alpha = 0.15f)
                                            )
                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = if (activity.isSuccess) "Done" else "Failed",
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (activity.isSuccess) proEmerald else Color(0xFFEF4444)
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.ArrowForwardIos,
                                        contentDescription = null,
                                        tint = subtextColor,
                                        modifier = Modifier.size(10.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = formattedTime,
                                    fontSize = 10.sp,
                                    color = subtextColor
                                )
                            }
                        }

                        if (idx < displayActivities.size - 1) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(0.6.dp)
                                    .background(cardBorder.copy(alpha = 0.5f))
                            )
                        }
                    }

                    // Subscription History Indicator
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isPremiumActive) "Showing 7-Day Complete History" else "Showing 24-Hour Activity (Free limit)",
                            fontSize = 10.sp,
                            color = if (isPremiumActive) proEmerald else subtextColor,
                            fontWeight = FontWeight.Medium
                        )

                        if (!isPremiumActive) {
                            Text(
                                text = "Unlock 7-Day",
                                fontSize = 10.sp,
                                color = brandBlue,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.clickable {
                                    ShareSoundManager.playClick()
                                    onOpenPremium?.invoke()
                                }
                            )
                        }
                    }
                }
            }
        }
        }
    }

    // =========================================================================
    // MODAL 1: DAILY PROVERBS PAGE DIALOG
    // Displays full daily wisdom, 365 days catalog, reflection, and copy/share actions.
    // =========================================================================
    if (showProverbsDialog) {
        Dialog(onDismissRequest = { showProverbsDialog = false }) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = if (isDark) Color(0xFF071426) else Color.White,
                border = CardDefaults.outlinedCardBorder().copy(
                    brush = Brush.linearGradient(listOf(cardBorder, brandBlue.copy(alpha = 0.5f)))
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("daily_proverbs_dialog")
            ) {
                Column(
                    modifier = Modifier
                        .padding(20.dp)
                        .fillMaxWidth()
                ) {
                    // Top Bar
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "☀️",
                                fontSize = 20.sp
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = "Daily Wisdom",
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = sectionHeaderColor
                                )
                                Text(
                                    text = "DAY %03d OF 365".format(todayProverb.dayOfYear),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = brandBlue,
                                    letterSpacing = 0.5.sp
                                )
                            }
                        }

                        IconButton(
                            onClick = {
                                ShareSoundManager.playClick()
                                showProverbsDialog = false
                            },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Close",
                                tint = subtextColor
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // Proverb Hero Quote Card
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(
                                Brush.linearGradient(
                                    if (isDark) listOf(Color(0xFF0F264A), Color(0xFF1E3A8A))
                                    else listOf(Color(0xFFDBEAFE), Color(0xFFEFF6FF))
                                )
                            )
                            .border(
                                1.dp,
                                if (isDark) Color(0xFF38BDF8).copy(alpha = 0.3f) else Color(0xFF93C5FD),
                                RoundedCornerShape(16.dp)
                            )
                            .padding(18.dp)
                    ) {
                        Column {
                            Text(
                                text = "${todayProverb.emoji}  ${todayProverb.proverb}",
                                fontSize = 17.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = if (isDark) Color.White else Color(0xFF1E3A8A),
                                lineHeight = 24.sp
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = todayProverb.meaning,
                                fontSize = 13.sp,
                                color = if (isDark) Color(0xFFCBD5E1) else Color(0xFF334155),
                                lineHeight = 18.sp
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // Action Buttons: Copy Quote & Add to Block Note
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        // Copy Button
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(cardBorder.copy(alpha = 0.3f))
                                .clickable {
                                    ShareSoundManager.playClick()
                                    clipboardManager.setText(
                                        AnnotatedString("${todayProverb.emoji} ${todayProverb.proverb} — ${todayProverb.meaning}")
                                    )
                                }
                                .padding(vertical = 10.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.ContentCopy,
                                contentDescription = null,
                                tint = sectionHeaderColor,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Copy",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = sectionHeaderColor
                            )
                        }

                        // Add to Block Note
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(brandBlue)
                                .clickable {
                                    ShareSoundManager.playClick()
                                    showProverbsDialog = false
                                    onNewNote()
                                }
                                .padding(vertical = 10.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.EventNote,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Save Note",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Text(
                        text = "Available completely offline. Automatically reveals a new inspiring reflection every day at midnight.",
                        fontSize = 10.sp,
                        color = subtextColor,
                        textAlign = TextAlign.Center,
                        lineHeight = 14.sp,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }

    // =========================================================================
    // MODAL 2: SHORTCUT MANAGEMENT SHEET
    // Allows users to add, remove, and reorder shortcuts with Free vs Pro status.
    // =========================================================================
    if (showShortcutsSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showShortcutsSheet = false },
            sheetState = sheetState,
            containerColor = if (isDark) Color(0xFF071426) else Color.White
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Manage Shortcuts",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = sectionHeaderColor
                        )
                        Text(
                            text = "Add, remove, or rearrange tools on your Explore dashboard",
                            fontSize = 11.sp,
                            color = subtextColor
                        )
                    }

                    IconButton(onClick = { showShortcutsSheet = false }) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = subtextColor)
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Available tools grid
                Text(
                    text = "AVAILABLE TOOLS",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = brandBlue,
                    letterSpacing = 0.5.sp
                )

                Spacer(modifier = Modifier.height(8.dp))

                LazyColumn(
                    modifier = Modifier.height(300.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(exploreRepo.allAvailableShortcuts) { shortcut ->
                        val isAdded = currentShortcuts.any { it.id == shortcut.id }
                        val isLocked = shortcut.isPremium && isSubscriptionExpired

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (isDark) Color(0xFF0F2038) else Color(0xFFF8FAFC))
                                .border(1.dp, cardBorder, RoundedCornerShape(12.dp))
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(Color(shortcut.badgeColorHex)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = getIconForShortcut(shortcut.iconName),
                                        contentDescription = shortcut.title,
                                        tint = Color.White,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }

                                Spacer(modifier = Modifier.width(10.dp))

                                Column {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = shortcut.title.replace("\n", " "),
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = sectionHeaderColor
                                        )

                                        if (shortcut.isPremium) {
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .background(
                                                        if (isLocked) Color(0xFFF59E0B).copy(alpha = 0.15f)
                                                        else proEmerald.copy(alpha = 0.15f)
                                                    )
                                                    .padding(horizontal = 4.dp, vertical = 1.dp)
                                            ) {
                                                Text(
                                                    text = if (isLocked) "LOCKED" else "PRO",
                                                    fontSize = 8.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = if (isLocked) Color(0xFFF59E0B) else proEmerald
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            // Toggle button
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (isAdded) Color(0xFFEF4444).copy(alpha = 0.15f) else brandBlue.copy(alpha = 0.15f))
                                    .clickable {
                                        ShareSoundManager.playClick()
                                        val updated = if (isAdded) {
                                            currentShortcuts.filter { it.id != shortcut.id }
                                        } else {
                                            currentShortcuts + shortcut
                                        }
                                        currentShortcuts = updated
                                        exploreRepo.saveShortcuts(updated)
                                    }
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = if (isAdded) "Remove" else "Add",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isAdded) Color(0xFFEF4444) else brandBlue
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    // =========================================================================
    // MODAL 3: PICTURE VIEWER DIALOG
    // High-res preview of selected picture with share and dismiss actions.
    // =========================================================================
    if (selectedPictureForViewer != null) {
        val pic = selectedPictureForViewer!!
        Dialog(onDismissRequest = { selectedPictureForViewer = null }) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = if (isDark) Color(0xFF071426) else Color.White,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("picture_viewer_dialog")
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = pic.title,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = sectionHeaderColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { selectedPictureForViewer = null }) {
                            Icon(Icons.Default.Close, contentDescription = "Close", tint = subtextColor)
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(240.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.Black)
                    ) {
                        if (pic.drawableRes != null) {
                            AsyncImage(
                                model = pic.drawableRes,
                                contentDescription = pic.title,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.Image,
                                contentDescription = null,
                                tint = brandBlue,
                                modifier = Modifier
                                    .size(64.dp)
                                    .align(Alignment.Center)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "High Resolution 1080p",
                            fontSize = 11.sp,
                            color = subtextColor
                        )

                        TextButton(
                            onClick = {
                                ShareSoundManager.playClick()
                                selectedPictureForViewer = null
                                onOpenTool?.invoke("gallery")
                            }
                        ) {
                            Text("Open in Gallery", color = brandBlue, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }

    // =========================================================================
    // MODAL 4: COMPLETE ACTIVITY HISTORY SHEET
    // Shows complete operations history filtered by Free 24h vs Premium 7d.
    // =========================================================================
    if (showAllActivitySheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showAllActivitySheet = false },
            sheetState = sheetState,
            containerColor = if (isDark) Color(0xFF071426) else Color.White
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Activity History",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = sectionHeaderColor
                        )
                        Text(
                            text = if (isPremiumActive) "7-Day complete operations log" else "24-Hour activity history",
                            fontSize = 11.sp,
                            color = subtextColor
                        )
                    }

                    IconButton(onClick = { showAllActivitySheet = false }) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = subtextColor)
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                LazyColumn(
                    modifier = Modifier.height(340.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(activities) { activity ->
                        val itemIcon = getActivityIcon(activity.iconType)
                        val formattedTime = formatTimestamp(activity.timestampMillis)

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (isDark) Color(0xFF0F2038) else Color(0xFFF8FAFC))
                                .border(1.dp, cardBorder, RoundedCornerShape(12.dp))
                                .clickable {
                                    ShareSoundManager.playClick()
                                    selectedActivityDetail = activity
                                }
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (activity.isSuccess) brandBlue else Color(0xFFEF4444)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = itemIcon,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                            }

                            Spacer(modifier = Modifier.width(10.dp))

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = activity.action,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = sectionHeaderColor
                                )
                                Text(
                                    text = activity.fileName,
                                    fontSize = 11.sp,
                                    color = brandBlue,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            Spacer(modifier = Modifier.width(8.dp))

                            Column(horizontalAlignment = Alignment.End) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(
                                            if (activity.isSuccess) proEmerald.copy(alpha = 0.15f)
                                            else Color(0xFFEF4444).copy(alpha = 0.15f)
                                        )
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = if (activity.isSuccess) "Done" else "Failed",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (activity.isSuccess) proEmerald else Color(0xFFEF4444)
                                    )
                                }
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = formattedTime,
                                    fontSize = 10.sp,
                                    color = subtextColor
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
            }
        }
    }

    // =========================================================================
    // MODAL 5: ACTIVITY DETAIL DIALOG
    // Displays full details for an activity event: path, status, timestamp, location.
    // =========================================================================
    if (selectedActivityDetail != null) {
        val detail = selectedActivityDetail!!
        Dialog(onDismissRequest = { selectedActivityDetail = null }) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = if (isDark) Color(0xFF071426) else Color.White,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("activity_detail_dialog")
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Operation Details",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = sectionHeaderColor
                        )
                        IconButton(onClick = { selectedActivityDetail = null }) {
                            Icon(Icons.Default.Close, contentDescription = "Close", tint = subtextColor)
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    DetailRow(label = "Action", value = detail.action, isDark = isDark)
                    DetailRow(label = "File", value = detail.fileName, isDark = isDark)
                    DetailRow(label = "Status", value = if (detail.isSuccess) "Completed (Done)" else "Failed", isDark = isDark)
                    DetailRow(label = "Time", value = formatTimestamp(detail.timestampMillis), isDark = isDark)
                    DetailRow(label = "Size", value = detail.fileSizeFormatted, isDark = isDark)
                    DetailRow(label = "Path", value = detail.filePath, isDark = isDark)
                    if (detail.description.isNotEmpty()) {
                        DetailRow(label = "Notes", value = detail.description, isDark = isDark)
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(
                            onClick = {
                                ShareSoundManager.playClick()
                                selectedActivityDetail = null
                                onCategoryClick(FileCategory.ALL)
                            }
                        ) {
                            Text("Open in Files", color = brandBlue, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String, isDark: Boolean) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            color = if (isDark) Color(0xFF94A3B8) else Color(0xFF64748B)
        )
        Text(
            text = value,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (isDark) Color.White else Color(0xFF0F172A),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun TaskCardItem(
    task: ExploreTaskItem,
    itemCardBg: Color,
    itemBorder: Color,
    sectionHeaderColor: Color,
    brandBlue: Color,
    subtextColor: Color,
    isDark: Boolean,
    isLocked: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(itemCardBg)
            .border(0.8.dp, itemBorder, RoundedCornerShape(10.dp))
            .clickable(onClick = onToggle)
            .padding(horizontal = 8.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (isLocked) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xFFF59E0B).copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Lock,
                    contentDescription = "Locked",
                    tint = Color(0xFFF59E0B),
                    modifier = Modifier.size(14.dp)
                )
            }
        } else if (task.isCalendar) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xFF10B981).copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.CalendarMonth,
                    contentDescription = null,
                    tint = Color(0xFF10B981),
                    modifier = Modifier.size(15.dp)
                )
            }
        } else if (task.isCompleted) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xFF10B981)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.CheckBox,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(16.dp)
                )
            }
        } else {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (isDark) Color(0xFF152945) else Color(0xFFE2E8F0)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.CheckBoxOutlineBlank,
                    contentDescription = null,
                    tint = subtextColor,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        Spacer(modifier = Modifier.width(8.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = task.title,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = if (isLocked) subtextColor else sectionHeaderColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textDecoration = if (task.isCompleted && !isLocked) TextDecoration.LineThrough else TextDecoration.None
            )
            Text(
                text = task.dateOrStatus,
                fontSize = 10.sp,
                color = if (task.dateOrStatus == "Today") Color(0xFF10B981) else brandBlue,
                fontWeight = if (task.dateOrStatus == "Today") FontWeight.Bold else FontWeight.Normal,
                maxLines = 1
            )
        }
    }
}

data class ExploreTaskItem(
    val id: String,
    val title: String,
    val dateOrStatus: String,
    val isCompleted: Boolean,
    val isCalendar: Boolean = false,
    val originalNote: NoteItem? = null
)

private fun getIconForShortcut(iconName: String): ImageVector {
    return when (iconName) {
        "PIE" -> Icons.Default.PieChart
        "ARCHIVE" -> Icons.Default.FolderZip
        "LOCK" -> Icons.Default.Lock
        "DOC" -> Icons.Default.Description
        "EDIT" -> Icons.Default.DriveFileRenameOutline
        "SHARE" -> Icons.Default.Share
        "NOTE" -> Icons.Default.EventNote
        "IMAGE" -> Icons.Default.Image
        "AI" -> Icons.Default.AutoFixHigh
        else -> Icons.Default.Shield
    }
}

private fun getActivityIcon(iconType: String): ImageVector {
    return when (iconType) {
        "IMAGE" -> Icons.Default.Image
        "DOC" -> Icons.Default.Description
        "ARCHIVE" -> Icons.Default.FolderZip
        "VAULT" -> Icons.Default.Lock
        "VIDEO" -> Icons.Default.PlayArrow
        "AUDIO" -> Icons.Default.MusicNote
        else -> Icons.Default.Folder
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
