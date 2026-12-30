package com.example.ui.screens.toolpages

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.data.local.RecentFileEntity
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.ui.components.getFileIcon
import com.example.ui.theme.GoldenDivider
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.LocalIsGoldenTheme
import com.example.util.AppFormatting
import com.example.util.AppVisualPreferences
import com.example.util.LocalAppPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun formatRecentAddedTimestamp(
    entry: RecentFileEntity,
    appPrefs: AppVisualPreferences
): String {
    val reliableMs = entry.displayTimestampMillis
        ?: return stringResource(R.string.recent_files_date_unavailable)
    return AppFormatting.formatDateTime(
        reliableMs,
        appPrefs.dateFormatPattern,
        appPrefs.is24HourTime,
        appPrefs.languageTag
    )
}

fun formatRecentItemSize(entry: RecentFileEntity, fileItem: FileItem): String {
    return when {
        entry.isDirectory -> "Folder"
        entry.isApplication && entry.sizeBytes <= 0L -> "App"
        else -> fileItem.formattedSize
    }
}

@Composable
fun RecentItemThumbnail(
    entry: RecentFileEntity,
    fileItem: FileItem,
    size: Dp = 46.dp,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val (icon, iconColor) = when {
        entry.isApplication -> Icons.Default.Android to Color(0xFF10B981)
        entry.isDirectory -> Icons.Default.Folder to Color(0xFFF59E0B)
        else -> getFileIcon(fileItem)
    }

    val appIconBitmap by produceState<ImageBitmap?>(initialValue = null, entry.isApplication, entry.packageName) {
        if (!entry.isApplication || entry.packageName.isNullOrBlank()) {
            value = null
            return@produceState
        }
        value = withContext(Dispatchers.IO) {
            runCatching {
                val drawable = context.packageManager.getApplicationIcon(entry.packageName)
                if (drawable is BitmapDrawable && drawable.bitmap != null) {
                    drawable.bitmap.asImageBitmap()
                } else {
                    val w = drawable.intrinsicWidth.coerceIn(48, 192)
                    val h = drawable.intrinsicHeight.coerceIn(48, 192)
                    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    val canvas = Canvas(bmp)
                    drawable.setBounds(0, 0, canvas.width, canvas.height)
                    drawable.draw(canvas)
                    bmp.asImageBitmap()
                }
            }.getOrNull()
        }
    }

    val canLoadMediaThumb = !entry.isDirectory &&
        !entry.isApplication &&
        entry.fileExists &&
        (fileItem.category == FileCategory.IMAGES || fileItem.category == FileCategory.VIDEOS) &&
        (fileItem.contentUriString != null || File(fileItem.path).exists())

    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(10.dp))
            .background(iconColor.copy(alpha = 0.16f)),
        contentAlignment = Alignment.Center
    ) {
        when {
            appIconBitmap != null -> {
                Image(
                    bitmap = appIconBitmap!!,
                    contentDescription = entry.name,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(4.dp)
                )
            }
            canLoadMediaThumb -> {
                SubcomposeAsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(fileItem.contentUriString ?: File(fileItem.path))
                        .size(192)
                        .crossfade(false)
                        .build(),
                    contentDescription = entry.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                    error = {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(icon, contentDescription = null, tint = iconColor, modifier = Modifier.size(size * 0.52f))
                        }
                    }
                )
                if (fileItem.category == FileCategory.VIDEOS) {
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.6f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(12.dp)
                        )
                    }
                }
            }
            else -> {
                Icon(
                    imageVector = icon,
                    contentDescription = entry.name,
                    tint = if (entry.fileExists) iconColor else iconColor.copy(alpha = 0.45f),
                    modifier = Modifier.size(size * 0.52f)
                )
            }
        }
    }
}

@Composable
fun HomeRecentItemRow(
    entry: RecentFileEntity,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = LocalIsDarkTheme.current
    val isGolden = LocalIsGoldenTheme.current
    val appPrefs = LocalAppPreferences.current
    val accent = appPrefs.accentColor
    val fileItem = entry.toFileItem()
    val displayName = AppFormatting.formatDisplayFileName(fileItem, appPrefs.showFileExtensions)
    val timestampText = formatRecentAddedTimestamp(entry, appPrefs)
    val sizeText = formatRecentItemSize(entry, fileItem)

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (isDark) Color(0xFF10203A).copy(alpha = 0.85f) else Color.White.copy(alpha = 0.90f),
        border = BorderStroke(
            0.8.dp,
            if (isGolden) GoldenDivider else if (isDark) Color(0xFF1E3A8A).copy(alpha = 0.45f) else Color(0xFFE2E8F0)
        ),
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag("home_recent_item_${entry.name}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            RecentItemThumbnail(entry = entry, fileItem = fileItem, size = 44.dp)

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = displayName,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (entry.fileExists) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = accent.copy(alpha = 0.14f)
                    ) {
                        Text(
                            text = entry.displayTypeLabel,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            color = accent,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                            maxLines = 1
                        )
                    }
                    if (!entry.fileExists) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.error.copy(alpha = 0.14f)
                        ) {
                            Text(
                                text = stringResource(R.string.recent_files_missing_badge),
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                                maxLines = 1
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.padding(top = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (appPrefs.displayFileSizes || entry.isDirectory || entry.isApplication) {
                        Text(
                            text = sizeText,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = accent,
                            maxLines = 1
                        )
                        Text(
                            text = "•",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        text = timestampText,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
