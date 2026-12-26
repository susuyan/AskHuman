package com.naituw.humaninloop.webview

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.graphics.pdf.PdfRenderer
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.LruCache
import androidx.annotation.RequiresApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Controller for [PdfViewerComposable] providing page navigation, live page/count observation,
 * and text search + highlight navigation hooks (matching iOS `PDFFind`).
 */
class PdfViewerController(
    private val customTextSearcher: PdfTextSearcher? = null,
) {
    private val _pageCount = MutableStateFlow(0)
    val pageCount: StateFlow<Int> = _pageCount.asStateFlow()

    private val _currentPage = MutableStateFlow(0)
    val currentPage: StateFlow<Int> = _currentPage.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _searchMatches = MutableStateFlow<List<PdfSearchHighlight>>(emptyList())
    val searchMatches: StateFlow<List<PdfSearchHighlight>> = _searchMatches.asStateFlow()

    private val _activeMatchIndex = MutableStateFlow<Int?>(null)
    val activeMatchIndex: StateFlow<Int?> = _activeMatchIndex.asStateFlow()

    /** Hosts can hide Find when neither platform search nor a custom provider is available. */
    val supportsPdfSearch: Boolean get() = customTextSearcher != null || Build.VERSION.SDK_INT >= 35

    private var searchJob: Job? = null
    internal var matchNavigation: Job? = null
    internal var searchCaseSensitive = false
        private set

    internal var onJumpToPage: ((Int) -> Unit)? = null
    internal var onJumpToMatch: ((PdfSearchHighlight) -> Unit)? = null
    internal var onNativeSearch: (suspend (query: String, caseSensitive: Boolean) -> List<PdfSearchHighlight>)? = null
    internal var activeFile: File? = null

    internal fun updatePageCount(count: Int) {
        _pageCount.value = count.coerceAtLeast(0)
    }

    internal fun updateCurrentPage(pageIndex: Int) {
        _currentPage.value = pageIndex.coerceAtLeast(0)
    }

    fun scrollToPage(pageIndex: Int) {
        val count = _pageCount.value
        if (count <= 0) return
        val clamped = pageIndex.coerceIn(0, count - 1)
        onJumpToPage?.invoke(clamped)
    }

    /**
     * Runs PDF text search using native Android 15+ `PdfRenderer.Page.searchText` when available,
     * or delegates to [customTextSearcher] on earlier API levels.
     */
    suspend fun search(query: String, caseSensitive: Boolean = false): List<PdfSearchHighlight> = coroutineScope {
        clearSearch()
        val trimmed = query.trim()
        if (trimmed.isEmpty() || !supportsPdfSearch) return@coroutineScope emptyList()
        _searchQuery.value = trimmed
        searchCaseSensitive = caseSensitive
        // Keep a query entered during opening. The viewer replays it when the file is ready.
        val file = activeFile ?: return@coroutineScope emptyList()
        val job = coroutineContext.job
        searchJob = job
        try {
            val raw = customTextSearcher?.search(file, trimmed, caseSensitive)
                ?: onNativeSearch?.invoke(trimmed, caseSensitive).orEmpty()
            ensureActive()
            val marked = raw.mapIndexed { index, hit -> hit.copy(isCurrent = index == 0) }
            _searchMatches.value = marked
            marked.firstOrNull()?.let {
                _activeMatchIndex.value = 0
                onJumpToMatch?.invoke(it)
            }
            marked
        } finally {
            if (searchJob === job) searchJob = null
        }
    }

    fun selectMatch(index: Int) {
        val current = _searchMatches.value
        if (index !in current.indices) return
        val updated = current.mapIndexed { idx, hit ->
            if (hit.isCurrent == (idx == index)) hit else hit.copy(isCurrent = idx == index)
        }
        _searchMatches.value = updated
        _activeMatchIndex.value = index
        onJumpToMatch?.invoke(updated[index])
    }

    fun nextMatch() {
        val count = _searchMatches.value.size
        if (count <= 0) return
        val next = ((_activeMatchIndex.value ?: -1) + 1) % count
        selectMatch(next)
    }

    fun previousMatch() {
        val count = _searchMatches.value.size
        if (count <= 0) return
        val prev = ((_activeMatchIndex.value ?: 0) - 1 + count) % count
        selectMatch(prev)
    }

    fun clearSearch() {
        searchJob?.cancel()
        searchJob = null
        matchNavigation?.cancel()
        matchNavigation = null
        _searchQuery.value = ""
        _searchMatches.value = emptyList()
        _activeMatchIndex.value = null
    }
}

