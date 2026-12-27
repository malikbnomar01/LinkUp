package com.example.ui.screens.premium.blocknote

import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.FormatAlignLeft
import androidx.compose.material.icons.automirrored.filled.FormatAlignRight
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FormatAlignCenter
import androidx.compose.material.icons.filled.FormatBold
import androidx.compose.material.icons.filled.FormatColorFill
import androidx.compose.material.icons.filled.FormatColorText
import androidx.compose.material.icons.filled.FormatItalic
import androidx.compose.material.icons.filled.FormatListNumbered
import androidx.compose.material.icons.filled.FormatSize
import androidx.compose.material.icons.filled.FormatStrikethrough
import androidx.compose.material.icons.filled.FormatUnderlined
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Title
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.example.R
import com.example.data.local.BlockNoteBackupManager
import com.example.data.local.BlockNoteStorageManager
import com.example.data.local.NoteRepository
import com.example.data.model.Note
import com.example.data.model.Notebook
import com.example.share.util.ShareSoundManager
import com.example.ui.components.GlassmorphicBadge
import com.example.ui.components.LocalUnifiedShareHandler
import com.example.util.BiometricAuthHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BlockNoteEditorScreen(
    initialNote: Note,
    notebooks: List<Notebook>,
    noteRepository: NoteRepository,
    onBack: () -> Unit,
    onLaunchDrawingForNote: (noteId: Long, existingJsonPath: String?) -> Unit,
    onLaunchMindMapForNote: (noteId: Long, existingMapPath: String?) -> Unit,
    onShowMessage: (String) -> Unit,
    onFullScreenChanged: (Boolean) -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val unifiedShareHandler = LocalUnifiedShareHandler.current
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f

    val loadedDoc = remember(initialNote.id) {
        BlockNoteStorageManager.loadRichNoteDocument(context, initialNote)
    }

    var noteId by remember(initialNote.id) { mutableLongStateOf(initialNote.id) }
    var title by remember(initialNote.id) { mutableStateOf(initialNote.title) }
    var richDoc by remember(initialNote.id) { mutableStateOf(loadedDoc) }
    var bodyValue by remember(initialNote.id) {
        mutableStateOf(TextFieldValue(loadedDoc.bodyText, TextRange(loadedDoc.bodyText.length)))
    }
    var selectedNotebook by remember(initialNote.id) { mutableStateOf(initialNote.notebookName) }
    var colorTag by remember(initialNote.id) { mutableLongStateOf(initialNote.colorTag) }
    var isPinned by remember(initialNote.id) { mutableStateOf(initialNote.isPinned) }
    var isFavorite by remember(initialNote.id) { mutableStateOf(initialNote.isFavorite) }
    var isLocked by remember(initialNote.id) { mutableStateOf(initialNote.isLocked) }
    var noteCategory by remember(initialNote.id) {
        mutableStateOf(if (initialNote.category.equals("TODO", true)) "NOTES" else initialNote.category)
    }

    // Individual note lock gate: strictly scoped to THIS note's ID
    var isUnlockedThisSession by remember(initialNote.id) { mutableStateOf(!initialNote.isLocked) }

    // Undo/Redo snapshots preserving spans
    val undoStack = remember(initialNote.id) { mutableStateListOf<EditorHistorySnapshot>() }
    val redoStack = remember(initialNote.id) { mutableStateListOf<EditorHistorySnapshot>() }

    var saveStatus by remember(initialNote.id) { mutableStateOf("Saved") }
    var hasPendingDirtyChange by remember(initialNote.id) { mutableStateOf(false) }

    var showMoreMenu by remember { mutableStateOf(false) }
    var showFolderMenu by remember { mutableStateOf(false) }
    var showHeadingMenu by remember { mutableStateOf(false) }
    var showTextColorMenu by remember { mutableStateOf(false) }
    var showHighlightMenu by remember { mutableStateOf(false) }
    var showHyperlinkDialog by remember { mutableStateOf(false) }
    var showAppearanceSheet by remember { mutableStateOf(false) }
    var showAiDialog by remember { mutableStateOf(false) }
    var isAiBusy by remember { mutableStateOf(false) }
    var newChecklistText by remember { mutableStateOf("") }
    var isFullScreen by rememberSaveable(initialNote.id) { mutableStateOf(false) }

    LaunchedEffect(isFullScreen) {
        onFullScreenChanged(isFullScreen)
    }

    LaunchedEffect(isLocked, isUnlockedThisSession) {
        if (isLocked && !isUnlockedThisSession && isFullScreen) {
            isFullScreen = false
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            onFullScreenChanged(false)
        }
    }

    fun pushUndoSnapshot() {
        undoStack.add(
            EditorHistorySnapshot(
                bodyText = richDoc.bodyText,
                spans = richDoc.spans,
                selectionStart = bodyValue.selection.start,
                selectionEnd = bodyValue.selection.end
            )
        )
        if (undoStack.size > 40) undoStack.removeAt(0)
        redoStack.clear()
    }

    fun markDirtyAndUpdateDoc(newDoc: BlockNoteRichDocument, newField: TextFieldValue? = null) {
        richDoc = newDoc
        if (newField != null) bodyValue = newField
        hasPendingDirtyChange = true
        saveStatus = "Saving..."
    }

    fun checklistToLegacyJson(items: List<ChecklistItem>): String {
        val arr = JSONArray()
        items.forEach { item ->
            arr.put(JSONObject().apply {
                put("id", item.id)
                put("text", item.text)
                put("isDone", item.isDone)
            })
        }
        return arr.toString()
    }

    suspend fun persistNoteNow(): Long {
        saveStatus = "Saving..."
        val effectiveCategory = when {
            richDoc.attachments.any { it.type == BlockNoteAttachmentType.MIND_MAP } -> "MIND_MAP"
            richDoc.attachments.any { it.type == BlockNoteAttachmentType.DRAWING } -> "DRAWING"
            richDoc.checklist.isNotEmpty() && richDoc.bodyText.isBlank() -> "CHECKLIST"
            else -> noteCategory.ifBlank { "NOTES" }
        }
        val entity = Note(
            id = noteId,
            title = title,
            content = richDoc.bodyText,
            category = effectiveCategory,
            notebookName = selectedNotebook,
            colorTag = colorTag,
            isPinned = isPinned,
            isFavorite = isFavorite,
            isLocked = isLocked,
            checklistJson = if (richDoc.checklist.isNotEmpty()) checklistToLegacyJson(richDoc.checklist) else "",
            timestamp = System.currentTimeMillis(),
            createdTimestamp = initialNote.createdTimestamp
        )
        val savedId = if (noteId == 0L) {
            val insertedId = noteRepository.insertNote(entity)
            noteId = insertedId
            insertedId
        } else {
            noteRepository.updateNote(entity)
            noteId
        }
        BlockNoteStorageManager.saveRichNoteDocument(context, savedId, richDoc)
        hasPendingDirtyChange = false
        saveStatus = "Saved"
        return savedId
    }

    // Android Photo Picker (zero storage permission) for Inline Image Insertion
    val pickInlineImageLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                BlockNoteStorageManager.importImageFromUri(context, uri, prefix = "note_img")
                    .onSuccess { copiedFile ->
                        val att = BlockNoteAttachment(
                            type = BlockNoteAttachmentType.IMAGE,
                            filePath = copiedFile.absolutePath,
                            caption = copiedFile.name
                        )
                        val updated = richDoc.copy(attachments = richDoc.attachments + att)
                        markDirtyAndUpdateDoc(updated)
                        persistNoteNow()
                        onShowMessage("Image saved to Linkup/Bloc Note/Images")
                    }
                    .onFailure {
                        onShowMessage("Could not insert image: ${it.localizedMessage}")
                    }
            }
        }
    }

    // Android Photo Picker for Custom Note Background Image
    val pickBgImageLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                BlockNoteStorageManager.importImageFromUri(context, uri, prefix = "note_bg")
                    .onSuccess { copiedFile ->
                        val updated = richDoc.copy(bgImagePath = copiedFile.absolutePath)
                        markDirtyAndUpdateDoc(updated)
                        persistNoteNow()
                        onShowMessage("Background updated")
                    }
                    .onFailure {
                        onShowMessage("Could not load background image")
                    }
            }
        }
    }

    // Refresh attachments when returning from Drawing or Mind Map sub-screen
    LaunchedEffect(initialNote.id, initialNote.timestamp) {
        if (initialNote.id > 0L) {
            val fresh = withContext(Dispatchers.IO) {
                BlockNoteStorageManager.loadRichNoteDocument(context, initialNote)
            }
            if (fresh.attachments != richDoc.attachments) {
                richDoc = richDoc.copy(attachments = fresh.attachments)
            }
        }
    }

    // Auto-save debounced while typing or adjusting formatting (when enabled in Bloc Note Settings)
    LaunchedEffect(title, richDoc, selectedNotebook, colorTag, isPinned, isFavorite, isLocked) {
        if (hasPendingDirtyChange) {
            if (BlockNotePrefs.isAutosaveEnabled(context)) {
                delay(450)
                runCatching { persistNoteNow() }.onFailure { saveStatus = "Save Failed" }
            } else {
                saveStatus = "Unsaved"
            }
        }
    }

    fun exitEditor() {
        scope.launch {
            if (hasPendingDirtyChange || (noteId == 0L && (title.isNotBlank() || richDoc.bodyText.isNotBlank() || richDoc.checklist.isNotEmpty()))) {
                runCatching { persistNoteNow() }
            }
            onBack()
        }
    }

    BackHandler {
        if (isFullScreen) {
            isFullScreen = false
        } else {
            exitEditor()
        }
    }

    // Per-note Lock Gate Screen (isolates each locked note individually)
    if (isLocked && !isUnlockedThisSession) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(24.dp)
                .testTag("block_note_lock_gate"),
            contentAlignment = Alignment.Center
        ) {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, Color(0xFFEF4444).copy(alpha = 0.35f), RoundedCornerShape(20.dp))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        Icons.Default.Lock,
                        contentDescription = "Locked note",
                        tint = Color(0xFFEF4444),
                        modifier = Modifier.size(44.dp)
                    )
                    Text(
                        text = title.ifBlank { "Locked Note" },
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Authenticate with Fingerprint or Device PIN / Password to read or edit this note.",
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = {
                            BiometricAuthHelper.authenticate(
                                context = context,
                                title = "Unlock Protected Note",
                                subtitle = "Use Fingerprint, Face ID, or Device PIN / Password",
                                allowDeviceCredential = true,
                                onSuccess = {
                                    isUnlockedThisSession = true
                                    BlockNotePrefs.playSuccessIfEnabled(context)
                                },
                                onError = { err -> onShowMessage(err) },
                                onCancel = { onShowMessage("Authentication cancelled") }
                            )
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0284C7)),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.testTag("block_note_unlock_btn")
                    ) {
                        Icon(Icons.Default.Fingerprint, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Unlock Note")
                    }
                    TextButton(onClick = onBack) {
                        Text("Back to Bloc Note")
                    }
                }
            }
        }
        return
    }

    val paperBgColor = when {
        richDoc.customBgColorHex != 0L -> Color(richDoc.customBgColorHex)
        richDoc.paperStyle != BlockNotePaperStyle.SOLID -> Color(
            if (isDark) richDoc.paperStyle.defaultDarkBgHex else richDoc.paperStyle.defaultLightBgHex
        )
        else -> MaterialTheme.colorScheme.background
    }
    val defaultInkColor = if (richDoc.defaultTextColorHex != 0L) {
        Color(richDoc.defaultTextColorHex)
    } else if (paperBgColor.luminance() > 0.55f) {
        Color(0xFF0F172A)
    } else {
        MaterialTheme.colorScheme.onBackground
    }
    val aiService = BlockNoteAiWritingRegistry.activeService
    val isAiAvailable = aiService != null && aiService.isAvailable()

    val visualTransformation = remember(richDoc, defaultInkColor) {
        BlockNoteRichVisualTransformation(
            document = richDoc,
            defaultTextColor = defaultInkColor,
            linkColor = Color(0xFF0284C7)
        )
    }

    val density = LocalDensity.current
    val isImeVisible = WindowInsets.ime.getBottom(density) > 0
    val scrollState = rememberScrollState()
    val selStart = kotlin.math.min(bodyValue.selection.start, bodyValue.selection.end)
    val selEnd = kotlin.math.max(bodyValue.selection.start, bodyValue.selection.end)
    val activeSpanSample = remember(richDoc.spans, selStart, selEnd) {
        if (richDoc.spans.isEmpty()) null
        else if (selStart < selEnd) {
            richDoc.spans.filter { it.end > selStart && it.start < selEnd }
        } else {
            val probe = (selStart - 1).coerceAtLeast(0)
            richDoc.spans.filter { probe >= it.start && probe < it.end }
        }
    }
    val isBoldActive = activeSpanSample?.isNotEmpty() == true && activeSpanSample.all { it.bold }
    val isItalicActive = activeSpanSample?.isNotEmpty() == true && activeSpanSample.all { it.italic }
    val isUnderlineActive = activeSpanSample?.isNotEmpty() == true && activeSpanSample.all { it.underline }
    val isStrikeActive = activeSpanSample?.isNotEmpty() == true && activeSpanSample.all { it.strikethrough }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(if (isFullScreen) paperBgColor else MaterialTheme.colorScheme.background)
            .then(if (isFullScreen) Modifier.windowInsetsPadding(WindowInsets.statusBars) else Modifier)
            .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars))
            .testTag("block_note_editor_screen")
    ) {
        // Editor Top Bar (smoothly hidden in full-screen mode)
        AnimatedVisibility(
            visible = !isFullScreen,
            enter = expandVertically(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
            exit = shrinkVertically(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) + fadeOut()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.background)
                    .padding(horizontal = 6.dp, vertical = 4.dp)
                    .testTag("editor_top_bar"),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                IconButton(
                    onClick = { exitEditor() },
                    modifier = Modifier.testTag("editor_back_btn")
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back and Save")
                }
                Box(modifier = Modifier.weight(1f, fill = false)) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = Color(colorTag).copy(alpha = 0.14f),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { showFolderMenu = true }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Folder, contentDescription = null, tint = Color(colorTag), modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                selectedNotebook,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    DropdownMenu(
                        expanded = showFolderMenu,
                        onDismissRequest = { showFolderMenu = false }
                    ) {
                        val folders = (listOf("General") + notebooks.map { it.name }).distinct()
                        folders.forEach { folder ->
                            DropdownMenuItem(
                                text = { Text(folder) },
                                onClick = {
                                    selectedNotebook = folder
                                    hasPendingDirtyChange = true
                                    saveStatus = "Saving..."
                                    showFolderMenu = false
                                }
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.width(6.dp))
                GlassmorphicBadge(
                    text = saveStatus,
                    badgeColor = if (saveStatus == "Saved") Color(0xFF10B981) else Color(0xFFF59E0B)
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = {
                        isFavorite = !isFavorite
                        hasPendingDirtyChange = true
                        BlockNotePrefs.playClickIfEnabled(context)
                    },
                    modifier = Modifier.testTag("editor_favorite_toggle")
                ) {
                    Icon(
                        imageVector = if (isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                        contentDescription = "Favorite",
                        tint = if (isFavorite) Color(0xFFEF4444) else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = {
                        isPinned = !isPinned
                        hasPendingDirtyChange = true
                        BlockNotePrefs.playClickIfEnabled(context)
                    },
                    modifier = Modifier.testTag("editor_pin_toggle")
                ) {
                    Icon(
                        imageVector = if (isPinned) Icons.Default.PushPin else Icons.Outlined.PushPin,
                        contentDescription = "Pin Note",
                        tint = if (isPinned) Color(0xFF0284C7) else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = {
                        if (isLocked) {
                            BiometricAuthHelper.authenticate(
                                context = context,
                                title = "Remove Note Lock",
                                subtitle = "Verify identity to unlock this note permanently",
                                allowDeviceCredential = true,
                                onSuccess = {
                                    isLocked = false
                                    isUnlockedThisSession = true
                                    hasPendingDirtyChange = true
                                    onShowMessage("Note unlocked")
                                },
                                onError = { onShowMessage(it) }
                            )
                        } else {
                            isLocked = true
                            isUnlockedThisSession = true
                            hasPendingDirtyChange = true
                            onShowMessage("Note locked with device security")
                        }
                    },
                    modifier = Modifier.testTag("block_note_lock_toggle")
                ) {
                    Icon(
                        imageVector = if (isLocked) Icons.Default.Lock else Icons.Default.LockOpen,
                        contentDescription = if (isLocked) "Unlock note" else "Lock note",
                        tint = if (isLocked) Color(0xFFEF4444) else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                IconButton(
                    onClick = {
                        isFullScreen = true
                        BlockNotePrefs.playClickIfEnabled(context)
                    },
                    modifier = Modifier.testTag("editor_fullscreen_btn")
                ) {
                    Icon(
                        imageVector = Icons.Default.Fullscreen,
                        contentDescription = stringResource(R.string.editor_enter_fullscreen),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Box {
                    IconButton(
                        onClick = { showMoreMenu = true },
                        modifier = Modifier.testTag("editor_more_menu_btn")
                    ) {
                        Icon(Icons.Default.MoreVert, contentDescription = "More editor options")
                    }
                    DropdownMenu(
                        expanded = showMoreMenu,
                        onDismissRequest = { showMoreMenu = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Note Appearance") },
                            leadingIcon = { Icon(Icons.Default.Palette, contentDescription = null) },
                            onClick = {
                                showMoreMenu = false
                                showAppearanceSheet = true
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Export PDF") },
                            leadingIcon = { Icon(Icons.Default.PictureAsPdf, contentDescription = null) },
                            onClick = {
                                showMoreMenu = false
                                scope.launch {
                                    val id = persistNoteNow()
                                    val currentEntity = noteRepository.getNoteByIdDirect(id) ?: initialNote.copy(id = id, title = title)
                                    BlockNoteStorageManager.exportNoteToPdf(context, currentEntity, richDoc)
                                        .onSuccess { file -> onShowMessage("PDF saved: ${file.name}") }
                                        .onFailure { onShowMessage("PDF export failed: ${it.localizedMessage}") }
                                }
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Export TXT") },
                            leadingIcon = { Icon(Icons.Default.TextFields, contentDescription = null) },
                            onClick = {
                                showMoreMenu = false
                                scope.launch {
                                    val id = persistNoteNow()
                                    val currentEntity = noteRepository.getNoteByIdDirect(id) ?: initialNote.copy(id = id, title = title)
                                    BlockNoteStorageManager.exportNoteToTxt(context, currentEntity, richDoc)
                                        .onSuccess { file -> onShowMessage("TXT saved: ${file.name}") }
                                        .onFailure { onShowMessage("TXT export failed: ${it.localizedMessage}") }
                                }
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Share via LinkUp Share") },
                            leadingIcon = { Icon(Icons.Default.Share, contentDescription = null) },
                            onClick = {
                                showMoreMenu = false
                                scope.launch {
                                    val id = persistNoteNow()
                                    val currentEntity = noteRepository.getNoteByIdDirect(id) ?: initialNote.copy(id = id, title = title)
                                    BlockNoteStorageManager.exportNoteToPdf(context, currentEntity, richDoc)
                                        .onSuccess { pdfFile ->
                                            val handler = unifiedShareHandler
                                            if (handler != null) {
                                                handler(listOf(BlockNoteStorageManager.toFileItem(pdfFile)))
                                            } else {
                                                onShowMessage("PDF saved for sharing: ${pdfFile.name}")
                                            }
                                        }
                                        .onFailure {
                                            onShowMessage("Could not prepare file for LinkUp Share")
                                        }
                                }
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Share Note") },
                            leadingIcon = { Icon(Icons.Default.OpenInNew, contentDescription = null) },
                            onClick = {
                                showMoreMenu = false
                                scope.launch {
                                    val id = persistNoteNow()
                                    val currentEntity = noteRepository.getNoteByIdDirect(id) ?: initialNote.copy(id = id, title = title)
                                    val txtResult = BlockNoteStorageManager.exportNoteToTxt(context, currentEntity, richDoc)
                                    val exportedFile = txtResult.getOrNull()
                                    val handler = unifiedShareHandler
                                    if (exportedFile != null && handler != null) {
                                        handler(listOf(BlockNoteStorageManager.toFileItem(exportedFile)))
                                        return@launch
                                    }
                                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                        putExtra(Intent.EXTRA_SUBJECT, title.ifBlank { "Bloc Note" })
                                        putExtra(Intent.EXTRA_TEXT, richDoc.toPlainExportText(title))
                                        exportedFile?.let { f ->
                                            runCatching {
                                                val uri = FileProvider.getUriForFile(
                                                    context,
                                                    "${context.packageName}.fileprovider",
                                                    f
                                                )
                                                putExtra(Intent.EXTRA_STREAM, uri)
                                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                            }
                                        }
                                        type = "text/plain"
                                    }
                                    runCatching {
                                        context.startActivity(Intent.createChooser(shareIntent, null))
                                    }.onFailure {
                                        onShowMessage("No compatible share app available")
                                    }
                                }
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Backup This Note (ZIP)") },
                            leadingIcon = { Icon(Icons.Default.Security, contentDescription = null) },
                            onClick = {
                                showMoreMenu = false
                                scope.launch {
                                    val id = persistNoteNow()
                                    val currentEntity = noteRepository.getNoteByIdDirect(id) ?: initialNote.copy(id = id, title = title)
                                    BlockNoteBackupManager.backupSingleNote(
                                        context = context,
                                        note = currentEntity,
                                        notebooks = notebooks
                                    ).onSuccess { file ->
                                        onShowMessage("Backed up to ${file.name}")
                                    }.onFailure {
                                        onShowMessage("Backup failed: ${it.localizedMessage}")
                                    }
                                }
                            }
                        )
                        if (noteId > 0L) {
                            DropdownMenuItem(
                                text = { Text("Archive Note") },
                                leadingIcon = { Icon(Icons.Default.Archive, contentDescription = null) },
                                onClick = {
                                    showMoreMenu = false
                                    scope.launch {
                                        val id = persistNoteNow()
                                        noteRepository.getNoteByIdDirect(id)?.let { noteRepository.archiveNote(it) }
                                        onShowMessage("Note archived")
                                        onBack()
                                    }
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Move to Trash", color = Color(0xFFEF4444)) },
                                leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null, tint = Color(0xFFEF4444)) },
                                onClick = {
                                    showMoreMenu = false
                                    scope.launch {
                                        val id = persistNoteNow()
                                        noteRepository.getNoteByIdDirect(id)?.let { noteRepository.trashNote(it) }
                                        onShowMessage("Moved to Trash")
                                        onBack()
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
        }

        // Compact Full-Screen Header Bar (zero overlap with note content)
        AnimatedVisibility(
            visible = isFullScreen,
            enter = expandVertically(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
            exit = shrinkVertically(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) + fadeOut()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(paperBgColor)
                    .padding(start = 16.dp, end = 6.dp, top = 2.dp, bottom = 0.dp)
                    .testTag("editor_fullscreen_bar"),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "${richDoc.wordCount()} words • ${richDoc.charCount()} chars",
                        fontSize = 11.sp,
                        color = defaultInkColor.copy(alpha = 0.62f),
                        modifier = Modifier.testTag("block_note_word_char_count_fullscreen")
                    )
                    GlassmorphicBadge(
                        text = saveStatus,
                        badgeColor = if (saveStatus == "Saved") Color(0xFF10B981) else Color(0xFFF59E0B)
                    )
                }
                IconButton(
                    onClick = {
                        isFullScreen = false
                        BlockNotePrefs.playClickIfEnabled(context)
                    },
                    modifier = Modifier.testTag("editor_exit_fullscreen_btn")
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                        tonalElevation = 2.dp,
                        modifier = Modifier
                            .size(34.dp)
                            .border(
                                1.dp,
                                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                                CircleShape
                            )
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.FullscreenExit,
                                contentDescription = stringResource(R.string.editor_exit_fullscreen),
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }

        // Paper & Writing Surface
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .background(paperBgColor)
        ) {
            // Optional Custom Background Image
            if (richDoc.bgImagePath.isNotBlank()) {
                val bgBmp = remember(richDoc.bgImagePath) {
                    runCatching {
                        val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
                        BitmapFactory.decodeFile(richDoc.bgImagePath, opts)
                    }.getOrNull()
                }
                if (bgBmp != null) {
                    Image(
                        bitmap = bgBmp.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .alpha(0.24f)
                    )
                }
            }

            // Paper Pattern Overlay (Lined / Grid / Dotted)
            PaperPatternOverlay(
                paperStyle = richDoc.paperStyle,
                isDark = paperBgColor.luminance() < 0.5f
            )

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState)
                    .padding(horizontal = 16.dp, vertical = if (isFullScreen) 6.dp else 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Live Word / Character Counter & Metadata strip
                if (!isFullScreen || isAiAvailable) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (!isFullScreen) {
                            Text(
                                text = "${richDoc.wordCount()} words • ${richDoc.charCount()} chars",
                                fontSize = 11.sp,
                                color = defaultInkColor.copy(alpha = 0.62f),
                                modifier = Modifier.testTag("block_note_word_char_count")
                            )
                        } else {
                            Spacer(modifier = Modifier.width(1.dp))
                        }
                        if (isAiAvailable) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = Color(0xFF7C3AED).copy(alpha = 0.16f),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { showAiDialog = true }
                                    .testTag("block_note_ai_btn")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = Color(0xFF7C3AED), modifier = Modifier.size(14.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("AI Write", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF7C3AED))
                                }
                            }
                        }
                    }
                }

                // Title Input
                BasicTextField(
                    value = title,
                    onValueChange = { next ->
                        title = next
                        hasPendingDirtyChange = true
                        saveStatus = "Saving..."
                    },
                    textStyle = TextStyle(
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = defaultInkColor
                    ),
                    cursorBrush = SolidColor(Color(0xFF0284C7)),
                    decorationBox = { inner ->
                        if (title.isEmpty()) {
                            Text(
                                text = "Note Title",
                                fontSize = 22.sp,
                                fontWeight = FontWeight.Bold,
                                color = defaultInkColor.copy(alpha = 0.42f)
                            )
                        }
                        inner()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("block_note_title_input")
                )

                // Rich Body Editor
                val bodyAlign = when (richDoc.alignment) {
                    BlockNoteAlignment.START -> TextAlign.Start
                    BlockNoteAlignment.CENTER -> TextAlign.Center
                    BlockNoteAlignment.END -> TextAlign.End
                }
                BasicTextField(
                    value = bodyValue,
                    onValueChange = { incoming ->
                        val prevText = bodyValue.text
                        if (incoming.text != prevText) {
                            pushUndoSnapshot()
                            val listCont = BlockNoteRichTextEngine.handleEnterContinuation(prevText, incoming)
                            val finalField = listCont ?: incoming
                            val adjustedSpans = BlockNoteRichTextEngine.reconcileSpansOnTextEdit(
                                prevText,
                                finalField.text,
                                richDoc.spans
                            )
                            markDirtyAndUpdateDoc(
                                richDoc.copy(bodyText = finalField.text, spans = adjustedSpans),
                                finalField
                            )
                        } else {
                            bodyValue = incoming
                        }
                    },
                    visualTransformation = visualTransformation,
                    textStyle = TextStyle(
                        fontSize = richDoc.baseFontSizeSp.sp,
                        color = defaultInkColor,
                        textAlign = bodyAlign,
                        lineHeight = (richDoc.baseFontSizeSp * 1.42f).sp
                    ),
                    cursorBrush = SolidColor(Color(0xFF0284C7)),
                    decorationBox = { inner ->
                        if (bodyValue.text.isEmpty()) {
                            Text(
                                text = "Start writing your note…",
                                fontSize = richDoc.baseFontSizeSp.sp,
                                color = defaultInkColor.copy(alpha = 0.42f)
                            )
                        }
                        inner()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 180.dp)
                        .testTag("block_note_body_input")
                )

                // Interactive In-Note Checklists Section
                if (richDoc.checklist.isNotEmpty() || noteCategory == "CHECKLIST") {
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("block_note_inline_checklist")
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "Checklist (${richDoc.checklist.count { it.isDone }}/${richDoc.checklist.size})",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF10B981)
                            )
                            richDoc.checklist.forEach { item ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Checkbox(
                                        checked = item.isDone,
                                        onCheckedChange = { checked ->
                                            val updatedList = richDoc.checklist.map {
                                                if (it.id == item.id) it.copy(isDone = checked) else it
                                            }
                                            markDirtyAndUpdateDoc(richDoc.copy(checklist = updatedList))
                                        }
                                    )
                                    Text(
                                        text = item.text,
                                        fontSize = 14.sp,
                                        textDecoration = if (item.isDone) TextDecoration.LineThrough else TextDecoration.None,
                                        color = if (item.isDone) {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(
                                        onClick = {
                                            markDirtyAndUpdateDoc(
                                                richDoc.copy(checklist = richDoc.checklist.filterNot { it.id == item.id })
                                            )
                                        }
                                    ) {
                                        Icon(Icons.Default.Close, contentDescription = "Remove item", modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                OutlinedTextField(
                                    value = newChecklistText,
                                    onValueChange = { newChecklistText = it },
                                    placeholder = { Text("Add checklist item…", fontSize = 12.5.sp) },
                                    singleLine = true,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("inline_checklist_input")
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                IconButton(
                                    onClick = {
                                        val clean = newChecklistText.trim()
                                        if (clean.isNotEmpty()) {
                                            markDirtyAndUpdateDoc(
                                                richDoc.copy(
                                                    checklist = richDoc.checklist + ChecklistItem(text = clean)
                                                )
                                            )
                                            newChecklistText = ""
                                        }
                                    },
                                    modifier = Modifier.testTag("inline_checklist_add_btn")
                                ) {
                                    Icon(Icons.Default.Add, contentDescription = "Add checklist item", tint = Color(0xFF10B981))
                                }
                            }
                        }
                    }
                }

                // Clickable Hyperlinks
                if (richDoc.links.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        richDoc.links.forEach { link ->
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = Color(0xFF0284C7).copy(alpha = 0.14f),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(16.dp))
                                    .clickable {
                                        runCatching {
                                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link.url)))
                                        }.onFailure {
                                            onShowMessage("No browser found for ${link.url}")
                                        }
                                    }
                                    .testTag("note_hyperlink_chip_${link.id}")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Default.Link, contentDescription = null, tint = Color(0xFF0284C7), modifier = Modifier.size(14.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = link.label,
                                        fontSize = 12.sp,
                                        color = Color(0xFF0284C7),
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                // Attached Images, Drawings & Mind Maps
                if (richDoc.attachments.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Attachments (${richDoc.attachments.size})",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF0284C7)
                        )
                        richDoc.attachments.forEach { att ->
                            AttachmentCard(
                                attachment = att,
                                onOpenAttachment = {
                                    scope.launch {
                                        val savedId = persistNoteNow()
                                        when (att.type) {
                                            BlockNoteAttachmentType.DRAWING -> {
                                                onLaunchDrawingForNote(savedId, att.metaPath.ifBlank { att.filePath })
                                            }
                                            BlockNoteAttachmentType.MIND_MAP -> {
                                                onLaunchMindMapForNote(savedId, att.filePath)
                                            }
                                            BlockNoteAttachmentType.IMAGE -> {
                                                val file = File(att.filePath)
                                                if (file.exists()) {
                                                    runCatching {
                                                        val uri = FileProvider.getUriForFile(
                                                            context,
                                                            "${context.packageName}.fileprovider",
                                                            file
                                                        )
                                                        context.startActivity(
                                                            Intent(Intent.ACTION_VIEW).apply {
                                                                setDataAndType(uri, "image/*")
                                                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                                            }
                                                        )
                                                    }.onFailure {
                                                        onShowMessage("Image stored at ${file.name}")
                                                    }
                                                }
                                            }
                                        }
                                    }
                                },
                                onRemoveAttachment = {
                                    markDirtyAndUpdateDoc(
                                        richDoc.copy(attachments = richDoc.attachments.filterNot { it.id == att.id })
                                    )
                                }
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
            }
        }

        // Single Rich Text & Multimedia Formatting Bar (tracks directly above the Android keyboard via IME insets)
        val toolbarDesc = stringResource(R.string.editor_formatting_toolbar_desc)
        Surface(
            tonalElevation = if (isImeVisible) 10.dp else 6.dp,
            shadowElevation = if (isImeVisible) 6.dp else 0.dp,
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier
                .fillMaxWidth()
                .semantics { contentDescription = toolbarDesc }
                .testTag("editor_formatting_toolbar")
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                HorizontalDivider(
                    thickness = 1.dp,
                    color = if (isImeVisible) {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)
                    } else {
                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                    }
                )
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                        .testTag("editor_toolbar_list")
                ) {
                item {
                    IconButton(
                        onClick = {
                            if (undoStack.isNotEmpty()) {
                                redoStack.add(
                                    EditorHistorySnapshot(
                                        richDoc.bodyText,
                                        richDoc.spans,
                                        bodyValue.selection.start,
                                        bodyValue.selection.end
                                    )
                                )
                                val snap = undoStack.removeAt(undoStack.lastIndex)
                                markDirtyAndUpdateDoc(
                                    richDoc.copy(bodyText = snap.bodyText, spans = snap.spans),
                                    TextFieldValue(
                                        snap.bodyText,
                                        TextRange(
                                            snap.selectionStart.coerceIn(0, snap.bodyText.length),
                                            snap.selectionEnd.coerceIn(0, snap.bodyText.length)
                                        )
                                    )
                                )
                            }
                        },
                        enabled = undoStack.isNotEmpty(),
                        modifier = Modifier.testTag("editor_undo_btn")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo")
                    }
                }
                item {
                    IconButton(
                        onClick = {
                            if (redoStack.isNotEmpty()) {
                                undoStack.add(
                                    EditorHistorySnapshot(
                                        richDoc.bodyText,
                                        richDoc.spans,
                                        bodyValue.selection.start,
                                        bodyValue.selection.end
                                    )
                                )
                                val snap = redoStack.removeAt(redoStack.lastIndex)
                                markDirtyAndUpdateDoc(
                                    richDoc.copy(bodyText = snap.bodyText, spans = snap.spans),
                                    TextFieldValue(
                                        snap.bodyText,
                                        TextRange(
                                            snap.selectionStart.coerceIn(0, snap.bodyText.length),
                                            snap.selectionEnd.coerceIn(0, snap.bodyText.length)
                                        )
                                    )
                                )
                            }
                        },
                        enabled = redoStack.isNotEmpty(),
                        modifier = Modifier.testTag("editor_redo_btn")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = "Redo")
                    }
                }
                item {
                    IconButton(
                        onClick = {
                            pushUndoSnapshot()
                            markDirtyAndUpdateDoc(BlockNoteRichTextEngine.toggleBold(richDoc, bodyValue.selection))
                        },
                        colors = if (isBoldActive) {
                            IconButtonDefaults.iconButtonColors(
                                containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                                contentColor = MaterialTheme.colorScheme.primary
                            )
                        } else IconButtonDefaults.iconButtonColors(),
                        modifier = Modifier.testTag("editor_bold_btn")
                    ) {
                        Icon(Icons.Default.FormatBold, contentDescription = "Bold")
                    }
                }
                item {
                    IconButton(
                        onClick = {
                            pushUndoSnapshot()
                            markDirtyAndUpdateDoc(BlockNoteRichTextEngine.toggleItalic(richDoc, bodyValue.selection))
                        },
                        colors = if (isItalicActive) {
                            IconButtonDefaults.iconButtonColors(
                                containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                                contentColor = MaterialTheme.colorScheme.primary
                            )
                        } else IconButtonDefaults.iconButtonColors(),
                        modifier = Modifier.testTag("editor_italic_btn")
                    ) {
                        Icon(Icons.Default.FormatItalic, contentDescription = "Italic")
                    }
                }
                item {
                    IconButton(
                        onClick = {
                            pushUndoSnapshot()
                            markDirtyAndUpdateDoc(BlockNoteRichTextEngine.toggleUnderline(richDoc, bodyValue.selection))
                        },
                        colors = if (isUnderlineActive) {
                            IconButtonDefaults.iconButtonColors(
                                containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                                contentColor = MaterialTheme.colorScheme.primary
                            )
                        } else IconButtonDefaults.iconButtonColors(),
                        modifier = Modifier.testTag("editor_underline_btn")
                    ) {
                        Icon(Icons.Default.FormatUnderlined, contentDescription = "Underline")
                    }
                }
                item {
                    IconButton(
                        onClick = {
                            pushUndoSnapshot()
                            markDirtyAndUpdateDoc(BlockNoteRichTextEngine.toggleStrikethrough(richDoc, bodyValue.selection))
                        },
                        colors = if (isStrikeActive) {
                            IconButtonDefaults.iconButtonColors(
                                containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                                contentColor = MaterialTheme.colorScheme.primary
                            )
                        } else IconButtonDefaults.iconButtonColors(),
                        modifier = Modifier.testTag("editor_strike_btn")
                    ) {
                        Icon(Icons.Default.FormatStrikethrough, contentDescription = "Strikethrough")
                    }
                }
                item {
                    Box {
                        IconButton(
                            onClick = { showHeadingMenu = true },
                            modifier = Modifier.testTag("editor_heading_btn")
                        ) {
                            Icon(Icons.Default.Title, contentDescription = "Heading & Font Size")
                        }
                        DropdownMenu(expanded = showHeadingMenu, onDismissRequest = { showHeadingMenu = false }) {
                            DropdownMenuItem(text = { Text("Normal Body") }, onClick = {
                                showHeadingMenu = false
                                pushUndoSnapshot()
                                markDirtyAndUpdateDoc(BlockNoteRichTextEngine.applyHeading(richDoc, bodyValue.selection, 0))
                            })
                            DropdownMenuItem(text = { Text("Heading 1", fontWeight = FontWeight.Bold, fontSize = 18.sp) }, onClick = {
                                showHeadingMenu = false
                                pushUndoSnapshot()
                                markDirtyAndUpdateDoc(BlockNoteRichTextEngine.applyHeading(richDoc, bodyValue.selection, 1))
                            })
                            DropdownMenuItem(text = { Text("Heading 2", fontWeight = FontWeight.Bold, fontSize = 16.sp) }, onClick = {
                                showHeadingMenu = false
                                pushUndoSnapshot()
                                markDirtyAndUpdateDoc(BlockNoteRichTextEngine.applyHeading(richDoc, bodyValue.selection, 2))
                            })
                            DropdownMenuItem(text = { Text("Heading 3", fontWeight = FontWeight.SemiBold, fontSize = 14.sp) }, onClick = {
                                showHeadingMenu = false
                                pushUndoSnapshot()
                                markDirtyAndUpdateDoc(BlockNoteRichTextEngine.applyHeading(richDoc, bodyValue.selection, 3))
                            })
                            DropdownMenuItem(text = { Text("Large Font (1.3x)") }, onClick = {
                                showHeadingMenu = false
                                pushUndoSnapshot()
                                markDirtyAndUpdateDoc(BlockNoteRichTextEngine.applyFontSizeScale(richDoc, bodyValue.selection, 1.3f))
                            })
                            DropdownMenuItem(text = { Text("Small Font (0.85x)") }, onClick = {
                                showHeadingMenu = false
                                pushUndoSnapshot()
                                markDirtyAndUpdateDoc(BlockNoteRichTextEngine.applyFontSizeScale(richDoc, bodyValue.selection, 0.85f))
                            })
                        }
                    }
                }
                item {
                    Box {
                        IconButton(
                            onClick = { showTextColorMenu = true },
                            modifier = Modifier.testTag("editor_text_color_btn")
                        ) {
                            Icon(Icons.Default.FormatColorText, contentDescription = "Text Color")
                        }
                        DropdownMenu(expanded = showTextColorMenu, onDismissRequest = { showTextColorMenu = false }) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                BlockNoteTheme.TextColorPalette.forEach { hex ->
                                    Box(
                                        modifier = Modifier
                                            .size(26.dp)
                                            .clip(CircleShape)
                                            .background(if (hex == 0L) MaterialTheme.colorScheme.onSurface else Color(hex))
                                            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f), CircleShape)
                                            .clickable {
                                                showTextColorMenu = false
                                                pushUndoSnapshot()
                                                markDirtyAndUpdateDoc(BlockNoteRichTextEngine.applyTextColor(richDoc, bodyValue.selection, hex))
                                            }
                                    )
                                }
                            }
                        }
                    }
                }
                item {
                    Box {
                        IconButton(
                            onClick = { showHighlightMenu = true },
                            modifier = Modifier.testTag("editor_highlight_btn")
                        ) {
                            Icon(Icons.Default.FormatColorFill, contentDescription = "Highlight Color")
                        }
                        DropdownMenu(expanded = showHighlightMenu, onDismissRequest = { showHighlightMenu = false }) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                BlockNoteTheme.HighlightPalette.forEach { hex ->
                                    Box(
                                        modifier = Modifier
                                            .size(26.dp)
                                            .clip(CircleShape)
                                            .background(if (hex == 0L) Color.Transparent else Color(hex))
                                            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f), CircleShape)
                                            .clickable {
                                                showHighlightMenu = false
                                                pushUndoSnapshot()
                                                markDirtyAndUpdateDoc(BlockNoteRichTextEngine.applyHighlightColor(richDoc, bodyValue.selection, hex))
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (hex == 0L) {
                                            Icon(Icons.Default.Close, contentDescription = "Clear highlight", modifier = Modifier.size(12.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                item {
                    IconButton(
                        onClick = {
                            val nextAlign = when (richDoc.alignment) {
                                BlockNoteAlignment.START -> BlockNoteAlignment.CENTER
                                BlockNoteAlignment.CENTER -> BlockNoteAlignment.END
                                BlockNoteAlignment.END -> BlockNoteAlignment.START
                            }
                            markDirtyAndUpdateDoc(richDoc.copy(alignment = nextAlign))
                        },
                        modifier = Modifier.testTag("editor_align_btn")
                    ) {
                        Icon(
                            imageVector = when (richDoc.alignment) {
                                BlockNoteAlignment.START -> Icons.AutoMirrored.Filled.FormatAlignLeft
                                BlockNoteAlignment.CENTER -> Icons.Default.FormatAlignCenter
                                BlockNoteAlignment.END -> Icons.AutoMirrored.Filled.FormatAlignRight
                            },
                            contentDescription = "Cycle text alignment"
                        )
                    }
                }
                item {
                    IconButton(
                        onClick = {
                            pushUndoSnapshot()
                            val (nextDoc, nextField) = BlockNoteRichTextEngine.insertListPrefixAtLine(bodyValue, richDoc, numbered = false)
                            markDirtyAndUpdateDoc(nextDoc, nextField)
                        },
                        modifier = Modifier.testTag("editor_bullet_list_btn")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.FormatListBulleted, contentDescription = "Bullet List")
                    }
                }
                item {
                    IconButton(
                        onClick = {
                            pushUndoSnapshot()
                            val (nextDoc, nextField) = BlockNoteRichTextEngine.insertListPrefixAtLine(bodyValue, richDoc, numbered = true)
                            markDirtyAndUpdateDoc(nextDoc, nextField)
                        },
                        modifier = Modifier.testTag("editor_numbered_list_btn")
                    ) {
                        Icon(Icons.Default.FormatListNumbered, contentDescription = "Numbered List")
                    }
                }
                item {
                    IconButton(
                        onClick = {
                            if (richDoc.checklist.isEmpty()) {
                                markDirtyAndUpdateDoc(
                                    richDoc.copy(checklist = listOf(ChecklistItem(text = "New item")))
                                )
                            } else {
                                markDirtyAndUpdateDoc(
                                    richDoc.copy(checklist = richDoc.checklist + ChecklistItem(text = "Item ${richDoc.checklist.size + 1}"))
                                )
                            }
                        },
                        modifier = Modifier.testTag("block_note_add_checklist_item")
                    ) {
                        Icon(Icons.Default.CheckBox, contentDescription = "Insert Checklist Item")
                    }
                }
                item {
                    IconButton(
                        onClick = {
                            pickInlineImageLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        modifier = Modifier.testTag("editor_insert_image_btn")
                    ) {
                        Icon(Icons.Default.Image, contentDescription = "Insert Image")
                    }
                }
                item {
                    IconButton(
                        onClick = { showHyperlinkDialog = true },
                        modifier = Modifier.testTag("editor_insert_link_btn")
                    ) {
                        Icon(Icons.Default.Link, contentDescription = "Insert Hyperlink")
                    }
                }
                item {
                    IconButton(
                        onClick = {
                            scope.launch {
                                val savedId = persistNoteNow()
                                onLaunchDrawingForNote(savedId, null)
                            }
                        },
                        modifier = Modifier.testTag("editor_insert_drawing_btn")
                    ) {
                        Icon(Icons.Default.Brush, contentDescription = "Draw & Handwriting")
                    }
                }
                item {
                    IconButton(
                        onClick = {
                            scope.launch {
                                val savedId = persistNoteNow()
                                onLaunchMindMapForNote(savedId, null)
                            }
                        },
                        modifier = Modifier.testTag("editor_insert_mindmap_btn")
                    ) {
                        Icon(Icons.Default.AccountTree, contentDescription = "Attach Mind Map")
                    }
                }
                item {
                    IconButton(
                        onClick = { showAppearanceSheet = true },
                        modifier = Modifier.testTag("editor_appearance_btn")
                    ) {
                        Icon(Icons.Default.Palette, contentDescription = "Note Appearance")
                    }
                }
            }
            }
        }
    }

    if (showHyperlinkDialog) {
        val selectedSlice = if (!bodyValue.selection.collapsed) {
            val s = kotlin.math.min(bodyValue.selection.start, bodyValue.selection.end).coerceIn(0, bodyValue.text.length)
            val e = kotlin.math.max(bodyValue.selection.start, bodyValue.selection.end).coerceIn(0, bodyValue.text.length)
            bodyValue.text.substring(s, e)
        } else ""
        InsertHyperlinkDialog(
            initialLabel = selectedSlice,
            onDismiss = { showHyperlinkDialog = false },
            onInsert = { label, url ->
                pushUndoSnapshot()
                val (nextDoc, nextField) = BlockNoteRichTextEngine.insertHyperlinkIntoDocument(richDoc, bodyValue, label, url)
                markDirtyAndUpdateDoc(nextDoc, nextField)
                showHyperlinkDialog = false
            }
        )
    }

    if (showAppearanceSheet) {
        BlockNoteAppearanceSheet(
            richDoc = richDoc,
            noteColorTag = colorTag,
            onUpdateDoc = { markDirtyAndUpdateDoc(it) },
            onUpdateColorTag = {
                colorTag = it
                hasPendingDirtyChange = true
            },
            onPickBackgroundImage = {
                pickBgImageLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            },
            onDismiss = { showAppearanceSheet = false }
        )
    }

    if (showAiDialog && isAiAvailable && aiService != null) {
        BlockNoteAiWritingDialog(
            isLoading = isAiBusy,
            onActionSelected = { action, hint ->
                isAiBusy = true
                scope.launch {
                    val result = aiService.performAction(action, richDoc.bodyText, hint)
                    isAiBusy = false
                    result.onSuccess { generated ->
                        pushUndoSnapshot()
                        val updatedText = if (action == BlockNoteAiAction.SUMMARIZE_NOTE || action == BlockNoteAiAction.GENERATE_TEXT) {
                            if (richDoc.bodyText.isBlank()) generated else "${richDoc.bodyText.trimEnd()}\n\n$generated"
                        } else {
                            generated
                        }
                        val nextSpans = BlockNoteRichTextEngine.reconcileSpansOnTextEdit(richDoc.bodyText, updatedText, richDoc.spans)
                        markDirtyAndUpdateDoc(
                            richDoc.copy(bodyText = updatedText, spans = nextSpans),
                            TextFieldValue(updatedText, TextRange(updatedText.length))
                        )
                        showAiDialog = false
                    }.onFailure { err ->
                        onShowMessage("AI writing failed: ${err.localizedMessage}")
                    }
                }
            },
            onDismiss = { showAiDialog = false }
        )
    }
}

@Composable
private fun AttachmentCard(
    attachment: BlockNoteAttachment,
    onOpenAttachment: () -> Unit,
    onRemoveAttachment: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f)),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.2f), RoundedCornerShape(12.dp))
            .clickable(onClick = onOpenAttachment)
            .testTag("note_attachment_${attachment.id}")
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    val icon = when (attachment.type) {
                        BlockNoteAttachmentType.IMAGE -> Icons.Default.Image
                        BlockNoteAttachmentType.DRAWING -> Icons.Default.Brush
                        BlockNoteAttachmentType.MIND_MAP -> Icons.Default.AccountTree
                    }
                    val tint = when (attachment.type) {
                        BlockNoteAttachmentType.IMAGE -> Color(0xFF0284C7)
                        BlockNoteAttachmentType.DRAWING -> Color(0xFFF59E0B)
                        BlockNoteAttachmentType.MIND_MAP -> Color(0xFF7C3AED)
                    }
                    Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = attachment.caption.ifBlank { File(attachment.filePath).name },
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onRemoveAttachment) {
                    Icon(Icons.Default.Close, contentDescription = "Remove attachment", modifier = Modifier.size(16.dp))
                }
            }
            if ((attachment.type == BlockNoteAttachmentType.IMAGE || attachment.type == BlockNoteAttachmentType.DRAWING) &&
                File(attachment.filePath).exists()
            ) {
                val bmp = remember(attachment.filePath) {
                    runCatching {
                        val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
                        BitmapFactory.decodeFile(attachment.filePath, opts)
                    }.getOrNull()
                }
                if (bmp != null) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = attachment.caption,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(148.dp)
                            .clip(RoundedCornerShape(10.dp))
                    )
                }
            }
        }
    }
}
