package com.example.ui.screens.gallery

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.example.R
import com.example.data.gallery.GalleryAlbum
import com.example.data.gallery.GalleryImage
import com.example.data.gallery.GalleryImageInfo
import com.example.util.LocalDevicePerformanceProfile

/**
 * Theme-adaptive visual tokens for LinkUp's Gallery UI.
 * Automatically tracks Light, Dark/Black, System, and custom accent settings from LinkUpTheme.
 */
object GalleryPalette {
    val Background: Color
        @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.background

    val SurfaceDark: Color
        @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.surface

    val SurfaceElevated: Color
        @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.surfaceVariant

    val SurfaceTile: Color
        @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.surfaceVariant

    val BorderSubtle: Color
        @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.outline

    val RedAccent: Color
        @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.primary

    val RedAccentSoft: Color
        @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)

    val DeleteAccent: Color
        @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.error

    val OnAccent: Color
        @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.onPrimary

    val TextPrimary: Color
        @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.onSurface

    val TextSecondary: Color
        @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.onSurfaceVariant

    val TextMuted: Color
        @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun GalleryImageThumbnail(
    image: GalleryImage,
    isSelectionMode: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 10.dp,
    compactOverlay: Boolean = false,
    targetSizePx: Int? = null
) {
    val context = LocalContext.current
    val perfProfile = LocalDevicePerformanceProfile.current
    val effectiveTargetPx = targetSizePx?.coerceAtLeast(1) ?: perfProfile.thumbnailTargetPx
    val thumbShape = androidx.compose.runtime.remember(cornerRadius) { RoundedCornerShape(cornerRadius) }
    val thumbScale by animateFloatAsState(
        targetValue = if (isSelected) 0.90f else 1f,
        animationSpec = if (perfProfile.enableComplexAnimations) tween(160) else snap(),
        label = "thumb_scale"
    )
    val borderColor by animateColorAsState(
        targetValue = if (isSelected) GalleryPalette.RedAccent else Color.Transparent,
        animationSpec = if (perfProfile.enableComplexAnimations) tween(160) else snap(),
        label = "thumb_border"
    )

    Box(
        modifier = modifier
            .aspectRatio(1f)
            .clip(thumbShape)
            .background(GalleryPalette.SurfaceTile)
            .border(
                width = if (isSelected) 2.dp else 0.dp,
                color = borderColor,
                shape = thumbShape
            )
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .testTag("gallery_thumb_${image.selectionKey}")
    ) {
        val thumbKey = "thumb_${image.selectionKey}_${image.dateModifiedMs}_${image.sizeBytes}"
        val imageRequest = androidx.compose.runtime.remember(thumbKey, effectiveTargetPx, perfProfile.preferRgb565) {
            ImageRequest.Builder(context)
                .data(image.effectiveModelData)
                .memoryCacheKey(thumbKey)
                .diskCacheKey(thumbKey)
                .memoryCachePolicy(CachePolicy.ENABLED)
                .diskCachePolicy(CachePolicy.ENABLED)
                .crossfade(false)
                .size(effectiveTargetPx)
                .allowRgb565(perfProfile.preferRgb565)
                .build()
        }
        AsyncImage(
            model = imageRequest,
            contentDescription = image.name,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .scale(thumbScale)
                .clip(thumbShape)
                .background(GalleryPalette.SurfaceElevated)
        )

        if (isSelected) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.28f))
            )
        }

        if (isSelectionMode) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(if (compactOverlay) 4.dp else 6.dp)
                    .size(if (compactOverlay) 19.dp else 22.dp)
                    .clip(CircleShape)
                    .background(
                        if (isSelected) GalleryPalette.RedAccent
                        else Color.Black.copy(alpha = 0.55f)
                    )
                    .border(
                        width = 1.5.dp,
                        color = if (isSelected) GalleryPalette.RedAccent else Color.White.copy(alpha = 0.85f),
                        shape = CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (isSelected) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = stringResource(R.string.common_selected),
                        tint = GalleryPalette.OnAccent,
                        modifier = Modifier.size(if (compactOverlay) 12.dp else 14.dp)
                    )
                }
            }
        } else if (image.isFavorite) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(if (compactOverlay) 4.dp else 5.dp)
                    .size(if (compactOverlay) 18.dp else 20.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.52f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Favorite,
                    contentDescription = stringResource(R.string.gallery_favorite_label),
                    tint = GalleryPalette.RedAccent,
                    modifier = Modifier.size(if (compactOverlay) 11.dp else 12.dp)
                )
            }
        }
    }
}

