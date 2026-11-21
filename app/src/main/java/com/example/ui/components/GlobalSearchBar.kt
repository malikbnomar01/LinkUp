package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.ExternalStorageAccount
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.data.model.StorageSource
import com.example.ui.theme.DarkElectricBlue
import com.example.ui.theme.DarkPrimaryBackground
import com.example.ui.theme.LightPrimaryBlue

@Composable
fun GlobalSearchHomeBar(
    query: String,
    onQueryChange: (String) -> Unit,
    selectedSource: String, // "All", "Local", "Google Drive", "OneDrive", etc.
    onSourceSelect: (String) -> Unit,
    availableSources: List<String>,
    selectedCategory: FileCategory,
    onCategorySelect: (FileCategory) -> Unit,
    onClear: () -> Unit,
    onOpenSearchPage: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val isDark = MaterialTheme.colorScheme.background == DarkPrimaryBackground
    val primaryAccent = if (isDark) DarkElectricBlue else LightPrimaryBlue

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Main Search Bar at the Top of Home Screen
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            placeholder = {
                Text(
                    text = "Search across Local, Drive & Cloud...",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f)
                )
            },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = "Search",
                    tint = primaryAccent,
                    modifier = Modifier.size(22.dp)
                )
            },
            trailingIcon = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(end = 4.dp)
                ) {
                    if (query.isNotEmpty()) {
                        IconButton(
                            onClick = onClear,
                            modifier = Modifier.testTag("global_search_clear_button").size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Clear search",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    if (onOpenSearchPage != null) {
                        IconButton(
                            onClick = onOpenSearchPage,
                            modifier = Modifier.testTag("open_search_page_action").size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Tune,
                                contentDescription = "Open Search Page with Filters",
                                tint = primaryAccent,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = primaryAccent,
                unfocusedBorderColor = if (isDark) Color(0xFF1E3A8A).copy(alpha = 0.6f) else Color(0xFFCCE4F7),
                focusedContainerColor = if (isDark) Color(0xFF0D1B2A).copy(alpha = 0.85f) else Color(0xFFFFFFFF).copy(alpha = 0.9f),
                unfocusedContainerColor = if (isDark) Color(0xFF0D1B2A).copy(alpha = 0.7f) else Color(0xFFFFFFFF).copy(alpha = 0.75f)
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("global_search_bar_input")
        )

        // Banner button to open dedicated Search Page with full filters
        if (onOpenSearchPage != null) {
            Surface(
                color = primaryAccent.copy(alpha = 0.12f),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onOpenSearchPage)
                    .testTag("open_search_page_banner")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Tune,
                            contentDescription = null,
                            tint = primaryAccent,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = "Search Page: Filter Folders, Files, Music, Pictures",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = primaryAccent
                        )
                    }
                    Icon(
                        imageVector = Icons.Default.ArrowForward,
                        contentDescription = "Open",
                        tint = primaryAccent,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }

        // Storage Provider Source Filters (Chips)
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            item {
                FilterChip(
                    selected = selectedSource == "All",
                    onClick = { onSourceSelect("All") },
                    leadingIcon = {
                        Icon(Icons.Default.Storage, contentDescription = null, modifier = Modifier.size(14.dp))
                    },
                    label = { Text("All Storage", fontSize = 11.sp, fontWeight = FontWeight.SemiBold) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = primaryAccent,
                        selectedLabelColor = Color.White,
                        selectedLeadingIconColor = Color.White
                    )
                )
            }

            item {
                FilterChip(
                    selected = selectedSource == "Local",
                    onClick = { onSourceSelect("Local") },
                    leadingIcon = {
                        Icon(Icons.Default.Smartphone, contentDescription = null, modifier = Modifier.size(14.dp))
                    },
                    label = { Text("Local", fontSize = 11.sp) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = Color(0xFF2563EB),
                        selectedLabelColor = Color.White,
                        selectedLeadingIconColor = Color.White
                    )
                )
            }

            items(availableSources) { provider ->
                val providerColor = getProviderColor(provider)
                FilterChip(
                    selected = selectedSource == provider,
                    onClick = { onSourceSelect(provider) },
                    leadingIcon = {
                        Icon(
                            when (provider) {
                                "USB OTG" -> Icons.Default.Usb
                                else -> Icons.Default.Cloud
                            },
                            contentDescription = null,
                            modifier = Modifier.size(14.dp)
                        )
                    },
                    label = { Text(provider, fontSize = 11.sp) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = providerColor,
                        selectedLabelColor = Color.White,
                        selectedLeadingIconColor = Color.White
                    )
                )
            }
        }
    }
}