private data class PdfPageMetrics(val widthPoints: Int, val heightPoints: Int) {
    val aspectRatio: Float get() = widthPoints.toFloat() / heightPoints
}

private const val PDF_CACHE_BYTES = 32 * 1024 * 1024
private const val MAX_BITMAP_PIXELS = 4 * 1024 * 1024

internal fun pdfRenderWidth(viewportWidthPx: Int, scale: Float): Int {
    val bucket = (scale.coerceIn(1f, 2.5f) * 4f).roundToInt()
    return (viewportWidthPx * bucket / 4).coerceIn(120, 2800)
}

internal fun pdfMatch(page: Int, bounds: List<Rect>): PdfSearchHighlight? {
    val first = bounds.firstOrNull() ?: return null
    return PdfSearchHighlight(page, first.left, first.top, first.right, first.bottom, additionalBounds = bounds.drop(1))
}

internal fun pdfMatchesCase(text: String, start: Int, query: String): Boolean {
    // The native search can match a space across a line break.
    var i = start
    var j = 0
    while (j < query.length) {
        if (i !in text.indices) return false
        if (query[j].isWhitespace() && text[i].isWhitespace()) {
            while (j < query.length && query[j].isWhitespace()) j++
            while (i < text.length && text[i].isWhitespace()) i++
        } else if (query[j++] != text[i++]) {
            return false
        }
    }
    return true
}

private class PdfRendererHolder(private val renderer: PdfRenderer) {
    val pageCount = renderer.pageCount
    private val mutex = Mutex()
    private val metrics = ConcurrentHashMap<Int, PdfPageMetrics>()
    private val bitmapCache = object : LruCache<Pair<Int, Int>, Bitmap>(PDF_CACHE_BYTES) {
        override fun sizeOf(key: Pair<Int, Int>, value: Bitmap): Int = value.allocationByteCount
    }

    fun cachedMetrics(index: Int): PdfPageMetrics? = metrics[index]

    private suspend fun <T> withPage(index: Int, block: (PdfRenderer.Page) -> T): T = mutex.withLock {
        currentCoroutineContext().ensureActive()
        renderer.openPage(index).use { page ->
            metrics[index] = PdfPageMetrics(page.width, page.height)
            block(page)
        }
    }

    suspend fun pageMetrics(index: Int): PdfPageMetrics = metrics[index] ?: withContext(Dispatchers.IO) {
        withPage(index) { metrics.getValue(index) }
    }

    suspend fun renderPage(index: Int, targetWidthPx: Int): Bitmap = withContext(Dispatchers.IO) {
        val key = index to targetWidthPx
        bitmapCache.get(key) ?: withPage(index) { page ->
            val ratio = page.height.toFloat() / page.width
            val width = minOf(targetWidthPx, sqrt(MAX_BITMAP_PIXELS / ratio).toInt(), (4096 / ratio).toInt())
                .coerceAtLeast(1)
            val height = (width * ratio).roundToInt().coerceIn(1, 4096)
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(AndroidColor.WHITE)
            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            bitmapCache.put(key, bitmap)
            bitmap
        }
    }

    @RequiresApi(35)
    suspend fun searchNative(query: String, caseSensitive: Boolean): List<PdfSearchHighlight> =
        withContext(Dispatchers.IO) {
            val results = ArrayList<PdfSearchHighlight>()
            for (index in 0 until pageCount) {
                val context = currentCoroutineContext()
                withPage(index) { page ->
                    val matches = page.searchText(query)
                    context.ensureActive()
                    val text = if (caseSensitive && matches.isNotEmpty()) {
                        page.textContents.joinToString("") { it.text }
                    } else null
                    for (match in matches) {
                        context.ensureActive()
                        if (text != null && !pdfMatchesCase(text, match.textStartIndex, query)) continue
                        val bounds = match.bounds.map { Rect(it.left, it.top, it.right, it.bottom) }
                        pdfMatch(index, bounds)?.let(results::add)
                    }
                }
                yield()
            }
            results
        }

