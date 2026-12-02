package com.example.ui.screens.cloud

import android.net.Uri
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Upload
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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.cloud.CloudAccount
import com.example.data.cloud.CloudBrowserUiState
import com.example.data.cloud.CloudFileItem
import com.example.data.cloud.CloudProvider
import com.example.data.cloud.CloudTransferDirection
import com.example.data.cloud.CloudTransferStatus
import com.example.data.cloud.CloudTransferTask
import com.example.data.model.StorageDevice
import com.example.ui.components.GlassmorphicLabel
import com.example.ui.screens.toolpages.ToolPageLayout
import com.example.ui.search.UnifiedSearchEmptyState
import com.example.ui.search.UnifiedSearchMatcher
import com.example.ui.search.UnifiedSearchTypeFilter
import com.example.ui.theme.DarkPrimaryBackground
import com.example.util.LocalAppPreferences

@Composable
fun CloudStorageScreen(
    accounts: List<CloudAccount>,
    browserState: CloudBrowserUiState,
    activeTransfers: List<CloudTransferTask>,
    isConnectingAuth: Boolean,
    authErrorMessage: String?,
    onBackToQuickAccess: () -> Unit,
    onOpenAccountFolder: (CloudAccount) -> Unit,
    onCloseAccountBrowser: () -> Unit,
    onNavigateIntoFolder: (CloudFileItem) -> Unit,
    onNavigateBackFolder: () -> Boolean,
    onNavigateToBreadcrumb: (Int) -> Unit,
    onRefreshCurrentFolder: () -> Unit,
    onRefreshAccount: (CloudAccount) -> Unit,
    onDisconnectAccount: (CloudAccount) -> Unit,
    onOpenCloudFile: (CloudFileItem) -> Unit,
    onDownloadCloudFile: (CloudFileItem) -> Unit,
    onShareCloudFile: (CloudFileItem) -> Unit,
    onUploadSelectedUri: (String, Uri, String) -> Unit,
    onCreateCloudFolder: (String) -> Unit,
    onRenameCloudItem: (CloudFileItem, String) -> Unit,
    onMoveCloudItem: (CloudFileItem, String) -> Unit,
    onCopyCloudItem: (CloudFileItem, String) -> Unit,
    onDeleteCloudItem: (CloudFileItem) -> Unit,
    onListSubfoldersForPicker: suspend (String, String) -> List<CloudFileItem>,
    onCancelTransfer: (String) -> Unit,
    onDismissTransfer: (String) -> Unit,
    onSignInWithGoogle: (gmailHint: String, reconnectAccountId: String?) -> Unit,
    onCancelGoogleAuth: () -> Unit,
    onClearAuthError: () -> Unit,
    onShowMessage: (String) -> Unit,
    externalSearchQuery: String = "",
    externalTypeFilter: UnifiedSearchTypeFilter = UnifiedSearchTypeFilter.ALL,
    onClearExternalSearch: () -> Unit = {}
) {
    val isDark = MaterialTheme.colorScheme.background == DarkPrimaryBackground
    val accentColor = LocalAppPreferences.current.accentColor
    val driveColor = Color(CloudProvider.GOOGLE_DRIVE.brandColorHex)
    val clipboard = LocalClipboardManager.current

    var showConnectDialog by remember { mutableStateOf(false) }
    var modalReconnectAccount by remember { mutableStateOf<CloudAccount?>(null) }
    var disconnectCandidate by remember { mutableStateOf<CloudAccount?>(null) }
    var inlineGmailHint by remember { mutableStateOf("") }
    var inlineEmailError by remember { mutableStateOf<String?>(null) }

    val openConnectDialog: () -> Unit = {
        modalReconnectAccount = null
        onClearAuthError()
        showConnectDialog = true
    }

    val openReconnectDialog: (CloudAccount) -> Unit = { acc ->
        modalReconnectAccount = acc
        onClearAuthError()
        showConnectDialog = true
    }

    val activeBrowserAccount = remember(accounts, browserState.activeAccountId) {
        val id = browserState.activeAccountId ?: return@remember null
        accounts.firstOrNull { it.id == id }
    }

    if (activeBrowserAccount != null) {
        CloudFileBrowserScreen(
            account = activeBrowserAccount,
            browserState = browserState,
            activeTransfers = activeTransfers,
            onNavigateBackFolderOrClose = {
                val navigatedUp = onNavigateBackFolder()
                if (!navigatedUp) {
                    onCloseAccountBrowser()
                }
            },
            onNavigateIntoFolder = onNavigateIntoFolder,
            onNavigateToBreadcrumb = onNavigateToBreadcrumb,
            onRefresh = onRefreshCurrentFolder,
            onReconnectAccount = openReconnectDialog,
            onOpenFile = onOpenCloudFile,
            onDownloadFile = onDownloadCloudFile,
            onShareFile = onShareCloudFile,
            onUploadSelectedUri = { uri, folderId ->
                onUploadSelectedUri(activeBrowserAccount.id, uri, folderId)
            },
            onCreateFolder = onCreateCloudFolder,
            onRenameItem = onRenameCloudItem,
            onMoveItem = onMoveCloudItem,
            onCopyItem = onCopyCloudItem,
            onDeleteItem = onDeleteCloudItem,
            onListSubfoldersForPicker = onListSubfoldersForPicker,
            onCancelTransfer = onCancelTransfer,
            onDismissTransfer = onDismissTransfer,
            externalSearchQuery = externalSearchQuery,
            externalTypeFilter = externalTypeFilter,
            onClearExternalSearch = onClearExternalSearch
        )
    } else {
        ToolPageLayout(
            title = stringResource(R.string.cloud_storage_title),
            icon = Icons.Default.CloudQueue,
            iconBg = driveColor,
            subtitle = if (accounts.isEmpty()) {
                "Sign in with Gmail to access your Drive"
            } else {
                "${accounts.size} Gmail account(s) connected"
            },
            onBack = onBackToQuickAccess,
            actions = {
                if (accounts.isNotEmpty()) {
                    GlassmorphicLabel(
                        text = "+ Add Gmail",
                        accentColor = driveColor,
                        shape = RoundedCornerShape(10.dp),
                        fontSize = 11.sp,
                        horizontalPadding = 10.dp,
                        verticalPadding = 5.dp,
                        onClick = openConnectDialog
                    )
                }
            }
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("cloud_storage_accounts_list"),
                contentPadding = PaddingValues(top = 6.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (activeTransfers.isNotEmpty()) {
                    item {
                        Text(
                            text = "Transfers (${activeTransfers.size})",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    items(activeTransfers, key = { it.workId }) { task ->
                        CloudTransferProgressCard(
                            task = task,
                            accentColor = driveColor,
                            onCancel = { onCancelTransfer(task.workId) },
                            onDismiss = { onDismissTransfer(task.workId) }
                        )
                    }
                }

                if (accounts.isEmpty()) {
                    item {
                        Card(
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.72f else 0.90f)
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(
                                    width = 0.6.dp,
                                    color = if (isDark) driveColor.copy(alpha = 0.35f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.25f),
                                    shape = RoundedCornerShape(18.dp)
                                )
                                .testTag("cloud_empty_accounts_card")
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(20.dp)
                            ) {
                                CloudProviderLogo(provider = CloudProvider.GOOGLE_DRIVE, size = 56.dp)

                                Text(
                                    text = stringResource(R.string.cloud_connect_your_account),
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.testTag("cloud_connect_confirm_heading")
                                )
                                Text(
                                    text = "Sign in with your Gmail account to browse, upload, download, and manage your Google Drive files directly inside LinkUp.",
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )

                                OutlinedTextField(
                                    value = inlineGmailHint,
                                    onValueChange = {
                                        inlineGmailHint = it
                                        inlineEmailError = null
                                        if (!authErrorMessage.isNullOrBlank()) onClearAuthError()
                                    },
                                    label = { Text("Gmail address (optional)") },
                                    placeholder = { Text("you@gmail.com") },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Default.Email,
                                            contentDescription = null,
                                            tint = driveColor
                                        )
                                    },
                                    singleLine = true,
                                    enabled = !isConnectingAuth,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                                    isError = inlineEmailError != null,
                                    supportingText = inlineEmailError?.let { err -> { Text(err) } },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("cloud_empty_gmail_input")
                                )

                                if (!authErrorMessage.isNullOrBlank()) {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = MaterialTheme.colorScheme.error.copy(alpha = 0.12f),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("cloud_auth_error_banner")
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(12.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Icon(
                                                    imageVector = Icons.Default.ErrorOutline,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.error,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Text(
                                                    text = authErrorMessage,
                                                    fontSize = 12.sp,
                                                    color = MaterialTheme.colorScheme.error
                                                )
                                            }
                                            if (authErrorMessage.contains("GOOGLE_DRIVE_CLIENT_ID")) {
                                                Text(
                                                    text = "Redirect URI: ${CloudProvider.GOOGLE_DRIVE.redirectUri}",
                                                    fontSize = 11.sp,
                                                    fontFamily = FontFamily.Monospace,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                                OutlinedButton(
                                                    onClick = {
                                                        clipboard.setText(AnnotatedString(CloudProvider.GOOGLE_DRIVE.redirectUri))
                                                        onShowMessage("Copied redirect URI")
                                                    },
                                                    shape = RoundedCornerShape(10.dp),
                                                    modifier = Modifier.fillMaxWidth()
                                                ) {
                                                    Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp))
                                                    Spacer(modifier = Modifier.width(6.dp))
                                                    Text("Copy Redirect URI", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                                }
                                            }
                                        }
                                    }
                                }

                                if (isConnectingAuth) {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = driveColor.copy(alpha = 0.12f),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(14.dp),
                                            verticalArrangement = Arrangement.spacedBy(10.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally
                                        ) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(26.dp),
                                                strokeWidth = 2.5.dp,
                                                color = driveColor
                                            )
                                            Text(
                                                text = "Signing in with Gmail...",
                                                fontSize = 12.sp,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            OutlinedButton(
                                                onClick = onCancelGoogleAuth,
                                                shape = RoundedCornerShape(10.dp)
                                            ) {
                                                Text("Cancel")
                                            }
                                        }
                                    }
                                } else {
                                    Button(
                                        onClick = {
                                            val trimmed = inlineGmailHint.trim()
                                            if (trimmed.isNotEmpty() && !isValidEmailFormat(trimmed)) {
                                                inlineEmailError = "Enter a valid Gmail address or leave blank to choose on Google"
                                            } else {
                                                onClearAuthError()
                                                onSignInWithGoogle(trimmed, null)
                                            }
                                        },
                                        shape = RoundedCornerShape(14.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = driveColor),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp)
                                            .testTag("cloud_add_storage_button")
                                    ) {
                                        Icon(Icons.Default.OpenInBrowser, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = "Sign in with Google",
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }

                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Default.CheckCircle,
                                        contentDescription = null,
                                        tint = accentColor,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "LinkUp never asks for or stores your Gmail password.",
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                } else {
                    item {
                        Button(
                            onClick = openConnectDialog,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = driveColor),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("cloud_add_storage_button")
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Connect Another Gmail Account",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    val filteredAccounts = if (externalSearchQuery.isBlank()) {
                        accounts
                    } else {
                        accounts.filter { acc ->
                            UnifiedSearchMatcher.matchesAnyField(
                                externalSearchQuery,
                                acc.storageName,
                                acc.displayName,
                                acc.emailOrUsername,
                                acc.provider.displayName
                            )
                        }
                    }
                    item {
                        Text(
                            text = "Connected Google Drive Accounts (${filteredAccounts.size})",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    if (filteredAccounts.isEmpty() && externalSearchQuery.isNotBlank()) {
                        item {
                            UnifiedSearchEmptyState(
                                query = externalSearchQuery,
                                onClearSearch = onClearExternalSearch,
                                testTag = "cloud_accounts_search_empty_state",
                                accentColor = driveColor
                            )
                        }
                    } else {
                        items(filteredAccounts, key = { it.id }) { account ->
                            ConnectedCloudAccountCard(
                                account = account,
                                isDark = isDark,
                                onOpen = { onOpenAccountFolder(account) },
                                onRefresh = { onRefreshAccount(account) },
                                onReauthenticate = { openReconnectDialog(account) },
                                onDisconnect = { disconnectCandidate = account }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showConnectDialog && activeBrowserAccount == null) {
        GoogleDriveConnectDialog(
            initialGmailHint = modalReconnectAccount?.emailOrUsername.orEmpty(),
            reconnectAccountId = modalReconnectAccount?.id,
            isConnectingAuth = isConnectingAuth,
            authErrorMessage = authErrorMessage,
            onDismiss = {
                showConnectDialog = false
                modalReconnectAccount = null
                onClearAuthError()
            },
            onSignInWithGoogle = { gmailHint ->
                onSignInWithGoogle(gmailHint, modalReconnectAccount?.id)
            },
            onCancelAuth = onCancelGoogleAuth,
            onClearAuthError = onClearAuthError,
            onShowMessage = onShowMessage
        )
    }

    disconnectCandidate?.let { target ->
        AlertDialog(
            onDismissRequest = { disconnectCandidate = null },
            title = {
                Text(
                    text = stringResource(R.string.cloud_disconnect_confirm_title),
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = "${stringResource(R.string.cloud_disconnect_confirm_message)}\n\nAccount: ${target.emailOrUsername.ifBlank { target.displayName }}"
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDisconnectAccount(target)
                        disconnectCandidate = null
                    },
                    modifier = Modifier.testTag("cloud_disconnect_confirm_button")
                ) {
                    Text(
                        text = "Disconnect",
                        color = MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { disconnectCandidate = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}

@Composable
private fun ConnectedCloudAccountCard(
    account: CloudAccount,
    isDark: Boolean,
    onOpen: () -> Unit,
    onRefresh: () -> Unit,
    onReauthenticate: () -> Unit,
    onDisconnect: () -> Unit
) {
    val brandColor = Color(account.provider.brandColorHex)
    var menuExpanded by remember { mutableStateOf(false) }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.72f else 0.90f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = 0.6.dp,
                color = if (isDark) brandColor.copy(alpha = 0.35f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.25f),
                shape = RoundedCornerShape(16.dp)
            )
            .clickable(onClick = onOpen)
            .testTag("cloud_account_card_${account.id}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                CloudProviderLogo(provider = account.provider, size = 44.dp)
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = account.storageName,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${account.displayName} • ${account.emailOrUsername.ifBlank { "Google Drive" }}",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                CloudStatusBadge(status = account.status)

                Box {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier.testTag("cloud_account_more_${account.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Default.MoreVert,
                            contentDescription = "Account options",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Open") },
                            leadingIcon = { Icon(Icons.Default.FolderOpen, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onOpen()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Refresh connection") },
                            leadingIcon = { Icon(Icons.Default.Sync, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onRefresh()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Re-authenticate") },
                            leadingIcon = { Icon(Icons.Default.Key, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onReauthenticate()
                            }
                        )
                        HorizontalDivider()
                        DropdownMenuItem(
                            text = { Text("Disconnect", color = MaterialTheme.colorScheme.error) },
                            leadingIcon = {
                                Icon(
                                    Icons.Default.LinkOff,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onDisconnect()
                            }
                        )
                    }
                }
            }

            if (account.quotaTotalBytes > 0L) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    LinearProgressIndicator(
                        progress = { account.usedRatio },
                        color = brandColor,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        strokeCap = StrokeCap.Round,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp))
                    )
                    Text(
                        text = account.quotaSummary,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (account.needsReauthentication) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = account.statusDetail ?: stringResource(R.string.cloud_session_expired),
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = onReauthenticate,
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = brandColor),
                        modifier = Modifier.testTag("cloud_account_reconnect_${account.id}")
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Reconnect", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
fun CloudTransferProgressCard(
    task: CloudTransferTask,
    accentColor: Color,
    onCancel: () -> Unit,
    onDismiss: () -> Unit
) {
    val isActive = task.status == CloudTransferStatus.QUEUED || task.status == CloudTransferStatus.RUNNING
    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("cloud_transfer_card_${task.workId}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = if (task.direction == CloudTransferDirection.UPLOAD) {
                        Icons.Default.Upload
                    } else {
                        Icons.Default.Download
                    },
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = task.fileName,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val byteSummary = if (task.totalBytes > 0L) {
                        "${StorageDevice.formatBytes(task.bytesTransferred)} / ${StorageDevice.formatBytes(task.totalBytes)}"
                    } else {
                        task.status.name
                    }
                    Text(
                        text = task.message ?: "${task.provider.shortName} • $byteSummary",
                        fontSize = 10.sp,
                        color = if (task.status == CloudTransferStatus.FAILED) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(
                    onClick = if (isActive) onCancel else onDismiss,
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = if (isActive) "Cancel transfer" else "Dismiss",
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            if (isActive) {
                if (task.totalBytes > 0L) {
                    LinearProgressIndicator(
                        progress = { task.progressFraction },
                        color = accentColor,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp))
                    )
                } else {
                    LinearProgressIndicator(
                        color = accentColor,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp))
                    )
                }
            }
        }
    }
}
