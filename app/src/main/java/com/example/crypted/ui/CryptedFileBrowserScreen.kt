package com.example.crypted.ui

import android.content.Context
import android.os.Build
import android.os.Environment
import android.os.storage.StorageManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOff
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SdStorage
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.crypted.model.CryptedCategory
import com.example.crypted.model.formatByteSize
import com.example.ui.components.glassmorphicSurface
import com.example.ui.screens.toolpages.ToolPageLayout
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.LocalIsGoldenTheme
import com.example.util.LocalAppPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

enum class CryptedStorageRootType {
    INTERNAL,
    SD_CARD,
    USB
}

data class CryptedStorageRoot(
    val id: String,
    val label: String,
    val directory: File,
    val type: CryptedStorageRootType,
    val isReadable: Boolean
)

data class CryptedBrowserEntry(
    val file: File,
    val name: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val category: CryptedCategory,
    val isReadable: Boolean,
    val directChildCount: Int = 0
)

data class CryptedSelectionSummary(
    val fileCount: Int,
    val folderCount: Int,
    val totalBytes: Long,
    val effectiveTargets: List<File>
)

sealed class CryptedDirLoadState {
    data object Loading : CryptedDirLoadState()
    data class Loaded(val entries: List<CryptedBrowserEntry>) : CryptedDirLoadState()
    data class Inaccessible(val reason: String) : CryptedDirLoadState()
}

/**
 * Pure filesystem helper backing LinkUp Crypted's internal file and folder browser.
 * Only lists real, accessible shared storage volumes — never creates fake/simulated entries.
 */
object CryptedFileBrowserHelper {

    private val RESTRICTED_SYSTEM_PREFIXES = listOf(
        "/data",
        "/system",
        "/proc",
        "/sys",
        "/dev",
        "/oem",
        "/vendor",
        "/apex",
        "/acct",
        "/config",
        "/product",
        "/system_ext",
        "/odm",
        "/metadata",
        "/cache"
    )

    private val RESTRICTED_DIR_NAMES = setOf(
        ".crypted_vault",
        ".crypted_tmp"
    )

    private fun safeCanonicalPath(file: File): String = try {
        file.canonicalPath
    } catch (_: Exception) {
        file.absolutePath
    }

