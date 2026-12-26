package com.example.ui.screens.gallery

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroidSize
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.data.gallery.GalleryImage
import com.example.data.gallery.GalleryImageInfo
import com.example.ui.components.FileDestinationMode
import com.example.ui.components.FileDestinationPickerDialog
import com.example.ui.components.FileRenameDialog
import java.io.File
import kotlin.math.abs

/**
 * Full-screen swipeable image viewer with pinch-to-zoom, double-tap zoom,
 * toggleable overlay controls, Favorite, Share, Delete confirmation, and Image Info menu.
 */
@Composable
fun GalleryViewerOverlay(
    images: List<GalleryImage>,
    initialIndex: Int,
    onClose: () -> Unit,
    onToggleFavorite: (GalleryImage) -> Unit,
    onShare: (GalleryImage) -> Unit,
    onDelete: (GalleryImage) -> Unit,
    onResolveInfo: (GalleryImage) -> GalleryImageInfo,
    applySystemBarInsets: Boolean = false,
    modifier: Modifier = Modifier,
    onRename: (GalleryImage, String) -> Unit = { _, _ -> },
    onMove: (GalleryImage, String) -> Unit = { _, _ -> },
    onCopy: (GalleryImage, String) -> Unit = { _, _ -> },
    getQuickFolders: () -> List<File> = { emptyList() },
    listSubdirectories: suspend (String) -> List<File> = { emptyList() },
    onCreateFolder: suspend (String, String) -> File? = { _, _ -> null },
    onOpenWith: (GalleryImage) -> Unit = {}
) {
    if (images.isEmpty()) {
        LaunchedEffect(Unit) { onClose() }
        return
    }

    val safeInitial = initialIndex.coerceIn(0, (images.size - 1).coerceAtLeast(0))
    val pagerState = rememberPagerState(initialPage = safeInitial, pageCount = { images.size })
    val currentImage = images.getOrElse(pagerState.currentPage) { images.first() }

    var showControls by remember { mutableStateOf(true) }
    var isCurrentZoomed by remember { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var activeInfo by remember { mutableStateOf<GalleryImageInfo?>(null) }
    var pendingDeleteImage by remember { mutableStateOf<GalleryImage?>(null) }
    var pendingRenameImage by remember { mutableStateOf<GalleryImage?>(null) }
    var pendingDestinationTarget by remember { mutableStateOf<Pair<GalleryImage, FileDestinationMode>?>(null) }

    LaunchedEffect(pagerState.currentPage) {
        isCurrentZoomed = false
    }

    BackHandler(enabled = true) {
        when {
            activeInfo != null -> activeInfo = null
            pendingDeleteImage != null -> pendingDeleteImage = null
            pendingRenameImage != null -> pendingRenameImage = null
            pendingDestinationTarget != null -> pendingDestinationTarget = null
            else -> onClose()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(GalleryPalette.Background)
            .testTag("gallery_viewer_overlay")
    ) {
        HorizontalPager(
            state = pagerState,
            userScrollEnabled = !isCurrentZoomed,
            key = { index -> images.getOrNull(index)?.selectionKey ?: index },
            modifier = Modifier
                .fillMaxSize()
                .testTag("gallery_viewer_pager")
        ) { pageIndex ->
            val pageImage = images[pageIndex]
            val isActivePage = pagerState.currentPage == pageIndex

            ZoomableGalleryPage(
                image = pageImage,
                isActivePage = isActivePage,
                onSingleTap = { showControls = !showControls },
                onZoomChanged = { zoomed ->
                    if (isActivePage) {
                        isCurrentZoomed = zoomed
                    }
                }
            )
        }

        // Top controls bar
        AnimatedVisibility(
            visible = showControls,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(180)),
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(GalleryPalette.SurfaceDark.copy(alpha = 0.94f), Color.Transparent)
                        )
                    )
                    .then(if (applySystemBarInsets) Modifier.statusBarsPadding() else Modifier)
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onClose,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("viewer_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.action_back),
                        tint = GalleryPalette.TextPrimary
                    )
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 6.dp)
                ) {
                    Text(
                        text = currentImage.name,
                        color = GalleryPalette.TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = stringResource(R.string.gallery_viewer_counter_fmt, pagerState.currentPage + 1, images.size),
                        color = GalleryPalette.TextSecondary,
                        fontSize = 12.sp
                    )
                }

                IconButton(
                    onClick = { activeInfo = onResolveInfo(currentImage) },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("viewer_info_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Info,
                        contentDescription = stringResource(R.string.gallery_viewer_details_desc),
                        tint = GalleryPalette.TextPrimary
                    )
                }

                Box {
                    IconButton(
                        onClick = { showOverflowMenu = true },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("viewer_more_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.MoreVert,
                            contentDescription = stringResource(R.string.action_more_options),
                            tint = GalleryPalette.TextPrimary
                        )
                    }
                    DropdownMenu(
                        expanded = showOverflowMenu,
                        onDismissRequest = { showOverflowMenu = false },
                        containerColor = GalleryPalette.SurfaceDark
                    ) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = stringResource(R.string.file_action_rename),
                                    color = GalleryPalette.TextPrimary,
                                    fontSize = 14.sp
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.DriveFileRenameOutline,
                                    contentDescription = null,
                                    tint = GalleryPalette.TextSecondary
                                )
                            },
                            onClick = {
                                showOverflowMenu = false
                                pendingRenameImage = currentImage
                            },
                            modifier = Modifier.testTag("viewer_rename_menu_item")
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = stringResource(R.string.file_action_move),
                                    color = GalleryPalette.TextPrimary,
                                    fontSize = 14.sp
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.DriveFileMove,
                                    contentDescription = null,
                                    tint = GalleryPalette.TextSecondary
                                )
                            },
                            onClick = {
                                showOverflowMenu = false
                                pendingDestinationTarget = currentImage to FileDestinationMode.MOVE
                            },
                            modifier = Modifier.testTag("viewer_move_menu_item")
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = stringResource(R.string.cloud_action_copy),
                                    color = GalleryPalette.TextPrimary,
                                    fontSize = 14.sp
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.ContentCopy,
                                    contentDescription = null,
                                    tint = GalleryPalette.TextSecondary
                                )
                            },
                            onClick = {
                                showOverflowMenu = false
                                pendingDestinationTarget = currentImage to FileDestinationMode.COPY
                            },
                            modifier = Modifier.testTag("viewer_copy_menu_item")
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = stringResource(R.string.file_action_open_with),
                                    color = GalleryPalette.TextPrimary,
                                    fontSize = 14.sp
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.OpenInNew,
                                    contentDescription = null,
                                    tint = GalleryPalette.TextSecondary
                                )
                            },
                            onClick = {
                                showOverflowMenu = false
                                onOpenWith(currentImage)
                            },
                            modifier = Modifier.testTag("viewer_open_with_menu_item")
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = stringResource(R.string.gallery_viewer_info_menu),
                                    color = GalleryPalette.TextPrimary,
                                    fontSize = 14.sp
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Info,
                                    contentDescription = null,
                                    tint = GalleryPalette.TextSecondary
                                )
                            },
                            onClick = {
                                showOverflowMenu = false
                                activeInfo = onResolveInfo(currentImage)
                            },
                            modifier = Modifier.testTag("viewer_info_menu_item")
                        )
                    }
                }
            }
        }

        // Bottom controls bar (Favorite, Share, Delete — IMAGES ONLY, no video controls)
        AnimatedVisibility(
            visible = showControls,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(180)),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, GalleryPalette.SurfaceDark.copy(alpha = 0.94f))
                        )
                    )
                    .then(if (applySystemBarInsets) Modifier.navigationBarsPadding() else Modifier)
                    .padding(horizontal = 24.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                ViewerBottomAction(
                    icon = if (currentImage.isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                    label = stringResource(R.string.gallery_favorite_label),
                    tint = if (currentImage.isFavorite) GalleryPalette.RedAccent else GalleryPalette.TextPrimary,
                    isHighlighted = currentImage.isFavorite,
                    testTag = "viewer_favorite_button",
                    onClick = { onToggleFavorite(currentImage) }
                )

                ViewerBottomAction(
                    icon = Icons.Default.Share,
                    label = stringResource(R.string.file_action_share),
                    tint = GalleryPalette.TextPrimary,
                    isHighlighted = false,
                    testTag = "viewer_share_button",
                    onClick = { onShare(currentImage) }
                )

                ViewerBottomAction(
                    icon = Icons.Default.Delete,
                    label = stringResource(R.string.action_delete),
                    tint = GalleryPalette.DeleteAccent,
                    isHighlighted = false,
                    testTag = "viewer_delete_button",
                    onClick = { pendingDeleteImage = currentImage }
                )
            }
        }
    }

    activeInfo?.let { info ->
        GalleryImageInfoSheet(
            info = info,
            onDismiss = { activeInfo = null }
        )
    }

    pendingDeleteImage?.let { target ->
        GalleryDeleteConfirmationDialog(
            count = 1,
            singleFileName = target.name,
            onConfirm = {
                pendingDeleteImage = null
                onDelete(target)
            },
            onDismiss = { pendingDeleteImage = null }
        )
    }

    pendingRenameImage?.let { target ->
        FileRenameDialog(
            file = target.toFileItem(),
            primaryAccent = GalleryPalette.RedAccent,
            titleText = stringResource(R.string.gallery_viewer_rename_title),
            onDismiss = { pendingRenameImage = null },
            onConfirmRename = { newName ->
                onRename(target, newName)
                pendingRenameImage = null
            }
        )
    }

    pendingDestinationTarget?.let { (target, mode) ->
        FileDestinationPickerDialog(
            file = target.toFileItem(),
            mode = mode,
            primaryAccent = GalleryPalette.RedAccent,
            getQuickFolders = getQuickFolders,
            listSubdirectories = listSubdirectories,
            onCreateFolder = onCreateFolder,
            onDismiss = { pendingDestinationTarget = null },
            onConfirmDestination = { destPath ->
                when (mode) {
                    FileDestinationMode.MOVE -> onMove(target, destPath)
                    FileDestinationMode.COPY -> onCopy(target, destPath)
                }
                pendingDestinationTarget = null
            }
        )
    }
}

