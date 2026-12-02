package com.example.ui.screens.cloud

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.LockReset
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.data.cloud.CloudAccount
import com.example.data.cloud.CloudBreadcrumb
import com.example.data.cloud.CloudBrowserError
import com.example.data.cloud.CloudBrowserUiState
import com.example.data.cloud.CloudFileItem
import com.example.data.cloud.CloudTransferTask
import com.example.ui.components.GlassmorphicBadge
import com.example.ui.screens.toolpages.ToolPageLayout
import com.example.ui.search.UnifiedSearchEmptyState
import com.example.ui.search.UnifiedSearchMatcher
import com.example.ui.search.UnifiedSearchTypeFilter
import com.example.ui.theme.DarkPrimaryBackground
import com.example.util.AppFormatting
import com.example.util.LocalAppPreferences
import java.util.Locale

@Composable
fun CloudFileBrowserScreen(
    account: CloudAccount,
    browserState: CloudBrowserUiState,
    activeTransfers: List<CloudTransferTask>,
    onNavigateBackFolderOrClose: () -> Unit,
    onNavigateIntoFolder: (CloudFileItem) -> Unit,
    onNavigateToBreadcrumb: (Int) -> Unit,
    onRefresh: () -> Unit,
    onReconnectAccount: (CloudAccount) -> Unit,
    onOpenFile: (CloudFileItem) -> Unit,
    onDownloadFile: (CloudFileItem) -> Unit,
    onShareFile: (CloudFileItem) -> Unit,
    onUploadSelectedUri: (Uri, String) -> Unit,
    onCreateFolder: (String) -> Unit,
    onRenameItem: (CloudFileItem, String) -> Unit,
    onMoveItem: (CloudFileItem, String) -> Unit,
    onCopyItem: (CloudFileItem, String) -> Unit,
    onDeleteItem: (CloudFileItem) -> Unit,
    onListSubfoldersForPicker: suspend (String, String) -> List<CloudFileItem>,
    onCancelTransfer: (String) -> Unit,
    onDismissTransfer: (String) -> Unit,
    externalSearchQuery: String = "",
    externalTypeFilter: UnifiedSearchTypeFilter = UnifiedSearchTypeFilter.ALL,
    onClearExternalSearch: () -> Unit = {}
) {
    val accentColor = LocalAppPreferences.current.accentColor
    val brandColor = Color(account.provider.brandColorHex)

    var showCreateFolderDialog by remember { mutableStateOf(false) }

    val uploadPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            onUploadSelectedUri(uri, browserState.currentFolderId)
        }
    }

    BackHandler {
        onNavigateBackFolderOrClose()
    }

    ToolPageLayout(
        title = account.storageName,
        icon = Icons.Default.Cloud,
        iconBg = brandColor,
        subtitle = "${account.provider.displayName} • ${account.emailOrUsername.ifBlank { account.serverUrl }}",
        onBack = onNavigateBackFolderOrClose,
        actions = {
            IconButton(
                onClick = { showCreateFolderDialog = true },
                modifier = Modifier.testTag("cloud_browser_new_folder_button")
            ) {
                Icon(
                    imageVector = Icons.Default.CreateNewFolder,
                    contentDescription = "New Folder",
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }
            IconButton(
                onClick = { uploadPickerLauncher.launch(arrayOf("*/*")) },
                modifier = Modifier.testTag("cloud_browser_upload_button")
            ) {
                Icon(
                    imageVector = Icons.Default.CloudUpload,
                    contentDescription = "Upload from Device",
                    tint = accentColor
                )
            }
            IconButton(
                onClick = onRefresh,
                modifier = Modifier.testTag("cloud_browser_refresh_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = "Refresh",
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    ) {
        CloudBrowserBody(
            account = account,
            browserState = browserState,
            activeTransfers = activeTransfers,
            onNavigateIntoFolder = onNavigateIntoFolder,
            onNavigateToBreadcrumb = onNavigateToBreadcrumb,
            onRefresh = onRefresh,
            onReconnectAccount = onReconnectAccount,
            onOpenFile = onOpenFile,
            onDownloadFile = onDownloadFile,
            onShareFile = onShareFile,
            onUploadSelectedUri = onUploadSelectedUri,
            onCreateFolder = onCreateFolder,
            onRenameItem = onRenameItem,
            onMoveItem = onMoveItem,
            onCopyItem = onCopyItem,
            onDeleteItem = onDeleteItem,
            onListSubfoldersForPicker = onListSubfoldersForPicker,
            onCancelTransfer = onCancelTransfer,
            onDismissTransfer = onDismissTransfer,
            showInlineToolbar = false,
            externalShowCreateFolderDialog = showCreateFolderDialog,
            onExternalDismissCreateFolderDialog = { showCreateFolderDialog = false },
            externalTriggerUpload = { uploadPickerLauncher.launch(arrayOf("*/*")) },
            externalTriggerCreateFolder = { showCreateFolderDialog = true },
            externalSearchQuery = externalSearchQuery,
            externalTypeFilter = externalTypeFilter,
            onClearExternalSearch = onClearExternalSearch
        )
    }
}

@Composable
fun CloudBrowserBody(
    account: CloudAccount,
    browserState: CloudBrowserUiState,
    activeTransfers: List<CloudTransferTask>,
    onNavigateIntoFolder: (CloudFileItem) -> Unit,
    onNavigateToBreadcrumb: (Int) -> Unit,
    onRefresh: () -> Unit,
    onReconnectAccount: (CloudAccount) -> Unit,
    onOpenFile: (CloudFileItem) -> Unit,
    onDownloadFile: (CloudFileItem) -> Unit,
    onShareFile: (CloudFileItem) -> Unit,
    onUploadSelectedUri: (Uri, String) -> Unit,
    onCreateFolder: (String) -> Unit,
    onRenameItem: (CloudFileItem, String) -> Unit,
    onMoveItem: (CloudFileItem, String) -> Unit,
    onCopyItem: (CloudFileItem, String) -> Unit,
    onDeleteItem: (CloudFileItem) -> Unit,
    onListSubfoldersForPicker: suspend (String, String) -> List<CloudFileItem>,
    onCancelTransfer: (String) -> Unit,
    onDismissTransfer: (String) -> Unit,
    modifier: Modifier = Modifier,
    showInlineToolbar: Boolean = true,
    onNavigateUpFolder: (() -> Boolean)? = null,
    externalShowCreateFolderDialog: Boolean = false,
    onExternalDismissCreateFolderDialog: () -> Unit = {},
    externalTriggerUpload: (() -> Unit)? = null,
    externalTriggerCreateFolder: (() -> Unit)? = null,
    externalSearchQuery: String = "",
    externalTypeFilter: UnifiedSearchTypeFilter = UnifiedSearchTypeFilter.ALL,
    onClearExternalSearch: () -> Unit = {}
) {
    val isDark = MaterialTheme.colorScheme.background == DarkPrimaryBackground
    val accentColor = LocalAppPreferences.current.accentColor
    val brandColor = Color(account.provider.brandColorHex)

    var internalCreateFolderDialog by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<CloudFileItem?>(null) }
    var deleteTarget by remember { mutableStateOf<CloudFileItem?>(null) }
    var moveOrCopyTarget by remember { mutableStateOf<Pair<CloudFileItem, Boolean>?>(null) }

    val uploadPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            onUploadSelectedUri(uri, browserState.currentFolderId)
        }
    }

    val openUploadPicker = externalTriggerUpload ?: { uploadPickerLauncher.launch(arrayOf("*/*")) }
    val openCreateFolder = externalTriggerCreateFolder ?: { internalCreateFolderDialog = true }

    val accountTransfers = remember(activeTransfers, account.id) {
        activeTransfers.filter { it.accountId == account.id }
    }

    val isSearchFiltering = externalSearchQuery.isNotBlank() || externalTypeFilter != UnifiedSearchTypeFilter.ALL
    val filteredCloudItems = remember(browserState.items, externalSearchQuery, externalTypeFilter) {
        if (!isSearchFiltering) browserState.items
        else browserState.items.filter { item ->
            UnifiedSearchMatcher.matchesCloudItem(item, externalSearchQuery, externalTypeFilter)
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Account / remote indicator + status + optional inline actions
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                GlassmorphicBadge(
                    text = "CLOUD • ${account.provider.shortName.uppercase(Locale.US)}",
                    badgeColor = brandColor
                )
                CloudStatusBadge(status = account.status)
            }
            if (showInlineToolbar) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (browserState.breadcrumbs.size > 1 && onNavigateUpFolder != null) {
                        IconButton(
                            onClick = { onNavigateUpFolder() },
                            modifier = Modifier
                                .size(36.dp)
                                .testTag("cloud_inline_up_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Up Folder",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    IconButton(
                        onClick = openCreateFolder,
                        modifier = Modifier
                            .size(36.dp)
                            .testTag("cloud_browser_new_folder_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.CreateNewFolder,
                            contentDescription = "New Folder",
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        onClick = openUploadPicker,
                        modifier = Modifier
                            .size(36.dp)
                            .testTag("cloud_browser_upload_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.CloudUpload,
                            contentDescription = "Upload from Device",
                            tint = accentColor,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        onClick = onRefresh,
                        modifier = Modifier
                            .size(36.dp)
                            .testTag("cloud_browser_refresh_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Refresh",
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            } else if (account.quotaTotalBytes > 0L || account.quotaUsedBytes > 0L) {
                Text(
                    text = account.quotaSummary,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Breadcrumb bar
        if (browserState.breadcrumbs.isNotEmpty()) {
            LazyRow(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
                    .testTag("cloud_browser_breadcrumbs")
            ) {
                itemsIndexed(browserState.breadcrumbs) { index, crumb ->
                    val isLast = index == browserState.breadcrumbs.lastIndex
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (isLast) {
                                brandColor.copy(alpha = 0.16f)
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                            },
                            modifier = Modifier.clickable(enabled = !isLast) {
                                onNavigateToBreadcrumb(index)
                            }
                        ) {
                            Text(
                                text = crumb.title,
                                fontSize = 11.sp,
                                fontWeight = if (isLast) FontWeight.Bold else FontWeight.Medium,
                                color = if (isLast) brandColor else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                            )
                        }
                        if (!isLast) {
                            Icon(
                                imageVector = Icons.Default.ChevronRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        // Active transfer banners inside browser
        if (accountTransfers.isNotEmpty()) {
            Column(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
            ) {
                accountTransfers.take(3).forEach { task ->
                    CloudTransferProgressCard(
                        task = task,
                        accentColor = brandColor,
                        onCancel = { onCancelTransfer(task.workId) },
                        onDismiss = { onDismissTransfer(task.workId) }
                    )
                }
            }
        }

        when {
            browserState.isLoading -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("cloud_browser_loading"),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(color = brandColor)
                        Text(
                            text = "Loading ${account.provider.displayName}...",
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            browserState.error != null -> {
                CloudBrowserErrorState(
                    error = browserState.error,
                    brandColor = brandColor,
                    isDark = isDark,
                    onRetry = onRefresh,
                    onReconnect = { onReconnectAccount(account) }
                )
            }

            browserState.items.isEmpty() -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("cloud_browser_empty"),
                    contentAlignment = Alignment.Center
                ) {
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.7f else 0.9f)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp)
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.CloudDone,
                                contentDescription = null,
                                tint = brandColor,
                                modifier = Modifier.size(40.dp)
                            )
                            Text(
                                text = "This cloud folder is empty",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Upload a file from your device or create a new folder in ${account.storageName}.",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Button(
                                    onClick = openUploadPicker,
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = brandColor)
                                ) {
                                    Icon(Icons.Default.CloudUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Upload", fontWeight = FontWeight.Bold)
                                }
                                OutlinedButton(
                                    onClick = openCreateFolder,
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Icon(Icons.Default.CreateNewFolder, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("New Folder")
                                }
                            }
                        }
                    }
                }
            }

            filteredCloudItems.isEmpty() && isSearchFiltering -> {
                UnifiedSearchEmptyState(
                    query = externalSearchQuery,
                    onClearSearch = onClearExternalSearch,
                    testTag = "cloud_search_empty_state",
                    accentColor = brandColor,
                    modifier = Modifier.fillMaxSize()
                )
            }

            else -> {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("cloud_browser_list"),
                    contentPadding = PaddingValues(bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(filteredCloudItems, key = { it.id }) { item ->
                        CloudFileItemRow(
                            item = item,
                            provider = account.provider,
                            isDark = isDark,
                            onClick = {
                                if (item.isDirectory) onNavigateIntoFolder(item) else onOpenFile(item)
                            },
                            onOpen = {
                                if (item.isDirectory) onNavigateIntoFolder(item) else onOpenFile(item)
                            },
                            onDownload = { onDownloadFile(item) },
                            onShare = { onShareFile(item) },
                            onRename = { renameTarget = item },
                            onMove = { moveOrCopyTarget = item to false },
                            onCopy = { moveOrCopyTarget = item to true },
                            onDelete = { deleteTarget = item }
                        )
                    }
                }
            }
        }
    }

    if (externalShowCreateFolderDialog || internalCreateFolderDialog) {
        CloudTextInputDialog(
            title = "New Cloud Folder",
            label = "Folder name",
            initialValue = "",
            confirmLabel = "Create",
            accentColor = brandColor,
            testTagPrefix = "cloud_create_folder",
            onDismiss = {
                internalCreateFolderDialog = false
                onExternalDismissCreateFolderDialog()
            },
            onConfirm = { name ->
                onCreateFolder(name)
                internalCreateFolderDialog = false
                onExternalDismissCreateFolderDialog()
            }
        )
    }

    renameTarget?.let { target ->
        CloudTextInputDialog(
            title = "Rename in ${account.provider.shortName}",
            label = "New name",
            initialValue = target.name,
            confirmLabel = "Rename",
            accentColor = brandColor,
            testTagPrefix = "cloud_rename",
            onDismiss = { renameTarget = null },
            onConfirm = { newName ->
                onRenameItem(target, newName)
                renameTarget = null
            }
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Delete from ${account.provider.shortName}?", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "\"${target.name}\" will be deleted from your ${account.provider.displayName} account."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteItem(target)
                        deleteTarget = null
                    },
                    modifier = Modifier.testTag("cloud_delete_confirm_button")
                ) {
                    Text(
                        stringResource(R.string.action_delete),
                        color = MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    moveOrCopyTarget?.let { (item, isCopy) ->
        CloudFolderPickerDialog(
            account = account,
            isCopy = isCopy,
            item = item,
            accentColor = brandColor,
            onListSubfolders = onListSubfoldersForPicker,
            onDismiss = { moveOrCopyTarget = null },
            onConfirmTargetFolder = { targetFolderIdOrPath ->
                if (isCopy) {
                    onCopyItem(item, targetFolderIdOrPath)
                } else {
                    onMoveItem(item, targetFolderIdOrPath)
                }
                moveOrCopyTarget = null
            }
        )
    }
}

@Composable
private fun CloudBrowserErrorState(
    error: CloudBrowserError,
    brandColor: Color,
    isDark: Boolean,
    onRetry: () -> Unit,
    onReconnect: () -> Unit
) {
    val (icon, title, message, showReconnect) = when (error) {
        is CloudBrowserError.Offline ->
            ErrorVisual(Icons.Default.WifiOff, "Connection Offline", error.message, false)
        is CloudBrowserError.SessionExpired ->
            ErrorVisual(Icons.Default.LockReset, "Session Expired", error.message, true)
        is CloudBrowserError.AccessRevoked ->
            ErrorVisual(Icons.Default.CloudOff, "Access Revoked", error.message, true)
        is CloudBrowserError.Generic ->
            ErrorVisual(Icons.Default.ErrorOutline, "Unable to Load Cloud Folder", error.message, false)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .testTag("cloud_browser_error"),
        contentAlignment = Alignment.Center
    ) {
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.75f else 0.9f)
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp)
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (showReconnect) Color(0xFFF59E0B) else MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(40.dp)
                )
                Text(
                    text = title,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = message,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (showReconnect) {
                        Button(
                            onClick = onReconnect,
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = brandColor),
                            modifier = Modifier.testTag("cloud_error_reconnect_button")
                        ) {
                            Text("Reconnect", fontWeight = FontWeight.Bold)
                        }
                    }
                    OutlinedButton(
                        onClick = onRetry,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.testTag("cloud_error_retry_button")
                    ) {
                        Text("Retry")
                    }
                }
            }
        }
    }
}

private data class ErrorVisual(
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val title: String,
    val message: String,
    val showReconnect: Boolean
)

@Composable
private fun CloudFileItemRow(
    item: CloudFileItem,
    provider: com.example.data.cloud.CloudProvider,
    isDark: Boolean,
    onClick: () -> Unit,
    onOpen: () -> Unit,
    onDownload: () -> Unit,
    onShare: () -> Unit,
    onRename: () -> Unit,
    onMove: () -> Unit,
    onCopy: () -> Unit,
    onDelete: () -> Unit
) {
    val appPrefs = LocalAppPreferences.current
    var menuExpanded by remember { mutableStateOf(false) }

    val (icon, iconColor) = remember(item.isDirectory, item.extension, item.mimeType) {
        when {
            item.isDirectory -> Icons.Default.Folder to Color(provider.brandColorHex)
            item.extension == "pdf" -> Icons.Default.PictureAsPdf to Color(0xFFEF4444)
            item.mimeType.startsWith("image/") || item.extension in listOf("jpg", "jpeg", "png", "webp", "gif") ->
                Icons.Default.Image to Color(0xFF8B5CF6)
            item.mimeType.startsWith("video/") || item.extension in listOf("mp4", "mkv", "mov", "webm") ->
                Icons.Default.Movie to Color(0xFFEC4899)
            item.mimeType.startsWith("audio/") || item.extension in listOf("mp3", "m4a", "wav", "flac") ->
                Icons.Default.AudioFile to Color(0xFFF97316)
            item.extension in listOf("zip", "rar", "7z", "tar", "gz") ->
                Icons.Default.FolderZip to Color(0xFF10B981)
            else -> Icons.Default.Description to Color(0xFF0284C7)
        }
    }

    val modifiedStr = remember(item.modifiedTimeMs, appPrefs.dateFormatPattern, appPrefs.is24HourTime) {
        if (item.modifiedTimeMs > 0L) {
            AppFormatting.formatDateTime(
                item.modifiedTimeMs,
                appPrefs.dateFormatPattern,
                appPrefs.is24HourTime,
                appPrefs.languageTag
            )
        } else "Remote"
    }

    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.68f else 0.88f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = 0.5.dp,
                color = if (isDark) Color(0xFF1E3A8A).copy(alpha = 0.4f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.2f),
                shape = RoundedCornerShape(14.dp)
            )
            .clickable(onClick = onClick)
            .testTag("cloud_file_row_${item.id}")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(iconColor.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconColor,
                    modifier = Modifier.size(22.dp)
                )
            }

            Spacer(modifier = Modifier.width(10.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = item.name,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (item.isDownloadedLocally) {
                        Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = Color(0xFF10B981).copy(alpha = 0.15f)
                        ) {
                            Text(
                                text = "Downloaded",
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF10B981),
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "${item.formattedSize} • $modifiedStr",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier.testTag("cloud_file_more_${item.id}")
                ) {
                    Icon(
                        imageVector = Icons.Default.MoreVert,
                        contentDescription = "More actions",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false }
                ) {
                    DropdownMenuItem(
                        text = { Text(if (item.isDirectory) "Open Folder" else "Open") },
                        leadingIcon = { Icon(Icons.Default.OpenInNew, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onOpen()
                        }
                    )
                    if (!item.isDirectory) {
                        DropdownMenuItem(
                            text = { Text("Download to Device") },
                            leadingIcon = { Icon(Icons.Default.Download, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onDownload()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Share / Export") },
                            leadingIcon = { Icon(Icons.Default.Share, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onShare()
                            }
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("Rename") },
                        leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onRename()
                        }
                    )
                    if (provider.supportsMove) {
                        DropdownMenuItem(
                            text = { Text("Move") },
                            leadingIcon = { Icon(Icons.AutoMirrored.Filled.DriveFileMove, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onMove()
                            }
                        )
                    }
                    if (provider.supportsCopy) {
                        DropdownMenuItem(
                            text = { Text("Copy") },
                            leadingIcon = { Icon(Icons.Default.ContentCopy, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onCopy()
                            }
                        )
                    }
                    HorizontalDivider()
                    DropdownMenuItem(
                        text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                        leadingIcon = {
                            Icon(
                                Icons.Default.Delete,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onDelete()
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun CloudTextInputDialog(
    title: String,
    label: String,
    initialValue: String,
    confirmLabel: String,
    accentColor: Color,
    testTagPrefix: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var value by remember(initialValue) { mutableStateOf(initialValue) }

    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .padding(horizontal = 24.dp)
            .fillMaxWidth()
            .widthIn(min = 280.dp, max = 560.dp),
        title = { Text(title, fontWeight = FontWeight.Bold) },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it },
                    label = { Text(label) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("${testTagPrefix}_input")
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { if (value.isNotBlank()) onConfirm(value.trim()) },
                enabled = value.isNotBlank(),
                modifier = Modifier.testTag("${testTagPrefix}_confirm")
            ) {
                Text(confirmLabel, color = accentColor, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

@Composable
private fun CloudFolderPickerDialog(
    account: CloudAccount,
    isCopy: Boolean,
    item: CloudFileItem,
    accentColor: Color,
    onListSubfolders: suspend (String, String) -> List<CloudFileItem>,
    onDismiss: () -> Unit,
    onConfirmTargetFolder: (String) -> Unit
) {
    val crumbs = remember(account.id) {
        mutableStateListOf(
            CloudBreadcrumb(
                folderId = account.provider.rootFolderId(),
                title = account.storageName
            )
        )
    }
    var folders by remember { mutableStateOf<List<CloudFileItem>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }

    val activeFolder = crumbs.last()

    LaunchedEffect(activeFolder.folderId) {
        isLoading = true
        folders = onListSubfolders(account.id, activeFolder.folderId)
            .filter { it.remotePath != item.remotePath && it.id != item.id }
        isLoading = false
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .padding(horizontal = 24.dp)
            .fillMaxWidth()
            .widthIn(min = 280.dp, max = 560.dp),
        title = {
            Text(
                text = if (isCopy) "Copy \"${item.name}\" to..." else "Move \"${item.name}\" to...",
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (crumbs.size > 1) {
                        IconButton(
                            onClick = { crumbs.removeAt(crumbs.lastIndex) },
                            modifier = Modifier.size(30.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Up")
                        }
                    }
                    Text(
                        text = crumbs.joinToString(" / ") { it.title },
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = accentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (isLoading) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(140.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp), color = accentColor)
                    }
                } else if (folders.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(100.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "No subfolders here",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(180.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(folders, key = { it.id }) { folder ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        crumbs.add(
                                            CloudBreadcrumb(
                                                folderId = folder.remotePath,
                                                title = folder.name
                                            )
                                        )
                                    }
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(10.dp)
                                ) {
                                    Icon(
                                        Icons.Default.Folder,
                                        contentDescription = null,
                                        tint = accentColor,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(
                                        text = folder.name,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Icon(
                                        Icons.Default.ChevronRight,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirmTargetFolder(activeFolder.folderId) },
                modifier = Modifier.testTag("cloud_picker_confirm_button")
            ) {
                Text(
                    text = if (isCopy) "Copy Here" else "Move Here",
                    color = accentColor,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}
