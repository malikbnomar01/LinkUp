package com.example.ui.screens.gallery

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.PhotoSizeSelectActual
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ProduceStateScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.gallery.GalleryItem
import com.example.data.gallery.GalleryItemDetails
import com.example.data.gallery.GalleryMediaType
import com.example.data.gallery.GalleryRepository
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object GalleryPalette {
    val Background = Color(0xFF111317)
    val Surface = Color(0xFF1A1D24)
    val ElevatedSurface = Color(0xFF232730)
    val CardBorder = Color(0xFF2E333F)
    val TextPrimary = Color(0xFFFFFFFF)
    val TextSecondary = Color(0xFF9CA3AF)
    val TextMuted = Color(0xFF6B7280)
    val FavoriteHeart = Color(0xFFEF4444)
    val Danger = Color(0xFFEF4444)
    val Scrim = Color(0xB8000000)
}

fun formatGalleryDuration(durationMs: Long): String {
    if (durationMs <= 0L) return "0:00"
    val totalSec = durationMs / 1000L
    val hours = totalSec / 3600L
    val mins = (totalSec % 3600L) / 60L
    val secs = totalSec % 60L
    return if (hours > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", hours, mins, secs)
    } else {
        String.format(Locale.US, "%d:%02d", mins, secs)
    }
}

fun formatGalleryFullDate(timestampMs: Long): String {
    if (timestampMs <= 0L) return "Unknown date"
    val fmt = SimpleDateFormat("MMM d, yyyy 'at' HH:mm", Locale.getDefault())
    return fmt.format(Date(timestampMs))
}

@Composable
fun VideoThumbnailImage(
    item: GalleryItem,
    loadThumbnail: suspend (GalleryItem) -> Bitmap?,
    modifier: Modifier = Modifier,
    contentDescription: String? = item.name
) {
    val bitmap by produceState<Bitmap?>(initialValue = null, key1 = item.id, key2 = item.dateModifiedMs) {
        value = loadThumbnail(item)
    }

    if (bitmap != null) {
        Image(
            bitmap = bitmap!!.asImageBitmap(),
            contentDescription = contentDescription,
            contentScale = ContentScale.Crop,
            modifier = modifier
        )
    } else {
        Box(
            modifier = modifier.background(GalleryPalette.ElevatedSurface),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Videocam,
                contentDescription = contentDescription,
                tint = GalleryPalette.TextSecondary,
                modifier = Modifier.size(26.dp)
            )
        }
    }
}

@Composable
fun GalleryConfirmDeleteDialog(
    count: Int,
    singleItemName: String? = null,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val title = if (count <= 1) "Delete Media?" else "Delete $count Items?"
    val message = if (count <= 1 && !singleItemName.isNullOrBlank()) {
        "Permanently delete \"$singleItemName\" from device storage? This action cannot be undone."
    } else {
        "Permanently delete $count selected items from device storage? This action cannot be undone."
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = GalleryPalette.Surface,
        titleContentColor = GalleryPalette.TextPrimary,
        textContentColor = GalleryPalette.TextSecondary,
        icon = {
            Icon(
                imageVector = Icons.Default.DeleteOutline,
                contentDescription = null,
                tint = GalleryPalette.Danger
            )
        },
        title = {
            Text(text = title, fontWeight = FontWeight.Bold, fontSize = 17.sp)
        },
        text = {
            Text(text = message, fontSize = 13.sp, lineHeight = 19.sp)
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(
                    containerColor = GalleryPalette.Danger,
                    contentColor = Color.White
                ),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.testTag("gallery_confirm_delete_button")
            ) {
                Text("Delete", fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("gallery_cancel_delete_button")
            ) {
                Text("Cancel", color = GalleryPalette.TextSecondary)
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GalleryDetailsSheet(
    details: GalleryItemDetails,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val item = details.item

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = GalleryPalette.Surface,
        contentColor = GalleryPalette.TextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
                .testTag("gallery_details_sheet"),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Info,
                    contentDescription = null,
                    tint = GalleryPalette.TextSecondary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (item.mediaType == GalleryMediaType.VIDEO) "Video Details" else "Image Details",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = GalleryPalette.TextPrimary
                )
            }

            HorizontalDivider(color = GalleryPalette.CardBorder)

            DetailInfoRow(
                icon = Icons.Default.InsertDriveFile,
                label = "Filename",
                value = item.name
            )
            DetailInfoRow(
                icon = Icons.Default.Storage,
                label = "File Size",
                value = item.formattedSize
            )
            DetailInfoRow(
                icon = Icons.Default.PhotoSizeSelectActual,
                label = "Resolution",
                value = details.resolutionText
            )
            if (item.mediaType == GalleryMediaType.VIDEO && details.durationMs > 0L) {
                DetailInfoRow(
                    icon = Icons.Default.Schedule,
                    label = "Duration",
                    value = formatGalleryDuration(details.durationMs)
                )
            }
            DetailInfoRow(
                icon = Icons.Default.CalendarToday,
                label = "Date",
                value = formatGalleryFullDate(item.effectiveTimestampMs)
            )
            if (!details.cameraModel.isNullOrBlank()) {
                DetailInfoRow(
                    icon = Icons.Default.CameraAlt,
                    label = "Camera",
                    value = details.cameraModel
                )
            }
            DetailInfoRow(
                icon = Icons.Default.FolderOpen,
                label = "Location",
                value = item.path.ifBlank { item.parentDirectory.ifBlank { item.folderDisplayName } }
            )
        }
    }
}

@Composable
private fun DetailInfoRow(
    icon: ImageVector,
    label: String,
    value: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(GalleryPalette.ElevatedSurface)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.Top
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = GalleryPalette.TextSecondary,
            modifier = Modifier
                .padding(top = 2.dp)
                .size(18.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                fontSize = 11.sp,
                color = GalleryPalette.TextSecondary,
                fontWeight = FontWeight.Medium
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = value,
                fontSize = 13.sp,
                color = GalleryPalette.TextPrimary,
                fontWeight = FontWeight.Normal,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
