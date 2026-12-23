package com.example.ui.screens.toolpages

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.example.R
import com.example.data.model.FileItem
import com.example.data.processing.DocumentContentEngine
import com.example.data.processing.DocumentLoadResult
import com.example.data.processing.DocumentPageViewMode
import com.example.data.processing.DocumentReadingProgress
import com.example.data.processing.DocumentReadingProgressStore
import com.example.data.processing.ToolResult
import com.example.ui.components.FileDestinationMode
import com.example.ui.components.FileDestinationPickerDialog
import com.example.ui.components.FileRenameDialog
import com.example.ui.theme.DarkPrimaryText
import com.example.ui.theme.DarkSecondaryText
import com.example.util.LocalAppPreferences
import com.example.util.ShareActionResult
import com.example.util.ShareHelper
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

private tailrec fun Context.findHostActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findHostActivity()
    else -> null
}

@Composable
fun FullScreenDocumentReader(
    document: FileItem,
    isFavorite: Boolean,
    contentEngine: DocumentContentEngine,
    progressStore: DocumentReadingProgressStore,
    onToggleFavorite: (FileItem) -> Unit,
    onRenameDocument: suspend (FileItem, String) -> ToolResult<FileItem>,
    onMoveDocument: suspend (FileItem, String) -> ToolResult<FileItem>,
    getQuickFolders: () -> List<File>,
    listSubdirectories: suspend (String) -> List<File>,
    onCreateFolder: suspend (String, String) -> File?,
    onShowMessage: (String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val unifiedShareHandler = com.example.ui.components.LocalUnifiedShareHandler.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val appPrefs = LocalAppPreferences.current
    val primaryAccent = appPrefs.accentColor

    var activeDoc by remember(document.path) { mutableStateOf(document) }
    var loadState by remember(document.path) { mutableStateOf<DocumentLoadResult?>(null) }
    var isLoading by remember(document.path) { mutableStateOf(true) }
    var reloadNonce by remember { mutableIntStateOf(0) }

    val initialProgress = remember(activeDoc.path) {
        progressStore.loadProgress(activeDoc.path) ?: DocumentReadingProgress()
    }
    var currentPageIndex by remember(activeDoc.path) { mutableIntStateOf(initialProgress.pageIndex) }
    var currentScrollOffsetPx by remember(activeDoc.path) { mutableIntStateOf(initialProgress.scrollOffsetPx) }
    var zoomScale by remember(activeDoc.path) {
        mutableFloatStateOf(initialProgress.zoomScale.coerceIn(READER_ZOOM_MIN, READER_ZOOM_MAX))
    }
    var fitToWidth by remember(activeDoc.path) { mutableStateOf(initialProgress.fitToWidth) }
    var pageViewMode by remember(activeDoc.path) { mutableStateOf(initialProgress.pageViewMode) }
    var brightness by rememberSaveable(activeDoc.path) { mutableFloatStateOf(READER_DEFAULT_BRIGHTNESS) }

    var showThumbnails by remember(activeDoc.path) { mutableStateOf(false) }
    var showSettingsSheet by remember(activeDoc.path) { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var showMoveDialog by remember { mutableStateOf(false) }
    var showInfoDialog by remember { mutableStateOf(false) }

    var isFullScreenReading by remember(activeDoc.path) { mutableStateOf(false) }
    var lastInteractionNonce by remember { mutableLongStateOf(0L) }
    var restoredPositionForPath by remember(activeDoc.path) { mutableStateOf<String?>(null) }
    var navigationCommand by remember { mutableStateOf<ReaderNavigationCommand?>(null) }

    fun markUserInteraction() {
        lastInteractionNonce++
    }

    LaunchedEffect(activeDoc.path, activeDoc.modifiedTime, reloadNonce) {
        isLoading = true
        loadState = contentEngine.inspectAndLoad(activeDoc)
        isLoading = false
    }

    val totalUnits = when (val state = loadState) {
        is DocumentLoadResult.PdfReady -> state.pageCount
        is DocumentLoadResult.TextSectionsReady -> state.sections.size
        else -> 0
    }

    LaunchedEffect(loadState, activeDoc.path) {
        val loaded = loadState
        if ((loaded is DocumentLoadResult.PdfReady || loaded is DocumentLoadResult.TextSectionsReady) &&
            restoredPositionForPath != activeDoc.path &&
            totalUnits > 0
        ) {
            val saved = progressStore.loadProgress(activeDoc.path)
            if (saved != null) {
                val targetIndex = saved.pageIndex.coerceIn(0, (totalUnits - 1).coerceAtLeast(0))
                currentPageIndex = targetIndex
                currentScrollOffsetPx = saved.scrollOffsetPx.coerceAtLeast(0)
                zoomScale = saved.zoomScale.coerceIn(READER_ZOOM_MIN, READER_ZOOM_MAX)
                fitToWidth = saved.fitToWidth
                pageViewMode = saved.pageViewMode
                navigationCommand = ReaderNavigationCommand(targetIndex, currentScrollOffsetPx)
            } else {
                currentPageIndex = 0
                currentScrollOffsetPx = 0
                navigationCommand = ReaderNavigationCommand(0, 0)
            }
            restoredPositionForPath = activeDoc.path
        }
    }

    fun persistCurrentProgress(
        pageIdx: Int = currentPageIndex,
        offsetPx: Int = currentScrollOffsetPx
    ) {
        if (totalUnits <= 0) return
        progressStore.saveProgress(
            activeDoc.path,
            DocumentReadingProgress(
                pageIndex = pageIdx.coerceIn(0, totalUnits - 1),
                scrollOffsetPx = offsetPx.coerceAtLeast(0),
                zoomScale = zoomScale,
                fitToWidth = fitToWidth,
                pageViewMode = pageViewMode,
                updatedAtMs = System.currentTimeMillis()
            )
        )
    }

    LaunchedEffect(zoomScale, fitToWidth, pageViewMode, activeDoc.path, totalUnits) {
        if (totalUnits > 0 && restoredPositionForPath == activeDoc.path) {
            persistCurrentProgress()
        }
    }

    // Apply window reading brightness while keeping original value for restoration
    val hostWindow = remember(context) { context.findHostActivity()?.window }
    val initialWindowBrightness = remember(hostWindow) {
        hostWindow?.attributes?.screenBrightness ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
    }

    LaunchedEffect(brightness, hostWindow) {
        if (hostWindow != null) {
            runCatching {
                val lp = hostWindow.attributes
                lp.screenBrightness = brightness.coerceIn(0.05f, 1.0f)
                hostWindow.attributes = lp
            }
        }
    }

    // Automatic full-screen reading after 3 seconds of inactivity
    val isOverlayOpen = showThumbnails || showSettingsSheet || showMoreMenu ||
        showRenameDialog || showMoveDialog || showInfoDialog

    LaunchedEffect(isFullScreenReading, lastInteractionNonce, isOverlayOpen, isLoading, totalUnits) {
        if (!isFullScreenReading && !isOverlayOpen && !isLoading && totalUnits > 0) {
            delay(3_000L)
            isFullScreenReading = true
        }
    }

    // Immersive system bars toggle when entering/exiting full-screen reading mode
    DisposableEffect(isFullScreenReading, hostWindow, view) {
        if (hostWindow != null && !view.isInEditMode) {
            runCatching {
                val controller = WindowCompat.getInsetsController(hostWindow, view)
                controller.systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                if (isFullScreenReading) {
                    controller.hide(WindowInsetsCompat.Type.systemBars())
                } else {
                    controller.show(WindowInsetsCompat.Type.systemBars())
                }
            }
        }
        onDispose { }
    }

    DisposableEffect(activeDoc.path, hostWindow, view) {
        onDispose {
            persistCurrentProgress()
            if (hostWindow != null && !view.isInEditMode) {
                runCatching {
                    val lp = hostWindow.attributes
                    lp.screenBrightness = initialWindowBrightness
                    hostWindow.attributes = lp
                    WindowCompat.getInsetsController(hostWindow, view)
                        .show(WindowInsetsCompat.Type.systemBars())
                }
            }
        }
    }

    BackHandler(enabled = !showThumbnails) {
        if (showSettingsSheet) {
            showSettingsSheet = false
            markUserInteraction()
        } else {
            persistCurrentProgress()
            scope.launch { contentEngine.closeActivePdf() }
            onClose()
        }
    }

    fun launchOpenWithAnotherApp() {
        val file = (loadState as? DocumentLoadResult.PdfReady)?.resolvedFile
            ?: (loadState as? DocumentLoadResult.TextSectionsReady)?.resolvedFile
            ?: File(activeDoc.path)
        if (file.exists()) {
            when (val res = ShareHelper.openFileExternal(context, file)) {
                is ShareActionResult.Launched -> Unit
                is ShareActionResult.Failure -> onShowMessage(res.error)
            }
        } else if (!activeDoc.contentUriString.isNullOrBlank()) {
            try {
                val uri = Uri.parse(activeDoc.contentUriString)
                val mime = activeDoc.mimeType.takeIf { it.isNotBlank() && it != "application/octet-stream" } ?: "*/*"
                val intent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, mime)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(Intent.createChooser(intent, context.getString(R.string.doc_reader_open_title_fmt, activeDoc.name)))
            } catch (_: Exception) {
                onShowMessage(context.getString(R.string.doc_reader_no_app_err_fmt, activeDoc.name))
            }
        } else {
            onShowMessage(context.getString(R.string.doc_reader_inaccessible_err_fmt, activeDoc.name))
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ReaderDarkCanvasBg)
            .testTag("full_screen_document_reader")
    ) {
        // Document Viewport Layer (Always fills entire screen so toggling full-screen never shifts pages)
        when {
            isLoading -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("reader_loading_state"),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator(color = primaryAccent)
                        Text(
                            text = stringResource(R.string.doc_reader_loading_fmt, activeDoc.name),
                            fontSize = 13.sp,
                            color = DarkSecondaryText
                        )
                    }
                }
            }

            loadState is DocumentLoadResult.PdfReady || loadState is DocumentLoadResult.TextSectionsReady -> {
                val activeLoadState = loadState
                if (activeLoadState != null) {
                    DocumentReaderViewportHost(
                        loadState = activeLoadState,
                        pageViewMode = pageViewMode,
                        currentPageIndex = currentPageIndex,
                        initialScrollOffsetPx = currentScrollOffsetPx,
                        zoomScale = zoomScale,
                        brightness = brightness,
                        navigationCommand = navigationCommand,
                        contentEngine = contentEngine,
                        primaryAccent = primaryAccent,
                        onPageChanged = { idx, offsetPx, scrolling ->
                            currentPageIndex = idx
                            currentScrollOffsetPx = offsetPx
                            if (!scrolling && totalUnits > 0 && restoredPositionForPath == activeDoc.path) {
                                persistCurrentProgress(idx, offsetPx)
                            }
                        },
                        onZoomCommit = { updatedZoom ->
                            zoomScale = updatedZoom
                            fitToWidth = kotlin.math.abs(updatedZoom - 1f) < 0.02f
                            markUserInteraction()
                        },
                        onToggleFullScreen = {
                            isFullScreenReading = !isFullScreenReading
                            markUserInteraction()
                        },
                        onUserInteraction = { markUserInteraction() }
                    )
                }
            }

            loadState is DocumentLoadResult.UnsupportedOrError -> {
                val err = loadState as DocumentLoadResult.UnsupportedOrError
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp)
                        .testTag("reader_error_state"),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(64.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.error.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.ErrorOutline,
                                contentDescription = stringResource(R.string.doc_reader_error_desc),
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(34.dp)
                            )
                        }
                        Text(
                            text = err.message,
                            fontSize = 14.sp,
                            color = DarkPrimaryText,
                            textAlign = TextAlign.Center
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            if (err.canOpenExternal && File(activeDoc.path).exists()) {
                                Button(
                                    onClick = { launchOpenWithAnotherApp() },
                                    colors = ButtonDefaults.buttonColors(containerColor = primaryAccent),
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("reader_error_open_external_button")
                                ) {
                                    Text(
                                        text = stringResource(R.string.documents_reader_menu_open_external),
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                            OutlinedButton(
                                onClick = { reloadNonce++ },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                            ) {
                                Text(stringResource(R.string.action_retry), color = DarkPrimaryText)
                            }
                        }
                    }
                }
            }
        }

        // Top Navigation Bar (Auto-hides in Full-Screen Reading mode)
        AnimatedVisibility(
            visible = !isFullScreenReading || isLoading || loadState is DocumentLoadResult.UnsupportedOrError,
            enter = fadeIn(tween(220)) + slideInVertically(tween(220)) { -it },
            exit = fadeOut(tween(200)) + slideOutVertically(tween(200)) { -it },
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            Surface(
                color = ReaderDarkChromeBg.copy(alpha = 0.94f),
                tonalElevation = 4.dp,
                shadowElevation = 6.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("reader_top_bar")
            ) {
                Column(modifier = Modifier.windowInsetsPadding(WindowInsets.statusBars)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = {
                                persistCurrentProgress()
                                scope.launch { contentEngine.closeActivePdf() }
                                onClose()
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("reader_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.action_back),
                                tint = DarkPrimaryText
                            )
                        }

                        Text(
                            text = activeDoc.name,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = DarkPrimaryText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 6.dp)
                                .testTag("reader_title")
                        )

                        Box {
                            IconButton(
                                onClick = {
                                    markUserInteraction()
                                    showMoreMenu = true
                                },
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("reader_more_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.MoreVert,
                                    contentDescription = stringResource(R.string.doc_reader_options_desc),
                                    tint = DarkPrimaryText
                                )
                            }

                            DropdownMenu(
                                expanded = showMoreMenu,
                                onDismissRequest = {
                                    showMoreMenu = false
                                    markUserInteraction()
                                },
                                modifier = Modifier.background(ReaderDarkChromeBg)
                            ) {
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = stringResource(R.string.documents_reader_menu_share),
                                            color = DarkPrimaryText,
                                            fontWeight = FontWeight.Medium
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Default.Share,
                                            contentDescription = null,
                                            tint = primaryAccent
                                        )
                                    },
                                    onClick = {
                                        showMoreMenu = false
                                        markUserInteraction()
                                        if (unifiedShareHandler != null) {
                                            unifiedShareHandler(listOf(activeDoc))
                                        } else {
                                            when (val res = ShareHelper.shareFiles(context, listOf(activeDoc))) {
                                                is ShareActionResult.Launched -> onShowMessage(res.message)
                                                is ShareActionResult.Failure -> onShowMessage(res.error)
                                            }
                                        }
                                    },
                                    modifier = Modifier.testTag("reader_menu_share")
                                )

                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = stringResource(R.string.documents_reader_menu_rename),
                                            color = DarkPrimaryText,
                                            fontWeight = FontWeight.Medium
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Default.DriveFileRenameOutline,
                                            contentDescription = null,
                                            tint = DarkSecondaryText
                                        )
                                    },
                                    onClick = {
                                        showMoreMenu = false
                                        markUserInteraction()
                                        showRenameDialog = true
                                    },
                                    modifier = Modifier.testTag("reader_menu_rename")
                                )

                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = stringResource(R.string.documents_reader_menu_move),
                                            color = DarkPrimaryText,
                                            fontWeight = FontWeight.Medium
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.DriveFileMove,
                                            contentDescription = null,
                                            tint = DarkSecondaryText
                                        )
                                    },
                                    onClick = {
                                        showMoreMenu = false
                                        markUserInteraction()
                                        showMoveDialog = true
                                    },
                                    modifier = Modifier.testTag("reader_menu_move")
                                )

                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = if (isFavorite) {
                                                stringResource(R.string.documents_reader_menu_remove_favorite)
                                            } else {
                                                stringResource(R.string.documents_reader_menu_add_favorite)
                                            },
                                            color = DarkPrimaryText,
                                            fontWeight = FontWeight.Medium
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = if (isFavorite) Icons.Default.Star else Icons.Outlined.StarBorder,
                                            contentDescription = null,
                                            tint = if (isFavorite) Color(0xFFF59E0B) else DarkSecondaryText
                                        )
                                    },
                                    onClick = {
                                        showMoreMenu = false
                                        markUserInteraction()
                                        onToggleFavorite(activeDoc)
                                    },
                                    modifier = Modifier.testTag("reader_menu_favorite")
                                )

                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = stringResource(R.string.documents_reader_menu_open_external),
                                            color = DarkPrimaryText,
                                            fontWeight = FontWeight.Medium
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                            contentDescription = null,
                                            tint = DarkSecondaryText
                                        )
                                    },
                                    onClick = {
                                        showMoreMenu = false
                                        markUserInteraction()
                                        launchOpenWithAnotherApp()
                                    },
                                    modifier = Modifier.testTag("reader_menu_open_external")
                                )

                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = stringResource(R.string.documents_reader_menu_info),
                                            color = DarkPrimaryText,
                                            fontWeight = FontWeight.Medium
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Default.Info,
                                            contentDescription = null,
                                            tint = DarkSecondaryText
                                        )
                                    },
                                    onClick = {
                                        showMoreMenu = false
                                        markUserInteraction()
                                        showInfoDialog = true
                                    },
                                    modifier = Modifier.testTag("reader_menu_info")
                                )
                            }
                        }
                    }
                    HorizontalDivider(color = ReaderDarkBorder)
                }
            }
        }

        // Bottom Controls Overlay: Page Indicator Pill + [Contents | Brightness Slider | Settings]
        AnimatedVisibility(
            visible = !isFullScreenReading && !isLoading && totalUnits > 0,
            enter = fadeIn(tween(220)) + slideInVertically(tween(220)) { it },
            exit = fadeOut(tween(200)) + slideOutVertically(tween(200)) { it },
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Surface(
                    color = ReaderDarkChromeBg.copy(alpha = 0.88f),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .padding(bottom = 8.dp)
                        .border(0.8.dp, ReaderDarkBorder, RoundedCornerShape(16.dp))
                ) {
                    Text(
                        text = "${(currentPageIndex + 1).coerceIn(1, totalUnits)} / $totalUnits",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = DarkPrimaryText,
                        modifier = Modifier
                            .padding(horizontal = 12.dp, vertical = 4.dp)
                            .testTag("reader_page_indicator")
                    )
                }

                Surface(
                    color = ReaderDarkChromeBg.copy(alpha = 0.94f),
                    tonalElevation = 4.dp,
                    shadowElevation = 8.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("reader_controls_bar")
                ) {
                    Column(modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars)) {
                        HorizontalDivider(color = ReaderDarkBorder)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            BottomReaderActionButton(
                                icon = Icons.Default.GridView,
                                label = stringResource(R.string.documents_reader_contents),
                                onClick = {
                                    markUserInteraction()
                                    showThumbnails = true
                                },
                                modifier = Modifier.testTag("reader_contents_button")
                            )

                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(ReaderDarkCardBg.copy(alpha = 0.72f))
                                    .border(0.6.dp, ReaderDarkBorder, RoundedCornerShape(14.dp))
                                    .padding(horizontal = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.WbSunny,
                                    contentDescription = stringResource(R.string.documents_reader_brightness),
                                    tint = primaryAccent,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Slider(
                                    value = brightness,
                                    onValueChange = { value ->
                                        brightness = value.coerceIn(0.05f, 1.0f)
                                        markUserInteraction()
                                    },
                                    valueRange = 0.05f..1.0f,
                                    colors = SliderDefaults.colors(
                                        thumbColor = primaryAccent,
                                        activeTrackColor = primaryAccent,
                                        inactiveTrackColor = ReaderDarkBorder
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(38.dp)
                                        .testTag("reader_brightness_slider")
                                )
                            }

                            BottomReaderActionButton(
                                icon = Icons.Default.Tune,
                                label = stringResource(R.string.documents_reader_settings),
                                onClick = {
                                    markUserInteraction()
                                    showSettingsSheet = true
                                },
                                modifier = Modifier.testTag("reader_settings_button")
                            )
                        }
                    }
                }
            }
        }

        // Separate Full-Screen "Thumbnail" Contents Page
        val currentLoadState = loadState
        AnimatedVisibility(
            visible = showThumbnails &&
                (currentLoadState is DocumentLoadResult.PdfReady || currentLoadState is DocumentLoadResult.TextSectionsReady),
            enter = fadeIn(tween(220)) + slideInVertically(tween(240)) { it / 6 },
            exit = fadeOut(tween(180)) + slideOutVertically(tween(200)) { it / 6 }
        ) {
            if (currentLoadState != null) {
                ThumbnailContentsPage(
                    loadState = currentLoadState,
                    currentPageIndex = currentPageIndex,
                    contentEngine = contentEngine,
                    primaryAccent = primaryAccent,
                    onSelectPage = { selectedPage ->
                        showThumbnails = false
                        currentPageIndex = selectedPage
                        currentScrollOffsetPx = 0
                        navigationCommand = ReaderNavigationCommand(selectedPage, 0)
                        persistCurrentProgress(selectedPage, 0)
                        markUserInteraction()
                    },
                    onClose = {
                        showThumbnails = false
                        markUserInteraction()
                    }
                )
            }
        }
    }

    // Reading Settings Sheet (Page View: Normal / Horizontal / Double, Zoom, Brightness)
    if (showSettingsSheet) {
        ReadingSettingsSheet(
            pageViewMode = pageViewMode,
            zoomScale = zoomScale,
            brightness = brightness,
            primaryAccent = primaryAccent,
            onSelectPageViewMode = { newMode ->
                pageViewMode = newMode
                navigationCommand = ReaderNavigationCommand(currentPageIndex, 0)
                markUserInteraction()
            },
            onZoomChange = { updatedZoom ->
                zoomScale = updatedZoom.coerceIn(READER_ZOOM_MIN, READER_ZOOM_MAX)
                fitToWidth = kotlin.math.abs(zoomScale - 1f) < 0.02f
                markUserInteraction()
            },
            onResetZoom = {
                zoomScale = 1f
                fitToWidth = true
                markUserInteraction()
            },
            onBrightnessChange = { updatedBrightness ->
                brightness = updatedBrightness.coerceIn(0.05f, 1.0f)
                markUserInteraction()
            },
            onDismiss = {
                showSettingsSheet = false
                markUserInteraction()
            }
        )
    }

    if (showRenameDialog) {
        FileRenameDialog(
            file = activeDoc,
            primaryAccent = primaryAccent,
            titleText = stringResource(R.string.documents_rename_title),
            onDismiss = {
                showRenameDialog = false
                markUserInteraction()
            },
            onConfirmRename = { newName ->
                showRenameDialog = false
                markUserInteraction()
                scope.launch {
                    when (val res = onRenameDocument(activeDoc, newName)) {
                        is ToolResult.Success -> activeDoc = res.data
                        is ToolResult.Error -> onShowMessage(res.message)
                    }
                }
            }
        )
    }

    if (showMoveDialog) {
        FileDestinationPickerDialog(
            file = activeDoc,
            mode = FileDestinationMode.MOVE,
            primaryAccent = primaryAccent,
            getQuickFolders = getQuickFolders,
            listSubdirectories = listSubdirectories,
            onCreateFolder = onCreateFolder,
            onDismiss = {
                showMoveDialog = false
                markUserInteraction()
            },
            onConfirmDestination = { destPath ->
                showMoveDialog = false
                markUserInteraction()
                scope.launch {
                    when (val res = onMoveDocument(activeDoc, destPath)) {
                        is ToolResult.Success -> activeDoc = res.data
                        is ToolResult.Error -> onShowMessage(res.message)
                    }
                }
            }
        )
    }

    if (showInfoDialog) {
        DocumentReaderInfoDialog(
            item = activeDoc,
            loadResult = loadState,
            onDismiss = {
                showInfoDialog = false
                markUserInteraction()
            }
        )
    }
}

@Composable
private fun BottomReaderActionButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .defaultMinSize(minWidth = 60.dp, minHeight = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = DarkPrimaryText,
            modifier = Modifier.size(21.dp)
        )
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = DarkPrimaryText,
            maxLines = 1
        )
    }
}
