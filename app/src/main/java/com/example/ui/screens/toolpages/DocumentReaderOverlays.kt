package com.example.ui.screens.toolpages

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material.icons.filled.ViewCarousel
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.model.DocumentClassifier
import com.example.data.model.FileItem
import com.example.data.processing.DocumentContentEngine
import com.example.data.processing.DocumentLoadResult
import com.example.data.processing.DocumentPageDimensions
import com.example.data.processing.DocumentPageViewMode
import com.example.data.processing.DocumentTextSection
import com.example.ui.theme.DarkPrimaryText
import com.example.ui.theme.DarkSecondaryText
import com.example.util.AppFormatting
import com.example.util.LocalAppPreferences
import kotlin.math.roundToInt

@Composable
internal fun ThumbnailContentsPage(
    loadState: DocumentLoadResult,
    currentPageIndex: Int,
    contentEngine: DocumentContentEngine,
    primaryAccent: Color,
    onSelectPage: (Int) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler {
        onClose()
    }

    val totalUnits = when (loadState) {
        is DocumentLoadResult.PdfReady -> loadState.pageCount
        is DocumentLoadResult.TextSectionsReady -> loadState.sections.size
        else -> 0
    }
    val gridState = rememberLazyGridState()

    LaunchedEffect(totalUnits) {
        if (totalUnits > 0 && currentPageIndex in 0 until totalUnits) {
            gridState.scrollToItem(currentPageIndex)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(ReaderDarkCanvasBg)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .testTag("reader_thumbnail_screen")
    ) {
        // Header Bar: "Thumbnail" + Close Button
        Surface(
            color = ReaderDarkChromeBg,
            tonalElevation = 2.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(
                            text = stringResource(R.string.documents_reader_thumbnail_title),
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            color = DarkPrimaryText,
                            modifier = Modifier.testTag("reader_thumbnail_title")
                        )
                        if (totalUnits > 0) {
                            Text(
                                text = "$totalUnits ${if (totalUnits == 1) "page" else "pages"}",
                                fontSize = 12.sp,
                                color = DarkSecondaryText
                            )
                        }
                    }

                    Surface(
                        color = ReaderDarkCardBg,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .border(0.8.dp, ReaderDarkBorder, RoundedCornerShape(12.dp))
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(onClick = onClose)
                            .testTag("reader_thumbnail_close")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = stringResource(R.string.documents_reader_close),
                                tint = DarkPrimaryText,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = stringResource(R.string.documents_reader_close),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = DarkPrimaryText
                            )
                        }
                    }
                }
                HorizontalDivider(color = ReaderDarkBorder)
            }
        }

        // Scrollable Thumbnail Grid
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 104.dp),
            state = gridState,
            contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
            modifier = Modifier
                .fillMaxSize()
                .testTag("reader_thumbnail_grid")
        ) {
            items(
                count = totalUnits,
                key = { idx -> "thumb_cell_$idx" }
            ) { pageIndex ->
                val isCurrent = pageIndex == currentPageIndex
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onSelectPage(pageIndex) }
                        .padding(2.dp)
                        .testTag("reader_thumbnail_item_${pageIndex + 1}")
                ) {
                    when (loadState) {
                        is DocumentLoadResult.PdfReady -> {
                            val dims = loadState.pageDimensions.getOrNull(pageIndex)
                                ?: DocumentPageDimensions(595f, 842f)
                            val thumbBitmap by produceState<Bitmap?>(
                                initialValue = null,
                                loadState.resolvedFile.absolutePath,
                                loadState.resolvedFile.lastModified(),
                                pageIndex
                            ) {
                                value = contentEngine.renderPdfPageThumbnail(
                                    file = loadState.resolvedFile,
                                    pageIndexZeroBased = pageIndex,
                                    targetWidthPx = 260
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(1f / dims.aspectRatio)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(ReaderPaperWhite)
                                    .border(
                                        width = if (isCurrent) 2.5.dp else 1.dp,
                                        color = if (isCurrent) primaryAccent else ReaderDarkBorder,
                                        shape = RoundedCornerShape(8.dp)
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                val bmp = thumbBitmap
                                if (bmp != null && !bmp.isRecycled) {
                                    Image(
                                        bitmap = bmp.asImageBitmap(),
                                        contentDescription = "Page ${pageIndex + 1}",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Text(
                                        text = "${pageIndex + 1}",
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = ReaderTextPaperMuted
                                    )
                                }
                            }
                        }

                        is DocumentLoadResult.TextSectionsReady -> {
                            val section: DocumentTextSection = loadState.sections[pageIndex]
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(0.72f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(ReaderTextPaperBg)
                                    .border(
                                        width = if (isCurrent) 2.5.dp else 1.dp,
                                        color = if (isCurrent) primaryAccent else ReaderDarkBorder,
                                        shape = RoundedCornerShape(8.dp)
                                    )
                                    .padding(8.dp)
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    section.heading?.takeIf { it.isNotBlank() }?.let { heading ->
                                        Text(
                                            text = heading,
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = primaryAccent,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Text(
                                        text = section.body,
                                        fontSize = 8.sp,
                                        lineHeight = 10.sp,
                                        color = ReaderTextPaperInk,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        else -> Unit
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    Text(
                        text = "${pageIndex + 1}",
                        fontSize = 13.sp,
                        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                        color = if (isCurrent) primaryAccent else DarkSecondaryText,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.testTag("reader_thumbnail_page_${pageIndex + 1}")
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReadingSettingsSheet(
    pageViewMode: DocumentPageViewMode,
    zoomScale: Float,
    brightness: Float,
    primaryAccent: Color,
    onSelectPageViewMode: (DocumentPageViewMode) -> Unit,
    onZoomChange: (Float) -> Unit,
    onResetZoom: () -> Unit,
    onBrightnessChange: (Float) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = ReaderDarkChromeBg,
        contentColor = DarkPrimaryText,
        modifier = Modifier.testTag("reader_settings_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            // 1. Page View Mode
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.documents_reader_page_view),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = DarkSecondaryText
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    PageViewOptionCard(
                        label = stringResource(R.string.documents_reader_view_normal),
                        icon = Icons.Default.ViewAgenda,
                        selected = pageViewMode == DocumentPageViewMode.NORMAL,
                        primaryAccent = primaryAccent,
                        onClick = { onSelectPageViewMode(DocumentPageViewMode.NORMAL) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("reader_view_mode_normal")
                    )
                    PageViewOptionCard(
                        label = stringResource(R.string.documents_reader_view_horizontal),
                        icon = Icons.Default.ViewCarousel,
                        selected = pageViewMode == DocumentPageViewMode.HORIZONTAL,
                        primaryAccent = primaryAccent,
                        onClick = { onSelectPageViewMode(DocumentPageViewMode.HORIZONTAL) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("reader_view_mode_horizontal")
                    )
                    PageViewOptionCard(
                        label = stringResource(R.string.documents_reader_view_double),
                        icon = Icons.AutoMirrored.Filled.MenuBook,
                        selected = pageViewMode == DocumentPageViewMode.DOUBLE,
                        primaryAccent = primaryAccent,
                        onClick = { onSelectPageViewMode(DocumentPageViewMode.DOUBLE) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("reader_view_mode_double")
                    )
                }
            }

            // 2. Zoom Controls
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.documents_reader_zoom),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = DarkSecondaryText
                )

                Surface(
                    color = ReaderDarkCardBg,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(0.8.dp, ReaderDarkBorder, RoundedCornerShape(14.dp))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = {
                                    onZoomChange((zoomScale - 0.25f).coerceAtLeast(READER_ZOOM_MIN))
                                },
                                enabled = zoomScale > READER_ZOOM_MIN + 0.01f,
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("reader_zoom_out")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ZoomOut,
                                    contentDescription = "Zoom out",
                                    tint = if (zoomScale > READER_ZOOM_MIN + 0.01f) {
                                        DarkPrimaryText
                                    } else {
                                        DarkSecondaryText.copy(alpha = 0.4f)
                                    }
                                )
                            }

                            Text(
                                text = "${(zoomScale * 100).roundToInt()}%",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = DarkPrimaryText,
                                modifier = Modifier
                                    .padding(horizontal = 12.dp)
                                    .testTag("reader_zoom_label")
                            )

                            IconButton(
                                onClick = {
                                    onZoomChange((zoomScale + 0.25f).coerceAtMost(READER_ZOOM_MAX))
                                },
                                enabled = zoomScale < READER_ZOOM_MAX - 0.01f,
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("reader_zoom_in")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ZoomIn,
                                    contentDescription = "Zoom in",
                                    tint = if (zoomScale < READER_ZOOM_MAX - 0.01f) {
                                        DarkPrimaryText
                                    } else {
                                        DarkSecondaryText.copy(alpha = 0.4f)
                                    }
                                )
                            }
                        }

                        TextButton(
                            onClick = onResetZoom,
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("reader_zoom_reset")
                        ) {
                            Text(
                                text = stringResource(R.string.documents_reader_zoom_default),
                                fontWeight = FontWeight.SemiBold,
                                color = primaryAccent
                            )
                        }
                    }
                }
            }

            // 3. Brightness Slider
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.documents_reader_brightness),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = DarkSecondaryText
                    )
                    Text(
                        text = "${(brightness * 100).roundToInt()}%",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = DarkPrimaryText,
                        modifier = Modifier.testTag("reader_settings_brightness_label")
                    )
                }

                Surface(
                    color = ReaderDarkCardBg,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(0.8.dp, ReaderDarkBorder, RoundedCornerShape(14.dp))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.WbSunny,
                            contentDescription = stringResource(R.string.documents_reader_brightness),
                            tint = primaryAccent,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Slider(
                            value = brightness,
                            onValueChange = onBrightnessChange,
                            valueRange = 0.05f..1.0f,
                            colors = SliderDefaults.colors(
                                thumbColor = primaryAccent,
                                activeTrackColor = primaryAccent,
                                inactiveTrackColor = ReaderDarkBorder
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("reader_settings_brightness_slider")
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PageViewOptionCard(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    primaryAccent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = if (selected) primaryAccent.copy(alpha = 0.22f) else ReaderDarkCardBg,
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
            .defaultMinSize(minHeight = 68.dp)
            .border(
                width = if (selected) 1.5.dp else 0.8.dp,
                color = if (selected) primaryAccent else ReaderDarkBorder,
                shape = RoundedCornerShape(14.dp)
            )
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (selected) primaryAccent else DarkPrimaryText,
                modifier = Modifier.size(22.dp)
            )
            Text(
                text = label,
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) primaryAccent else DarkPrimaryText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
internal fun DocumentReaderInfoDialog(
    item: FileItem,
    loadResult: DocumentLoadResult?,
    onDismiss: () -> Unit
) {
    val appPrefs = LocalAppPreferences.current
    val (createdMs, modifiedMs) = remember(item.path, item.modifiedTime) {
        DocumentClassifier.readCreatedAndModifiedTimes(item)
    }
    val modifiedText = AppFormatting.formatDateTime(
        modifiedMs,
        appPrefs.dateFormatPattern,
        appPrefs.is24HourTime,
        appPrefs.languageTag
    )
    val createdText = createdMs?.let {
        AppFormatting.formatDateTime(
            it,
            appPrefs.dateFormatPattern,
            appPrefs.is24HourTime,
            appPrefs.languageTag
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(R.string.documents_reader_info_title),
                fontWeight = FontWeight.Bold,
                modifier = Modifier.testTag("reader_info_dialog_title")
            )
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                ReaderInfoRow("Document name", item.name)
                ReaderInfoRow("Format", "${DocumentClassifier.getTypeLabel(item)} (${item.mimeType})")
                ReaderInfoRow("Size", "${item.formattedSize} (${item.sizeBytes} bytes)")
                ReaderInfoRow("Location", item.path)
                when (loadResult) {
                    is DocumentLoadResult.PdfReady -> {
                        ReaderInfoRow("Pages", "${loadResult.pageCount}")
                        if (loadResult.title.isNotBlank() && loadResult.title != item.name.substringBeforeLast('.')) {
                            ReaderInfoRow("PDF Title", loadResult.title)
                        }
                        if (loadResult.author != "Unknown") {
                            ReaderInfoRow("Author", loadResult.author)
                        }
                    }
                    is DocumentLoadResult.TextSectionsReady -> {
                        ReaderInfoRow("Sections", "${loadResult.sections.size}")
                        loadResult.author?.takeIf { it.isNotBlank() }?.let {
                            ReaderInfoRow("Author", it)
                        }
                    }
                    else -> Unit
                }
                if (createdText != null) {
                    ReaderInfoRow("Date created", createdText)
                }
                ReaderInfoRow("Date modified", modifiedText)
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("reader_info_close_button")
            ) {
                Text(stringResource(R.string.action_ok))
            }
        }
    )
}

@Composable
private fun ReaderInfoRow(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
