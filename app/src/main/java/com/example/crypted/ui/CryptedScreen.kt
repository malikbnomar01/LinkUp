package com.example.crypted.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.net.Uri
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.EnhancedEncryption
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.crypted.data.CryptedRepository
import com.example.crypted.model.CryptedCategory
import com.example.crypted.model.CryptedItem
import com.example.crypted.model.CryptedPendingImport
import com.example.crypted.model.CryptedRestoreRequest
import com.example.crypted.model.CryptedSort
import com.example.crypted.model.CryptedStatus
import com.example.crypted.model.formatByteSize
import com.example.ui.components.glassmorphicSurface
import com.example.ui.screens.toolpages.ToolPageLayout
import com.example.ui.theme.DarkSuccess
import com.example.ui.theme.DarkWarning
import com.example.ui.theme.GoldenOnPrimary
import com.example.ui.theme.GoldenPrimary
import com.example.ui.theme.LightSuccess
import com.example.ui.theme.LightWarning
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.LocalIsGoldenTheme
import com.example.ui.theme.VipGold
import com.example.crypted.crypto.CryptedCryptoEngine
import com.example.util.BiometricAuthHelper
import com.example.util.LocalAppPreferences
import com.example.util.StrongFingerprintAuthResult
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.text.DateFormat
import java.util.Date

/**
 * Main CRYPTED screen:
 * - Strictly VIP-exclusive (expired VIP members NEVER lose data, but cannot access/encrypt/decrypt).
 * - Strictly fingerprint-only authentication (BIOMETRIC_STRONG + Android Keystore).
 * - Honors Stealth Privacy Mode for FLAG_SECURE (prevents screenshots & recents thumbnail leaks when enabled).
 * - Background & inactivity auto-lock wipes decrypted temporary previews immediately.
 * - Offline-first: zero internet calls, zero cloud uploads, zero external media leakage.
 */
