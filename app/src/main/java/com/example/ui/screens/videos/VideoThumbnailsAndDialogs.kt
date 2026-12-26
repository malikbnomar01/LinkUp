package com.example.ui.screens.videos

import android.content.ComponentCallbacks2
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.util.LruCache
import android.util.Size
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.CastConnected
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.video.VideoCastDevice
import com.example.data.video.VideoCastState
import com.example.data.video.VideoCategory
import com.example.data.video.VideoItem
import com.example.data.video.VideoSubtitleTrack
import com.example.data.video.formatVideoDuration
import com.example.MemoryTrimRegistry
import com.example.ui.theme.DarkPrimaryBackground
import com.example.util.DevicePerformanceManager
import com.example.util.LocalAppPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File

private object VideoThumbnailCache {
    @Volatile
    private var maxCacheKb = 12 * 1024

    private const val MAX_DISK_CACHE_BYTES = 40L * 1024L * 1024L
    private const val DISK_CACHE_DIR_NAME = "video_thumbs"

    private val cache = object : LruCache<String, Bitmap>(maxCacheKb) {
        override fun sizeOf(key: String, value: Bitmap): Int {
            return (value.byteCount / 1024).coerceAtLeast(1)
        }
    }

    init {
        MemoryTrimRegistry.register { level ->
            if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
                cache.evictAll()
            } else if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
                cache.trimToSize((maxCacheKb / 4).coerceAtLeast(1024))
            }
        }
    }

    fun cacheKeyFor(video: VideoItem): String {
        return "${video.normalizedPath}|${video.modifiedTime}|${video.sizeBytes}"
    }

    fun configureForDevice(context: Context) {
        val targetKb = DevicePerformanceManager.getProfile(context).videoThumbCacheKb.coerceAtLeast(4 * 1024)
        if (targetKb != maxCacheKb) {
            maxCacheKb = targetKb
            cache.resize(targetKb)
        }
    }

    fun get(key: String): Bitmap? = cache.get(key)

    fun put(key: String, bitmap: Bitmap) {
        if (!bitmap.isRecycled) {
            cache.put(key, bitmap)
        }
    }

    fun evictAll() {
        cache.evictAll()
    }

    private fun diskCacheDir(context: Context): File {
        return File(context.cacheDir, DISK_CACHE_DIR_NAME).apply {
            if (!exists()) mkdirs()
        }
    }

    private fun diskFileForKey(context: Context, key: String): File {
        val digest = java.security.MessageDigest.getInstance("SHA-1").digest(key.toByteArray())
        val hex = buildString(digest.size * 2) {
            for (b in digest) {
                val v = b.toInt() and 0xFF
                val digits = "0123456789abcdef"
                append(digits[v ushr 4])
                append(digits[v and 0x0F])
            }
        }
        return File(diskCacheDir(context), "$hex.jpg")
    }

    fun readFromDisk(context: Context, key: String, preferRgb565: Boolean): Bitmap? {
        return try {
            val file = diskFileForKey(context, key)
            if (!file.exists() || !file.isFile || file.length() <= 0L) return null
            val opts = android.graphics.BitmapFactory.Options().apply {
                inPreferredConfig = if (preferRgb565) Bitmap.Config.RGB_565 else Bitmap.Config.ARGB_8888
            }
            android.graphics.BitmapFactory.decodeFile(file.absolutePath, opts)
        } catch (_: Throwable) {
            null
        }
    }

    fun writeToDisk(context: Context, key: String, bitmap: Bitmap) {
        try {
            if (bitmap.isRecycled) return
            val dir = diskCacheDir(context)
            val file = diskFileForKey(context, key)
            val temp = File(dir, "${file.name}.tmp")
            java.io.FileOutputStream(temp).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 82, out)
            }
            if (temp.exists() && temp.length() > 0L) {
                if (!temp.renameTo(file)) {
                    temp.copyTo(file, overwrite = true)
                    temp.delete()
                }
            } else {
                temp.delete()
            }
            pruneDiskCacheIfNeeded(dir)
        } catch (_: Throwable) {
            // Non-fatal: memory cache still works
        }
    }

    private fun pruneDiskCacheIfNeeded(dir: File) {
        val files = dir.listFiles()?.filter { it.isFile } ?: return
        var total = 0L
        for (f in files) total += f.length()
        if (total <= MAX_DISK_CACHE_BYTES) return
        val target = (MAX_DISK_CACHE_BYTES * 3L) / 4L
        for (f in files.sortedBy { it.lastModified() }) {
            if (total <= target) break
            val len = f.length()
            if (f.delete()) total -= len
        }
    }
}

