package com.example.ui.screens.quickaccess

import android.net.Uri
import android.view.ViewGroup
import android.widget.FrameLayout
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.example.R
import com.example.data.model.ExternalStorageAccount
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.data.model.StorageDevice
import com.example.data.processing.AudioMetadataInfo
import com.example.data.processing.ImageMetadataInfo
import com.example.data.processing.MediaProcessingEngine
import com.example.data.processing.PdfProcessingEngine
import com.example.data.processing.ToolResult
import com.example.data.processing.VideoMetadataInfo
import com.example.ui.components.GlassmorphicBadge
import com.example.ui.components.GlassmorphicLabel
import com.example.ui.screens.toolpages.ToolPageLayout
import com.example.ui.theme.DarkElectricBlue
import com.example.ui.theme.DarkPrimaryBackground
import com.example.ui.theme.LightPrimaryBlue
import com.example.util.LocalAppPreferences
import com.example.util.LocaleHelper
import com.example.util.ShareActionResult
import com.example.util.ShareHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun formatDurationMs(ms: Long): String {
    if (ms <= 0L) return "00:00"
    val totalSec = ms / 1000L
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    return String.format(Locale.US, "%02d:%02d", mins, secs)
}

@Composable
private fun localizedReadingModeLabel(modeKey: String): String = when (modeKey) {
    "Day" -> stringResource(R.string.qa_mode_day)
    "Sepia" -> stringResource(R.string.qa_mode_sepia)
    "Night" -> stringResource(R.string.qa_mode_night)
    else -> modeKey
}

@Composable
private fun localizedExternalProviderLabel(providerKey: String): String = when (providerKey) {
    "SD Card" -> stringResource(R.string.explore_sd_card)
    "Local Folder" -> stringResource(R.string.qa_provider_local_folder)
    "WebDAV Profile" -> stringResource(R.string.qa_provider_webdav)
    else -> providerKey
}

// Downloads page is implemented in DownloadsScreen.kt.

// Legacy QuickAccessPhotosPage removed; Gallery page is implemented in GalleryScreen.kt.

