package com.example.ui.screens.gallery

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.example.data.gallery.GalleryItem
import com.example.data.gallery.GalleryItemDetails
import com.example.util.LocalAppPreferences
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.abs

@Composable
fun GalleryPhotoViewerOverlay(
    photos: List<GalleryItem>,
    initialIndex: Int,
    onDismiss: () -> Unit,
    onToggleFavorite: (GalleryItem) -> Unit,
    onShareItem: (GalleryItem) -> Unit,
    onDeleteItem: (GalleryItem) -> Unit,
    onInspectDetails: suspend (GalleryItem) -> GalleryItemDetails
) {
    if (photos.isEmpty()) {
        LaunchedEffect(Unit) { onDismiss() }
        return
    }

    val safeStartIndex = initialIndex.coerceIn(0, (photos.size - 1).coerceAtLeast(0))
    val pagerState = rememberPagerState(initialPage = safeStartIndex, pageCount = { photos.size })
    val scope = rememberCoroutineScope()

    var controlsVisible by remember { mutableStateOf(true) }
    var isCurrentPageZoomed by remember { mutableStateOf(false) }
    var activeDetails by remember { mutableStateOf<GalleryItemDetails?>(null) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    val currentItem = photos.getOrNull(pagerState.currentPage.coerceIn(0, photos.lastIndex))
        ?: photos.first()

    BackHandler {
        when {
            activeDetails != null -> activeDetails = null
            showDeleteConfirm -> showDeleteConfirm = false
            else -> onDismiss()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .testTag("gallery_photo_viewer")
    ) {
        HorizontalPager(
            state = pagerState,
            userScrollEnabled = !isCurrentPageZoomed,
            modifier = Modifier
                .fillMaxSize()
                .testTag("gallery_viewer_pager")
        ) { page ->
            val photo = photos[page]
            ZoomablePhotoPage(
                item = photo,
                isActivePage = pagerState.currentPage == page,
                onTap = { controlsVisible = !controlsVisible },
                onZoomChanged = { zoomed ->
                    if (pagerState.currentPage == page) {
                        isCurrentPageZoomed = zoomed
                    }
                }
            )
        }

        AnimatedVisibility(
            visible = controlsVisible,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(180)),
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Black.copy(alpha = 0.78f), Color.Transparent)
                        )
                    )
                    .statusBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("gallery_viewer_close_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Close viewer",
                        tint = Color.White
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = currentItem.name,
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("gallery_viewer_title")
                    )
                    Text(
                        text = "${pagerState.currentPage + 1} / ${photos.size} • ${currentItem.folderDisplayName}",
                        color = GalleryPalette.TextSecondary,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                IconButton(
                    onClick = { onToggleFavorite(currentItem) },
                    modifier = Modifier.testTag("gallery_viewer_favorite_button")
                ) {
                    Icon(
                        imageVector = if (currentItem.isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                        contentDescription = if (currentItem.isFavorite) "Remove favorite" else "Add favorite",
                        tint = if (currentItem.isFavorite) GalleryPalette.FavoriteHeart else Color.White
                    )
                }

                IconButton(
                    onClick = {
                        scope.launch {
                            activeDetails = onInspectDetails(currentItem)
                        }
                    },
                    modifier = Modifier.testTag("gallery_viewer_info_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Info,
                        contentDescription = "Image details",
                        tint = Color.White
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = controlsVisible,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(180)),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.82f))
                        )
                    )
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                ViewerActionButton(
                    icon = Icons.Default.Share,
                    label = "Share",
                    tint = Color.White,
                    testTag = "gallery_viewer_share_button",
                    onClick = { onShareItem(currentItem) }
                )

                ViewerActionButton(
                    icon = if (currentItem.isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                    label = "Favorite",
                    tint = if (currentItem.isFavorite) GalleryPalette.FavoriteHeart else Color.White,
                    testTag = "gallery_viewer_bottom_favorite_button",
                    onClick = { onToggleFavorite(currentItem) }
                )

                ViewerActionButton(
                    icon = Icons.Default.Info,
                    label = "Details",
                    tint = Color.White,
                    testTag = "gallery_viewer_bottom_info_button",
                    onClick = {
                        scope.launch {
                            activeDetails = onInspectDetails(currentItem)
                        }
                    }
                )

                ViewerActionButton(
                    icon = Icons.Default.DeleteOutline,
                    label = "Delete",
                    tint = GalleryPalette.Danger,
                    testTag = "gallery_viewer_delete_button",
                    onClick = { showDeleteConfirm = true }
                )
            }
        }
    }

    if (showDeleteConfirm) {
        GalleryConfirmDeleteDialog(
            count = 1,
            singleItemName = currentItem.name,
            onConfirm = {
                showDeleteConfirm = false
                onDeleteItem(currentItem)
            },
            onDismiss = { showDeleteConfirm = false }
        )
    }

    if (activeDetails != null) {
        GalleryDetailsSheet(
            details = activeDetails!!,
            onDismiss = { activeDetails = null }
        )
    }
}