private val videoThumbSemaphoreLow = Semaphore(2)
private val videoThumbSemaphoreBalanced = Semaphore(3)
private val videoThumbSemaphoreHigh = Semaphore(4)

private suspend fun loadVideoThumbnailBitmap(context: Context, video: VideoItem): Bitmap? {
    val appContext = context.applicationContext ?: context
    VideoThumbnailCache.configureForDevice(appContext)
    val cacheKey = VideoThumbnailCache.cacheKeyFor(video)
    VideoThumbnailCache.get(cacheKey)?.let { return it }
    val perfProfile = DevicePerformanceManager.getProfile(appContext)
    val thumbDim = perfProfile.videoThumbMaxDimPx.coerceIn(192, 480)
    val decodeSemaphore = when {
        perfProfile.videoThumbConcurrency <= 2 -> videoThumbSemaphoreLow
        perfProfile.videoThumbConcurrency >= 4 -> videoThumbSemaphoreHigh
        else -> videoThumbSemaphoreBalanced
    }

    return withContext(Dispatchers.IO) {
        VideoThumbnailCache.get(cacheKey)?.let { return@withContext it }
        // Fast persistent disk-cache hit avoids invoking MediaMetadataRetriever repeatedly
        VideoThumbnailCache.readFromDisk(appContext, cacheKey, perfProfile.preferRgb565)?.let { diskBmp ->
            VideoThumbnailCache.put(cacheKey, diskBmp)
            return@withContext diskBmp
        }
        decodeSemaphore.withPermit {
            VideoThumbnailCache.get(cacheKey)?.let { return@withPermit it }
            VideoThumbnailCache.readFromDisk(appContext, cacheKey, perfProfile.preferRgb565)?.let { diskBmp ->
                VideoThumbnailCache.put(cacheKey, diskBmp)
                return@withPermit diskBmp
            }
            var bmp: Bitmap? = null
            try {
                val contentUri = video.contentUriString?.takeIf { it.isNotBlank() }?.let {
                    runCatching { Uri.parse(it) }.getOrNull()
                }
                if (contentUri != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    bmp = runCatching {
                        appContext.contentResolver.loadThumbnail(contentUri, Size(thumbDim, thumbDim), null)
                    }.getOrNull()
                }
                if (bmp == null) {
                    val file = video.path.takeIf { it.isNotBlank() && !it.startsWith("content://") }?.let { File(it) }
                    if (file != null && file.exists() && file.isFile && file.canRead() && file.length() > 0L) {
                        val retriever = MediaMetadataRetriever()
                        bmp = try {
                            retriever.setDataSource(file.absolutePath)
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                                retriever.getScaledFrameAtTime(
                                    1_000_000L,
                                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                                    thumbDim,
                                    thumbDim
                                ) ?: retriever.frameAtTime
                            } else {
                                retriever.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                                    ?: retriever.frameAtTime
                            }
                        } catch (e: kotlinx.coroutines.CancellationException) {
                            throw e
                        } catch (_: Throwable) {
                            null
                        } finally {
                            runCatching { retriever.release() }
                        }
                    } else if (contentUri != null) {
                        val retriever = MediaMetadataRetriever()
                        bmp = try {
                            retriever.setDataSource(appContext, contentUri)
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                                retriever.getScaledFrameAtTime(
                                    1_000_000L,
                                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                                    thumbDim,
                                    thumbDim
                                ) ?: retriever.frameAtTime
                            } else {
                                retriever.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                                    ?: retriever.frameAtTime
                            }
                        } catch (e: kotlinx.coroutines.CancellationException) {
                            throw e
                        } catch (_: Throwable) {
                            null
                        } finally {
                            runCatching { retriever.release() }
                        }
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (t: Throwable) {
                if (t is OutOfMemoryError) {
                    VideoThumbnailCache.evictAll()
                }
                bmp = null
            }
            bmp?.let {
                VideoThumbnailCache.put(cacheKey, it)
                VideoThumbnailCache.writeToDisk(appContext, cacheKey, it)
            }
            bmp
        }
    }
}

@Composable
fun VideoThumbnailImage(
    video: VideoItem,
    contentDescription: String,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    placeholderBg: Color = Color(0xFF0E1D34)
) {
    val context = LocalContext.current
    val accent = LocalAppPreferences.current.accentColor
    val cacheKey = VideoThumbnailCache.cacheKeyFor(video)
    val thumbnailBitmap by produceState<Bitmap?>(
        initialValue = VideoThumbnailCache.get(cacheKey),
        key1 = cacheKey,
        key2 = video.contentUriString
    ) {
        if (value == null) {
            value = loadVideoThumbnailBitmap(context, video)
        }
    }

    Box(
        modifier = modifier.background(placeholderBg),
        contentAlignment = Alignment.Center
    ) {
        val bmp = thumbnailBitmap
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = contentDescription,
                contentScale = contentScale,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(
                imageVector = if (video.category == VideoCategory.FILMS) Icons.Default.Movie else Icons.Default.VideoFile,
                contentDescription = contentDescription,
                tint = accent.copy(alpha = 0.8f),
                modifier = Modifier.size(34.dp)
            )
        }
    }
}

