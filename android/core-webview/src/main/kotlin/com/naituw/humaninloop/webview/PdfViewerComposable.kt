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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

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

    internal var onJumpToPage: ((Int) -> Unit)? = null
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
    suspend fun search(query: String, caseSensitive: Boolean = false): List<PdfSearchHighlight> {
        val trimmed = query.trim()
        _searchQuery.value = trimmed
        if (trimmed.isEmpty()) {
            clearSearch()
            return emptyList()
        }
        val file = activeFile
        val rawMatches = when {
            customTextSearcher != null && file != null ->
                customTextSearcher.search(file, trimmed, caseSensitive)

            onNativeSearch != null ->
                onNativeSearch!!.invoke(trimmed, caseSensitive)

            else -> emptyList()
        }
        if (rawMatches.isEmpty()) {
            _searchMatches.value = emptyList()
            _activeMatchIndex.value = null
            return emptyList()
        }
        val marked = rawMatches.mapIndexed { idx, h -> h.copy(isCurrent = idx == 0) }
        _searchMatches.value = marked
        _activeMatchIndex.value = 0
        scrollToPage(marked.first().pageIndex)
        return marked
    }

    fun selectMatch(index: Int) {
        val current = _searchMatches.value
        if (index !in current.indices) return
        val updated = current.mapIndexed { idx, h -> h.copy(isCurrent = idx == index) }
        _searchMatches.value = updated
        _activeMatchIndex.value = index
        scrollToPage(updated[index].pageIndex)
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
        _searchQuery.value = ""
        _searchMatches.value = emptyList()
        _activeMatchIndex.value = null
    }
}

private data class PdfPageMetrics(
    val index: Int,
    val widthPoints: Int,
    val heightPoints: Int,
) {
    val aspectRatio: Float
        get() = if (heightPoints > 0) widthPoints.toFloat() / heightPoints.toFloat() else 0.77f
}

private class PdfRendererHolder(
    val file: File,
    val descriptor: ParcelFileDescriptor,
    val renderer: PdfRenderer,
    val pageMetrics: List<PdfPageMetrics>,
) {
    val mutex = Mutex()
    val bitmapCache = object : LruCache<String, Bitmap>(12) {
        override fun entryRemoved(evicted: Boolean, key: String?, oldValue: Bitmap?, newValue: Bitmap?) {
            // Compose ImageBitmap may still reference recently evicted bitmaps for a frame; let GC reclaim.
        }
    }

    suspend fun renderPage(pageIndex: Int, targetWidthPx: Int): Bitmap? = withContext(Dispatchers.IO) {
        val safeWidth = targetWidthPx.coerceIn(120, 2800)
        val cacheKey = "$pageIndex@$safeWidth"
        bitmapCache.get(cacheKey)?.let { return@withContext it }

        mutex.withLock {
            bitmapCache.get(cacheKey)?.let { return@withLock it }
            if (pageIndex !in 0 until renderer.pageCount) return@withLock null
            renderer.openPage(pageIndex).use { page ->
                val aspect = if (page.width > 0) page.height.toFloat() / page.width.toFloat() else 1.29f
                val targetHeight = (safeWidth * aspect).toInt().coerceIn(120, 4096)
                val bitmap = Bitmap.createBitmap(safeWidth, targetHeight, Bitmap.Config.ARGB_8888)
                bitmap.eraseColor(AndroidColor.WHITE)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                bitmapCache.put(cacheKey, bitmap)
                bitmap
            }
        }
    }

    suspend fun searchNative(query: String): List<PdfSearchHighlight> = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT < 35) return@withContext emptyList()
        mutex.withLock {
            searchPagesApi35(renderer, query)
        }
    }

    fun close() {
        bitmapCache.evictAll()
        runCatching { renderer.close() }
        runCatching { descriptor.close() }
    }
}