@Composable
fun CryptedScreen(
    isPremiumActive: Boolean,
    stealthPrivacyMode: Boolean,
    onOpenSubscription: () -> Unit,
    onBack: () -> Unit,
    onFilesChanged: () -> Unit,
    onShowMessage: (String) -> Unit,
    repositoryOverride: CryptedRepository? = null,
    initiallyUnlockedForTesting: Boolean = false
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val repository = remember(context, repositoryOverride) {
        repositoryOverride ?: CryptedRepository(context.applicationContext)
    }

    val settings by repository.settings.collectAsState()
    val allItems by repository.items.collectAsState()
    val stats by repository.stats.collectAsState()
    val progress by repository.progress.collectAsState()

    var isUnlocked by remember { mutableStateOf(initiallyUnlockedForTesting && isPremiumActive) }
    var lastInteractionMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var activeViewerItem by remember { mutableStateOf<Pair<CryptedItem, File>?>(null) }

    val latestStealth by rememberUpdatedState(stealthPrivacyMode)

    // Honor Stealth Privacy Mode for FLAG_SECURE so screen-streaming/mirroring displays
    // do not render CRYPTED as a completely black page when Stealth Mode is off.
    LaunchedEffect(context, stealthPrivacyMode) {
        val activity = findHostActivity(context)
        if (stealthPrivacyMode) {
            activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    // Wipe decrypted temporary previews and lock repository state when leaving CRYPTED
    DisposableEffect(context) {
        val activity = findHostActivity(context)
        onDispose {
            activeViewerItem?.second?.let { repository.wipeTempFile(it) }
            repository.onLockOrBackground()
            if (!latestStealth) {
                activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
        }
    }

    // Lock immediately if VIP membership expires mid-session (NEVER delete encrypted data!)
    LaunchedEffect(isPremiumActive) {
        if (!isPremiumActive) {
            activeViewerItem?.second?.let { repository.wipeTempFile(it) }
            activeViewerItem = null
            isUnlocked = false
            repository.onLockOrBackground()
        }
    }

    // Always auto-lock when app moves to background
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                activeViewerItem?.second?.let { repository.wipeTempFile(it) }
                activeViewerItem = null
                isUnlocked = false
                repository.onLockOrBackground()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Inactivity timeout auto-lock
    LaunchedEffect(isUnlocked, settings.autoLockTimeout) {
        val timeoutMs = settings.autoLockTimeout.timeoutMs
        if (!isUnlocked || timeoutMs <= 0L) return@LaunchedEffect
        while (isUnlocked) {
            delay(1_000L)
            if (System.currentTimeMillis() - lastInteractionMs >= timeoutMs) {
                activeViewerItem?.second?.let { repository.wipeTempFile(it) }
                activeViewerItem = null
                isUnlocked = false
                repository.onLockOrBackground()
                onShowMessage("CRYPTED locked due to inactivity.")
                break
            }
        }
    }

    // VIP Gate (data safely preserved even when VIP expires)
    if (!isPremiumActive) {
        CryptedVipLockedScreen(
            storedEncryptedBytes = remember { repository.getEncryptedBlobStorageBytesOnly() },
            hasVaultConfigured = settings.isConfigured,
            onUpgradeClick = onOpenSubscription,
            onBack = onBack
        )
        return
    }

    // Non-bypassable Auth / Setup Gate
    if (!isUnlocked) {
        CryptedAuthScreen(
            repository = repository,
            settings = settings,
            onAuthenticated = {
                lastInteractionMs = System.currentTimeMillis()
                isUnlocked = true
            },
            onExit = onBack,
            onShowMessage = onShowMessage
        )
        return
    }

    // Unlocked Main State
    val isDark = LocalIsDarkTheme.current
    val isGolden = LocalIsGoldenTheme.current
    val visualPrefs = LocalAppPreferences.current
    val accent = MaterialTheme.colorScheme.primary
    val onAccent = MaterialTheme.colorScheme.onPrimary
    val warningColor = if (isDark) DarkWarning else LightWarning

    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf(CryptedCategory.ALL) }
    var selectedSort by remember { mutableStateOf(CryptedSort.NEWEST) }
    var currentFolderId by remember { mutableStateOf<String?>(null) }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showSortMenu by remember { mutableStateOf(false) }
    var showInternalBrowser by remember { mutableStateOf(false) }
    var pendingImportList by remember { mutableStateOf<List<CryptedPendingImport>?>(null) }
    var restoreTargets by remember { mutableStateOf<List<CryptedItem>?>(null) }
    var restoreDestUri by remember { mutableStateOf<Uri?>(null) }
    var deleteTargets by remember { mutableStateOf<List<CryptedItem>?>(null) }
    var showSettingsDialog by remember { mutableStateOf(false) }
    var warningItemDialog by remember { mutableStateOf<CryptedItem?>(null) }
    var pendingBackupExport by remember { mutableStateOf<String?>(null) } // holds password until picker returns
    var pendingBackupImport by remember { mutableStateOf<String?>(null) }
    var showBackupExportPassword by remember { mutableStateOf(false) }
    var showBackupImportPassword by remember { mutableStateOf(false) }

    fun requireStrongFingerprint(
        title: String,
        subtitle: String,
        onVerified: () -> Unit
    ) {
        val unwrapRes = repository.crypto.createUnwrapCipher(repository.vaultDir)
        if (unwrapRes !is CryptedCryptoEngine.KeyCipherResult.Ready) {
            onShowMessage("Fingerprint verification is required to access encrypted content.")
            return
        }
        BiometricAuthHelper.authenticateStrongFingerprint(
            context = context,
            title = title,
            subtitle = subtitle,
            negativeButtonText = "Cancel",
            cipher = unwrapRes.cipher,
            onResult = { authResult ->
                when (authResult) {
                    is StrongFingerprintAuthResult.Succeeded -> {
                        val authedCipher = authResult.cipher
                        if (authedCipher == null) {
                            onShowMessage("Fingerprint key verification failed. Access denied.")
                            return@authenticateStrongFingerprint
                        }
                        scope.launch {
                            val unlockRes = repository.unlockFingerprintVault(authedCipher)
                            if (unlockRes.isSuccess) {
                                lastInteractionMs = System.currentTimeMillis()
                                onVerified()
                            } else {
                                onShowMessage(unlockRes.exceptionOrNull()?.message ?: "Could not verify fingerprint key.")
                            }
                        }
                    }
                    StrongFingerprintAuthResult.Cancelled -> {
                        // Cancelled never grants access to protected content
                    }
                    is StrongFingerprintAuthResult.Failed -> {
                        onShowMessage(authResult.message)
                    }
                }
            }
        )
    }

    val restoreDestPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) restoreDestUri = uri
    }

    val backupExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        val pw = pendingBackupExport
        pendingBackupExport = null
        if (uri != null && !pw.isNullOrEmpty()) {
            scope.launch {
                val out = context.contentResolver.openOutputStream(uri)
                if (out == null) {
                    onShowMessage("Could not write backup file.")
                    return@launch
                }
                val res = out.use { repository.exportEncryptedBackup(it, pw.toCharArray()) }
                onShowMessage(res.message)
            }
        }
    }

    val backupImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        val pw = pendingBackupImport
        pendingBackupImport = null
        if (uri != null && !pw.isNullOrEmpty()) {
            scope.launch {
                val input = context.contentResolver.openInputStream(uri)
                if (input == null) {
                    onShowMessage("Could not open backup file.")
                    return@launch
                }
                val res = input.use { repository.importEncryptedBackup(it, pw.toCharArray()) }
                onShowMessage(res.message)
            }
        }
    }

    fun lockVaultNow() {
        activeViewerItem?.second?.let { repository.wipeTempFile(it) }
        activeViewerItem = null
        selectedIds = emptySet()
        isUnlocked = false
        repository.onLockOrBackground()
    }

    BackHandler {
        when {
            activeViewerItem != null -> {
                repository.wipeTempFile(activeViewerItem!!.second)
                activeViewerItem = null
            }
            selectedIds.isNotEmpty() -> selectedIds = emptySet()
            currentFolderId != null -> {
                val cur = allItems.firstOrNull { it.id == currentFolderId }
                currentFolderId = cur?.parentFolderId
            }
            else -> onBack()
        }
    }

    // Internal LinkUp file & folder browser overlay for Import
    if (showInternalBrowser) {
        CryptedFileBrowserScreen(
            onConfirmSelection = { chosenFiles ->
                showInternalBrowser = false
                scope.launch {
                    val inspected = chosenFiles.mapNotNull { repository.inspectFileForImport(it) }
                    if (inspected.isNotEmpty()) {
                        pendingImportList = inspected
                    } else {
                        onShowMessage("No readable files or folders were selected.")
                    }
                }
            },
            onCancel = { showInternalBrowser = false }
        )
        return
    }

    // Active viewer overlay (strictly in-app, wipes temp on close)
    activeViewerItem?.let { (item, tempFile) ->
        CryptedInternalViewerOverlay(
            item = item,
            tempFile = tempFile,
            onClose = {
                repository.wipeTempFile(tempFile)
                activeViewerItem = null
            },
            onRequestDecrypt = {
                repository.wipeTempFile(tempFile)
                activeViewerItem = null
                requireStrongFingerprint(
                    title = "Decrypt & Restore",
                    subtitle = "Verify your fingerprint to decrypt \"${item.name}\""
                ) {
                    restoreTargets = listOf(item)
                    restoreDestUri = null
                }
            }
        )
        return
    }

    val breadcrumbs = remember(allItems, currentFolderId) {
        repository.getFolderBreadcrumbs(currentFolderId)
    }

    val visibleItems = remember(allItems, currentFolderId, selectedCategory, searchQuery, selectedSort) {
        val base = if (searchQuery.isNotBlank()) {
            allItems.filter { it.name.contains(searchQuery.trim(), ignoreCase = true) }
        } else {
            allItems.filter { it.parentFolderId == currentFolderId }
        }
        val filtered = when (selectedCategory) {
            CryptedCategory.ALL -> base
            else -> base.filter { it.category == selectedCategory }
        }
        when (selectedSort) {
            CryptedSort.NEWEST -> filtered.sortedWith(compareByDescending<CryptedItem> { it.isFolder }.thenByDescending { it.encryptedAtMs })
            CryptedSort.OLDEST -> filtered.sortedWith(compareByDescending<CryptedItem> { it.isFolder }.thenBy { it.encryptedAtMs })
            CryptedSort.NAME_ASC -> filtered.sortedWith(compareByDescending<CryptedItem> { it.isFolder }.thenBy { it.name.lowercase() })
            CryptedSort.SIZE_DESC -> filtered.sortedWith(compareByDescending<CryptedItem> { it.isFolder }.thenByDescending { it.originalSizeBytes })
            CryptedSort.SIZE_ASC -> filtered.sortedWith(compareByDescending<CryptedItem> { it.isFolder }.thenBy { it.originalSizeBytes })
        }
    }

    val selectedItems = remember(allItems, selectedIds) {
        allItems.filter { it.id in selectedIds }
    }

    ToolPageLayout(
        title = "CRYPTED",
        subtitle = "AES-256-GCM • Offline Encrypted Vault",
        icon = Icons.Default.EnhancedEncryption,
        iconBg = accent,
        onBack = onBack,
        pageTagKey = "crypted",
        modifier = Modifier.pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    awaitPointerEvent()
                    lastInteractionMs = System.currentTimeMillis()
                }
            }
        },
        actions = {
            val (cryptedViewMode, setCryptedViewMode) = com.example.ui.components.rememberBrowseViewMode(
                com.example.ui.components.BrowseViewModePage.CRYPTED
            )
            com.example.ui.components.ViewModeSwitchButton(
                currentMode = cryptedViewMode,
                onSelectMode = setCryptedViewMode,
                testTag = "crypted_view_mode_button"
            )
            IconButton(
                onClick = { lockVaultNow() },
                modifier = Modifier.testTag("crypted_lock_now_button")
            ) {
                Icon(Icons.Default.Lock, contentDescription = "Lock CRYPTED")
            }
            IconButton(
                onClick = { showSettingsDialog = true },
                modifier = Modifier.testTag("crypted_settings_button")
            ) {
                Icon(Icons.Default.Settings, contentDescription = "Secure Settings")
            }
        }
    ) {
        // Progress banner
        progress?.let { p ->
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
                    .glassmorphicSurface(
                        isDark = isDark,
                        shape = RoundedCornerShape(14.dp),
                        accentColor = accent,
                        frostedEnabled = visualPrefs.frostedGlassEnabled,
                        isGolden = isGolden
                    )
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("${p.operationLabel}: ${p.currentFileName}", fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurface)
                    LinearProgressIndicator(progress = { p.fraction }, color = accent, modifier = Modifier.fillMaxWidth())
                    Text(
                        text = "${formatByteSize(p.processedBytes)} / ${formatByteSize(p.totalBytes)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Storage usage & encryption status summary
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .glassmorphicSurface(
                    isDark = isDark,
                    shape = RoundedCornerShape(16.dp),
                    accentColor = accent,
                    frostedEnabled = visualPrefs.frostedGlassEnabled,
                    isGolden = isGolden
                )
                .testTag("crypted_storage_card")
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${stats.itemCount} encrypted item(s) • ${stats.folderCount} folder(s)",
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Vault space used: ${formatByteSize(stats.encryptedTotalBytes)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (stats.originalStillExistsCount > 0) {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = warningColor.copy(alpha = 0.18f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Default.WarningAmber, contentDescription = null, tint = warningColor, modifier = Modifier.size(14.dp))
                            Text(
                                "${stats.originalStillExistsCount} original(s) remain",
                                fontSize = 11.sp,
                                color = warningColor,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Primary action bar: Import, Decrypt, Delete (contextual)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Button(
                onClick = { showInternalBrowser = true },
                colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = onAccent),
                modifier = Modifier.heightIn(min = 48.dp).testTag("crypted_import_button")
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Import", fontWeight = FontWeight.Bold)
            }

            OutlinedButton(
                onClick = {
                    if (selectedItems.isNotEmpty()) {
                        requireStrongFingerprint(
                            title = "Decrypt & Restore",
                            subtitle = "Verify your fingerprint to decrypt ${selectedItems.size} item(s)"
                        ) {
                            restoreTargets = selectedItems
                            restoreDestUri = null
                        }
                    } else {
                        onShowMessage("Select one or more items to decrypt and restore.")
                    }
                },
                enabled = selectedItems.isNotEmpty(),
                modifier = Modifier.heightIn(min = 48.dp).testTag("crypted_decrypt_button")
            ) {
                Icon(Icons.Default.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(if (selectedItems.isEmpty()) "Decrypt" else "Decrypt (${selectedItems.size})")
            }

            if (selectedItems.isNotEmpty()) {
                IconButton(
                    onClick = { deleteTargets = selectedItems },
                    modifier = Modifier.testTag("crypted_delete_selected_button")
                ) {
                    Icon(Icons.Default.DeleteOutline, contentDescription = "Delete selected", tint = MaterialTheme.colorScheme.error)
                }
                IconButton(
                    onClick = { selectedIds = emptySet() },
                    modifier = Modifier.testTag("crypted_clear_selection_button")
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Clear selection")
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Search & Sort row
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search encrypted items…") },
                singleLine = true,
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Default.Close, contentDescription = "Clear search")
                        }
                    }
                },
                modifier = Modifier
                    .weight(1f)
                    .testTag("crypted_search_input")
            )
            Box {
                IconButton(
                    onClick = { showSortMenu = true },
                    modifier = Modifier.testTag("crypted_sort_button")
                ) {
                    Icon(Icons.Default.Sort, contentDescription = "Sort items")
                }
                DropdownMenu(expanded = showSortMenu, onDismissRequest = { showSortMenu = false }) {
                    CryptedSort.entries.forEach { sortOption ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    sortOption.label,
                                    fontWeight = if (selectedSort == sortOption) FontWeight.Bold else FontWeight.Normal
                                )
                            },
                            onClick = {
                                selectedSort = sortOption
                                showSortMenu = false
                            }
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        // Categories strip: All, Images, Videos, Music, Documents, Folders, Others
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            CryptedCategory.entries.forEach { cat ->
                FilterChip(
                    selected = selectedCategory == cat,
                    onClick = { selectedCategory = cat },
                    label = { Text(cat.label, fontSize = 12.sp) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = accent.copy(alpha = 0.20f),
                        selectedLabelColor = MaterialTheme.colorScheme.onSurface
                    ),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("crypted_cat_${cat.name.lowercase()}")
                )
            }
        }

        // Breadcrumb bar when inside an encrypted folder
        if (breadcrumbs.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = { currentFolderId = null }) { Text("Root") }
                breadcrumbs.forEach { folder ->
                    Text("/", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton(onClick = { currentFolderId = folder.id }) {
                        Text(folder.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        // Item list or Empty state
        if (visibleItems.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .testTag("crypted_empty_state"),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(24.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.EnhancedEncryption,
                        contentDescription = null,
                        tint = accent.copy(alpha = 0.6f),
                        modifier = Modifier.size(54.dp)
                    )
                    Text(
                        text = if (searchQuery.isNotBlank()) "No matching encrypted items" else "No encrypted items yet",
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = "Tap Import to encrypt photos, videos, music, documents, or entire folders with AES-256-GCM.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            val (cryptedViewMode, _) = com.example.ui.components.rememberBrowseViewMode(
                com.example.ui.components.BrowseViewModePage.CRYPTED
            )
            val openCryptedItem: (CryptedItem) -> Unit = { item ->
                lastInteractionMs = System.currentTimeMillis()
                if (item.isFolder) {
                    currentFolderId = item.id
                    selectedIds = emptySet()
                } else {
                    requireStrongFingerprint(
                        title = "Open Encrypted Item",
                        subtitle = "Verify your fingerprint to view \"${item.name}\""
                    ) {
                        scope.launch {
                            val res = repository.materializeTempFileForViewing(item)
                            res.onSuccess { tempFile ->
                                activeViewerItem = item to tempFile
                            }.onFailure { err ->
                                onShowMessage("Could not open item: ${err.message ?: "Decryption error"}")
                            }
                        }
                    }
                }
            }
            if (cryptedViewMode == com.example.ui.components.BrowseViewMode.ICON) {
                androidx.compose.foundation.layout.BoxWithConstraints(
                    modifier = Modifier.weight(1f).fillMaxWidth()
                ) {
                    val cols = com.example.ui.components.responsiveIconGridColumns(maxWidth.value)
                    androidx.compose.foundation.lazy.grid.LazyVerticalGrid(
                        columns = androidx.compose.foundation.lazy.grid.GridCells.Fixed(cols),
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("crypted_items_grid"),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(bottom = 24.dp)
                    ) {
                        items(
                            count = visibleItems.size,
                            key = { visibleItems[it].id }
                        ) { idx ->
                            val item = visibleItems[idx]
                            val isSelected = item.id in selectedIds
                            val itemIcon: ImageVector = when {
                                item.isFolder -> Icons.Default.Folder
                                item.category == CryptedCategory.IMAGES -> Icons.Default.Image
                                item.category == CryptedCategory.VIDEOS -> Icons.Default.VideoFile
                                item.category == CryptedCategory.MUSIC -> Icons.Default.MusicNote
                                item.category == CryptedCategory.DOCUMENTS -> Icons.Default.Description
                                else -> Icons.AutoMirrored.Filled.InsertDriveFile
                            }
                            com.example.ui.components.BrowseIconGridTile(
                                title = item.name,
                                subtitle = if (item.isFolder) {
                                    "${repository.getFolderChildCount(item.id)} item(s)"
                                } else item.displaySize,
                                icon = itemIcon,
                                iconTint = accent,
                                isFolder = item.isFolder,
                                isVideo = item.category == CryptedCategory.VIDEOS,
                                thumbnailModel = null, // Never cache/leak decrypted thumbnails externally
                                isSelected = isSelected,
                                showSelectionIndicator = selectedIds.isNotEmpty(),
                                accentColor = accent,
                                testTag = "crypted_grid_item_${item.id}",
                                onClick = {
                                    if (selectedIds.isNotEmpty()) {
                                        selectedIds = if (isSelected) selectedIds - item.id else selectedIds + item.id
                                    } else {
                                        openCryptedItem(item)
                                    }
                                },
                                onLongClick = {
                                    selectedIds = if (isSelected) selectedIds - item.id else selectedIds + item.id
                                }
                            )
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .testTag("crypted_items_list"),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 24.dp)
                ) {
                    items(visibleItems, key = { it.id }) { item ->
                        val isSelected = item.id in selectedIds
                        CryptedItemCard(
                            item = item,
                            isSelected = isSelected,
                            accent = accent,
                            childCount = if (item.isFolder) repository.getFolderChildCount(item.id) else 0,
                            folderSizeBytes = if (item.isFolder) repository.getFolderTotalSize(item.id) else item.originalSizeBytes,
                            onToggleSelect = {
                                selectedIds = if (isSelected) selectedIds - item.id else selectedIds + item.id
                            },
                            onOpen = { openCryptedItem(item) },
                            onStatusClick = {
                                if (!item.originalRemoved || item.status == CryptedStatus.ENCRYPTED_ORIGINAL_EXISTS) {
                                    warningItemDialog = item
                                }
                            }
                        )
                    }
                }
            }
        }
    }

    // Dialogs
    pendingImportList?.let { pending ->
        CryptedImportConfirmDialog(
            pendingItems = pending,
            onConfirm = {
                pendingImportList = null
                scope.launch {
                    val res = repository.importPendingItems(
                        pendingList = pending,
                        targetParentFolderId = currentFolderId,
                        onFilesChanged = onFilesChanged
                    )
                    val summary = buildString {
                        append("Encrypted ${res.succeeded} item(s)")
                        if (res.originalsStillExist > 0) append(" • Originals kept untouched")
                        if (res.duplicatesSkipped > 0) append(" • ${res.duplicatesSkipped} duplicate(s) skipped")
                        if (res.failed > 0) append(" • ${res.failed} failed")
                    }
                    onShowMessage(summary)
                }
            },
            onDismiss = { pendingImportList = null }
        )
    }

    restoreTargets?.let { targets ->
        CryptedRestoreDialog(
            items = targets,
            selectedDestinationLabel = restoreDestUri?.lastPathSegment,
            onPickDestinationFolder = { restoreDestPickerLauncher.launch(null) },
            onConfirmRestore = { deleteEncrypted ->
                val destUri = restoreDestUri ?: return@CryptedRestoreDialog
                restoreTargets = null
                scope.launch {
                    val res = repository.restoreItems(
                        request = CryptedRestoreRequest(
                            items = targets,
                            destinationTreeUri = destUri.toString(),
                            deleteEncryptedAfterVerifiedRestore = deleteEncrypted
                        ),
                        onFilesChanged = onFilesChanged
                    )
                    selectedIds = emptySet()
                    val summary = if (res.failed == 0) {
                        "Restored & verified ${res.succeeded} item(s)."
                    } else {
                        "Restored ${res.succeeded}, failed ${res.failed}. Encrypted copies kept safe."
                    }
                    onShowMessage(summary)
                }
            },
            onDismiss = { restoreTargets = null }
        )
    }

    deleteTargets?.let { targets ->
        CryptedDeleteConfirmDialog(
            items = targets,
            onConfirm = {
                deleteTargets = null
                requireStrongFingerprint(
                    title = "Confirm Delete",
                    subtitle = "Verify your fingerprint to delete ${targets.size} encrypted item(s)"
                ) {
                    scope.launch {
                        val count = repository.deleteEncryptedItems(targets.map { it.id }.toSet())
                        selectedIds = emptySet()
                        onShowMessage("Deleted $count encrypted item(s).")
                    }
                }
            },
            onDismiss = { deleteTargets = null }
        )
    }

    if (showSettingsDialog) {
        CryptedSecureSettingsDialog(
            settings = settings,
            stats = stats,
            onChangeTimeout = { repository.updateSettings(autoLockTimeout = it) },
            onExportBackup = {
                showSettingsDialog = false
                requireStrongFingerprint(
                    title = "Export Encrypted Backup",
                    subtitle = "Verify your fingerprint to export your vault"
                ) {
                    showBackupExportPassword = true
                }
            },
            onImportBackup = {
                showSettingsDialog = false
                requireStrongFingerprint(
                    title = "Restore Encrypted Backup",
                    subtitle = "Verify your fingerprint to import a backup"
                ) {
                    showBackupImportPassword = true
                }
            },
            onDismiss = { showSettingsDialog = false }
        )
    }

    if (showBackupExportPassword) {
        CryptedBackupPasswordDialog(
            isExport = true,
            onConfirm = { pw ->
                showBackupExportPassword = false
                pendingBackupExport = pw
                backupExportLauncher.launch("linkup_crypted_backup.crptbak")
            },
            onDismiss = { showBackupExportPassword = false }
        )
    }

    if (showBackupImportPassword) {
        CryptedBackupPasswordDialog(
            isExport = false,
            onConfirm = { pw ->
                showBackupImportPassword = false
                pendingBackupImport = pw
                backupImportLauncher.launch(arrayOf("*/*"))
            },
            onDismiss = { showBackupImportPassword = false }
        )
    }

    warningItemDialog?.let { item ->
        CryptedOriginalExistsDialog(item = item, onDismiss = { warningItemDialog = null })
    }
}

@Composable
private fun CryptedItemCard(
    item: CryptedItem,
    isSelected: Boolean,
    accent: Color,
    childCount: Int,
    folderSizeBytes: Long,
    onToggleSelect: () -> Unit,
    onOpen: () -> Unit,
    onStatusClick: () -> Unit
) {
    val icon: ImageVector = when {
        item.isFolder -> Icons.Default.Folder
        item.category == CryptedCategory.IMAGES -> Icons.Default.Image
        item.category == CryptedCategory.VIDEOS -> Icons.Default.VideoFile
        item.category == CryptedCategory.MUSIC -> Icons.Default.MusicNote
        item.category == CryptedCategory.DOCUMENTS -> Icons.Default.Description
        else -> Icons.AutoMirrored.Filled.InsertDriveFile
    }
    val dateLabel = remember(item.encryptedAtMs) {
        if (item.encryptedAtMs > 0L) {
            DateFormat.getDateInstance(DateFormat.SHORT).format(Date(item.encryptedAtMs))
        } else ""
    }
    val hasOriginalWarning = !item.isFolder && (!item.originalRemoved || item.status == CryptedStatus.ENCRYPTED_ORIGINAL_EXISTS)

    val isDark = LocalIsDarkTheme.current
    val isGolden = LocalIsGoldenTheme.current
    val visualPrefs = LocalAppPreferences.current
    val warningColor = if (isDark) DarkWarning else LightWarning
    val successColor = if (isDark) DarkSuccess else LightSuccess

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .glassmorphicSurface(
                isDark = isDark,
                shape = RoundedCornerShape(14.dp),
                isSelected = isSelected,
                accentColor = accent,
                frostedEnabled = visualPrefs.frostedGlassEnabled,
                isGolden = isGolden
            )
            .clickable { onOpen() }
            .testTag("crypted_item_card_${item.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(
                checked = isSelected,
                onCheckedChange = { onToggleSelect() },
                modifier = Modifier.testTag("crypted_item_checkbox_${item.id}")
            )
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(accent.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = item.displayType, tint = accent, modifier = Modifier.size(22.dp))
            }
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = item.name,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = buildString {
                        if (item.isFolder) {
                            append("Folder • $childCount item(s) • ${formatByteSize(folderSizeBytes)}")
                        } else {
                            append("${item.displayType} • ${item.displaySize}")
                            if (dateLabel.isNotBlank()) append(" • $dateLabel")
                        }
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = if (hasOriginalWarning) {
                        Modifier
                            .heightIn(min = 48.dp)
                            .clickable { onStatusClick() }
                    } else Modifier
                ) {
                    Icon(
                        imageVector = if (hasOriginalWarning) Icons.Default.WarningAmber else Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = if (hasOriginalWarning) warningColor else successColor,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = if (hasOriginalWarning) "Encrypted • Original still exists (tap for info)" else item.status.displayLabel,
                        fontSize = 11.sp,
                        color = if (hasOriginalWarning) warningColor else successColor,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
fun CryptedVipLockedScreen(
    storedEncryptedBytes: Long,
    hasVaultConfigured: Boolean,
    onUpgradeClick: () -> Unit,
    onBack: () -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    val isGolden = LocalIsGoldenTheme.current
    val visualPrefs = LocalAppPreferences.current
    val gold = if (isGolden) GoldenPrimary else VipGold
    ToolPageLayout(
        title = "CRYPTED",
        subtitle = "VIP Exclusive • AES-256-GCM Storage",
        icon = Icons.Default.WorkspacePremium,
        iconBg = gold,
        onBack = onBack,
        pageTagKey = "crypted_vip_locked"
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .testTag("crypted_vip_locked_screen"),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(8.dp)
                    .glassmorphicSurface(
                        isDark = isDark,
                        shape = RoundedCornerShape(18.dp),
                        accentColor = gold,
                        frostedEnabled = visualPrefs.frostedGlassEnabled,
                        isGolden = isGolden
                    )
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(68.dp)
                            .clip(CircleShape)
                            .background(gold.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.WorkspacePremium, contentDescription = null, tint = gold, modifier = Modifier.size(34.dp))
                    }
                    Text(
                        text = if (hasVaultConfigured) "VIP Membership Required to Access" else "CRYPTED is a VIP-Exclusive Tool",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = if (hasVaultConfigured || storedEncryptedBytes > 0L) {
                            "Your encrypted files (${formatByteSize(storedEncryptedBytes)}) remain safely stored and protected on this device. Nothing is ever deleted when VIP expires. Renew VIP Member to unlock, encrypt, or decrypt your items."
                        } else {
                            "Encrypt photos, videos, music, documents, and entire folders offline using strong AES-256-GCM encryption protected by fingerprint, PIN, or password."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    Button(
                        onClick = onUpgradeClick,
                        colors = ButtonDefaults.buttonColors(containerColor = gold, contentColor = GoldenOnPrimary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("crypted_renew_vip_button")
                    ) {
                        Text(
                            text = if (hasVaultConfigured) "Renew VIP Membership" else "Become a VIP Member",
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

private tailrec fun findHostActivity(context: Context): Activity? = when (context) {
    is Activity -> context
    is ContextWrapper -> findHostActivity(context.baseContext)
    else -> null
}