// =============================================================================
// 3. VIDEOS HUB PAGE
// =============================================================================
@Composable
fun QuickAccessVideosPage(
    allVideos: List<FileItem>,
    onOpenVideoPlayer: () -> Unit,
    onCompressVideo: () -> Unit,
    onExtractAudio: () -> Unit,
    onBrowseFiles: () -> Unit,
    onBack: () -> Unit,
    onOpenFile: (FileItem) -> Unit = {}
) {
    val isDark = com.example.ui.theme.LocalIsDarkTheme.current
    val context = LocalContext.current
    val mediaEngine = remember { MediaProcessingEngine() }

    val videos = remember(allVideos) {
        allVideos.filter {
            !it.isDirectory && (
                it.category == FileCategory.VIDEOS ||
                    it.extension.lowercase() in listOf("mp4", "mkv", "mov", "avi", "webm", "3gp")
                )
        }
    }

    var selectedVideo by remember(videos) { mutableStateOf(videos.firstOrNull()) }
    var videoMeta by remember { mutableStateOf<VideoMetadataInfo?>(null) }
    var isPlaying by remember { mutableStateOf(false) }
    var positionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var selectedSpeed by remember { mutableFloatStateOf(1.0f) }

    val exoPlayer = remember(context) {
        runCatching { ExoPlayer.Builder(context).build() }.getOrNull()
    }

    DisposableEffect(exoPlayer) {
        val player = exoPlayer ?: return@DisposableEffect onDispose {}
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                isPlaying = false
                android.widget.Toast.makeText(
                    context,
                    "Unable to play video: ${error.errorCodeName}",
                    android.widget.Toast.LENGTH_SHORT
                ).show()
            }
        }
        player.addListener(listener)
        onDispose {
            runCatching { player.removeListener(listener) }
            runCatching { player.release() }
        }
    }

    LaunchedEffect(selectedVideo, exoPlayer) {
        val vid = selectedVideo
        if (vid != null) {
            runCatching {
                val uri = vid.contentUriString?.takeIf { it.isNotBlank() }?.let { Uri.parse(it) }
                    ?: Uri.fromFile(File(vid.path))
                exoPlayer?.setMediaItem(MediaItem.fromUri(uri))
                exoPlayer?.prepare()
                exoPlayer?.setPlaybackSpeed(selectedSpeed)
            }.onFailure {
                android.widget.Toast.makeText(
                    context,
                    "Unable to open video: ${it.localizedMessage ?: "unknown error"}",
                    android.widget.Toast.LENGTH_SHORT
                ).show()
            }
            videoMeta = runCatching {
                when (val res = mediaEngine.inspectVideo(File(vid.path))) {
                    is ToolResult.Success -> res.data
                    is ToolResult.Error -> null
                }
            }.getOrNull()
        } else {
            runCatching {
                exoPlayer?.stop()
                exoPlayer?.clearMediaItems()
            }
            videoMeta = null
            positionMs = 0L
            durationMs = 0L
        }
    }

    LaunchedEffect(exoPlayer, selectedVideo, isPlaying) {
        val player = exoPlayer ?: return@LaunchedEffect
        durationMs = runCatching { player.duration.coerceAtLeast(0L) }.getOrDefault(0L)
        positionMs = runCatching { player.currentPosition.coerceAtLeast(0L) }.getOrDefault(0L)
        while (isActive && isPlaying) {
            durationMs = runCatching { player.duration.coerceAtLeast(0L) }.getOrDefault(0L)
            positionMs = runCatching { player.currentPosition.coerceAtLeast(0L) }.getOrDefault(0L)
            delay(300L)
        }
    }

    val totalVideoSize = remember(videos) {
        StorageDevice.formatBytes(videos.sumOf { it.sizeBytes })
    }

    ToolPageLayout(
        title = stringResource(R.string.qa_videos_title),
        pageTagKey = "Videos Studio & Player",
        icon = Icons.Default.Movie,
        iconBg = Color(0xFFEC4899),
        subtitle = stringResource(R.string.qa_videos_subtitle),
        onBack = onBack,
        actions = {
            GlassmorphicLabel(
                text = stringResource(R.string.qa_full_player),
                accentColor = Color(0xFFEC4899),
                shape = RoundedCornerShape(8.dp),
                fontSize = 11.sp,
                horizontalPadding = 8.dp,
                verticalPadding = 3.dp,
                onClick = onOpenVideoPlayer
            )
        }
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            contentPadding = PaddingValues(top = 12.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    StatMetricCard(
                        title = stringResource(R.string.qa_video_library),
                        value = stringResource(R.string.qa_clips_count_fmt, videos.size),
                        sub = videoMeta?.let { "${it.width}×${it.height} • ${formatDurationMs(it.durationMs)}" }
                            ?: stringResource(R.string.qa_device_clips),
                        icon = Icons.Default.Movie,
                        color = Color(0xFFEC4899),
                        modifier = Modifier.weight(1f),
                        isDark = isDark
                    )
                    StatMetricCard(
                        title = stringResource(R.string.qa_storage_consumption),
                        value = totalVideoSize,
                        sub = selectedVideo?.formattedSize ?: stringResource(R.string.qa_bytes_selected_fmt, "0 B"),
                        icon = Icons.Default.Storage,
                        color = Color(0xFF8B5CF6),
                        modifier = Modifier.weight(1f),
                        isDark = isDark
                    )
                }
            }

            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF0F172A)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, Color(0xFFEC4899).copy(alpha = 0.4f), RoundedCornerShape(16.dp))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(185.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0xFF020617)),
                            contentAlignment = Alignment.Center
                        ) {
                            if (selectedVideo != null) {
                                AndroidView(
                                    factory = { ctx ->
                                        PlayerView(ctx).apply {
                                            player = exoPlayer
                                            useController = false
                                            layoutParams = FrameLayout.LayoutParams(
                                                ViewGroup.LayoutParams.MATCH_PARENT,
                                                ViewGroup.LayoutParams.MATCH_PARENT
                                            )
                                        }
                                    },
                                    update = { it.player = exoPlayer },
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Text(stringResource(R.string.qa_no_video_selected), color = Color(0xFF94A3B8), fontSize = 12.sp)
                            }
                        }

                        selectedVideo?.let { vid ->
                            Text(
                                text = vid.name,
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        val effectiveDur = durationMs.coerceAtLeast(1L)
                        Column {
                            Slider(
                                value = (positionMs.toFloat() / effectiveDur.toFloat()).coerceIn(0f, 1f),
                                onValueChange = { frac ->
                                    if (durationMs > 0L) {
                                        exoPlayer?.let { p -> runCatching { p.seekTo((frac * durationMs).toLong()) } }
                                    }
                                },
                                enabled = selectedVideo != null && durationMs > 0L,
                                colors = SliderDefaults.colors(
                                    thumbColor = Color(0xFFEC4899),
                                    activeTrackColor = Color(0xFFEC4899)
                                ),
                                modifier = Modifier.height(24.dp)
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(formatDurationMs(positionMs), color = Color(0xFF94A3B8), fontSize = 10.sp)
                                Text(formatDurationMs(durationMs), color = Color(0xFF94A3B8), fontSize = 10.sp)
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFFEC4899))
                                    .clickable(enabled = selectedVideo != null) {
                                        exoPlayer?.let { p -> runCatching { if (p.isPlaying) p.pause() else p.play() } }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                    contentDescription = stringResource(R.string.qa_play_pause_desc),
                                    tint = Color.White
                                )
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                listOf(0.5f, 1.0f, 1.5f, 2.0f).forEach { spd ->
                                    val label = stringResource(R.string.qa_speed_fmt, spd.toString())
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(if (selectedSpeed == spd) Color(0xFFEC4899) else Color(0xFF1E293B))
                                            .clickable {
                                                selectedSpeed = spd
                                                exoPlayer?.let { p -> runCatching { p.setPlaybackSpeed(spd) } }
                                            }
                                            .padding(horizontal = 8.dp, vertical = 4.dp)
                                    ) {
                                        Text(label, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onExtractAudio,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEC4899)),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.MusicNote, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.qa_extract_audio_m4a), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }

                    OutlinedButton(
                        onClick = onCompressVideo,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Speed, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.qa_open_av_studio), fontSize = 11.sp)
                    }
                }
            }

            item {
                Text(stringResource(R.string.qa_video_files_fmt, videos.size), fontSize = 15.sp, fontWeight = FontWeight.Bold)
            }

            if (videos.isEmpty()) {
                item {
                    Card(
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.65f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Default.Movie, contentDescription = null, tint = Color(0xFFEC4899), modifier = Modifier.size(34.dp))
                            Text(stringResource(R.string.qa_no_videos_found), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            OutlinedButton(onClick = onBrowseFiles) { Text(stringResource(R.string.qa_browse_storage)) }
                        }
                    }
                }
            } else {
                items(videos, key = { it.path }) { vid ->
                    val isSelected = selectedVideo?.path == vid.path
                    Card(
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (isSelected) Color(0xFFEC4899).copy(alpha = 0.14f)
                            else MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.6f else 0.8f)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { selectedVideo = vid }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color(0xFFEC4899).copy(alpha = 0.18f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null, tint = Color(0xFFEC4899), modifier = Modifier.size(24.dp))
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(vid.name, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${vid.formattedSize} • ${vid.extension.uppercase()}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            TextButton(onClick = { onOpenFile(vid) }) {
                                Text(stringResource(R.string.documents_menu_open), fontSize = 11.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

// =============================================================================
// 4. DOCUMENTS HUB PAGE
// =============================================================================
@Composable
fun QuickAccessDocumentsPage(
    allDocs: List<FileItem>,
    onOpenPdfTools: () -> Unit,
    onOpenTextEditor: () -> Unit,
    onConvertDocument: () -> Unit,
    onOpenFile: (FileItem) -> Unit,
    onBack: () -> Unit
) {
    val isDark = com.example.ui.theme.LocalIsDarkTheme.current
    val primaryAccent = if (isDark) DarkElectricBlue else LightPrimaryBlue
    val context = LocalContext.current
    val pdfEngine = remember(context) { PdfProcessingEngine(context) }

    val docs = remember(allDocs) {
        allDocs.filter {
            !it.isDirectory && (
                it.category == FileCategory.DOCUMENTS ||
                    it.category == FileCategory.PDF ||
                    it.extension.lowercase() in listOf("pdf", "doc", "docx", "txt", "xlsx", "pptx", "md", "csv", "json", "xml", "log")
                )
        }
    }

    val appPrefs = LocalAppPreferences.current
    var selectedDoc by remember(docs) { mutableStateOf(docs.firstOrNull()) }
    var selectedReadingMode by remember { mutableStateOf("Day") }
    var activePage by remember { mutableIntStateOf(1) }
    var totalPages by remember { mutableIntStateOf(1) }
    var previewText by remember(appPrefs.languageTag) { mutableStateOf(context.getString(R.string.qa_doc_preview_default)) }

    LaunchedEffect(selectedDoc, activePage, appPrefs.languageTag) {
        val doc = selectedDoc
        if (doc == null) {
            totalPages = 1
            previewText = context.getString(R.string.qa_doc_preview_none)
            return@LaunchedEffect
        }
        val f = File(doc.path)
        if (!f.exists() || !f.canRead()) {
            totalPages = 1
            previewText = context.getString(R.string.qa_doc_cannot_read, doc.name)
            return@LaunchedEffect
        }
        val ext = doc.extension.lowercase()
        if (ext == "pdf") {
            val info = pdfEngine.inspectPdf(f)
            val pageCount = (info as? ToolResult.Success)?.data?.pageCount?.coerceAtLeast(1) ?: 1
            totalPages = pageCount
            val clampedPage = activePage.coerceIn(1, pageCount)
            if (clampedPage != activePage) activePage = clampedPage
            previewText = when (val txtRes = pdfEngine.extractPageText(f, clampedPage)) {
                is ToolResult.Success -> txtRes.data.ifBlank {
                    context.getString(R.string.qa_doc_pdf_no_text, clampedPage)
                }
                is ToolResult.Error -> txtRes.message
            }
        } else if (ext in listOf("txt", "md", "csv", "json", "xml", "log", "kt", "java", "html", "css", "js", "ini", "yaml", "yml")) {
            val pages = withContext(Dispatchers.IO) {
                val read = com.example.util.SafeTextLoader.readBoundedText(f, maxChars = 80_000)
                when {
                    read.errorMessage != null -> listOf(context.getString(R.string.qa_doc_read_error, read.errorMessage))
                    read.text.isEmpty() -> listOf(context.getString(R.string.qa_doc_empty_text))
                    else -> read.text.chunked(800).take(100)
                }
            }
            totalPages = pages.size.coerceAtLeast(1)
            val clamped = activePage.coerceIn(1, totalPages)
            if (clamped != activePage) activePage = clamped
            previewText = pages[clamped - 1]
        } else {
            totalPages = 1
            activePage = 1
            previewText = context.getString(R.string.qa_doc_open_viewer_hint, doc.name, doc.formattedSize, ext.uppercase())
        }
    }

    val totalDocsSize = remember(docs) { StorageDevice.formatBytes(docs.sumOf { it.sizeBytes }) }

    ToolPageLayout(
        title = stringResource(R.string.qa_docs_title),
        pageTagKey = "Documents Center",
        icon = Icons.Default.Description,
        iconBg = Color(0xFF0284C7),
        subtitle = stringResource(R.string.qa_docs_subtitle),
        onBack = onBack,
        actions = {
            IconButton(onClick = onOpenTextEditor) {
                Icon(Icons.Default.Edit, contentDescription = stringResource(R.string.qa_new_doc_desc), tint = Color(0xFF0284C7))
            }
        }
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            contentPadding = PaddingValues(top = 12.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    StatMetricCard(
                        title = stringResource(R.string.qa_doc_archives),
                        value = stringResource(R.string.qa_files_count_fmt, docs.size),
                        sub = stringResource(R.string.qa_pdfs_count_fmt, docs.count { it.extension.equals("pdf", true) }),
                        icon = Icons.Default.Description,
                        color = Color(0xFF0284C7),
                        modifier = Modifier.weight(1f),
                        isDark = isDark
                    )
                    StatMetricCard(
                        title = stringResource(R.string.qa_total_size),
                        value = totalDocsSize,
                        sub = selectedDoc?.let { stringResource(R.string.qa_page_short_fmt, activePage, totalPages) }
                            ?: stringResource(R.string.qa_no_selection),
                        icon = Icons.Default.Bookmark,
                        color = Color(0xFF10B981),
                        modifier = Modifier.weight(1f),
                        isDark = isDark
                    )
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onOpenPdfTools,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0284C7)),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.FolderZip, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.qa_pdf_tools), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }

                    OutlinedButton(
                        onClick = onConvertDocument,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.SwapHoriz, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.qa_convert_doc), fontSize = 11.sp)
                    }

                    OutlinedButton(
                        onClick = onOpenTextEditor,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.qa_text_editor), fontSize = 11.sp)
                    }
                }
            }

            item {
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = when (selectedReadingMode) {
                            "Sepia" -> Color(0xFFFBF0D9)
                            "Night" -> Color(0xFF0F172A)
                            else -> MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.8f else 0.95f)
                        }
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                selectedDoc?.name ?: stringResource(R.string.qa_doc_reader_preview),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                                color = if (selectedReadingMode == "Sepia") Color(0xFF5F4326) else if (selectedReadingMode == "Night") Color.White else MaterialTheme.colorScheme.onSurface
                            )

                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                listOf("Day", "Sepia", "Night").forEach { mode ->
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(if (selectedReadingMode == mode) Color(0xFF0284C7) else Color.Transparent)
                                            .clickable { selectedReadingMode = mode }
                                            .padding(horizontal = 8.dp, vertical = 3.dp)
                                    ) {
                                        Text(
                                            localizedReadingModeLabel(mode),
                                            fontSize = 10.sp,
                                            color = if (selectedReadingMode == mode) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(140.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(
                                    if (selectedReadingMode == "Sepia") Color(0xFFF4E8C1)
                                    else if (selectedReadingMode == "Night") Color(0xFF1E293B)
                                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                                )
                                .padding(12.dp)
                        ) {
                            Text(
                                text = previewText,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                color = if (selectedReadingMode == "Sepia") Color(0xFF3F2B18) else if (selectedReadingMode == "Night") Color(0xFFE2E8F0) else MaterialTheme.colorScheme.onSurface,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextButton(
                                onClick = { if (activePage > 1) activePage-- },
                                enabled = activePage > 1
                            ) {
                                Text(stringResource(R.string.qa_prev_page), fontSize = 11.sp)
                            }

                            Text(stringResource(R.string.qa_page_of_fmt, activePage, totalPages), fontSize = 11.sp, fontWeight = FontWeight.Bold)

                            TextButton(
                                onClick = { if (activePage < totalPages) activePage++ },
                                enabled = activePage < totalPages
                            ) {
                                Text(stringResource(R.string.qa_next_page), fontSize = 11.sp)
                            }
                        }
                    }
                }
            }

            item {
                Text(stringResource(R.string.qa_all_docs_fmt, docs.size), fontSize = 15.sp, fontWeight = FontWeight.Bold)
            }

            items(docs, key = { it.path }) { doc ->
                val isSelected = selectedDoc?.path == doc.path
                Card(
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = if (isSelected) Color(0xFF0284C7).copy(alpha = 0.14f)
                        else MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.6f else 0.8f)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            selectedDoc = doc
                            activePage = 1
                        }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0xFF0284C7).copy(alpha = 0.18f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.Description, contentDescription = null, tint = Color(0xFF0284C7), modifier = Modifier.size(20.dp))
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(doc.name, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "${doc.formattedSize} • ${stringResource(R.string.qa_ext_doc_fmt, doc.extension.uppercase())}",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = { onOpenFile(doc) }) {
                            Icon(Icons.Default.FolderOpen, contentDescription = stringResource(R.string.documents_menu_open), tint = primaryAccent)
                        }
                    }
                }
            }
        }
    }
}