@Composable
private fun ZoomablePhotoPage(
    item: GalleryItem,
    isActivePage: Boolean,
    onTap: () -> Unit,
    onZoomChanged: (Boolean) -> Unit
) {
    val context = LocalContext.current
    var targetScale by remember(item.id) { mutableFloatStateOf(1f) }
    var targetOffset by remember(item.id) { mutableStateOf(Offset.Zero) }
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }

    val animatedScale by animateFloatAsState(
        targetValue = targetScale,
        animationSpec = tween(durationMillis = 160),
        label = "photo_zoom_scale"
    )

    LaunchedEffect(isActivePage) {
        if (!isActivePage && targetScale != 1f) {
            targetScale = 1f
            targetOffset = Offset.Zero
        }
    }

    LaunchedEffect(targetScale) {
        onZoomChanged(targetScale > 1.02f)
    }

    val modelData: Any = remember(item.path, item.contentUriString) {
        val file = File(item.path)
        when {
            !item.contentUriString.isNullOrBlank() -> Uri.parse(item.contentUriString)
            file.exists() -> file
            else -> item.path
        }
    }

    fun clampOffset(raw: Offset, scale: Float, container: IntSize): Offset {
        if (scale <= 1.01f || container.width == 0 || container.height == 0) return Offset.Zero
        val maxX = (container.width * (scale - 1f)) / 2f
        val maxY = (container.height * (scale - 1f)) / 2f
        return Offset(
            x = raw.x.coerceIn(-maxX, maxX),
            y = raw.y.coerceIn(-maxY, maxY)
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { viewportSize = it }
            .pointerInput(item.id) {
                detectTapGestures(
                    onTap = { onTap() },
                    onDoubleTap = { tapOffset ->
                        if (targetScale > 1.05f) {
                            targetScale = 1f
                            targetOffset = Offset.Zero
                        } else {
                            val newScale = 2.5f
                            val center = Offset(viewportSize.width / 2f, viewportSize.height / 2f)
                            val focusShift = (center - tapOffset) * (newScale - 1f) * 0.45f
                            targetScale = newScale
                            targetOffset = clampOffset(focusShift, newScale, viewportSize)
                        }
                    }
                )
            }
            .pointerInput(item.id) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        val pointerCount = event.changes.count { it.pressed }
                        val zoomChange = event.calculateZoom()
                        val panChange = event.calculatePan()

                        val isPinching = pointerCount >= 2 && abs(zoomChange - 1f) > 0.001f
                        val isZoomedPan = targetScale > 1.02f && panChange != Offset.Zero

                        if (isPinching || isZoomedPan) {
                            val nextScale = (targetScale * zoomChange).coerceIn(1f, 4f)
                            val nextOffset = if (nextScale <= 1.01f) {
                                Offset.Zero
                            } else {
                                clampOffset(targetOffset + panChange, nextScale, viewportSize)
                            }
                            targetScale = nextScale
                            targetOffset = nextOffset
                            event.changes.forEach { change ->
                                if (change.pressed) change.consume()
                            }
                        }
                    } while (event.changes.any { it.pressed })
                }
            }
            .testTag("gallery_zoomable_photo"),
        contentAlignment = Alignment.Center
    ) {
        SubcomposeAsyncImage(
            model = ImageRequest.Builder(context)
                .data(modelData)
                .crossfade(true)
                .build(),
            contentDescription = item.name,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = animatedScale
                    scaleY = animatedScale
                    translationX = targetOffset.x
                    translationY = targetOffset.y
                },
            error = {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.BrokenImage,
                        contentDescription = "Unable to display image",
                        tint = GalleryPalette.TextSecondary,
                        modifier = Modifier.size(48.dp)
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Unable to load ${item.name}",
                        color = GalleryPalette.TextSecondary,
                        fontSize = 13.sp
                    )
                }
            }
        )
    }
}