@Composable
fun FilmResumeChoiceDialog(
    film: VideoItem,
    onContinueWatching: () -> Unit,
    onStartFromBeginning: () -> Unit,
    onDismiss: () -> Unit
) {
    val accent = LocalAppPreferences.current.accentColor
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = film.title,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        },
        text = {
            Text(
                text = "You left off at ${formatVideoDuration(film.lastPositionMs)} of ${film.formattedDuration}.",
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        confirmButton = {
            Button(
                onClick = onContinueWatching,
                colors = ButtonDefaults.buttonColors(containerColor = accent),
                modifier = Modifier.testTag("film_continue_watching_button")
            ) {
                Text(stringResource(R.string.video_continue_watching), fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.action_cancel))
                }
                OutlinedButton(
                    onClick = onStartFromBeginning,
                    modifier = Modifier.testTag("film_start_beginning_button")
                ) {
                    Text(stringResource(R.string.video_start_from_beginning))
                }
            }
        }
    )
}

@Composable
fun VideoDetailsDialog(
    video: VideoItem,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = video.title,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DetailLine("File name", video.name)
                DetailLine("Category", video.category.label)
                DetailLine("Duration", video.formattedDuration)
                DetailLine("Size", video.formattedSize)
                if (video.resolutionLabel.isNotBlank()) {
                    DetailLine("Resolution", video.resolutionLabel)
                }
                DetailLine("Format", video.mimeType)
                if (video.folderName.isNotBlank()) {
                    DetailLine("Folder", video.folderName)
                }
                DetailLine(
                    "Subtitles",
                    if (video.sidecarSubtitles.isNotEmpty()) {
                        "${video.sidecarSubtitles.size} external subtitle file(s) found"
                    } else {
                        "Checked in stream when playing"
                    }
                )
                DetailLine("Location", video.path)
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_ok))
            }
        }
    )
}