// =============================================================================
// 5. MUSIC & AUDIO HUB PAGE
// =============================================================================
@Composable
fun QuickAccessMusicPage(
    allTracks: List<FileItem>,
    onOpenMusicPlayer: () -> Unit,
    onConvertAudio: () -> Unit,
    onBack: () -> Unit,
    onOpenFile: (FileItem) -> Unit = {}
) {
    val isDark = com.example.ui.theme.LocalIsDarkTheme.current
    val context = LocalContext.current
    val mediaEngine = remember { MediaProcessingEngine() }

    val tracks = remember(allTracks) {
        allTracks.filter {
            com.example.data.music.MusicFormatPolicy.isAudioOnlySupportedMusicItem(context, it)
        }
    }

    var currentIndex by remember(tracks.size) { mutableIntStateOf(0) }
    val currentTrack = tracks.getOrNull(currentIndex)
    var audioMeta by remember { mutableStateOf<AudioMetadataInfo?>(null) }
    var isPlaying by remember { mutableStateOf(false) }
    var positionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var isShuffle by remember { mutableStateOf(false) }
    var isRepeat by remember { mutableStateOf(false) }

    val exoPlayer = remember(context) {
        runCatching { ExoPlayer.Builder(context).build() }.getOrNull()
    }

    DisposableEffect(exoPlayer) {
        val player = exoPlayer ?: return@DisposableEffect onDispose {}
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                isPlaying = false
                android.widget.Toast.makeText(
                    context,
                    "Unable to play audio: ${error.errorCodeName}",
                    android.widget.Toast.LENGTH_SHORT
                ).show()
            }
        }
        player.addListener(listener)
        onDispose {
            runCatching { player.removeListener(listener) }
            runCatching { player.release() }
        }
    }

    LaunchedEffect(currentTrack, exoPlayer) {
        val trk = currentTrack
        if (trk != null) {
            runCatching {
                val uri = trk.contentUriString?.takeIf { it.isNotBlank() }?.let { Uri.parse(it) }
                    ?: Uri.fromFile(File(trk.path))
                exoPlayer?.setMediaItem(MediaItem.fromUri(uri))
                exoPlayer?.repeatMode = if (isRepeat) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
                exoPlayer?.prepare()
            }.onFailure {
                android.widget.Toast.makeText(
                    context,
                    "Unable to open audio: ${it.localizedMessage ?: "unknown error"}",
                    android.widget.Toast.LENGTH_SHORT
                ).show()
            }
            audioMeta = runCatching {
                when (val res = mediaEngine.inspectAudio(File(trk.path))) {
                    is ToolResult.Success -> res.data
                    is ToolResult.Error -> null
                }
            }.getOrNull()
        } else {
            runCatching {
                exoPlayer?.stop()
                exoPlayer?.clearMediaItems()
            }
            audioMeta = null
            positionMs = 0L
            durationMs = 0L
        }
    }

    LaunchedEffect(exoPlayer, currentTrack, isPlaying) {
        val player = exoPlayer ?: return@LaunchedEffect
        durationMs = runCatching { player.duration.coerceAtLeast(0L) }.getOrDefault(0L)
        positionMs = runCatching { player.currentPosition.coerceAtLeast(0L) }.getOrDefault(0L)
        while (isActive && isPlaying) {
            durationMs = runCatching { player.duration.coerceAtLeast(0L) }.getOrDefault(0L)
            positionMs = runCatching { player.currentPosition.coerceAtLeast(0L) }.getOrDefault(0L)
            delay(300L)
        }
    }

    ToolPageLayout(
        title = stringResource(R.string.qa_music_title),
        pageTagKey = "Music & Audio Studio",
        icon = Icons.Default.MusicNote,
        iconBg = Color(0xFFF97316),
        subtitle = stringResource(R.string.qa_music_subtitle),
        onBack = onBack,
        actions = {
            GlassmorphicLabel(
                text = stringResource(R.string.qa_full_player),
                accentColor = Color(0xFFF97316),
                shape = RoundedCornerShape(8.dp),
                fontSize = 11.sp,
                horizontalPadding = 8.dp,
                verticalPadding = 3.dp,
                onClick = onOpenMusicPlayer
            )
        }
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            contentPadding = PaddingValues(top = 12.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    StatMetricCard(
                        title = stringResource(R.string.qa_music_collection),
                        value = stringResource(R.string.qa_tracks_count_fmt, tracks.size),
                        sub = StorageDevice.formatBytes(tracks.sumOf { it.sizeBytes }),
                        icon = Icons.Default.MusicNote,
                        color = Color(0xFFF97316),
                        modifier = Modifier.weight(1f),
                        isDark = isDark
                    )
                    StatMetricCard(
                        title = stringResource(R.string.qa_track_details),
                        value = audioMeta?.let {
                            if (it.bitrateBps > 0) stringResource(R.string.qa_kbps_fmt, it.bitrateBps / 1000)
                            else it.mimeType.substringAfter('/').uppercase()
                        } ?: stringResource(R.string.qa_ready),
                        sub = audioMeta?.let { "${it.artist} • ${formatDurationMs(it.durationMs)}" }
                            ?: stringResource(R.string.qa_select_track),
                        icon = Icons.Default.Equalizer,
                        color = Color(0xFFEAB308),
                        modifier = Modifier.weight(1f),
                        isDark = isDark
                    )
                }
            }

            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = if (isDark) Color(0xFF18181B) else Color(0xFFFFF7ED)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, Color(0xFFF97316).copy(alpha = 0.4f), RoundedCornerShape(16.dp))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(54.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Brush.linearGradient(listOf(Color(0xFFF97316), Color(0xFFEF4444)))),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.MusicNote, contentDescription = null, tint = Color.White, modifier = Modifier.size(28.dp))
                            }

                            Spacer(modifier = Modifier.width(12.dp))

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = audioMeta?.title ?: currentTrack?.name ?: stringResource(R.string.qa_no_audio_found),
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (currentTrack != null) {
                                        "${audioMeta?.artist ?: stringResource(R.string.music_unknown_artist)} • ${currentTrack.extension.uppercase()} • ${currentTrack.formattedSize}"
                                    } else {
                                        stringResource(R.string.qa_add_audio_hint)
                                    },
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        val effectiveDur = durationMs.coerceAtLeast(1L)
                        Column {
                            Slider(
                                value = (positionMs.toFloat() / effectiveDur.toFloat()).coerceIn(0f, 1f),
                                onValueChange = { frac ->
                                    if (durationMs > 0L) exoPlayer?.let { p -> runCatching { p.seekTo((frac * durationMs).toLong()) } }
                                },
                                enabled = currentTrack != null && durationMs > 0L,
                                colors = SliderDefaults.colors(
                                    thumbColor = Color(0xFFF97316),
                                    activeTrackColor = Color(0xFFF97316)
                                ),
                                modifier = Modifier.height(24.dp)
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(formatDurationMs(positionMs), fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(formatDurationMs(durationMs), fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(onClick = { isShuffle = !isShuffle }) {
                                Icon(
                                    Icons.Default.Shuffle,
                                    contentDescription = stringResource(R.string.qa_shuffle_desc),
                                    tint = if (isShuffle) Color(0xFFF97316) else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(
                                onClick = {
                                    if (tracks.isNotEmpty()) {
                                        currentIndex = if (currentIndex == 0) tracks.lastIndex else currentIndex - 1
                                    }
                                },
                                enabled = tracks.isNotEmpty()
                            ) {
                                Icon(Icons.Default.SkipPrevious, contentDescription = stringResource(R.string.media_action_previous))
                            }
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(if (currentTrack != null) Color(0xFFF97316) else Color.Gray)
                                    .clickable(enabled = currentTrack != null) {
                                        exoPlayer?.let { p -> runCatching { if (p.isPlaying) p.pause() else p.play() } }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, contentDescription = stringResource(R.string.qa_play_pause_desc), tint = Color.White)
                            }
                            IconButton(
                                onClick = {
                                    if (tracks.isNotEmpty()) {
                                        currentIndex = if (isShuffle && tracks.size > 1) {
                                            tracks.indices.filter { it != currentIndex }.random()
                                        } else {
                                            (currentIndex + 1) % tracks.size
                                        }
                                    }
                                },
                                enabled = tracks.isNotEmpty()
                            ) {
                                Icon(Icons.Default.SkipNext, contentDescription = stringResource(R.string.media_action_next))
                            }
                            IconButton(
                                onClick = {
                                    isRepeat = !isRepeat
                                    exoPlayer?.let { p -> runCatching { p.repeatMode = if (isRepeat) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF } }
                                }
                            ) {
                                Icon(
                                    Icons.Default.Repeat,
                                    contentDescription = stringResource(R.string.qa_repeat_desc),
                                    tint = if (isRepeat) Color(0xFFF97316) else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onConvertAudio,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF97316)),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.SwapHoriz, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.qa_file_converter), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }

                    OutlinedButton(
                        onClick = onOpenMusicPlayer,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Equalizer, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.qa_full_player), fontSize = 11.sp)
                    }
                }
            }

            item {
                Text(stringResource(R.string.qa_audio_tracks_fmt, tracks.size), fontSize = 15.sp, fontWeight = FontWeight.Bold)
            }

            items(tracks.indices.toList(), key = { tracks[it].path }) { idx ->
                val trk = tracks[idx]
                val selected = idx == currentIndex
                Card(
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = if (selected) Color(0xFFF97316).copy(alpha = 0.14f)
                        else MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.6f else 0.8f)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            currentIndex = idx
                            exoPlayer?.let { p -> runCatching { p.playWhenReady = true } }
                        }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0xFFF97316).copy(alpha = 0.18f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.MusicNote, contentDescription = null, tint = Color(0xFFF97316), modifier = Modifier.size(20.dp))
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(trk.name, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${trk.formattedSize} • ${trk.extension.uppercase()}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = { onOpenFile(trk) }) {
                            Icon(Icons.Default.PlayArrow, contentDescription = stringResource(R.string.documents_menu_open), tint = Color(0xFFF97316))
                        }
                    }
                }
            }
        }
    }
}