@Composable
fun GlobalSearchResultRow(
    item: FileItem,
    accountName: String? = null,
    onClick: () -> Unit,
    onDownloadCloud: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val isDark = MaterialTheme.colorScheme.background == DarkPrimaryBackground
    val (icon, iconColor) = getFileIcon(item)
    val isCloud = item.source != StorageSource.LOCAL
    val providerColor = when (item.source) {
        StorageSource.GOOGLE_DRIVE -> Color(0xFF10B981)
        StorageSource.ONEDRIVE -> Color(0xFF0284C7)
        StorageSource.USB -> Color(0xFFF59E0B)
        StorageSource.SD_CARD -> Color(0xFF8B5CF6)
        StorageSource.ADD_STORAGE -> Color(0xFF06B6D4)
        else -> Color(0xFF2563EB)
    }

    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isDark) MaterialTheme.colorScheme.surface.copy(alpha = 0.7f) else Color(0xFFFFFFFF).copy(alpha = 0.85f)
        ),
        modifier = modifier
            .fillMaxWidth()
            .border(
                0.5.dp,
                if (isDark) providerColor.copy(alpha = 0.35f) else Color(0xFFD4E9F8),
                RoundedCornerShape(12.dp)
            )
            .clickable(onClick = onClick)
            .testTag("search_result_${item.name}")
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
                    .background(iconColor.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = item.extension,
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
                        text = item.name,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )

                    // Provider Badge
                    val sourceLabel = when (item.source) {
                        StorageSource.LOCAL -> "Local"
                        StorageSource.GOOGLE_DRIVE -> "Google Drive"
                        StorageSource.ONEDRIVE -> "OneDrive"
                        StorageSource.USB -> "USB"
                        StorageSource.SD_CARD -> "SD Card"
                        else -> accountName ?: "Cloud"
                    }
                    GlassmorphicBadge(text = sourceLabel, badgeColor = providerColor)
                }

                Spacer(modifier = Modifier.height(2.dp))

                Text(
                    text = "${item.formattedSize} • ${item.path}",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (isCloud && onDownloadCloud != null) {
                IconButton(onClick = onDownloadCloud) {
                    Icon(
                        imageVector = Icons.Default.CloudDownload,
                        contentDescription = "Download to Local",
                        tint = providerColor,
                        modifier = Modifier.size(20.dp)
                    )
                }
            } else {
                IconButton(onClick = onClick) {
                    Icon(
                        imageVector = Icons.Default.FolderOpen,
                        contentDescription = "Open",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun CloudFileActionModal(
    file: FileItem,
    account: ExternalStorageAccount?,
    onDismiss: () -> Unit,
    onDownloadToLocal: (FileItem) -> Unit,
    onShareLink: (FileItem) -> Unit
) {
    val providerColor = getProviderColor(account?.provider ?: file.source.displayName)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.CloudQueue, contentDescription = null, tint = providerColor)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Cloud File Details", fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(providerColor.copy(alpha = 0.12f))
                        .padding(14.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(file.name, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        Text("Location: ${account?.name ?: file.source.displayName}", fontSize = 12.sp, color = providerColor, fontWeight = FontWeight.SemiBold)
                        Text("Path: ${file.path}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("Size: ${file.formattedSize}", fontSize = 11.sp)
                    }
                }

                Text(
                    text = "This file is stored in your connected cloud storage provider (${account?.provider ?: "Remote Drive"}). You can download a synchronized copy to your device or share its cloud link.",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onDownloadToLocal(file)
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(containerColor = providerColor)
            ) {
                Icon(Icons.Default.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Download to Device", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = {
                onShareLink(file)
                onDismiss()
            }) {
                Text("Share Link")
            }
        }
    )
}

fun getProviderColor(provider: String): Color {
    return when (provider) {
        "Google Drive" -> Color(0xFF10B981)
        "OneDrive" -> Color(0xFF0284C7)
        "Dropbox" -> Color(0xFF2563EB)
        "Nextcloud" -> Color(0xFF6366F1)
        "USB OTG" -> Color(0xFFF59E0B)
        "SD Card" -> Color(0xFF8B5CF6)
        else -> Color(0xFF06B6D4)
    }
}
