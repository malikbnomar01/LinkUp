package com.example.ui.screens.toolpages

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.processing.DocumentContentEngine
import com.example.data.processing.DocumentLoadResult
import com.example.data.processing.DocumentPageDimensions
import com.example.data.processing.DocumentPageViewMode
import com.example.data.processing.DocumentTextSection
import com.example.data.processing.ToolResult
import kotlinx.coroutines.flow.distinctUntilChanged
import java.io.File
import kotlin.math.abs

internal const val READER_ZOOM_MIN = 0.75f
internal const val READER_ZOOM_MAX = 3.0f
internal const val READER_DEFAULT_BRIGHTNESS = 0.85f

internal val ReaderDarkCanvasBg = Color(0xFF030914)
internal val ReaderDarkChromeBg = Color(0xFF081224)
internal val ReaderDarkCardBg = Color(0xFF0F203D)
internal val ReaderDarkBorder = Color(0xFF1E3A8A).copy(alpha = 0.42f)
internal val ReaderPaperWhite = Color.White
internal val ReaderTextPaperBg = Color(0xFFFCFDFF)
internal val ReaderTextPaperInk = Color(0xFF0F172A)
internal val ReaderTextPaperMuted = Color(0xFF475569)

internal data class ReaderNavigationCommand(
    val pageIndex: Int,
    val scrollOffsetPx: Int = 0,
    val nonce: Long = System.nanoTime()
)