// Legacy QuickAccessTrashPage removed; Trash page is implemented in TrashScreen.kt.

// Legacy QuickAccessFavoritesPage removed; Favorites page is implemented in FavoritesScreen.kt.

// =============================================================================
// 8. EXTERNAL & LOCAL MOUNTED STORAGE HUB PAGE
// =============================================================================
@Composable
fun QuickAccessCloudStoragePage(
    externalAccounts: List<ExternalStorageAccount>,
    onAddStorage: (name: String, provider: String, emailOrHost: String, mountPath: String) -> Unit,
    onRemoveStorage: (String) -> Unit,
    onSyncStorage: (String) -> Unit,
    onUploadFile: (accountId: String, file: FileItem) -> Unit,
    onDeleteCloudFile: (accountId: String, file: FileItem) -> Unit,
    localFilesToUpload: List<FileItem>,
    onBack: () -> Unit
) {
    val isDark = com.example.ui.theme.LocalIsDarkTheme.current
    val primaryAccent = if (isDark) DarkElectricBlue else LightPrimaryBlue

    var showAddDialog by remember { mutableStateOf(false) }
    var selectedAccountId by remember { mutableStateOf(externalAccounts.firstOrNull()?.id ?: "") }
    var showUploadDialog by remember { mutableStateOf(false) }

    val activeAccount = externalAccounts.find { it.id == selectedAccountId } ?: externalAccounts.firstOrNull()

    ToolPageLayout(
        title = stringResource(R.string.qa_ext_title),
        pageTagKey = "External & Mounted Storage",
        icon = Icons.Default.CloudQueue,
        iconBg = Color(0xFF06B6D4),
        subtitle = stringResource(R.string.qa_ext_subtitle),
        onBack = onBack,
        actions = {
            Button(
                onClick = { showAddDialog = true },
                shape = RoundedCornerShape(8.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF06B6D4)),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text(stringResource(R.string.qa_add_mount), fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
        }
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            contentPadding = PaddingValues(top = 12.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(stringResource(R.string.qa_configured_profiles_fmt, externalAccounts.size), fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        TextButton(onClick = { showAddDialog = true }) {
                            Text(stringResource(R.string.qa_add_mount_plus), fontSize = 11.sp, color = Color(0xFF06B6D4), fontWeight = FontWeight.Bold)
                        }
                    }

                    if (externalAccounts.isEmpty()) {
                        Card(
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.65f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.Default.CloudQueue, contentDescription = null, tint = Color(0xFF06B6D4), modifier = Modifier.size(32.dp))
                                Text(stringResource(R.string.qa_no_ext_mounts), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                Text(
                                    stringResource(R.string.qa_no_ext_mounts_desc),
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    } else {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(externalAccounts, key = { it.id }) { acc ->
                                val isSelected = acc.id == activeAccount?.id
                                val providerColor = when (acc.provider) {
                                    "USB OTG" -> Color(0xFFF59E0B)
                                    "SD Card" -> Color(0xFF10B981)
                                    else -> Color(0xFF06B6D4)
                                }
                                val hasMount = acc.mountedPath.isNotBlank() && File(acc.mountedPath).exists()

                                Card(
                                    shape = RoundedCornerShape(14.dp),
                                    colors = CardDefaults.cardColors(
                                        containerColor = if (isSelected) providerColor.copy(alpha = 0.18f)
                                        else MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.6f else 0.8f)
                                    ),
                                    modifier = Modifier
                                        .width(190.dp)
                                        .border(
                                            if (isSelected) 1.5.dp else 0.5.dp,
                                            if (isSelected) providerColor else MaterialTheme.colorScheme.outline.copy(alpha = 0.2f),
                                            RoundedCornerShape(14.dp)
                                        )
                                        .clickable { selectedAccountId = acc.id }
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                if (acc.provider == "USB OTG") Icons.Default.Usb else Icons.Default.Cloud,
                                                contentDescription = null,
                                                tint = providerColor,
                                                modifier = Modifier.size(22.dp)
                                            )
                                            GlassmorphicBadge(
                                                text = stringResource(if (hasMount) R.string.qa_badge_mounted else R.string.qa_badge_profile),
                                                badgeColor = if (hasMount) Color(0xFF10B981) else Color(0xFFF59E0B)
                                            )
                                        }
                                        Text(acc.name, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(acc.mountedPath.ifBlank { acc.accountEmailOrHost }, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(stringResource(R.string.qa_items_size_fmt, acc.files.size, StorageDevice.formatBytes(acc.usedBytes)), fontSize = 10.sp, fontWeight = FontWeight.Medium)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (activeAccount != null) {
                item {
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (isDark) Color(0xFF0C1929) else Color(0xFFE0F7FA).copy(alpha = 0.5f)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, Color(0xFF06B6D4).copy(alpha = 0.3f), RoundedCornerShape(16.dp))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(activeAccount.name, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                                    Text(
                                        stringResource(
                                            R.string.qa_provider_fmt,
                                            localizedExternalProviderLabel(activeAccount.provider),
                                            activeAccount.mountedPath.ifBlank { activeAccount.accountEmailOrHost }
                                        ),
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2
                                    )
                                }

                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    IconButton(onClick = { onSyncStorage(activeAccount.id) }) {
                                        Icon(Icons.Default.Sync, contentDescription = stringResource(R.string.action_refresh), tint = Color(0xFF06B6D4))
                                    }
                                    IconButton(onClick = { onRemoveStorage(activeAccount.id) }) {
                                        Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.qa_disconnect_desc), tint = MaterialTheme.colorScheme.error)
                                    }
                                }
                            }

                            val progress = if (activeAccount.totalBytes > 0L) {
                                (activeAccount.usedBytes.toFloat() / activeAccount.totalBytes.toFloat()).coerceIn(0f, 1f)
                            } else 0f
                            LinearProgressIndicator(
                                progress = { progress },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(3.dp)),
                                color = Color(0xFF06B6D4)
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(stringResource(R.string.qa_indexed_bytes_fmt, StorageDevice.formatBytes(activeAccount.usedBytes)), fontSize = 11.sp)
                                Text(stringResource(R.string.qa_items_indexed_fmt, activeAccount.files.size), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = { showUploadDialog = true },
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF06B6D4)),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Default.CloudUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(stringResource(R.string.qa_add_file_ref), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }

                                OutlinedButton(
                                    onClick = { onSyncStorage(activeAccount.id) },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Default.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(stringResource(R.string.qa_refresh_index), fontSize = 11.sp)
                                }
                            }
                        }
                    }
                }

                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.qa_files_in_account_fmt, activeAccount.name, activeAccount.files.size),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                        val isMountedPath = activeAccount.mountedPath.isNotBlank() && File(activeAccount.mountedPath).exists()
                        GlassmorphicBadge(
                            text = stringResource(if (isMountedPath) R.string.qa_badge_local_mount else R.string.qa_badge_profile),
                            badgeColor = Color(0xFF06B6D4)
                        )
                    }
                }

                if (activeAccount.files.isEmpty()) {
                    item {
                        Card(
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.5f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Default.CloudQueue, contentDescription = null, tint = Color(0xFF06B6D4), modifier = Modifier.size(36.dp))
                                Text(stringResource(R.string.qa_no_accessible_files_mount), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                Text(stringResource(R.string.qa_no_accessible_files_mount_desc), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                            }
                        }
                    }
                } else {
                    items(activeAccount.files, key = { it.path }) { file ->
                        Card(
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.6f else 0.8f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(
                                            if (file.isDirectory) Color(0xFF06B6D4).copy(alpha = 0.18f)
                                            else Color(0xFF2563EB).copy(alpha = 0.15f)
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        if (file.isDirectory) Icons.Default.Folder else Icons.Default.Description,
                                        contentDescription = null,
                                        tint = if (file.isDirectory) Color(0xFF06B6D4) else Color(0xFF2563EB),
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(file.name, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        if (file.isDirectory) stringResource(R.string.files_folder_badge) else "${file.formattedSize} • ${file.path}",
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IconButton(onClick = { onDeleteCloudFile(activeAccount.id, file) }) {
                                    Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.action_remove), tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        var provider by remember { mutableStateOf("USB OTG") }
        var accountName by remember { mutableStateOf("") }
        var emailOrHost by remember { mutableStateOf("") }
        var remotePath by remember { mutableStateOf("/storage/") }

        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.CloudQueue, contentDescription = null, tint = Color(0xFF06B6D4))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.qa_add_mounted_storage_title), fontSize = 16.sp, fontWeight = FontWeight.Bold)
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(R.string.qa_volume_type), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    val providers = listOf("USB OTG", "SD Card", "Local Folder", "WebDAV Profile")
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(providers) { p ->
                            FilterChip(
                                selected = provider == p,
                                onClick = { provider = p },
                                label = { Text(localizedExternalProviderLabel(p), fontSize = 10.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = Color(0xFF06B6D4),
                                    selectedLabelColor = Color.White
                                )
                            )
                        }
                    }

                    OutlinedTextField(
                        value = accountName,
                        onValueChange = { accountName = it },
                        label = { Text(stringResource(R.string.qa_storage_label)) },
                        placeholder = { Text(stringResource(R.string.qa_storage_label_hint)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = emailOrHost,
                        onValueChange = { emailOrHost = it },
                        label = { Text(stringResource(R.string.qa_notes_host_label)) },
                        placeholder = { Text(stringResource(R.string.qa_notes_host_hint)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = remotePath,
                        onValueChange = { remotePath = it },
                        label = { Text(stringResource(R.string.qa_fs_path_label)) },
                        placeholder = { Text("/storage/emulated/0/Documents") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onAddStorage(accountName, provider, emailOrHost, remotePath)
                        showAddDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF06B6D4))
                ) {
                    Text(stringResource(R.string.qa_connect_path_btn), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) { Text(stringResource(R.string.action_cancel)) }
            }
        )
    }

    if (showUploadDialog && activeAccount != null) {
        AlertDialog(
            onDismissRequest = { showUploadDialog = false },
            title = { Text(stringResource(R.string.qa_stage_file_title, activeAccount.name)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.qa_select_file_indexed), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)

                    LazyColumn(modifier = Modifier.height(220.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(localFilesToUpload.filter { !it.isDirectory }.take(40), key = { it.path }) { localFile ->
                            Card(
                                shape = RoundedCornerShape(8.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onUploadFile(activeAccount.id, localFile)
                                        showUploadDialog = false
                                    }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Default.Description, contentDescription = null, tint = primaryAccent, modifier = Modifier.size(20.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(localFile.name, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(localFile.formattedSize, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Icon(Icons.Default.CloudUpload, contentDescription = stringResource(R.string.action_add), tint = Color(0xFF06B6D4), modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showUploadDialog = false }) { Text(stringResource(R.string.action_close)) }
            }
        )
    }
}

// Common Stat Metric Card
@Composable
private fun StatMetricCard(
    title: String,
    value: String,
    sub: String,
    icon: ImageVector,
    color: Color,
    modifier: Modifier = Modifier,
    isDark: Boolean
) {
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isDark) MaterialTheme.colorScheme.surface.copy(alpha = 0.8f) else Color(0xFFFFFFFF).copy(alpha = 0.85f)
        ),
        modifier = modifier.border(
            0.5.dp,
            if (isDark) color.copy(alpha = 0.35f) else Color(0xFFD4E9F8),
            RoundedCornerShape(14.dp)
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(title, fontSize = 11.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(color.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(16.dp))
                }
            }
            Text(value, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
            Text(sub, fontSize = 10.sp, color = color, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