    fun getAppPrivateRoots(context: Context): Set<String> {
        val roots = mutableSetOf<String>()
        runCatching { roots.add(safeCanonicalPath(context.filesDir)) }
        runCatching { roots.add(safeCanonicalPath(context.cacheDir)) }
        runCatching { context.noBackupFilesDir?.let { roots.add(safeCanonicalPath(it)) } }
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                context.dataDir?.let { roots.add(safeCanonicalPath(it)) }
            }
        }
        return roots
    }

    /**
     * Returns true for Android protected directories, system partitions, and LinkUp's own
     * private vault/temp storage so they are never exposed or imported into Crypted.
     */
    fun isProtectedOrRestricted(file: File, appPrivateRoots: Set<String>): Boolean {
        val name = file.name
        if (name in RESTRICTED_DIR_NAMES) return true

        val canonical = safeCanonicalPath(file)
        val normalized = canonical.replace('\\', '/')
        val lower = normalized.lowercase(Locale.US)

        if (appPrivateRoots.any { priv ->
                val p = priv.replace('\\', '/')
                normalized == p || normalized.startsWith("$p/")
            }
        ) {
            return true
        }

        // Exclude Android/data, Android/obb, Android/sandbox across all storage volumes
        if (lower.endsWith("/android/data") || lower.contains("/android/data/") ||
            lower.endsWith("/android/obb") || lower.contains("/android/obb/") ||
            lower.endsWith("/android/sandbox") || lower.contains("/android/sandbox/")
        ) {
            return true
        }

        // Exclude direct OS system roots
        for (prefix in RESTRICTED_SYSTEM_PREFIXES) {
            if (lower == prefix || lower.startsWith("$prefix/")) {
                return true
            }
        }
        return false
    }

    /**
     * Discovers real shared storage volumes on the device (Internal Storage, SD Card, USB/OTG).
     * Never falls back to app-private dummy folders.
     */
    fun discoverAccessibleStorageRoots(context: Context): List<CryptedStorageRoot> {
        val roots = mutableListOf<CryptedStorageRoot>()
        val seenPaths = mutableSetOf<String>()

        fun addRoot(dir: File, label: String, type: CryptedStorageRootType) {
            if (!dir.exists() || !dir.isDirectory) return
            val canonical = safeCanonicalPath(dir)
            if (!seenPaths.add(canonical)) return
            val readable = dir.canRead() && (try { dir.listFiles() != null } catch (_: Exception) { false })
            roots.add(
                CryptedStorageRoot(
                    id = canonical,
                    label = label,
                    directory = dir,
                    type = type,
                    isReadable = readable
                )
            )
        }

        // 1. Primary shared internal storage
        val primary = try {
            Environment.getExternalStorageDirectory()
        } catch (_: Exception) {
            null
        }
        if (primary != null) {
            addRoot(primary, "Internal Storage", CryptedStorageRootType.INTERNAL)
        }

        // 2. Removable / secondary volumes from StorageManager
        try {
            val sm = context.getSystemService(Context.STORAGE_SERVICE) as? StorageManager
            sm?.storageVolumes?.forEach { volume ->
                val state = volume.state
                if (state != Environment.MEDIA_MOUNTED && state != Environment.MEDIA_MOUNTED_READ_ONLY) {
                    return@forEach
                }
                val dir = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    volume.directory
                } else {
                    runCatching {
                        volume.javaClass.getMethod("getPathFile").invoke(volume) as? File
                    }.getOrNull() ?: runCatching {
                        val path = volume.javaClass.getMethod("getPath").invoke(volume) as? String
                        if (!path.isNullOrBlank()) File(path) else null
                    }.getOrNull()
                } ?: return@forEach

                val desc = runCatching { volume.getDescription(context) }.getOrNull().orEmpty()
                val type = when {
                    volume.isPrimary -> CryptedStorageRootType.INTERNAL
                    desc.contains("usb", ignoreCase = true) ||
                        desc.contains("otg", ignoreCase = true) ||
                        dir.path.contains("usb", ignoreCase = true) -> CryptedStorageRootType.USB
                    else -> CryptedStorageRootType.SD_CARD
                }
                val label = desc.ifBlank {
                    when (type) {
                        CryptedStorageRootType.INTERNAL -> "Internal Storage"
                        CryptedStorageRootType.SD_CARD -> "SD Card"
                        CryptedStorageRootType.USB -> "USB Storage"
                    }
                }
                addRoot(dir, label, type)
            }
        } catch (_: Exception) {
            // Best effort
        }

        // 3. Fallback volume root inference via getExternalFilesDirs(null) for secondary SD cards
        try {
            val extDirs = context.getExternalFilesDirs(null)
            for (i in 1 until extDirs.size) {
                val appDir = extDirs[i] ?: continue
                var cur: File? = appDir
                while (cur != null) {
                    if (cur.name.equals("Android", ignoreCase = true)) {
                        val parent = cur.parentFile
                        if (parent != null && parent.exists()) {
                            addRoot(parent, "SD Card", CryptedStorageRootType.SD_CARD)
                        }
                        break
                    }
                    cur = cur.parentFile
                }
            }
        } catch (_: Exception) {
            // Best effort
        }

        return roots
    }

    /**
     * Reads directory contents safely while excluding system/private folders and reporting
     * unreadable scoped-storage directories accurately.
     */
    fun listDirectory(
        dir: File,
        appPrivateRoots: Set<String>
    ): CryptedDirLoadState {
        if (!dir.exists() || !dir.isDirectory) {
            return CryptedDirLoadState.Inaccessible("This folder is no longer available.")
        }
        if (isProtectedOrRestricted(dir, appPrivateRoots)) {
            return CryptedDirLoadState.Inaccessible("This folder is protected by Android and cannot be imported.")
        }
        if (!dir.canRead()) {
            return CryptedDirLoadState.Inaccessible("Android storage permissions prevent reading this folder.")
        }
        val children = try {
            dir.listFiles()
        } catch (_: SecurityException) {
            return CryptedDirLoadState.Inaccessible("Access to this folder is restricted by Android.")
        } catch (_: Exception) {
            return CryptedDirLoadState.Inaccessible("Could not read this folder.")
        } ?: return CryptedDirLoadState.Inaccessible("Android storage permissions prevent reading this folder.")

        val entries = children
            .filter { child -> !isProtectedOrRestricted(child, appPrivateRoots) }
            .map { child ->
                val isDir = child.isDirectory
                val readable = child.canRead() && (!isDir || runCatching { child.listFiles() != null }.getOrDefault(false))
                val directCount = if (isDir && readable) {
                    runCatching {
                        child.listFiles()?.count { !isProtectedOrRestricted(it, appPrivateRoots) } ?: 0
                    }.getOrDefault(0)
                } else 0
                val category = CryptedCategory.fromFileNameAndMime(child.name, "", isFolder = isDir)
                CryptedBrowserEntry(
                    file = child,
                    name = child.name,
                    isDirectory = isDir,
                    sizeBytes = if (isDir) 0L else child.length().coerceAtLeast(0L),
                    category = category,
                    isReadable = readable,
                    directChildCount = directCount
                )
            }
            .sortedWith(
                compareByDescending<CryptedBrowserEntry> { it.isDirectory }
                    .thenBy { it.name.lowercase(Locale.US) }
            )

        return CryptedDirLoadState.Loaded(entries)
    }

    /**
     * Checks whether [candidate] is strictly nested inside any folder in [selectedFolderPaths].
     */
    fun isInsideSelectedFolder(candidate: File, selectedFolderPaths: Set<String>): Boolean {
        val path = safeCanonicalPath(candidate)
        return selectedFolderPaths.any { folderPath ->
            path != folderPath && path.startsWith("$folderPath${File.separator}")
        }
    }

    /**
     * Computes live selection counts without double-counting items nested inside an already-selected folder.
     */
    fun summarizeSelection(
        selectedPaths: Set<String>,
        appPrivateRoots: Set<String>
    ): CryptedSelectionSummary {
        if (selectedPaths.isEmpty()) {
            return CryptedSelectionSummary(0, 0, 0L, emptyList())
        }
        val existingFiles = selectedPaths.map { File(it) }.filter { it.exists() && !isProtectedOrRestricted(it, appPrivateRoots) }
        val folderPaths = existingFiles.filter { it.isDirectory }.map { safeCanonicalPath(it) }.toSet()

        // Deduplicate nested selections: keep top-most selected folders and standalone files outside them
        val effective = existingFiles.filter { file ->
            !isInsideSelectedFolder(file, folderPaths)
        }
        var totalFiles = 0
        var totalFolders = 0
        var totalBytes = 0L

        for (target in effective) {
            if (target.isDirectory) {
                totalFolders++
                val (nestedFiles, nestedBytes) = countAccessibleFilesRecursive(target, appPrivateRoots)
                totalFiles += nestedFiles
                totalBytes += nestedBytes
            } else if (target.isFile && target.canRead()) {
                totalFiles++
                totalBytes += target.length().coerceAtLeast(0L)
            }
        }
        return CryptedSelectionSummary(
            fileCount = totalFiles,
            folderCount = totalFolders,
            totalBytes = totalBytes,
            effectiveTargets = effective
        )
    }

    private fun countAccessibleFilesRecursive(
        dir: File,
        appPrivateRoots: Set<String>
    ): Pair<Int, Long> {
        var count = 0
        var size = 0L
        val children = runCatching { dir.listFiles() }.getOrNull() ?: return 0 to 0L
        for (child in children) {
            if (isProtectedOrRestricted(child, appPrivateRoots)) continue
            if (child.isDirectory) {
                val (c, s) = countAccessibleFilesRecursive(child, appPrivateRoots)
                count += c
                size += s
            } else if (child.isFile && child.canRead()) {
                count++
                size += child.length().coerceAtLeast(0L)
            }
        }
        return count to size
    }
}

