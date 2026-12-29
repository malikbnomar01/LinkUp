package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.model.FileItem
import com.example.data.model.formatSize
import com.example.ui.theme.GoldenPrimary
import com.example.util.LocalAppPreferences
import com.example.util.ShareHelper

/**
 * CompositionLocal handler so any screen's Share action routes through
 * LinkUp's single unified 3-option sharing menu.
 */
val LocalUnifiedShareHandler = staticCompositionLocalOf<((List<FileItem>) -> Unit)?> { null }

@Composable
fun UnifiedSharePickerDialog(
    files: List<FileItem>,
    onDismiss: () -> Unit,
    onSelectLinkUpShare: (List<FileItem>) -> Unit,
    onSelectRemoteShare: (List<FileItem>) -> Unit,
    onSelectOtherApps: ((List<FileItem>) -> Unit)? = null
) {
    if (files.isEmpty()) return

    val context = LocalContext.current
    val isDark = com.example.ui.theme.LocalIsDarkTheme.current
    val accent = LocalAppPreferences.current.accentColor
    val totalBytes = files.sumOf { if (it.isDirectory) 0L else it.sizeBytes.coerceAtLeast(0L) }
    val hasFolders = files.any { it.isDirectory }
    val summaryText = when {
        files.size == 1 && hasFolders -> files.first().name
        files.size == 1 -> "${files.first().name} • ${formatSize(totalBytes)}"
        hasFolders -> stringResource(R.string.unified_share_items_fmt, files.size)
        else -> stringResource(R.string.unified_share_summary_fmt, files.size, formatSize(totalBytes))
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = if (isDark) Color(0xFF0E1D33) else MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(22.dp),
        title = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("unified_share_dialog"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("unified_share_back_btn")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
                Image(
                    painter = painterResource(id = R.drawable.ic_linkup_official),
                    contentDescription = "LinkUp",
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(10.dp))
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.unified_share_title),
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = summaryText,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // 1. Share through LinkUp Share (Free)
                UnifiedShareOptionCard(
                    title = stringResource(R.string.unified_share_linkup_title),
                    subtitle = stringResource(R.string.unified_share_linkup_desc),
                    icon = Icons.Default.WifiTethering,
                    iconColor = Color(0xFF2563EB),
                    badgeText = stringResource(R.string.unified_share_badge_free),
                    badgeColor = Color(0xFF10B981),
                    isVipBadge = false,
                    isDark = isDark,
                    testTag = "unified_share_linkup_option",
                    onClick = {
                        onDismiss()
                        onSelectLinkUpShare(files)
                    }
                )

                // 2. Share through Remote Share (VIP)
                UnifiedShareOptionCard(
                    title = stringResource(R.string.unified_share_remote_title),
                    subtitle = stringResource(R.string.unified_share_remote_desc),
                    icon = Icons.Default.Public,
                    iconColor = Color(0xFF7C3AED),
                    badgeText = stringResource(R.string.unified_share_badge_vip),
                    badgeColor = GoldenPrimary,
                    isVipBadge = true,
                    isDark = isDark,
                    testTag = "unified_share_remote_option",
                    onClick = {
                        onDismiss()
                        onSelectRemoteShare(files)
                    }
                )

                // 3. Other Sharing Methods (Android native Sharesheet excluding LinkUp)
                UnifiedShareOptionCard(
                    title = stringResource(R.string.unified_share_other_apps_title),
                    subtitle = stringResource(R.string.unified_share_other_apps_desc),
                    icon = Icons.Default.Share,
                    iconColor = accent,
                    badgeText = null,
                    badgeColor = accent,
                    isVipBadge = false,
                    isDark = isDark,
                    testTag = "unified_share_other_apps_option",
                    onClick = {
                        onDismiss()
                        if (onSelectOtherApps != null) {
                            onSelectOtherApps(files)
                        } else {
                            ShareHelper.shareFiles(context, files)
                        }
                    }
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .height(48.dp)
                    .testTag("unified_share_cancel_btn")
            ) {
                Text(
                    text = stringResource(R.string.action_cancel),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    )
}

@Composable
private fun UnifiedShareOptionCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    iconColor: Color,
    badgeText: String?,
    badgeColor: Color,
    isVipBadge: Boolean,
    isDark: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (isDark) Color(0xFF152845) else iconColor.copy(alpha = 0.08f),
        border = BorderStroke(1.dp, iconColor.copy(alpha = if (isDark) 0.42f else 0.28f)),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(iconColor.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = iconColor,
                    modifier = Modifier.size(22.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = title,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (!badgeText.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = badgeColor.copy(alpha = if (isVipBadge) 0.22f else 0.16f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                if (isVipBadge) {
                                    Icon(
                                        imageVector = Icons.Default.WorkspacePremium,
                                        contentDescription = null,
                                        tint = badgeColor,
                                        modifier = Modifier.size(11.dp)
                                    )
                                }
                                Text(
                                    text = badgeText,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = badgeColor
                                )
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = iconColor,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

fun toShareFileItem(file: java.io.File): FileItem {
    val ext = file.extension.lowercase()
    val category = when (ext) {
        "jpg", "jpeg", "png", "webp", "bmp", "gif", "heic" -> com.example.data.model.FileCategory.IMAGES
        "mp4", "mkv", "mov", "3gp", "webm", "avi" -> com.example.data.model.FileCategory.VIDEOS
        "mp3", "m4a", "aac", "wav", "flac", "ogg", "opus" -> com.example.data.model.FileCategory.AUDIO
        "pdf" -> com.example.data.model.FileCategory.PDF
        "apk" -> com.example.data.model.FileCategory.APK
        "zip", "rar", "7z", "tar", "gz" -> com.example.data.model.FileCategory.ARCHIVES
        "doc", "docx", "txt", "md", "csv", "json", "xml", "html", "htm", "ppt", "pptx", "xls", "xlsx" ->
            com.example.data.model.FileCategory.DOCUMENTS
        else -> com.example.data.model.FileCategory.OTHER
    }
    val mime = android.webkit.MimeTypeMap.getSingleton()
        .getMimeTypeFromExtension(ext) ?: "application/octet-stream"
    return FileItem(
        id = file.absolutePath,
        name = file.name,
        path = file.absolutePath,
        sizeBytes = file.length(),
        modifiedTime = file.lastModified(),
        isDirectory = file.isDirectory,
        extension = ext,
        category = category,
        mimeType = mime,
        parentDirectory = file.parent.orEmpty()
    )
}