@Composable
fun GalleryVideoPlayerOverlay(
    videoItem: GalleryItem,
    onDismiss: () -> Unit,
    onToggleFavorite: (GalleryItem) -> Unit,
    onShareItem: (GalleryItem) -> Unit,
    onDeleteItem: (GalleryItem) -> Unit,
    onInspectDetails: suspend (GalleryItem) -> GalleryItemDetails
) {
    val context = LocalContext.current
    val accentColor = LocalAppPreferences.current.accentColor
    val scope = rememberCoroutineScope()

    var controlsVisible by remember { mutableStateOf(true) }
    var isPlaying by remember { mutableStateOf(false) }
    var isMuted by remember { mutableStateOf(false) }
    var currentPosMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember(videoItem.id) { mutableLongStateOf(videoItem.durationMs.coerceAtLeast(0L)) }
    var sliderDragFraction by remember { mutableStateOf<Float?>(null) }
    var activeDetails by remember { mutableStateOf<GalleryItemDetails?>(null) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    val videoUri: Uri? = remember(videoItem.path, videoItem.contentUriString) {
        val file = File(videoItem.path)
        when {
            file.exists() -> Uri.fromFile(file)
            !videoItem.contentUriString.isNullOrBlank() -> runCatching { Uri.parse(videoItem.contentUriString) }.getOrNull()
            else -> null
        }
    }

    val exoPlayer: ExoPlayer? = remember(videoItem.id) {
        runCatching {
            ExoPlayer.Builder(context).build().apply {
                if (videoUri != null) {
                    setMediaItem(MediaItem.fromUri(videoUri))
                    prepare()
                    playWhenReady = true
                }
            }
        }.getOrNull()
    }

    DisposableEffect(exoPlayer) {
        val player = exoPlayer
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                val d = player?.duration ?: 0L
                if (d > 0L) durationMs = d
            }
        }
        player?.addListener(listener)
        onDispose {
            player?.removeListener(listener)
            runCatching { player?.release() }
        }
    }

    LaunchedEffect(exoPlayer, isPlaying) {
        val player = exoPlayer ?: return@LaunchedEffect
        while (true) {
            if (sliderDragFraction == null) {
                currentPosMs = player.currentPosition.coerceAtLeast(0L)
                val d = player.duration
                if (d > 0L) durationMs = d
            }
            delay(if (isPlaying) 250L else 600L)
        }
    }

    BackHandler {
        when {
            activeDetails != null -> activeDetails = null
            showDeleteConfirm -> showDeleteConfirm = false
            else -> onDismiss()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(Unit) {
                detectTapGestures(onTap = { controlsVisible = !controlsVisible })
            }
            .testTag("gallery_video_player")
    ) {
        if (exoPlayer != null) {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        useController = false
                        player = exoPlayer
                        keepScreenOn = true
                    }
                },
                update = { view ->
                    if (view.player !== exoPlayer) {
                        view.player = exoPlayer
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
        }

        AnimatedVisibility(
            visible = controlsVisible,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(180)),
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Black.copy(alpha = 0.78f), Color.Transparent)
                        )
                    )
                    .statusBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("gallery_video_close_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Close video player",
                        tint = Color.White
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = videoItem.name,
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${videoItem.formattedSize} • ${videoItem.folderDisplayName}",
                        color = GalleryPalette.TextSecondary,
                        fontSize = 11.sp,
                        maxLines = 1
                    )
                }

                IconButton(
                    onClick = { onToggleFavorite(videoItem) },
                    modifier = Modifier.testTag("gallery_video_favorite_button")
                ) {
                    Icon(
                        imageVector = if (videoItem.isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                        contentDescription = "Toggle favorite",
                        tint = if (videoItem.isFavorite) GalleryPalette.FavoriteHeart else Color.White
                    )
                }

                IconButton(
                    onClick = {
                        scope.launch {
                            activeDetails = onInspectDetails(videoItem)
                        }
                    },
                    modifier = Modifier.testTag("gallery_video_info_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Info,
                        contentDescription = "Video details",
                        tint = Color.White
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = controlsVisible,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(180)),
            modifier = Modifier.align(Alignment.Center)
        ) {
            Surface(
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.56f),
                modifier = Modifier.size(64.dp)
            ) {
                IconButton(
                    onClick = {
                        exoPlayer?.let { p ->
                            if (p.isPlaying) {
                                p.pause()
                                isPlaying = false
                            } else {
                                if (p.playbackState == Player.STATE_ENDED) {
                                    p.seekTo(0L)
                                }
                                p.play()
                                isPlaying = true
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("gallery_video_play_pause_button")
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = if (isPlaying) "Pause video" else "Play video",
                        tint = Color.White,
                        modifier = Modifier.size(34.dp)
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = controlsVisible,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(180)),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.86f))
                        )
                    )
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                val safeDuration = durationMs.coerceAtLeast(1L)
                val fraction = sliderDragFraction ?: (currentPosMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
                val displayedMs = (fraction * safeDuration).toLong()

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = formatGalleryDuration(displayedMs),
                        color = Color.White,
                        fontSize = 11.sp,
                        modifier = Modifier.width(44.dp)
                    )
                    Slider(
                        value = fraction,
                        onValueChange = { sliderDragFraction = it },
                        onValueChangeFinished = {
                            val targetMs = ((sliderDragFraction ?: fraction) * safeDuration).toLong()
                            exoPlayer?.seekTo(targetMs)
                            currentPosMs = targetMs
                            sliderDragFraction = null
                        },
                        colors = SliderDefaults.colors(
                            thumbColor = accentColor,
                            activeTrackColor = accentColor,
                            inactiveTrackColor = Color.White.copy(alpha = 0.25f)
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("gallery_video_seek_slider")
                    )
                    Text(
                        text = formatGalleryDuration(durationMs),
                        color = GalleryPalette.TextSecondary,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(start = 6.dp)
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ViewerActionButton(
                        icon = if (isMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                        label = if (isMuted) "Unmute" else "Mute",
                        tint = Color.White,
                        testTag = "gallery_video_mute_button",
                        onClick = {
                            val next = !isMuted
                            isMuted = next
                            exoPlayer?.volume = if (next) 0f else 1f
                        }
                    )
                    ViewerActionButton(
                        icon = Icons.Default.Share,
                        label = "Share",
                        tint = Color.White,
                        testTag = "gallery_video_share_button",
                        onClick = { onShareItem(videoItem) }
                    )
                    ViewerActionButton(
                        icon = Icons.Default.DeleteOutline,
                        label = "Delete",
                        tint = GalleryPalette.Danger,
                        testTag = "gallery_video_delete_button",
                        onClick = {
                            exoPlayer?.pause()
                            showDeleteConfirm = true
                        }
                    )
                }
            }
        }
    }

    if (showDeleteConfirm) {
        GalleryConfirmDeleteDialog(
            count = 1,
            singleItemName = videoItem.name,
            onConfirm = {
                showDeleteConfirm = false
                onDeleteItem(videoItem)
            },
            onDismiss = { showDeleteConfirm = false }
        )
    }

    if (activeDetails != null) {
        GalleryDetailsSheet(
            details = activeDetails!!,
            onDismiss = { activeDetails = null }
        )
    }
}

@Composable
private fun ViewerActionButton(
    icon: ImageVector,
    label: String,
    tint: Color,
    testTag: String,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .testTag(testTag)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = label,
            color = tint.copy(alpha = 0.9f),
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium
        )
    }
}