/**
 * Dedicated internal LinkUp file and folder browser for selecting items to encrypt in Crypted.
 * Supports browsing accessible internal/SD/USB storage, navigating nested folders, selecting
 * individual files, multiple files, entire folders, and multiple folders.
 */
@Composable
fun CryptedFileBrowserScreen(
    onConfirmSelection: (List<File>) -> Unit,
    onCancel: () -> Unit,
    testRootsOverride: List<CryptedStorageRoot>? = null
) {
    val context = LocalContext.current
    val isDark = LocalIsDarkTheme.current
    val isGolden = LocalIsGoldenTheme.current
    val visualPrefs = LocalAppPreferences.current
    val accent = MaterialTheme.colorScheme.primary
    val onAccent = MaterialTheme.colorScheme.onPrimary

    val appPrivateRoots = remember(context, testRootsOverride) {
        if (testRootsOverride != null) emptySet()
        else CryptedFileBrowserHelper.getAppPrivateRoots(context)
    }

    var storageRoots by remember(testRootsOverride) {
        mutableStateOf(
            testRootsOverride ?: CryptedFileBrowserHelper.discoverAccessibleStorageRoots(context)
        )
    }

    var selectedRoot by remember(storageRoots) {
        mutableStateOf(storageRoots.firstOrNull { it.isReadable } ?: storageRoots.firstOrNull())
    }
    var currentDir by remember(selectedRoot) {
        mutableStateOf(selectedRoot?.directory)
    }
    var refreshTick by remember { mutableIntStateOf(0) }
    var searchQuery by remember { mutableStateOf("") }
    var dirState by remember { mutableStateOf<CryptedDirLoadState>(CryptedDirLoadState.Loading) }

    // Selection map keyed by canonical/absolute path -> isDirectory
    val selectedMap = remember { mutableStateMapOf<String, Boolean>() }
    var selectionSummary by remember { mutableStateOf(CryptedSelectionSummary(0, 0, 0L, emptyList())) }

    LaunchedEffect(selectedMap.keys.toList(), appPrivateRoots) {
        selectionSummary = withContext(Dispatchers.IO) {
            CryptedFileBrowserHelper.summarizeSelection(selectedMap.keys.toSet(), appPrivateRoots)
        }
    }

    LaunchedEffect(currentDir, refreshTick, appPrivateRoots) {
        val target = currentDir
        if (target == null) {
            dirState = CryptedDirLoadState.Inaccessible("No accessible storage volumes were found.")
            return@LaunchedEffect
        }
        dirState = CryptedDirLoadState.Loading
        dirState = withContext(Dispatchers.IO) {
            CryptedFileBrowserHelper.listDirectory(target, appPrivateRoots)
        }
    }

    // Back navigates up a folder until at the selected storage root, then cancels out
    BackHandler {
        val root = selectedRoot?.directory
        val cur = currentDir
        if (root != null && cur != null && cur.absolutePath != root.absolutePath && cur.parentFile != null) {
            val parent = cur.parentFile!!
            if (parent.absolutePath.startsWith(root.absolutePath)) {
                currentDir = parent
                searchQuery = ""
            } else {
                onCancel()
            }
        } else {
            onCancel()
        }
    }

    val breadcrumbParts = remember(selectedRoot, currentDir) {
        val root = selectedRoot?.directory ?: return@remember emptyList<Pair<String, File>>()
        val cur = currentDir ?: return@remember emptyList<Pair<String, File>>()
        val parts = mutableListOf<Pair<String, File>>()
        var node: File? = cur
        while (node != null) {
            if (node.absolutePath == root.absolutePath) {
                parts.add(0, (selectedRoot?.label ?: "Storage") to root)
                break
            }
            parts.add(0, node.name to node)
            if (!node.absolutePath.startsWith(root.absolutePath)) break
            node = node.parentFile
        }
        parts
    }

    val selectedFolderPaths = remember(selectedMap.toMap()) {
        selectedMap.filterValues { it }.keys
    }

    ToolPageLayout(
        title = "Select Items to Encrypt",
        subtitle = "Browse accessible phone storage",
        icon = Icons.Default.Lock,
        iconBg = accent,
        onBack = onCancel,
        pageTagKey = "crypted_file_browser",
        actions = {
            IconButton(
                onClick = {
                    if (testRootsOverride == null) {
                        storageRoots = CryptedFileBrowserHelper.discoverAccessibleStorageRoots(context)
                    }
                    refreshTick++
                },
                modifier = Modifier.testTag("crypted_browser_refresh_button")
            ) {
                Icon(Icons.Default.Refresh, contentDescription = "Refresh storage")
            }
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .testTag("crypted_file_browser_screen")
        ) {
            // Storage volume chips
            if (storageRoots.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    storageRoots.forEach { root ->
                        val icon = when (root.type) {
                            CryptedStorageRootType.INTERNAL -> Icons.Default.Smartphone
                            CryptedStorageRootType.SD_CARD -> Icons.Default.SdStorage
                            CryptedStorageRootType.USB -> Icons.Default.Usb
                        }
                        FilterChip(
                            selected = selectedRoot?.id == root.id,
                            onClick = {
                                selectedRoot = root
                                currentDir = root.directory
                                searchQuery = ""
                            },
                            leadingIcon = {
                                Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp))
                            },
                            label = {
                                Text(
                                    text = if (root.isReadable) root.label else "${root.label} (Restricted)",
                                    fontSize = 12.sp
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = accent.copy(alpha = 0.20f),
                                selectedLabelColor = MaterialTheme.colorScheme.onSurface
                            ),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("crypted_browser_root_${root.type.name.lowercase(Locale.US)}")
                        )
                    }
                }
            }

            // Breadcrumbs
            if (breadcrumbParts.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    breadcrumbParts.forEachIndexed { idx, (label, dir) ->
                        if (idx > 0) {
                            Icon(
                                imageVector = Icons.Default.ChevronRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        TextButton(
                            onClick = {
                                currentDir = dir
                                searchQuery = ""
                            },
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text(
                                text = label,
                                fontWeight = if (idx == breadcrumbParts.lastIndex) FontWeight.Bold else FontWeight.Normal,
                                color = if (idx == breadcrumbParts.lastIndex) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // Filter current folder
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Filter this folder…") },
                singleLine = true,
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Default.Close, contentDescription = "Clear filter")
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
                    .testTag("crypted_browser_search_input")
            )

            // Main directory listing
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                when (val state = dirState) {
                    CryptedDirLoadState.Loading -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = accent)
                        }
                    }
                    is CryptedDirLoadState.Inaccessible -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(24.dp)
                                .testTag("crypted_browser_inaccessible"),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.FolderOff,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(48.dp)
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = "Folder Unavailable",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = state.reason,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                    is CryptedDirLoadState.Loaded -> {
                        val filtered = remember(state.entries, searchQuery) {
                            val q = searchQuery.trim()
                            if (q.isEmpty()) state.entries
                            else state.entries.filter { it.name.contains(q, ignoreCase = true) }
                        }
                        if (filtered.isEmpty()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(24.dp)
                                    .testTag("crypted_browser_empty"),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Folder,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                    modifier = Modifier.size(46.dp)
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = if (searchQuery.isNotBlank()) "No matching files or folders" else "This folder is empty",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .testTag("crypted_browser_list"),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                contentPadding = PaddingValues(bottom = 12.dp)
                            ) {
                                items(filtered, key = { it.file.absolutePath }) { entry ->
                                    val path = entry.file.absolutePath
                                    val directlySelected = selectedMap.containsKey(path)
                                    val coveredByParent = CryptedFileBrowserHelper.isInsideSelectedFolder(
                                        entry.file,
                                        selectedFolderPaths
                                    )
                                    val isChecked = directlySelected || coveredByParent

                                    val entryIcon: ImageVector = when {
                                        entry.isDirectory && !entry.isReadable -> Icons.Default.FolderOff
                                        entry.isDirectory -> Icons.Default.Folder
                                        entry.category == CryptedCategory.IMAGES -> Icons.Default.Image
                                        entry.category == CryptedCategory.VIDEOS -> Icons.Default.VideoFile
                                        entry.category == CryptedCategory.MUSIC -> Icons.Default.MusicNote
                                        entry.category == CryptedCategory.DOCUMENTS -> Icons.Default.Description
                                        else -> Icons.AutoMirrored.Filled.InsertDriveFile
                                    }

                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .glassmorphicSurface(
                                                isDark = isDark,
                                                shape = RoundedCornerShape(12.dp),
                                                isSelected = isChecked,
                                                accentColor = accent,
                                                frostedEnabled = visualPrefs.frostedGlassEnabled,
                                                isGolden = isGolden
                                            )
                                            .clickable(enabled = entry.isReadable) {
                                                if (entry.isDirectory) {
                                                    currentDir = entry.file
                                                    searchQuery = ""
                                                } else if (!coveredByParent) {
                                                    if (directlySelected) selectedMap.remove(path)
                                                    else selectedMap[path] = false
                                                }
                                            }
                                            .testTag("crypted_browser_item_${entry.name}")
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 6.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Checkbox(
                                                checked = isChecked,
                                                enabled = entry.isReadable && !coveredByParent,
                                                onCheckedChange = { checked ->
                                                    if (!entry.isReadable || coveredByParent) return@Checkbox
                                                    if (checked) {
                                                        if (entry.isDirectory) {
                                                            // Remove any nested children already selected inside this folder
                                                            val prefix = "${path}${File.separator}"
                                                            selectedMap.keys.toList()
                                                                .filter { it.startsWith(prefix) }
                                                                .forEach { selectedMap.remove(it) }
                                                        }
                                                        selectedMap[path] = entry.isDirectory
                                                    } else {
                                                        selectedMap.remove(path)
                                                    }
                                                },
                                                modifier = Modifier.testTag("crypted_browser_check_${entry.name}")
                                            )
                                            Box(
                                                modifier = Modifier
                                                    .size(40.dp)
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(accent.copy(alpha = if (entry.isReadable) 0.14f else 0.06f)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    imageVector = entryIcon,
                                                    contentDescription = entry.name,
                                                    tint = if (entry.isReadable) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(22.dp)
                                                )
                                            }
                                            Spacer(modifier = Modifier.width(10.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = entry.name,
                                                    fontWeight = FontWeight.SemiBold,
                                                    fontSize = 14.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    color = if (entry.isReadable) {
                                                        MaterialTheme.colorScheme.onSurface
                                                    } else {
                                                        MaterialTheme.colorScheme.onSurfaceVariant
                                                    }
                                                )
                                                Text(
                                                    text = when {
                                                        !entry.isReadable -> "Restricted by Android"
                                                        coveredByParent -> "Included with selected parent folder"
                                                        entry.isDirectory -> "${entry.directChildCount} item(s) • Folder"
                                                        else -> "${entry.category.label} • ${formatByteSize(entry.sizeBytes)}"
                                                    },
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            if (entry.isDirectory && entry.isReadable) {
                                                IconButton(
                                                    onClick = {
                                                        currentDir = entry.file
                                                        searchQuery = ""
                                                    },
                                                    modifier = Modifier.testTag("crypted_browser_open_${entry.name}")
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.ChevronRight,
                                                        contentDescription = "Open ${entry.name}",
                                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Bottom selection summary & confirmation bar
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (isDark) 0.85f else 0.92f),
                tonalElevation = 4.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp, bottom = 6.dp)
                    .testTag("crypted_browser_bottom_bar")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            val summaryText = when {
                                selectedMap.isEmpty() -> "No items selected"
                                else -> buildString {
                                    append("${selectionSummary.fileCount} file(s)")
                                    if (selectionSummary.folderCount > 0) {
                                        append(" • ${selectionSummary.folderCount} folder(s)")
                                    }
                                }
                            }
                            Text(
                                text = summaryText,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.testTag("crypted_browser_selection_count")
                            )
                            Text(
                                text = if (selectedMap.isEmpty()) {
                                    "Select files or entire folders to copy & encrypt"
                                } else {
                                    "Total: ${formatByteSize(selectionSummary.totalBytes)} • Originals stay untouched"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (selectedMap.isNotEmpty()) {
                            TextButton(
                                onClick = { selectedMap.clear() },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text("Clear")
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = onCancel,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("crypted_browser_cancel_button")
                        ) {
                            Text("Cancel")
                        }
                        Button(
                            onClick = {
                                if (selectionSummary.effectiveTargets.isNotEmpty()) {
                                    onConfirmSelection(selectionSummary.effectiveTargets)
                                }
                            },
                            enabled = selectionSummary.effectiveTargets.isNotEmpty(),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = accent,
                                contentColor = onAccent
                            ),
                            modifier = Modifier
                                .weight(1.4f)
                                .heightIn(min = 48.dp)
                                .testTag("crypted_browser_confirm_button")
                        ) {
                            Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Encrypt Selected", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}