    suspend fun close() = mutex.withLock {
        bitmapCache.evictAll()
        renderer.close()
    }

    companion object {
        fun open(file: File): PdfRendererHolder {
            val descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            return try {
                // PdfRenderer owns the descriptor once construction succeeds.
                PdfRendererHolder(PdfRenderer(descriptor))
            } catch (error: Throwable) {
                descriptor.close()
                throw error
            }
        }
    }
}

/**
 * Native PDF viewer backed by [android.graphics.pdf.PdfRenderer] with pinch-to-zoom, pan,
 * double-tap zoom, floating page indicator pill, and text search highlight/navigation hooks.
 */
@Composable
fun PdfViewerComposable(
    file: File,
    modifier: Modifier = Modifier,
    controller: PdfViewerController = remember { PdfViewerController() },
    onFallbackExternal: ((File) -> Unit)? = null,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val listState: LazyListState = rememberLazyListState()
    val matches by controller.searchMatches.collectAsState()

    var holder by remember(file.absolutePath) { mutableStateOf<PdfRendererHolder?>(null) }
    var loadError by remember(file.absolutePath) { mutableStateOf<String?>(null) }
    var isLoading by remember(file.absolutePath) { mutableStateOf(true) }

    var zoomScale by remember(file.absolutePath) { mutableFloatStateOf(1f) }
    var panOffset by remember(file.absolutePath) { mutableStateOf(Offset.Zero) }

    LaunchedEffect(file.absolutePath, controller) {
        isLoading = true
        loadError = null
        var opened: PdfRendererHolder? = null
        try {
            try {
                withContext(Dispatchers.IO) { opened = PdfRendererHolder.open(file) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                loadError = error.localizedMessage ?: context.getString(R.string.webview_pdf_unable_to_open)
                controller.updatePageCount(0)
                isLoading = false
                return@LaunchedEffect
            }
            val document = checkNotNull(opened)
            holder = document
            controller.activeFile = file
            controller.updatePageCount(document.pageCount)
            if (Build.VERSION.SDK_INT >= 35) controller.onNativeSearch = document::searchNative
            controller.onJumpToPage = { page ->
                controller.matchNavigation?.cancel()
                launch { listState.animateScrollToItem(page) }
            }
            controller.onJumpToMatch = { hit ->
                controller.matchNavigation?.cancel()
                controller.matchNavigation = launch {
                    val metrics = document.pageMetrics(hit.pageIndex)
                    val layout = snapshotFlow { listState.layoutInfo }.first { it.visibleItemsInfo.isNotEmpty() }
                    val padding = layout.beforeContentPadding
                    val viewport = layout.viewportSize
                    val pageWidth = viewport.width - 2 * padding
                    val center = (hit.top + hit.bottom) * 0.5f * pageWidth / metrics.widthPoints
                    zoomScale = 1f
                    panOffset = Offset.Zero
                    val offset = center.roundToInt() + padding - viewport.height / 2
                    listState.scrollToItem(hit.pageIndex, offset)
                }
            }
            isLoading = false
            val pending = controller.searchQuery.value
            if (pending.isNotEmpty()) launch { controller.search(pending, controller.searchCaseSensitive) }
            awaitCancellation()
        } finally {
            if (controller.activeFile == file) {
                controller.clearSearch()
                controller.onNativeSearch = null
                controller.onJumpToPage = null
                controller.onJumpToMatch = null
                controller.activeFile = null
                controller.updatePageCount(0)
            }
            withContext(NonCancellable + Dispatchers.IO) { opened?.close() }
        }
    }

    val firstVisiblePage by remember {
        derivedStateOf { listState.firstVisibleItemIndex }
    }
    LaunchedEffect(firstVisiblePage) {
        controller.updateCurrentPage(firstVisiblePage)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceContainerLowest),
    ) {
        when {
            isLoading -> {
                CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
            }

            loadError != null || holder == null -> {
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = loadError ?: stringResource(R.string.webview_pdf_cannot_render),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (onFallbackExternal != null) {
                        Button(onClick = { onFallbackExternal(file) }) {
                            Text(stringResource(R.string.webview_pdf_open_external))
                        }
                    }
                }
            }

            else -> {
                val activeHolder = holder!!

                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(file.absolutePath) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                val nextScale = (zoomScale * zoom).coerceIn(1f, 5f)
                                zoomScale = nextScale
                                panOffset = if (nextScale <= 1.01f) {
                                    Offset.Zero
                                } else {
                                    val maxX = (size.width * (nextScale - 1f)) / 2f
                                    Offset(
                                        x = (panOffset.x + pan.x).coerceIn(-maxX, maxX),
                                        y = (panOffset.y + pan.y).coerceIn(-size.height * nextScale, size.height * nextScale),
                                    )
                                }
                            }
                        }
                        .pointerInput(file.absolutePath) {
                            detectTapGestures(
                                onDoubleTap = {
                                    if (zoomScale > 1.05f) {
                                        zoomScale = 1f
                                        panOffset = Offset.Zero
                                    } else {
                                        zoomScale = 2.5f
                                    }
                                },
                            )
                        },
                ) {
                    val viewportWidthPx = with(density) { (maxWidth - 24.dp).toPx().toInt() }.coerceAtLeast(320)
                    val renderWidthPx = pdfRenderWidth(viewportWidthPx, zoomScale)
                    val matchesByPage = remember(matches) { matches.groupBy { it.pageIndex } }

                    LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                scaleX = zoomScale
                                scaleY = zoomScale
                                translationX = panOffset.x
                                translationY = if (zoomScale > 1.01f) panOffset.y else 0f
                            },
                    ) {
                        items(
                            count = activeHolder.pageCount,
                            key = { idx -> "${file.absolutePath}:$idx" },
                        ) { pageIndex ->
                            PdfPageCard(
                                holder = activeHolder,
                                pageIndex = pageIndex,
                                renderWidthPx = renderWidthPx,
                                highlights = matchesByPage[pageIndex].orEmpty(),
                            )
                        }
                    }

                    // Floating page indicator pill (`Page X / N`).
                    if (activeHolder.pageCount > 0) {
                        Surface(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = 16.dp),
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.85f),
                            shadowElevation = 4.dp,
                        ) {
                            Text(
                                text = "${firstVisiblePage + 1} / ${activeHolder.pageCount}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.inverseOnSurface,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PdfPageCard(
    holder: PdfRendererHolder,
    pageIndex: Int,
    renderWidthPx: Int,
    highlights: List<PdfSearchHighlight>,
) {
    var bitmap by remember(holder, pageIndex) { mutableStateOf<Bitmap?>(null) }
    var metrics by remember(holder, pageIndex) { mutableStateOf(holder.cachedMetrics(pageIndex)) }

    LaunchedEffect(holder, pageIndex, renderWidthPx) {
        bitmap = holder.renderPage(pageIndex, renderWidthPx)
        metrics = holder.cachedMetrics(pageIndex)
    }

    val dimensions = metrics
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(dimensions?.aspectRatio ?: 0.77f)
            .shadow(2.dp, RoundedCornerShape(4.dp))
            .background(Color.White, RoundedCornerShape(4.dp)),
        contentAlignment = Alignment.Center,
    ) {
        val currentBitmap = bitmap
        if (currentBitmap != null) {
            Image(
                bitmap = currentBitmap.asImageBitmap(),
                contentDescription = stringResource(R.string.webview_pdf_page_cd, pageIndex + 1),
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            CircularProgressIndicator(strokeWidth = 2.dp)
        }

        if (highlights.isNotEmpty() && dimensions != null) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val sx = size.width / dimensions.widthPoints.toFloat()
                val sy = size.height / dimensions.heightPoints.toFloat()
                for (h in highlights) {
                    val color = if (h.isCurrent) {
                        Color(0xD9FF9500)
                    } else {
                        Color(0x80FFCC00)
                    }
                    for (rect in h.bounds) {
                        drawRect(
                            color = color,
                            topLeft = Offset(rect.left * sx, rect.top * sy),
                            size = Size(
                                width = (rect.width * sx).coerceAtLeast(2f),
                                height = (rect.height * sy).coerceAtLeast(2f),
                            ),
                        )
                    }
                }
            }
        }
    }
}