@Composable
internal fun DocumentReaderViewportHost(
    loadState: DocumentLoadResult,
    pageViewMode: DocumentPageViewMode,
    currentPageIndex: Int,
    initialScrollOffsetPx: Int,
    zoomScale: Float,
    brightness: Float,
    navigationCommand: ReaderNavigationCommand?,
    contentEngine: DocumentContentEngine,
    primaryAccent: Color,
    onPageChanged: (pageIndex: Int, scrollOffsetPx: Int, isScrolling: Boolean) -> Unit,
    onZoomCommit: (Float) -> Unit,
    onToggleFullScreen: () -> Unit,
    onUserInteraction: () -> Unit,
    modifier: Modifier = Modifier
) {
    var activePinchMultiplier by remember(pageViewMode) { mutableFloatStateOf(1f) }
    val previewZoom = (zoomScale * activePinchMultiplier).coerceIn(READER_ZOOM_MIN, READER_ZOOM_MAX)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ReaderDarkCanvasBg)
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = {
                        onToggleFullScreen()
                    }
                )
            }
            .pointerInput(zoomScale) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    var pinchActive = false
                    var accumulatedZoom = 1f
                    do {
                        val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                        val pressedCount = event.changes.count { it.pressed }
                        if (pressedCount >= 2) {
                            pinchActive = true
                            onUserInteraction()
                            val zoomChange = event.calculateZoom()
                            if (abs(zoomChange - 1f) > 0.002f) {
                                accumulatedZoom = (accumulatedZoom * zoomChange).coerceIn(0.4f, 4.0f)
                                activePinchMultiplier = accumulatedZoom
                            }
                            event.changes.forEach { change ->
                                if (change.positionChanged() || change.pressed) {
                                    change.consume()
                                }
                            }
                        } else if (pinchActive) {
                            break
                        }
                    } while (event.changes.any { it.pressed })

                    if (pinchActive) {
                        val finalScale = (zoomScale * accumulatedZoom)
                            .coerceIn(READER_ZOOM_MIN, READER_ZOOM_MAX)
                        activePinchMultiplier = 1f
                        onZoomCommit(finalScale)
                    }
                }
            }
            .graphicsLayer {
                if (abs(activePinchMultiplier - 1f) > 0.005f) {
                    val ratio = previewZoom / zoomScale.coerceAtLeast(0.1f)
                    scaleX = ratio
                    scaleY = ratio
                }
            }
            .testTag("reader_document_viewport")
    ) {
        when (loadState) {
            is DocumentLoadResult.PdfReady -> {
                when (pageViewMode) {
                    DocumentPageViewMode.NORMAL -> {
                        PdfNormalVerticalViewport(
                            pdfReady = loadState,
                            initialPageIndex = currentPageIndex,
                            initialScrollOffsetPx = initialScrollOffsetPx,
                            zoomScale = zoomScale,
                            navigationCommand = navigationCommand,
                            contentEngine = contentEngine,
                            primaryAccent = primaryAccent,
                            onPageChanged = onPageChanged,
                            onUserInteraction = onUserInteraction
                        )
                    }

                    DocumentPageViewMode.HORIZONTAL -> {
                        PdfHorizontalPagerViewport(
                            pdfReady = loadState,
                            initialPageIndex = currentPageIndex,
                            zoomScale = zoomScale,
                            navigationCommand = navigationCommand,
                            contentEngine = contentEngine,
                            primaryAccent = primaryAccent,
                            onPageChanged = { idx, scrolling -> onPageChanged(idx, 0, scrolling) },
                            onUserInteraction = onUserInteraction
                        )
                    }

                    DocumentPageViewMode.DOUBLE -> {
                        PdfDoubleBookViewport(
                            pdfReady = loadState,
                            initialPageIndex = currentPageIndex,
                            zoomScale = zoomScale,
                            navigationCommand = navigationCommand,
                            contentEngine = contentEngine,
                            primaryAccent = primaryAccent,
                            onPageChanged = { idx, scrolling -> onPageChanged(idx, 0, scrolling) },
                            onUserInteraction = onUserInteraction
                        )
                    }
                }
            }

            is DocumentLoadResult.TextSectionsReady -> {
                when (pageViewMode) {
                    DocumentPageViewMode.NORMAL -> {
                        TextNormalVerticalViewport(
                            textReady = loadState,
                            initialPageIndex = currentPageIndex,
                            initialScrollOffsetPx = initialScrollOffsetPx,
                            zoomScale = zoomScale,
                            navigationCommand = navigationCommand,
                            primaryAccent = primaryAccent,
                            onPageChanged = onPageChanged,
                            onUserInteraction = onUserInteraction
                        )
                    }

                    DocumentPageViewMode.HORIZONTAL -> {
                        TextHorizontalPagerViewport(
                            textReady = loadState,
                            initialPageIndex = currentPageIndex,
                            zoomScale = zoomScale,
                            navigationCommand = navigationCommand,
                            primaryAccent = primaryAccent,
                            onPageChanged = { idx, scrolling -> onPageChanged(idx, 0, scrolling) },
                            onUserInteraction = onUserInteraction
                        )
                    }

                    DocumentPageViewMode.DOUBLE -> {
                        TextDoubleBookViewport(
                            textReady = loadState,
                            initialPageIndex = currentPageIndex,
                            zoomScale = zoomScale,
                            navigationCommand = navigationCommand,
                            primaryAccent = primaryAccent,
                            onPageChanged = { idx, scrolling -> onPageChanged(idx, 0, scrolling) },
                            onUserInteraction = onUserInteraction
                        )
                    }
                }
            }

            else -> Unit
        }

        // Subtle brightness veil that leaves default (0.85f+) at 100% original colors
        val veilAlpha = ((READER_DEFAULT_BRIGHTNESS - brightness) * 0.72f).coerceIn(0f, 0.62f)
        if (veilAlpha > 0.005f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = veilAlpha))
                    .testTag("reader_brightness_veil")
            )
        }
    }
}