@RequiresApi(35)
private fun searchPagesApi35(renderer: PdfRenderer, query: String): List<PdfSearchHighlight> {
    val out = ArrayList<PdfSearchHighlight>()
    for (pageIdx in 0 until renderer.pageCount) {
        renderer.openPage(pageIdx).use { page ->
            val matches = page.searchText(query)
            for (match in matches) {
                for (rect in match.bounds) {
                    out.add(
                        PdfSearchHighlight(
                            pageIndex = pageIdx,
                            left = rect.left,
                            top = rect.top,
                            right = rect.right,
                            bottom = rect.bottom,
                        ),
                    )
                }
            }
        }
    }
    return out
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
    val coroutineScope = rememberCoroutineScope()
    val listState: LazyListState = rememberLazyListState()
    val matches by controller.searchMatches.collectAsState()

    var holder by remember(file.absolutePath) { mutableStateOf<PdfRendererHolder?>(null) }
    var loadError by remember(file.absolutePath) { mutableStateOf<String?>(null) }
    var isLoading by remember(file.absolutePath) { mutableStateOf(true) }

    var zoomScale by remember(file.absolutePath) { mutableFloatStateOf(1f) }
    var panOffset by remember(file.absolutePath) { mutableStateOf(Offset.Zero) }

    LaunchedEffect(file.absolutePath) {
        isLoading = true
        loadError = null
        val opened = withContext(Dispatchers.IO) {
            runCatching {
                val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                try {
                    val renderer = PdfRenderer(pfd)
                    val metrics = ArrayList<PdfPageMetrics>(renderer.pageCount)
                    for (i in 0 until renderer.pageCount) {
                        renderer.openPage(i).use { page ->
                            metrics.add(PdfPageMetrics(i, page.width, page.height))
                        }
                    }
                    PdfRendererHolder(file, pfd, renderer, metrics)
                } catch (t: Throwable) {
                    runCatching { pfd.close() }
                    throw t
                }
            }
        }
        opened.onSuccess { h ->
            holder = h
            controller.activeFile = file
            controller.updatePageCount(h.pageMetrics.size)
            controller.onNativeSearch = { query, _ -> h.searchNative(query) }
            controller.onJumpToPage = { idx ->
                coroutineScope.launch { listState.animateScrollToItem(idx) }
            }
            isLoading = false
        }.onFailure { err ->
            loadError = err.localizedMessage ?: context.getString(R.string.webview_pdf_unable_to_open)
            controller.updatePageCount(0)
            isLoading = false
        }
    }

    DisposableEffect(holder) {
        val currentHolder = holder
        onDispose {
            if (controller.activeFile == currentHolder?.file) {
                controller.onNativeSearch = null
                controller.onJumpToPage = null
            }
            currentHolder?.close()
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
                val density = LocalDensity.current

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
                    val renderWidthPx = (viewportWidthPx * zoomScale.coerceAtMost(2.5f)).toInt()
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
                            count = activeHolder.pageMetrics.size,
                            key = { idx -> "${file.absolutePath}:$idx" },
                        ) { pageIndex ->
                            val metrics = activeHolder.pageMetrics[pageIndex]
                            PdfPageCard(
                                holder = activeHolder,
                                metrics = metrics,
                                renderWidthPx = renderWidthPx,
                                highlights = matchesByPage[pageIndex].orEmpty(),
                            )
                        }
                    }

                    // Floating page indicator pill (`Page X / N`).
                    if (activeHolder.pageMetrics.isNotEmpty()) {
                        Surface(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = 16.dp),
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.85f),
                            shadowElevation = 4.dp,
                        ) {
                            Text(
                                text = "${firstVisiblePage + 1} / ${activeHolder.pageMetrics.size}",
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
    metrics: PdfPageMetrics,
    renderWidthPx: Int,
    highlights: List<PdfSearchHighlight>,
) {
    var bitmap by remember(holder.file.absolutePath, metrics.index) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(holder, metrics.index, renderWidthPx) {
        bitmap = holder.renderPage(metrics.index, renderWidthPx)
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(metrics.aspectRatio)
            .shadow(2.dp, RoundedCornerShape(4.dp))
            .background(Color.White, RoundedCornerShape(4.dp)),
        contentAlignment = Alignment.Center,
    ) {
        val currentBitmap = bitmap
        if (currentBitmap != null) {
            Image(
                bitmap = currentBitmap.asImageBitmap(),
                contentDescription = stringResource(R.string.webview_pdf_page_cd, metrics.index + 1),
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            CircularProgressIndicator(strokeWidth = 2.dp)
        }

        if (highlights.isNotEmpty() && metrics.widthPoints > 0 && metrics.heightPoints > 0) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val sx = size.width / metrics.widthPoints.toFloat()
                val sy = size.height / metrics.heightPoints.toFloat()
                for (h in highlights) {
                    val color = if (h.isCurrent) {
                        Color(0xD9FF9500)
                    } else {
                        Color(0x80FFCC00)
                    }
                    drawRect(
                        color = color,
                        topLeft = Offset(h.left * sx, h.top * sy),
                        size = Size(
                            width = ((h.right - h.left) * sx).coerceAtLeast(2f),
                            height = ((h.bottom - h.top) * sy).coerceAtLeast(2f),
                        ),
                    )
                }
            }
        }
    }
}
