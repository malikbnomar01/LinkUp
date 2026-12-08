package com.example.ui.screens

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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.ui.components.GlassmorphicBadge
import com.example.ui.components.glassmorphicSurface
import com.example.ui.theme.DarkPrimaryBackground
import com.example.util.AppFormatting
import com.example.util.LocalAppPreferences

/**
 * FileListScreen displaying files and folders in a responsive LazyVerticalGrid.
 */
@Composable
fun FileListScreen(
    currentPath: String,
    files: List<FileItem>,
    onFileClick: (FileItem) -> Unit,
    onFolderClick: (FileItem) -> Unit,
    onNavigateUp: () -> Unit,
    onRefresh: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val isDark = MaterialTheme.colorScheme.background == DarkPrimaryBackground
    val primaryAccent = LocalAppPreferences.current.accentColor

    Column(
        modifier = modifier
            .fillMaxSize()
            .testTag("file_list_screen")
    ) {
        // Path navigation and action bar with 70% transparent glassmorphism in light mode
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .glassmorphicSurface(isDark, shape = RoundedCornerShape(0.dp))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onNavigateUp,
                    modifier = Modifier
                        .size(36.dp)
                        .testTag("file_list_nav_up")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Navigate Up",
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(20.dp)
                    )
                }

                Spacer(modifier = Modifier.width(6.dp))

                Column(modifier = Modifier.weight(1f)) {
                    val displayPath = if (currentPath.length > 35) {
                        "..." + currentPath.takeLast(32)
                    } else currentPath

                    Text(
                        text = displayPath.ifEmpty { "Root Storage" },
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    val (folderCount, fileCount) = androidx.compose.runtime.remember(files) {
                        var dirs = 0
                        var nonDirs = 0
                        for (f in files) {
                            if (f.isDirectory) dirs++ else nonDirs++
                        }
                        dirs to nonDirs
                    }
                    GlassmorphicBadge(
                        text = "$folderCount folders, $fileCount files",
                        badgeColor = primaryAccent,
                        isDark = isDark,
                        fontSize = 9.sp
                    )
                }

                IconButton(
                    onClick = onRefresh,
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Refresh",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        if (files.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Default.FolderOpen,
                            contentDescription = "Empty Directory",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier.size(64.dp)
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "This folder is empty",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "No files or subdirectories found in current path",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                        )
                    }
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 105.dp),
                    contentPadding = PaddingValues(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("file_list_grid")
                ) {
                    items(
                        items = files,
                        key = { it.id },
                        contentType = { if (it.isDirectory) "folder" else "file" }
                    ) { item ->
                        FileFolderGridItem(
                            item = item,
                            onClick = {
                                if (item.isDirectory) {
                                    onFolderClick(item)
                                } else {
                                    onFileClick(item)
                                }
                            }
                        )
                    }
                }
            }
    }
}

/**
 * Grid Item representing a File or Folder with icon, title, and metadata.
 */
@Composable
fun FileFolderGridItem(
    item: FileItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = MaterialTheme.colorScheme.background == DarkPrimaryBackground
    // 70% transparent glassmorphism in light mode
    val cardBg = if (isDark) Color(0xFF131F33) else Color(0xFFFFFFFF).copy(alpha = 0.30f)
    val borderColor = if (isDark) Color(0xFF1E293B) else Color(0xFFFFFFFF).copy(alpha = 0.85f)

    val (iconVector, iconColor, bgTint) = when {
        item.isDirectory -> Triple(Icons.Default.Folder, Color(0xFF3B82F6), Color(0xFF3B82F6).copy(alpha = 0.15f))
        item.category == FileCategory.IMAGES -> Triple(Icons.Default.Image, Color(0xFF10B981), Color(0xFF10B981).copy(alpha = 0.15f))
        item.category == FileCategory.VIDEOS -> Triple(Icons.Default.Movie, Color(0xFF8B5CF6), Color(0xFF8B5CF6).copy(alpha = 0.15f))
        item.category == FileCategory.AUDIO -> Triple(Icons.Default.MusicNote, Color(0xFFF59E0B), Color(0xFFF59E0B).copy(alpha = 0.15f))
        item.category == FileCategory.DOCUMENTS -> Triple(Icons.Default.Description, Color(0xFF0284C7), Color(0xFF0284C7).copy(alpha = 0.15f))
        item.category == FileCategory.PDF -> Triple(Icons.Default.PictureAsPdf, Color(0xFFEF4444), Color(0xFFEF4444).copy(alpha = 0.15f))
        item.category == FileCategory.APK -> Triple(Icons.Default.Android, Color(0xFF84CC16), Color(0xFF84CC16).copy(alpha = 0.15f))
        item.category == FileCategory.ARCHIVES -> Triple(Icons.Default.FolderZip, Color(0xFFEC4899), Color(0xFFEC4899).copy(alpha = 0.15f))
        item.category == FileCategory.APPLICATIONS -> Triple(Icons.Default.Apps, Color(0xFF6366F1), Color(0xFF6366F1).copy(alpha = 0.15f))
        item.category == FileCategory.DOWNLOADS -> Triple(Icons.Default.Download, Color(0xFF14B8A6), Color(0xFF14B8A6).copy(alpha = 0.15f))
        item.isInVault -> Triple(Icons.Default.Lock, Color(0xFFEF4444), Color(0xFFEF4444).copy(alpha = 0.15f))
        else -> Triple(Icons.Default.InsertDriveFile, Color(0xFF64748B), Color(0xFF64748B).copy(alpha = 0.15f))
    }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = cardBg),
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .border(1.dp, borderColor, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .testTag(if (item.isDirectory) "folder_grid_item_${item.name}" else "file_grid_item_${item.name}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            // Icon container
            Box(
                modifier = Modifier
                    .size(54.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(bgTint),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = iconVector,
                    contentDescription = item.name,
                    tint = iconColor,
                    modifier = Modifier.size(30.dp)
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            val appPrefs = LocalAppPreferences.current
            val displayName = AppFormatting.formatDisplayFileName(item, appPrefs.showFileExtensions)
            // Name
            Text(
                text = displayName,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                lineHeight = 15.sp,
                modifier = Modifier.fillMaxWidth()
            )

            if (appPrefs.displayFileSizes || item.isDirectory) {
                Spacer(modifier = Modifier.height(6.dp))

                // Glassmorphic label / badge (70% transparent in light mode)
                GlassmorphicBadge(
                    text = if (item.isDirectory) "Folder" else item.formattedSize,
                    badgeColor = iconColor,
                    isDark = isDark,
                    fontSize = 9.sp
                )
            }
        }
    }
}