@Composable
private fun PdfNormalVerticalViewport(
    pdfReady: DocumentLoadResult.PdfReady,
    initialPageIndex: Int,
    initialScrollOffsetPx: Int,
    zoomScale: Float,
    navigationCommand: ReaderNavigationCommand?,
    contentEngine: DocumentContentEngine,
    primaryAccent: Color,
    onPageChanged: (Int, Int, Boolean) -> Unit,
    onUserInteraction: () -> Unit
) {
    val density = LocalDensity.current
    val horizontalScrollState = rememberScrollState()
    val safeInitial = initialPageIndex.coerceIn(0, (pdfReady.pageCount - 1).coerceAtLeast(0))
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = safeInitial,
        initialFirstVisibleItemScrollOffset = initialScrollOffsetPx.coerceAtLeast(0)
    )

    LaunchedEffect(zoomScale) {
        if (zoomScale <= 1.01f) {
            horizontalScrollState.scrollTo(0)
        }
    }

    LaunchedEffect(navigationCommand?.nonce) {
        val cmd = navigationCommand ?: return@LaunchedEffect
        val target = cmd.pageIndex.coerceIn(0, (pdfReady.pageCount - 1).coerceAtLeast(0))
        listState.scrollToItem(target, cmd.scrollOffsetPx.coerceAtLeast(0))
    }

    LaunchedEffect(listState, pdfReady.resolvedFile.absolutePath) {
        snapshotFlow {
            Triple(
                listState.firstVisibleItemIndex,
                listState.firstVisibleItemScrollOffset,
                listState.isScrollInProgress
            )
        }
            .distinctUntilChanged()
            .collect { (idx, offset, scrolling) ->
                if (scrolling) onUserInteraction()
                onPageChanged(idx, offset, scrolling)
            }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .testTag("reader_pdf_viewport")
    ) {
        val perfProfile = com.example.util.LocalDevicePerformanceProfile.current
        val viewportWidthDp = maxWidth
        val effectiveScale = zoomScale.coerceIn(READER_ZOOM_MIN, READER_ZOOM_MAX)
        val horizontalPadding = 12.dp
        val contentWidthDp = (viewportWidthDp * effectiveScale).coerceAtLeast(viewportWidthDp)
        val maxRenderWidth = perfProfile.pdfMaxRenderWidthPx.coerceIn(720, 2200)
        val renderWidthPx = with(density) {
            (contentWidthDp.toPx() * 1.25f).toInt().coerceIn(560, maxRenderWidth)
        }

        // Prefetch only the visible page and nearby neighbors without loading the entire PDF.
        val prefetchWindow = if (perfProfile.isLowRam || perfProfile.isUnderMemoryPressure) 1 else 2
        LaunchedEffect(listState.firstVisibleItemIndex, pdfReady.resolvedFile.absolutePath, renderWidthPx) {
            val current = listState.firstVisibleItemIndex
            val start = (current - prefetchWindow).coerceAtLeast(0)
            val end = (current + prefetchWindow).coerceAtMost((pdfReady.pageCount - 1).coerceAtLeast(0))
            for (idx in start..end) {
                contentEngine.renderPdfPage(pdfReady.resolvedFile, idx, renderWidthPx)
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (effectiveScale > 1.01f) {
                        Modifier.horizontalScroll(horizontalScrollState)
                    } else {
                        Modifier
                    }
                )
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .width(contentWidthDp)
                    .fillMaxHeight()
                    .testTag("reader_pdf_pages_list"),
                contentPadding = PaddingValues(
                    start = horizontalPadding,
                    end = horizontalPadding,
                    top = 74.dp,
                    bottom = 124.dp
                ),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                items(
                    count = pdfReady.pageCount,
                    key = { idx -> "${pdfReady.resolvedFile.absolutePath}:normal:$idx" }
                ) { pageIndex ->
                    val dims = pdfReady.pageDimensions.getOrNull(pageIndex)
                        ?: DocumentPageDimensions(595f, 842f)
                    PdfLazyPageCard(
                        pdfFile = pdfReady.resolvedFile,
                        pageIndex = pageIndex,
                        totalPages = pdfReady.pageCount,
                        aspectRatio = dims.aspectRatio,
                        renderWidthPx = renderWidthPx,
                        contentEngine = contentEngine,
                        primaryAccent = primaryAccent,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

@Composable
private fun PdfHorizontalPagerViewport(
    pdfReady: DocumentLoadResult.PdfReady,
    initialPageIndex: Int,
    zoomScale: Float,
    navigationCommand: ReaderNavigationCommand?,
    contentEngine: DocumentContentEngine,
    primaryAccent: Color,
    onPageChanged: (Int, Boolean) -> Unit,
    onUserInteraction: () -> Unit
) {
    val density = LocalDensity.current
    val safeInitial = initialPageIndex.coerceIn(0, (pdfReady.pageCount - 1).coerceAtLeast(0))
    val pagerState = rememberPagerState(
        initialPage = safeInitial,
        pageCount = { pdfReady.pageCount }
    )

    LaunchedEffect(navigationCommand?.nonce) {
        val cmd = navigationCommand ?: return@LaunchedEffect
        val target = cmd.pageIndex.coerceIn(0, (pdfReady.pageCount - 1).coerceAtLeast(0))
        if (pagerState.currentPage != target) {
            pagerState.scrollToPage(target)
        }
    }

    LaunchedEffect(pagerState, pdfReady.resolvedFile.absolutePath) {
        snapshotFlow { pagerState.currentPage to pagerState.isScrollInProgress }
            .distinctUntilChanged()
            .collect { (page, scrolling) ->
                if (scrolling) onUserInteraction()
                onPageChanged(page, scrolling)
            }
    }

    HorizontalPager(
        state = pagerState,
        beyondViewportPageCount = 1,
        modifier = Modifier
            .fillMaxSize()
            .testTag("reader_pdf_horizontal_pager")
    ) { pageIndex ->
        val dims = pdfReady.pageDimensions.getOrNull(pageIndex)
            ?: DocumentPageDimensions(595f, 842f)
        val hScroll = rememberScrollState()
        val vScroll = rememberScrollState()
        val effectiveScale = zoomScale.coerceIn(READER_ZOOM_MIN, READER_ZOOM_MAX)

        LaunchedEffect(effectiveScale) {
            if (effectiveScale <= 1.01f) {
                hScroll.scrollTo(0)
                vScroll.scrollTo(0)
            }
        }

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 72.dp),
            contentAlignment = Alignment.Center
        ) {
            val basePageWidth = min(maxWidth, maxHeight / dims.aspectRatio).coerceAtLeast(60.dp)
            val scaledWidth = basePageWidth * effectiveScale
            val renderWidthPx = with(density) {
                (scaledWidth.toPx() * 1.25f).toInt().coerceIn(560, 2800)
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (effectiveScale > 1.01f) Modifier.horizontalScroll(hScroll) else Modifier)
                    .then(if (effectiveScale > 1.01f) Modifier.verticalScroll(vScroll) else Modifier),
                contentAlignment = Alignment.Center
            ) {
                PdfLazyPageCard(
                    pdfFile = pdfReady.resolvedFile,
                    pageIndex = pageIndex,
                    totalPages = pdfReady.pageCount,
                    aspectRatio = dims.aspectRatio,
                    renderWidthPx = renderWidthPx,
                    contentEngine = contentEngine,
                    primaryAccent = primaryAccent,
                    modifier = Modifier.width(scaledWidth)
                )
            }
        }
    }
}

@Composable
private fun PdfDoubleBookViewport(
    pdfReady: DocumentLoadResult.PdfReady,
    initialPageIndex: Int,
    zoomScale: Float,
    navigationCommand: ReaderNavigationCommand?,
    contentEngine: DocumentContentEngine,
    primaryAccent: Color,
    onPageChanged: (Int, Boolean) -> Unit,
    onUserInteraction: () -> Unit
) {
    val density = LocalDensity.current
    val spreadCount = ((pdfReady.pageCount + 1) / 2).coerceAtLeast(1)
    val safeInitialSpread = (initialPageIndex / 2).coerceIn(0, spreadCount - 1)
    val pagerState = rememberPagerState(
        initialPage = safeInitialSpread,
        pageCount = { spreadCount }
    )

    LaunchedEffect(navigationCommand?.nonce) {
        val cmd = navigationCommand ?: return@LaunchedEffect
        val targetSpread = (cmd.pageIndex / 2).coerceIn(0, spreadCount - 1)
        if (pagerState.currentPage != targetSpread) {
            pagerState.scrollToPage(targetSpread)
        }
    }

    LaunchedEffect(pagerState, pdfReady.resolvedFile.absolutePath) {
        snapshotFlow { pagerState.currentPage to pagerState.isScrollInProgress }
            .distinctUntilChanged()
            .collect { (spread, scrolling) ->
                if (scrolling) onUserInteraction()
                onPageChanged((spread * 2).coerceIn(0, (pdfReady.pageCount - 1).coerceAtLeast(0)), scrolling)
            }
    }

    HorizontalPager(
        state = pagerState,
        beyondViewportPageCount = 1,
        modifier = Modifier
            .fillMaxSize()
            .testTag("reader_pdf_double_pager")
    ) { spreadIndex ->
        val leftIdx = spreadIndex * 2
        val rightIdx = leftIdx + 1
        val leftDims = pdfReady.pageDimensions.getOrNull(leftIdx) ?: DocumentPageDimensions(595f, 842f)
        val rightDims = pdfReady.pageDimensions.getOrNull(rightIdx) ?: leftDims
        val effectiveScale = zoomScale.coerceIn(READER_ZOOM_MIN, READER_ZOOM_MAX)
        val hScroll = rememberScrollState()
        val vScroll = rememberScrollState()

        LaunchedEffect(effectiveScale) {
            if (effectiveScale <= 1.01f) {
                hScroll.scrollTo(0)
                vScroll.scrollTo(0)
            }
        }

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 10.dp, vertical = 72.dp),
            contentAlignment = Alignment.Center
        ) {
            val spineGap = 6.dp
            val maxSingleWidth = ((maxWidth - spineGap) / 2f).coerceAtLeast(60.dp)
            val maxAspect = maxOf(leftDims.aspectRatio, rightDims.aspectRatio)
            val baseSingleWidth = min(maxSingleWidth, maxHeight / maxAspect).coerceAtLeast(60.dp)
            val scaledSingleWidth = baseSingleWidth * effectiveScale
            val renderWidthPx = with(density) {
                (scaledSingleWidth.toPx() * 1.25f).toInt().coerceIn(420, 2000)
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (effectiveScale > 1.01f) Modifier.horizontalScroll(hScroll) else Modifier)
                    .then(if (effectiveScale > 1.01f) Modifier.verticalScroll(vScroll) else Modifier),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(spineGap),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PdfLazyPageCard(
                        pdfFile = pdfReady.resolvedFile,
                        pageIndex = leftIdx,
                        totalPages = pdfReady.pageCount,
                        aspectRatio = leftDims.aspectRatio,
                        renderWidthPx = renderWidthPx,
                        contentEngine = contentEngine,
                        primaryAccent = primaryAccent,
                        cornerRadius = 6.dp,
                        modifier = Modifier.width(scaledSingleWidth)
                    )

                    if (rightIdx < pdfReady.pageCount) {
                        PdfLazyPageCard(
                            pdfFile = pdfReady.resolvedFile,
                            pageIndex = rightIdx,
                            totalPages = pdfReady.pageCount,
                            aspectRatio = rightDims.aspectRatio,
                            renderWidthPx = renderWidthPx,
                            contentEngine = contentEngine,
                            primaryAccent = primaryAccent,
                            cornerRadius = 6.dp,
                            modifier = Modifier.width(scaledSingleWidth)
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .width(scaledSingleWidth)
                                .aspectRatio(1f / leftDims.aspectRatio)
                                .clip(RoundedCornerShape(6.dp))
                                .background(ReaderDarkChromeBg.copy(alpha = 0.45f))
                                .border(0.5.dp, ReaderDarkBorder, RoundedCornerShape(6.dp))
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun PdfLazyPageCard(
    pdfFile: File,
    pageIndex: Int,
    totalPages: Int,
    aspectRatio: Float,
    renderWidthPx: Int,
    contentEngine: DocumentContentEngine,
    primaryAccent: Color,
    cornerRadius: Dp = 8.dp,
    modifier: Modifier = Modifier
) {
    val pageState by produceState<ToolResult<Bitmap>?>(
        initialValue = null,
        pdfFile.absolutePath,
        pdfFile.lastModified(),
        pageIndex,
        renderWidthPx
    ) {
        value = contentEngine.renderPdfPage(pdfFile, pageIndex, renderWidthPx)
    }

    Surface(
        shape = RoundedCornerShape(cornerRadius),
        color = ReaderPaperWhite,
        shadowElevation = 4.dp,
        modifier = modifier
            .aspectRatio(1f / aspectRatio)
            .border(
                width = 0.5.dp,
                color = ReaderDarkBorder,
                shape = RoundedCornerShape(cornerRadius)
            )
            .testTag("reader_pdf_page_${pageIndex + 1}")
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            when (val res = pageState) {
                null -> {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CircularProgressIndicator(
                            color = primaryAccent,
                            modifier = Modifier.size(26.dp),
                            strokeWidth = 2.5.dp
                        )
                        Text(
                            text = stringResource(R.string.doc_reader_page_slash_fmt, pageIndex + 1, totalPages),
                            fontSize = 11.sp,
                            color = ReaderTextPaperMuted
                        )
                    }
                }

                is ToolResult.Success -> {
                    if (!res.data.isRecycled) {
                        Image(
                            bitmap = res.data.asImageBitmap(),
                            contentDescription = stringResource(R.string.doc_reader_page_of_fmt, pageIndex + 1, totalPages),
                            contentScale = ContentScale.FillWidth,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }

                is ToolResult.Error -> {
                    Text(
                        text = res.message,
                        fontSize = 12.sp,
                        color = Color(0xFFDC2626),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun TextNormalVerticalViewport(
    textReady: DocumentLoadResult.TextSectionsReady,
    initialPageIndex: Int,
    initialScrollOffsetPx: Int,
    zoomScale: Float,
    navigationCommand: ReaderNavigationCommand?,
    primaryAccent: Color,
    onPageChanged: (Int, Int, Boolean) -> Unit,
    onUserInteraction: () -> Unit
) {
    val safeInitial = initialPageIndex.coerceIn(0, (textReady.sections.size - 1).coerceAtLeast(0))
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = safeInitial,
        initialFirstVisibleItemScrollOffset = initialScrollOffsetPx.coerceAtLeast(0)
    )

    LaunchedEffect(navigationCommand?.nonce) {
        val cmd = navigationCommand ?: return@LaunchedEffect
        val target = cmd.pageIndex.coerceIn(0, (textReady.sections.size - 1).coerceAtLeast(0))
        listState.scrollToItem(target, cmd.scrollOffsetPx.coerceAtLeast(0))
    }

    LaunchedEffect(listState, textReady.resolvedFile.absolutePath) {
        snapshotFlow {
            Triple(
                listState.firstVisibleItemIndex,
                listState.firstVisibleItemScrollOffset,
                listState.isScrollInProgress
            )
        }
            .distinctUntilChanged()
            .collect { (idx, offset, scrolling) ->
                if (scrolling) onUserInteraction()
                onPageChanged(idx, offset, scrolling)
            }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .testTag("reader_text_sections_list"),
        contentPadding = PaddingValues(
            start = 14.dp,
            end = 14.dp,
            top = 74.dp,
            bottom = 124.dp
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items(
            count = textReady.sections.size,
            key = { index -> "${textReady.resolvedFile.absolutePath}:text:$index" }
        ) { idx ->
            TextSectionPaperCard(
                section = textReady.sections[idx],
                zoomScale = zoomScale,
                primaryAccent = primaryAccent,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun TextHorizontalPagerViewport(
    textReady: DocumentLoadResult.TextSectionsReady,
    initialPageIndex: Int,
    zoomScale: Float,
    navigationCommand: ReaderNavigationCommand?,
    primaryAccent: Color,
    onPageChanged: (Int, Boolean) -> Unit,
    onUserInteraction: () -> Unit
) {
    val safeInitial = initialPageIndex.coerceIn(0, (textReady.sections.size - 1).coerceAtLeast(0))
    val pagerState = rememberPagerState(
        initialPage = safeInitial,
        pageCount = { textReady.sections.size.coerceAtLeast(1) }
    )

    LaunchedEffect(navigationCommand?.nonce) {
        val cmd = navigationCommand ?: return@LaunchedEffect
        val target = cmd.pageIndex.coerceIn(0, (textReady.sections.size - 1).coerceAtLeast(0))
        if (pagerState.currentPage != target) {
            pagerState.scrollToPage(target)
        }
    }

    LaunchedEffect(pagerState, textReady.resolvedFile.absolutePath) {
        snapshotFlow { pagerState.currentPage to pagerState.isScrollInProgress }
            .distinctUntilChanged()
            .collect { (page, scrolling) ->
                if (scrolling) onUserInteraction()
                onPageChanged(page, scrolling)
            }
    }

    HorizontalPager(
        state = pagerState,
        beyondViewportPageCount = 1,
        modifier = Modifier
            .fillMaxSize()
            .testTag("reader_text_horizontal_pager")
    ) { idx ->
        val section = textReady.sections.getOrNull(idx) ?: return@HorizontalPager
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp, vertical = 74.dp)
                .verticalScroll(rememberScrollState()),
            contentAlignment = Alignment.TopCenter
        ) {
            TextSectionPaperCard(
                section = section,
                zoomScale = zoomScale,
                primaryAccent = primaryAccent,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun TextDoubleBookViewport(
    textReady: DocumentLoadResult.TextSectionsReady,
    initialPageIndex: Int,
    zoomScale: Float,
    navigationCommand: ReaderNavigationCommand?,
    primaryAccent: Color,
    onPageChanged: (Int, Boolean) -> Unit,
    onUserInteraction: () -> Unit
) {
    val spreadCount = ((textReady.sections.size + 1) / 2).coerceAtLeast(1)
    val safeInitialSpread = (initialPageIndex / 2).coerceIn(0, spreadCount - 1)
    val pagerState = rememberPagerState(
        initialPage = safeInitialSpread,
        pageCount = { spreadCount }
    )

    LaunchedEffect(navigationCommand?.nonce) {
        val cmd = navigationCommand ?: return@LaunchedEffect
        val targetSpread = (cmd.pageIndex / 2).coerceIn(0, spreadCount - 1)
        if (pagerState.currentPage != targetSpread) {
            pagerState.scrollToPage(targetSpread)
        }
    }

    LaunchedEffect(pagerState, textReady.resolvedFile.absolutePath) {
        snapshotFlow { pagerState.currentPage to pagerState.isScrollInProgress }
            .distinctUntilChanged()
            .collect { (spread, scrolling) ->
                if (scrolling) onUserInteraction()
                onPageChanged((spread * 2).coerceIn(0, (textReady.sections.size - 1).coerceAtLeast(0)), scrolling)
            }
    }

    HorizontalPager(
        state = pagerState,
        beyondViewportPageCount = 1,
        modifier = Modifier
            .fillMaxSize()
            .testTag("reader_text_double_pager")
    ) { spreadIdx ->
        val leftIdx = spreadIdx * 2
        val rightIdx = leftIdx + 1
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 10.dp, vertical = 74.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .verticalScroll(rememberScrollState())
            ) {
                textReady.sections.getOrNull(leftIdx)?.let { sec ->
                    TextSectionPaperCard(
                        section = sec,
                        zoomScale = (zoomScale * 0.88f).coerceIn(READER_ZOOM_MIN, READER_ZOOM_MAX),
                        primaryAccent = primaryAccent,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .verticalScroll(rememberScrollState())
            ) {
                val rightSec = textReady.sections.getOrNull(rightIdx)
                if (rightSec != null) {
                    TextSectionPaperCard(
                        section = rightSec,
                        zoomScale = (zoomScale * 0.88f).coerceIn(READER_ZOOM_MIN, READER_ZOOM_MAX),
                        primaryAccent = primaryAccent,
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    Spacer(modifier = Modifier.fillMaxSize())
                }
            }
        }
    }
}

@Composable
private fun TextSectionPaperCard(
    section: DocumentTextSection,
    zoomScale: Float,
    primaryAccent: Color,
    modifier: Modifier = Modifier
) {
    val clampedScale = zoomScale.coerceIn(READER_ZOOM_MIN, READER_ZOOM_MAX)
    val fontSizeSp = (14.5f * clampedScale).sp
    val lineHeightSp = (22f * clampedScale).sp

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = ReaderTextPaperBg,
        shadowElevation = 3.dp,
        modifier = modifier
            .border(
                width = 0.5.dp,
                color = ReaderDarkBorder,
                shape = RoundedCornerShape(10.dp)
            )
            .testTag("reader_text_section_${section.index + 1}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            section.heading?.takeIf { it.isNotBlank() }?.let { heading ->
                Text(
                    text = heading,
                    fontSize = (fontSizeSp.value + 2f).sp,
                    fontWeight = FontWeight.Bold,
                    color = primaryAccent
                )
            }
            Text(
                text = section.body,
                fontSize = fontSizeSp,
                lineHeight = lineHeightSp,
                color = ReaderTextPaperInk
            )
        }
    }
}