@Composable
private fun ViewerBottomAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color,
    isHighlighted: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .testTag(testTag)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(24.dp)
        )
        Spacer(modifier = Modifier.width(0.dp))
        Text(
            text = label,
            color = if (isHighlighted) GalleryPalette.RedAccent else GalleryPalette.TextSecondary,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
private fun ZoomableGalleryPage(
    image: GalleryImage,
    isActivePage: Boolean,
    onSingleTap: () -> Unit,
    onZoomChanged: (Boolean) -> Unit
) {
    val context = LocalContext.current
    var scale by remember(image.selectionKey) { mutableFloatStateOf(1f) }
    var offset by remember(image.selectionKey) { mutableStateOf(Offset.Zero) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }

    LaunchedEffect(isActivePage) {
        if (!isActivePage && (scale != 1f || offset != Offset.Zero)) {
            scale = 1f
            offset = Offset.Zero
        }
    }

    fun clampOffset(candidate: Offset, currentScale: Float): Offset {
        if (currentScale <= 1.01f || containerSize == IntSize.Zero) return Offset.Zero
        val maxX = (containerSize.width * (currentScale - 1f)) / 2f
        val maxY = (containerSize.height * (currentScale - 1f)) / 2f
        return Offset(
            x = candidate.x.coerceIn(-maxX, maxX),
            y = candidate.y.coerceIn(-maxY, maxY)
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { containerSize = it }
            .pointerInput(image.selectionKey) {
                detectTapGestures(
                    onTap = { onSingleTap() },
                    onDoubleTap = { tapOffset ->
                        if (scale > 1.05f) {
                            scale = 1f
                            offset = Offset.Zero
                            onZoomChanged(false)
                        } else {
                            val targetScale = 2.5f
                            val center = Offset(containerSize.width / 2f, containerSize.height / 2f)
                            val shifted = (center - tapOffset) * (targetScale - 1f)
                            scale = targetScale
                            offset = clampOffset(shifted, targetScale)
                            onZoomChanged(true)
                        }
                    }
                )
            }
            .pointerInput(image.selectionKey) {
                // Only capture multi-touch pinch, or 1-finger pan while already zoomed in;
                // leave unzoomed 1-finger horizontal drags unconsumed for HorizontalPager swiping.
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        val pressedCount = event.changes.count { it.pressed }
                        val zoomChange = event.calculateZoom()
                        val panChange = event.calculatePan()
                        val pinchDetected = pressedCount > 1 && (abs(zoomChange - 1f) > 0.005f || event.calculateCentroidSize(useCurrent = false) > 0f)
                        val panningWhileZoomed = scale > 1.02f && panChange != Offset.Zero

                        if (pinchDetected || panningWhileZoomed) {
                            val newScale = (scale * zoomChange).coerceIn(1f, 4f)
                            val newOffset = if (newScale > 1.02f) {
                                clampOffset(offset + panChange, newScale)
                            } else {
                                Offset.Zero
                            }
                            scale = newScale
                            offset = newOffset
                            onZoomChanged(newScale > 1.02f)

                            event.changes.forEach { change ->
                                if (change.positionChanged()) {
                                    change.consume()
                                }
                            }
                        }
                    } while (event.changes.any { it.pressed })
                }
            }
            .testTag("viewer_zoom_canvas_${image.selectionKey}"),
        contentAlignment = Alignment.Center
    ) {
        val thumbCacheKey = "thumb_${image.selectionKey}_${image.dateModifiedMs}_${image.sizeBytes}"
        val fullCacheKey = "full_${image.selectionKey}_${image.dateModifiedMs}_${image.sizeBytes}"
        val perfProfile = com.example.util.LocalDevicePerformanceProfile.current
        SubcomposeAsyncImage(
            model = androidx.compose.runtime.remember(fullCacheKey, perfProfile.isUnderMemoryPressure) {
                ImageRequest.Builder(context)
                    .data(image.effectiveModelData)
                    .memoryCacheKey(fullCacheKey)
                    .diskCacheKey(fullCacheKey)
                    .placeholderMemoryCacheKey(thumbCacheKey)
                    .size(if (perfProfile.isLowRam || perfProfile.isUnderMemoryPressure) 1280 else 1920)
                    .allowRgb565(perfProfile.preferRgb565)
                    .crossfade(perfProfile.enableCrossfade)
                    .build()
            },
            contentDescription = image.name,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = offset.x
                    translationY = offset.y
                },
            error = {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.BrokenImage,
                        contentDescription = image.name,
                        tint = GalleryPalette.TextSecondary,
                        modifier = Modifier.size(48.dp)
                    )
                }
            }
        )
    }
}