@Composable
fun GalleryDateSectionHeader(
    title: String,
    count: Int,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    isFirstGroup: Boolean = false
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(
                top = if (compact) (if (isFirstGroup) 2.dp else 6.dp) else 14.dp,
                bottom = if (compact) 2.dp else 6.dp,
                start = if (compact) 4.dp else 2.dp,
                end = if (compact) 4.dp else 2.dp
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            color = GalleryPalette.TextPrimary,
            fontSize = if (compact) 13.sp else 15.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.width(if (compact) 6.dp else 8.dp))
        Text(
            text = count.toString(),
            color = GalleryPalette.TextSecondary,
            fontSize = if (compact) 11.sp else 13.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
fun GalleryAlbumCard(
    album: GalleryAlbum,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    Surface(
        color = GalleryPalette.SurfaceDark,
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag("gallery_album_${album.id}")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1.1f)
                    .clip(RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp))
                    .background(GalleryPalette.SurfaceElevated)
            ) {
                val perfProfile = com.example.util.LocalDevicePerformanceProfile.current
                val coverKey = "album_${album.coverImage.selectionKey}_${album.coverImage.dateModifiedMs}_${album.coverImage.sizeBytes}"
                val coverRequest = androidx.compose.runtime.remember(coverKey, perfProfile.thumbnailTargetPx, perfProfile.preferRgb565) {
                    ImageRequest.Builder(context)
                        .data(album.coverImage.effectiveModelData)
                        .memoryCacheKey(coverKey)
                        .diskCacheKey(coverKey)
                        .memoryCachePolicy(CachePolicy.ENABLED)
                        .diskCachePolicy(CachePolicy.ENABLED)
                        .crossfade(false)
                        .size(perfProfile.thumbnailTargetPx.coerceAtLeast(320))
                        .allowRgb565(perfProfile.preferRgb565)
                        .build()
                }
                AsyncImage(
                    model = coverRequest,
                    contentDescription = stringResource(R.string.gallery_album_cover_desc, album.name),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .background(GalleryPalette.SurfaceElevated)
                )
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                Text(
                    text = album.name,
                    color = GalleryPalette.TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = if (album.count == 1) {
                        stringResource(R.string.gallery_photos_count_one)
                    } else {
                        stringResource(R.string.gallery_photos_count_many, album.count)
                    },
                    color = GalleryPalette.TextSecondary,
                    fontSize = 12.sp,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
fun GalleryEmptyState(
    icon: ImageVector,
    title: String,
    subtitle: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(68.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(GalleryPalette.SurfaceDark)
                .border(1.dp, GalleryPalette.BorderSubtle, RoundedCornerShape(18.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = GalleryPalette.TextSecondary,
                modifier = Modifier.size(32.dp)
            )
        }
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = title,
            color = GalleryPalette.TextPrimary,
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = subtitle,
            color = GalleryPalette.TextSecondary,
            fontSize = 13.sp,
            textAlign = TextAlign.Center
        )
        if (actionLabel != null && onAction != null) {
            Spacer(modifier = Modifier.height(18.dp))
            Button(
                onClick = onAction,
                colors = ButtonDefaults.buttonColors(
                    containerColor = GalleryPalette.RedAccent,
                    contentColor = GalleryPalette.OnAccent
                ),
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp)
            ) {
                Text(actionLabel, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            }
        }
    }
}

@Composable
fun GalleryPermissionDeniedView(
    onGrantPermission: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(28.dp)
            .testTag("gallery_permission_denied"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(GalleryPalette.RedAccentSoft)
                .border(1.dp, GalleryPalette.RedAccent.copy(alpha = 0.4f), RoundedCornerShape(20.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Lock,
                contentDescription = stringResource(R.string.gallery_permission_required_desc),
                tint = GalleryPalette.RedAccent,
                modifier = Modifier.size(34.dp)
            )
        }
        Spacer(modifier = Modifier.height(18.dp))
        Text(
            text = stringResource(R.string.gallery_photo_access_needed_title),
            color = GalleryPalette.TextPrimary,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.gallery_photo_access_needed_sub),
            color = GalleryPalette.TextSecondary,
            fontSize = 13.sp,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(22.dp))
        Button(
            onClick = onGrantPermission,
            colors = ButtonDefaults.buttonColors(
                containerColor = GalleryPalette.RedAccent,
                contentColor = GalleryPalette.OnAccent
            ),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("gallery_grant_permission_button")
        ) {
            Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(stringResource(R.string.gallery_grant_photo_access), fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        }
        Spacer(modifier = Modifier.height(10.dp))
        OutlinedButton(
            onClick = onOpenSettings,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("gallery_open_settings_button")
        ) {
            Icon(
                Icons.Default.Settings,
                contentDescription = null,
                tint = GalleryPalette.TextPrimary,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(stringResource(R.string.gallery_open_app_settings), color = GalleryPalette.TextPrimary, fontSize = 14.sp)
        }
    }
}

@Composable
fun GalleryDeleteConfirmationDialog(
    count: Int,
    singleFileName: String?,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = GalleryPalette.SurfaceDark,
        titleContentColor = GalleryPalette.TextPrimary,
        textContentColor = GalleryPalette.TextSecondary,
        title = {
            Text(
                text = if (count <= 1) {
                    stringResource(R.string.gallery_delete_single_title)
                } else {
                    stringResource(R.string.gallery_delete_multi_title_fmt, count)
                },
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp
            )
        },
        text = {
            val detail = if (count <= 1 && !singleFileName.isNullOrBlank()) {
                stringResource(R.string.gallery_delete_single_named_msg, singleFileName)
            } else {
                stringResource(R.string.gallery_delete_multi_msg_fmt, count)
            }
            Text(text = detail, fontSize = 14.sp)
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(
                    containerColor = GalleryPalette.DeleteAccent,
                    contentColor = MaterialTheme.colorScheme.onError
                ),
                modifier = Modifier.testTag("gallery_confirm_delete_button")
            ) {
                Text(stringResource(R.string.action_delete), fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("gallery_cancel_delete_button")
            ) {
                Text(stringResource(R.string.action_cancel), color = GalleryPalette.TextSecondary)
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GalleryImageInfoSheet(
    info: GalleryImageInfo,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = GalleryPalette.SurfaceDark,
        contentColor = GalleryPalette.TextPrimary,
        modifier = Modifier.testTag("gallery_image_info_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = Icons.Default.Info,
                    contentDescription = null,
                    tint = GalleryPalette.RedAccent,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = stringResource(R.string.gallery_info_title),
                    color = GalleryPalette.TextPrimary,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(modifier = Modifier.height(14.dp))
            HorizontalDivider(color = GalleryPalette.BorderSubtle)
            Spacer(modifier = Modifier.height(12.dp))

            GalleryInfoRow(label = stringResource(R.string.gallery_info_filename), value = info.fileName, testTag = "gallery_info_filename")
            GalleryInfoRow(label = stringResource(R.string.gallery_info_filesize), value = info.formattedSize, testTag = "gallery_info_size")
            GalleryInfoRow(label = stringResource(R.string.gallery_info_resolution), value = info.resolutionText, testTag = "gallery_info_resolution")
            GalleryInfoRow(label = stringResource(R.string.gallery_info_datetime), value = info.dateTimeText, testTag = "gallery_info_datetime")
            GalleryInfoRow(label = stringResource(R.string.gallery_info_location), value = info.storageLocation, testTag = "gallery_info_location")

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun GalleryInfoRow(
    label: String,
    value: String,
    testTag: String
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 7.dp)
    ) {
        Text(
            text = label,
            color = GalleryPalette.TextSecondary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = value,
            color = GalleryPalette.TextPrimary,
            fontSize = 14.sp,
            fontWeight = FontWeight.Normal,
            modifier = Modifier.testTag(testTag)
        )
    }
}