@Composable
private fun DetailLine(label: String, value: String) {
    Column(modifier = Modifier.fillMaxWidth()) {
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
fun AssignCategoryPickerDialog(
    targetCategory: VideoCategory,
    candidates: List<VideoItem>,
    onPickVideo: (VideoItem) -> Unit,
    onDismiss: () -> Unit
) {
    val accent = LocalAppPreferences.current.accentColor
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Add to ${targetCategory.label}",
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            if (candidates.isEmpty()) {
                Text(
                    text = "All discovered videos are already in ${targetCategory.label} or no videos are available on this device.",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(candidates, key = { it.normalizedPath }) { item ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                                .clickable { onPickVideo(item) }
                                .padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            VideoThumbnailImage(
                                video = item,
                                contentDescription = item.title,
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(RoundedCornerShape(8.dp))
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.title,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${item.formattedDuration} • ${item.formattedSize} • ${item.category.label}",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                text = "Add",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = accent
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

@Composable
fun SubtitlesPickerDialog(
    tracks: List<VideoSubtitleTrack>,
    selectedTrackId: String?,
    onSelectTrack: (String?) -> Unit,
    onDismiss: () -> Unit
) {
    val accent = LocalAppPreferences.current.accentColor
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(Icons.Default.Subtitles, contentDescription = null, tint = accent)
        },
        title = {
            Text("Subtitles", fontSize = 17.sp, fontWeight = FontWeight.Bold)
        },
        text = {
            if (tracks.isEmpty()) {
                Text(
                    text = stringResource(R.string.video_no_subtitles),
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("subtitles_empty_text")
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                onSelectTrack(null)
                                onDismiss()
                            }
                            .padding(vertical = 6.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = selectedTrackId == null,
                            onClick = {
                                onSelectTrack(null)
                                onDismiss()
                            },
                            colors = RadioButtonDefaults.colors(selectedColor = accent)
                        )
                        Text("Off", fontSize = 14.sp)
                    }
                    tracks.forEach { track ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    onSelectTrack(track.id)
                                    onDismiss()
                                }
                                .padding(vertical = 6.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = track.id == selectedTrackId,
                                onClick = {
                                    onSelectTrack(track.id)
                                    onDismiss()
                                },
                                colors = RadioButtonDefaults.colors(selectedColor = accent)
                            )
                            Column {
                                Text(track.label, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                                if (!track.language.isNullOrBlank()) {
                                    Text(
                                        track.language,
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_ok))
            }
        }
    )
}

@Composable
fun CastDevicePickerDialog(
    castState: VideoCastState,
    currentVideo: VideoItem?,
    onStartDiscovery: () -> Unit,
    onStopDiscovery: () -> Unit,
    onRefreshDevices: () -> Unit,
    onSelectDevice: (VideoCastDevice) -> Unit,
    onToggleCastPlayPause: () -> Unit,
    onSeekCast: (Long) -> Unit,
    onDisconnect: () -> Unit,
    onDismiss: () -> Unit
) {
    val accent = LocalAppPreferences.current.accentColor
    val isDark = com.example.ui.theme.LocalIsDarkTheme.current

    DisposableEffect(Unit) {
        onStartDiscovery()
        onDispose {
            onStopDiscovery()
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("cast_device_dialog"),
        icon = {
            Icon(
                imageVector = if (castState.isCasting) Icons.Default.CastConnected else Icons.Default.Cast,
                contentDescription = null,
                tint = accent
            )
        },
        title = {
            Text(
                text = stringResource(R.string.video_cast_to_tv),
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (castState.isCasting && castState.connectedDevice != null) {
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = accent.copy(alpha = if (isDark) 0.16f else 0.10f)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, accent.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Tv, contentDescription = null, tint = accent)
                                Spacer(modifier = Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Casting to ${castState.connectedDevice.name}",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    if (currentVideo != null) {
                                        Text(
                                            text = currentVideo.title,
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }

                            val dur = castState.castDurationMs.coerceAtLeast(1L)
                            val frac = (castState.castPositionMs.toFloat() / dur.toFloat()).coerceIn(0f, 1f)
                            Slider(
                                value = frac,
                                onValueChange = { onSeekCast((it * dur).toLong()) },
                                colors = SliderDefaults.colors(
                                    thumbColor = accent,
                                    activeTrackColor = accent
                                ),
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(formatVideoDuration(castState.castPositionMs), fontSize = 11.sp)
                                Text(formatVideoDuration(castState.castDurationMs), fontSize = 11.sp)
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(
                                    onClick = { onSeekCast((castState.castPositionMs - 10_000L).coerceAtLeast(0L)) }
                                ) {
                                    Icon(Icons.Default.Replay10, contentDescription = "Rewind 10s on TV")
                                }
                                IconButton(
                                    onClick = onToggleCastPlayPause,
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(CircleShape)
                                        .background(accent)
                                ) {
                                    Icon(
                                        imageVector = if (castState.castIsPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                        contentDescription = "Play or pause on TV",
                                        tint = Color.White
                                    )
                                }
                                IconButton(
                                    onClick = { onSeekCast(castState.castPositionMs + 10_000L) }
                                ) {
                                    Icon(Icons.Default.FastForward, contentDescription = "Forward 10s on TV")
                                }
                            }

                            OutlinedButton(
                                onClick = onDisconnect,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("cast_disconnect_button")
                            ) {
                                Text("Disconnect", fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                } else {
                    castState.statusMessage?.let { msg ->
                        Text(
                            text = msg,
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("cast_status_message")
                        )
                    }

                    if (!castState.isCastFrameworkAvailable) {
                        Text(
                            text = stringResource(R.string.video_no_cast_devices),
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("cast_empty_devices_message")
                        )
                    } else if (castState.devices.isEmpty()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (castState.isDiscovering) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(22.dp),
                                    strokeWidth = 2.dp,
                                    color = accent
                                )
                            }
                            Text(
                                text = stringResource(R.string.video_no_cast_devices),
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.testTag("cast_empty_devices_message")
                            )
                        }
                    } else {
                        HorizontalDivider()
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 220.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            items(castState.devices, key = { it.id }) { dev ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                                        .clickable { onSelectDevice(dev) }
                                        .padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Default.Tv, contentDescription = null, tint = accent)
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = dev.name,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (dev.description.isNotBlank()) {
                                            Text(
                                                text = dev.description,
                                                fontSize = 11.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                    if (dev.isConnected) {
                                        Icon(Icons.Default.CheckCircle, contentDescription = "Connected", tint = accent)
                                    } else if (dev.isConnecting) {
                                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                    } else {
                                        Text("Cast", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = accent)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (!castState.isCasting) {
                TextButton(
                    onClick = onRefreshDevices,
                    modifier = Modifier.testTag("cast_refresh_button")
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Scan")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        }
    )
}
