package com.naituw.humaninloop.feature.history

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.MailOutline
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import com.naituw.humaninloop.webview.LineRange as WebLineRange
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.naituw.humaninloop.design.AHCard
import com.naituw.humaninloop.design.AHChip
import com.naituw.humaninloop.design.AskHumanSpacing
import com.naituw.humaninloop.design.AskHumanTextStyles
import com.naituw.humaninloop.design.AskHumanTheme
import com.naituw.humaninloop.design.EmptyStateView
import com.naituw.humaninloop.design.ReadableWidthContainer
import com.naituw.humaninloop.design.ShimmerText
import com.naituw.humaninloop.design.markdown.NativeMarkdownView
import com.naituw.humaninloop.engine.AppStore
import com.naituw.humaninloop.engine.BackendException
import com.naituw.humaninloop.engine.RemoteBackend
import com.naituw.humaninloop.protocol.AssetRef
import com.naituw.humaninloop.protocol.SessionExchange
import com.naituw.humaninloop.protocol.SessionNoteReplyDelivery
import com.naituw.humaninloop.protocol.SessionQuestion
import com.naituw.humaninloop.webview.WebLinkTarget
import com.naituw.humaninloop.webview.WebMarkdownCallbacks
import com.naituw.humaninloop.webview.WebMarkdownView
import com.naituw.humaninloop.webview.WideBlockItem
import com.naituw.humaninloop.webview.WideBlockViewerDialog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.io.File
import com.naituw.humaninloop.design.R as DesignR
import com.naituw.humaninloop.feature.history.R as HistoryR

private const val FOLDED_QUESTION_LIMIT = 2

private enum class Hydration { LOADING, LOADED, FAILED }

/**
 * Modal bottom sheet presenting [SessionHistoryView] to browse all past exchanges in the same
 * Agent session with 8/page pagination (`backend.sessionHistory`) and per-exchange detail
 * hydration (`backend.sessionExchange`).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SessionHistorySheet(
    macId: String,
    agentKey: String,
    sessionTitle: String?,
    backend: RemoteBackend,
    onDismiss: () -> Unit,
    store: AppStore? = null,
    initialBeforeMs: Long = System.currentTimeMillis() + 60_000L,
    onOpenTodoRef: (macId: String, todoId: String) -> Unit = { _, _ -> },
    onOpenLink: (url: String) -> Unit = { _ -> },
) {
    val colors = AskHumanTheme.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.groupedBackground,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 360.dp, max = 760.dp)
                .navigationBarsPadding(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = AskHumanSpacing.pageMargin, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(DesignR.string.session_history),
                        color = colors.heading,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!sessionTitle.isNullOrBlank()) {
                        Text(
                            text = sessionTitle,
                            color = colors.secondaryForeground,
                            style = AskHumanTextStyles.footnote,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(DesignR.string.close),
                        tint = colors.secondaryForeground,
                    )
                }
            }

            SessionHistoryView(
                macId = macId,
                agentKey = agentKey,
                backend = backend,
                store = store,
                initialBeforeMs = initialBeforeMs,
                onOpenTodoRef = onOpenTodoRef,
                onOpenLink = onOpenLink,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            )
        }
    }
}

/**
 * Embeddable scrollable session exchange browser powered by `backend.sessionHistory`
 * (`Wire.SESSION_HISTORY_PAGE = 8` items per page) and `backend.sessionExchange`.
 */
@Composable
fun SessionHistoryView(
    macId: String,
    agentKey: String,
    backend: RemoteBackend,
    modifier: Modifier = Modifier,
    store: AppStore? = null,
    initialBeforeMs: Long = System.currentTimeMillis() + 60_000L,
    chronologicalOrder: Boolean = false,
    onOpenTodoRef: (macId: String, todoId: String) -> Unit = { _, _ -> },
    onOpenLink: (url: String) -> Unit = { _ -> },
) {
    val colors = AskHumanTheme.colors
    val scope = rememberCoroutineScope()

    var pageState by remember(macId, agentKey) { mutableStateOf(SessionHistoryPageState()) }
    val expandedIds = remember(macId, agentKey) { mutableStateMapOf<String, Boolean>() }
    val hydration = remember(macId, agentKey) { mutableStateMapOf<String, Hydration>() }
    var attachment by remember(macId, agentKey) { mutableStateOf<Pair<AssetRef, WebLineRange?>?>(null) }
    val hydratedPictures = remember(macId, agentKey) { mutableStateMapOf<String, File>() }

    var activeGalleryExchange by remember { mutableStateOf<SessionExchange?>(null) }
    var tappedPicture by remember { mutableStateOf<AssetRef?>(null) }
    var activeWideBlock by remember { mutableStateOf<WideBlockItem?>(null) }
    var activeWideBlockExchange by remember { mutableStateOf<SessionExchange?>(null) }

    val cantReachMsg = stringResource(DesignR.string.cant_reach_the_computer)

    fun loadNextPage() {
        if (pageState.isLoading || pageState.reachedStart) return
        val (beforeMs, beforeId) = pageState.nextCursor(initialBeforeMs)
        pageState = pageState.copy(isLoading = true, errorMessage = null)
        scope.launch {
            try {
                val page = backend.sessionHistory(
                    macId = macId,
                    agentKey = agentKey,
                    beforeMs = beforeMs,
                    beforeId = beforeId,
                    limit = SessionHistoryPageState.PAGE_SIZE,
                )
                pageState = pageState.mergePage(page)
                if (page.titleHistory.isNotEmpty()) {
                    store?.reloadHistoryAndTimelines()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Exception) {
                val msg = when (err) {
                    is BackendException.MacOffline,
                    is BackendException.TimedOut,
                    -> cantReachMsg
                    else -> err.message?.takeIf { it.isNotBlank() } ?: cantReachMsg
                }
                pageState = pageState.copy(
                    isLoading = false,
                    errorMessage = msg,
                    hasLoadedOnce = true,
                )
            }
        }
    }

    fun hydrateExchangeIfNeeded(exchange: SessionExchange) {
        val id = exchange.id
        if (hydration[id] == Hydration.LOADING || hydration[id] == Hydration.LOADED) return
        hydration[id] = Hydration.LOADING
        scope.launch {
            try {
                val detail = backend.sessionExchange(macId, id)
                if (detail == null) {
                    hydration[id] = Hydration.FAILED
                } else {
                    pageState = pageState.replaceExchange(detail)
                    hydration[id] = Hydration.LOADED
                }
            } catch (error: BackendException) {
                hydration[id] = Hydration.FAILED
            }
        }
    }

    LaunchedEffect(macId, agentKey) {
        if (!pageState.hasLoadedOnce && !pageState.isLoading) {
            loadNextPage()
        }
    }

    val displayedItems = remember(pageState.items, chronologicalOrder) {
        if (chronologicalOrder) pageState.items.asReversed() else pageState.items
    }

    Box(modifier = modifier.fillMaxSize()) {
        when {
            pageState.items.isEmpty() && pageState.isLoading -> {
                Row(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(24.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.History,
                        contentDescription = null,
                        tint = colors.secondaryForeground,
                        modifier = Modifier.size(18.dp),
                    )
                    ShimmerText(
                        text = stringResource(DesignR.string.loading_history),
                        style = AskHumanTextStyles.footnote,
                    )
                }
            }

            pageState.items.isEmpty() && pageState.errorMessage != null -> {
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(AskHumanSpacing.pageMargin),
                ) {
                    SessionHistoryErrorBanner(
                        message = pageState.errorMessage ?: cantReachMsg,
                        onRetry = { loadNextPage() },
                    )
                }
            }

            pageState.items.isEmpty() && pageState.reachedStart -> {
                EmptyStateView(
                    title = stringResource(DesignR.string.no_earlier_records),
                    description = stringResource(HistoryR.string.history_no_session_exchanges),
                    icon = Icons.Rounded.History,
                    modifier = Modifier.align(Alignment.Center),
                )
            }

            else -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        horizontal = AskHumanSpacing.pageMargin,
                        vertical = 12.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (chronologicalOrder) {
                        item(key = "session-history-top-footer") {
                            ReadableWidthContainer {
                                SessionHistoryPaginationFooter(
                                    state = pageState,
                                    onLoadMore = { loadNextPage() },
                                )
                            }
                        }
                    }

                    items(items = displayedItems, key = { it.id }) { exchange ->
                        val isExpanded = expandedIds[exchange.id] == true
                        ReadableWidthContainer {
                            SessionExchangeCard(
                                exchange = exchange,
                                macId = macId,
                                expanded = isExpanded,
                                loading = hydration[exchange.id] == Hydration.LOADING,
                                onRetry = if (hydration[exchange.id] == Hydration.FAILED) {
                                    { hydrateExchangeIfNeeded(exchange) }
                                } else null,
                                onFileClick = { file, range -> attachment = file to range },
                                hydratedFilesByAssetId = hydratedPictures,
                                onToggleExpand = {
                                    val next = !isExpanded
                                    expandedIds[exchange.id] = next
                                    if (next) hydrateExchangeIfNeeded(exchange)
                                },
                                onPictureClick = { picture ->
                                    activeGalleryExchange = exchange
                                    tappedPicture = picture
                                },
                                onOpenWideBlock = { block ->
                                    activeWideBlockExchange = exchange
                                    activeWideBlock = block
                                },
                                onOpenTodoRef = onOpenTodoRef,
                                onOpenLink = onOpenLink,
                            )
                        }
                    }

                    if (!chronologicalOrder) {
                        item(key = "session-history-bottom-footer") {
                            ReadableWidthContainer {
                                SessionHistoryPaginationFooter(
                                    state = pageState,
                                    onLoadMore = { loadNextPage() },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    attachment?.let { (file, range) ->
        HistoryAttachmentViewerDialog(
            macId = macId,
            asset = file,
            backend = backend,
            highlightedLines = range,
            onDismiss = { attachment = null },
            onOpenTodoRef = onOpenTodoRef,
            onOpenLink = onOpenLink,
        )
    }

    val galleryExchange = activeGalleryExchange
    if (galleryExchange != null && tappedPicture != null) {
        val pictures = remember(galleryExchange) { HistoryPictures(galleryExchange) }
        val readonlyMarks = remember(galleryExchange.attachmentAnnotations) {
            HistoryListLogic.readonlyWebImageMarksByAssetId(galleryExchange.attachmentAnnotations)
        }
        HistoryPictureGalleryHost(
            macId = macId,
            pictures = (pictures.all + listOfNotNull(tappedPicture)).distinctBy { it.assetId },
            tapped = tappedPicture,
            backend = backend,
            readonlyMarksByAssetId = readonlyMarks,
            onDismiss = {
                tappedPicture = null
                activeGalleryExchange = null
            },
            onHydratedFile = { assetId, file -> hydratedPictures[assetId] = file },
        )
    }

    activeWideBlock?.let { item ->
        val htmlEntries = remember(item, activeWideBlockExchange) {
            val blockIdx = (item.content as? com.naituw.humaninloop.webview.WideBlockContent.Html)?.blockIndex
            val groups = activeWideBlockExchange?.attachmentAnnotations.orEmpty()
            if (blockIdx != null) {
                HistoryListLogic.readonlyWebHtmlEntriesByBlockIndex(groups)[blockIdx].orEmpty()
            } else {
                emptyList()
            }
        }
        WideBlockViewerDialog(
            item = item,
            onDismiss = {
                activeWideBlock = null
                activeWideBlockExchange = null
            },
            darkTheme = colors.isDark,
            allowsHtmlAnnotations = false,
            htmlEntries = htmlEntries,
            onLinkClick = { url, target ->
                when (target) {
                    is WebLinkTarget.Todo -> onOpenTodoRef(macId, target.todoId)
                    WebLinkTarget.Ignored -> Unit
                    else -> onOpenLink(url)
                }
            },
        )
    }
}

@Composable
private fun SessionHistoryPaginationFooter(
    state: SessionHistoryPageState,
    onLoadMore: () -> Unit,
) {
    val colors = AskHumanTheme.colors
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        when {
            state.isLoading -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.semantics { testTag = "session-thread-loading" },
                ) {
                    Icon(
                        imageVector = Icons.Rounded.History,
                        contentDescription = null,
                        tint = colors.secondaryForeground,
                        modifier = Modifier.size(16.dp),
                    )
                    ShimmerText(
                        text = stringResource(DesignR.string.loading_history),
                        style = AskHumanTextStyles.footnote,
                    )
                }
            }

            state.errorMessage != null -> {
                SessionHistoryErrorBanner(
                    message = state.errorMessage,
                    onRetry = onLoadMore,
                )
            }

            state.reachedStart -> {
                Text(
                    text = stringResource(DesignR.string.no_earlier_records),
                    color = colors.secondaryForeground,
                    style = AskHumanTextStyles.footnote,
                    modifier = Modifier.semantics { testTag = "session-thread-start" },
                )
            }

            else -> {
                OutlinedButton(
                    onClick = onLoadMore,
                    modifier = Modifier.semantics { testTag = "session-thread-load-more" },
                ) {
                    Text(text = stringResource(HistoryR.string.history_load_earlier))
                }
            }
        }
    }
}

@Composable
private fun SessionHistoryErrorBanner(
    message: String,
    onRetry: () -> Unit,
) {
    val colors = AskHumanTheme.colors
    AHCard(padding = 12.dp) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .semantics { testTag = "session-thread-error" },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.WifiOff,
                contentDescription = null,
                tint = colors.attentionOrange,
                modifier = Modifier.size(20.dp),
            )
            Text(
                text = message,
                color = colors.secondaryForeground,
                style = AskHumanTextStyles.subheadline,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                onClick = onRetry,
                colors = ButtonDefaults.textButtonColors(contentColor = colors.accent),
                modifier = Modifier.semantics { testTag = "session-thread-retry" },
            ) {
                Text(
                    text = stringResource(DesignR.string.try_again),
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

/**
 * Collapsible exchange card matching iOS `SessionExchangeCard` (`SessionThreadView.swift`).
 */
@Composable
fun SessionExchangeCard(
    exchange: SessionExchange,
    macId: String,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onPictureClick: (AssetRef) -> Unit,
    modifier: Modifier = Modifier,
    hydratedFilesByAssetId: Map<String, File> = emptyMap(),
    onOpenWideBlock: (WideBlockItem) -> Unit = {},
    onFileClick: (AssetRef, WebLineRange?) -> Unit,
    loading: Boolean = false,
    onRetry: (() -> Unit)? = null,
    onOpenTodoRef: (macId: String, todoId: String) -> Unit = { _, _ -> },
    onOpenLink: (url: String) -> Unit = { _ -> },
) {
    val colors = AskHumanTheme.colors
    val channelKind = remember(exchange.channel) { SessionChannelKind.fromWire(exchange.channel) }
    val channelLabel = localizedChannelLabel(exchange.channel, channelKind)
    val automatic = channelKind.isAutomatic
    val pictures = remember(exchange) { HistoryPictures(exchange) }
    val markCounts = remember(exchange.attachmentAnnotations) {
        HistoryListLogic.readonlyWebImageMarksByAssetId(exchange.attachmentAnnotations)
            .mapValues { (_, list) -> list.size }
    }
    val headerText = remember(exchange.at, channelLabel, automatic) {
        buildList {
            add(HistoryListLogic.formatDetailDateTime(exchange.at))
            add(channelLabel)
        }.joinToString(" \u00b7 ")
    }
    val fullHeader = if (automatic) {
        "$headerText \u00b7 ${stringResource(DesignR.string.automatic_reply)}"
    } else {
        headerText
    }
    val cardTint = when {
        exchange.awayReport -> colors.awayReportTint
        exchange.isNote -> colors.noteTint
        else -> null
    }

    AHCard(
        tint = cardTint,
        modifier = modifier
            .alpha(if (automatic) 0.6f else 1f)
            .animateContentSize(animationSpec = tween(durationMillis = 200))
            .clickable(onClick = onToggleExpand)
            .semantics { testTag = "session-exchange" },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            // Header row + Note / Away Report chip + expand indicator
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = fullHeader,
                    color = colors.secondaryForeground,
                    style = AskHumanTextStyles.caption2,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (exchange.isNote) {
                    SessionExchangeNoteChip(isAwayReport = exchange.awayReport)
                }
                Spacer(modifier = Modifier.weight(1f))
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = stringResource(
                        if (expanded) DesignR.string.collapse else DesignR.string.expand,
                    ),
                    tint = colors.marker,
                    modifier = Modifier.size(18.dp),
                )
            }

            if (expanded && loading) CircularProgressIndicator(modifier = Modifier.size(20.dp))
            if (expanded && onRetry != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(HistoryR.string.history_expand_failed), modifier = Modifier.weight(1f))
                    TextButton(onClick = onRetry) { Text(stringResource(DesignR.string.try_again)) }
                }
            }

            // Message body (collapsed 4-line gradient fade vs expanded rich render)
            val trimmedMessage = exchange.message.trim()
            if (trimmedMessage.isNotEmpty()) {
                if (expanded) {
                    if (exchange.markdown) {
                        val todoRefs = remember(exchange.refs) {
                            exchange.refs.associate { it.id to it.state }
                        }
                        if (exchange.inlineAssets.isNotEmpty() || exchange.refs.isNotEmpty()) {
                            WebMarkdownView(
                                text = trimmedMessage,
                                darkTheme = colors.isDark,
                                annotatable = false,
                                todoRefs = todoRefs,
                                inlineFiles = remember(exchange, hydratedFilesByAssetId) {
                                    historyInlineFiles(exchange.inlineAssets, pictures, hydratedFilesByAssetId) { asset, range ->
                                        if (asset.isImage) onPictureClick(asset) else onFileClick(asset, range)
                                    }
                                },
                                callbacks = WebMarkdownCallbacks(
                                    onLinkClick = { url, target ->
                                        when (target) {
                                            is WebLinkTarget.Todo -> onOpenTodoRef(macId, target.todoId)
                                            WebLinkTarget.Ignored -> Unit
                                            else -> onOpenLink(url)
                                        }
                                    },
                                    onOpenWideBlock = onOpenWideBlock,
                                ),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        } else {
                            NativeMarkdownView(
                                markdown = trimmedMessage,
                                baseStyle = AskHumanTextStyles.subheadline,
                                onTodoClick = { todoId -> onOpenTodoRef(macId, todoId) },
                                onLinkClick = onOpenLink,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    } else {
                        Text(
                            text = trimmedMessage,
                            color = colors.foreground,
                            style = AskHumanTextStyles.subheadline,
                        )
                    }
                } else {
                    val foldedPreview = remember(trimmedMessage) { foldMessageText(trimmedMessage) }
                    if (exchange.markdown) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 84.dp)
                                .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                                .drawWithContent {
                                    drawContent()
                                    if (size.height >= 76.dp.toPx()) {
                                        drawRect(
                                            brush = Brush.verticalGradient(
                                                0.0f to Color.Black,
                                                0.65f to Color.Black,
                                                1.0f to Color.Transparent,
                                            ),
                                            blendMode = BlendMode.DstIn,
                                        )
                                    }
                                },
                        ) {
                            NativeMarkdownView(
                                markdown = foldedPreview,
                                baseStyle = AskHumanTextStyles.subheadline,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    } else {
                        Text(
                            text = trimmedMessage,
                            color = colors.foreground,
                            style = AskHumanTextStyles.subheadline,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            // Pictures: 4-cell strip when collapsed, full adaptive grid when expanded
            if (expanded) {
                if (pictures.message.isNotEmpty()) {
                    HistoryPictureGrid(
                        pictures = pictures.message,
                        hydratedFilesByAssetId = hydratedFilesByAssetId,
                        annotationCountsByAssetId = markCounts,
                        onPictureClick = onPictureClick,
                        idPrefix = "session-picture",
                    )
                }
            } else if (!pictures.isEmpty) {
                HistoryPictureStrip(
                    pictures = pictures.all,
                    onPictureClick = onPictureClick,
                )
            }

            // Note response OR Questions
            if (exchange.isNote) {
                val reply = exchange.noteReply
                if (reply != null) {
                    val countParts = buildList {
                        if (reply.attachments > 0L) {
                            add(pluralStringResource(DesignR.plurals.arg_attachments, reply.attachments.toInt(), reply.attachments.toInt()))
                        }
                        if (reply.notes > 0L) {
                            add(pluralStringResource(DesignR.plurals.arg_annotations, reply.notes.toInt(), reply.notes.toInt()))
                        }
                    }.joinToString(" \u00b7 ")
                    HistoryNoteReplyBlock(
                        text = reply.text,
                        delivery = reply.delivery,
                        expanded = expanded,
                        details = if (countParts.isNotEmpty()) {
                            {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.AttachFile,
                                        contentDescription = null,
                                        tint = colors.secondaryForeground,
                                        modifier = Modifier.size(14.dp),
                                    )
                                    Text(
                                        text = countParts,
                                        color = colors.secondaryForeground,
                                        style = AskHumanTextStyles.footnote,
                                    )
                                }
                            }
                        } else {
                            null
                        },
                    )
                } else {
                    HistoryNoteReceivedChip()
                }
            } else {
                val shownQuestions = if (expanded) exchange.qs else exchange.qs.take(FOLDED_QUESTION_LIMIT)
                shownQuestions.forEach { question ->
                    SessionQuestionBlock(
                        question = question,
                        isMarkdown = exchange.markdown,
                        expanded = expanded,
                        hydratedFilesByAssetId = hydratedFilesByAssetId,
                        markCounts = markCounts,
                        onPictureClick = onPictureClick,
                        onTodoClick = { todoId -> onOpenTodoRef(macId, todoId) },
                        onLinkClick = onOpenLink,
                    )
                }
                if (!expanded && exchange.qs.size > FOLDED_QUESTION_LIMIT) {
                    val remaining = exchange.qs.size - FOLDED_QUESTION_LIMIT
                    Text(
                        text = pluralStringResource(DesignR.plurals.arg_more_questions, remaining, remaining),
                        color = colors.secondaryForeground,
                        style = AskHumanTextStyles.footnote,
                    )
                }
            }

            // Expanded footer summary of unshown attachments & annotations
            if (expanded) {
                val unshownAttachments = (exchange.attachments - pictures.message.size.toLong()).coerceAtLeast(0L).toInt()
                val totalAnnotations = HistoryListLogic.totalAnnotationCount(exchange)
                val extras = buildList {
                    if (unshownAttachments > 0) {
                        add(pluralStringResource(DesignR.plurals.arg_attachments, unshownAttachments, unshownAttachments))
                    }
                    if (totalAnnotations > 0) {
                        add(pluralStringResource(DesignR.plurals.arg_annotations, totalAnnotations, totalAnnotations))
                    }
                }.joinToString(" \u00b7 ")
                if (extras.isNotEmpty()) {
                    Text(
                        text = extras,
                        color = colors.secondaryForeground,
                        style = AskHumanTextStyles.footnote,
                    )
                }
            }
        }
    }
}

@Composable
private fun SessionQuestionBlock(
    question: SessionQuestion,
    isMarkdown: Boolean,
    expanded: Boolean,
    hydratedFilesByAssetId: Map<String, File>,
    markCounts: Map<String, Int>,
    onPictureClick: (AssetRef) -> Unit,
    onTodoClick: (String) -> Unit,
    onLinkClick: (String) -> Unit,
) {
    val colors = AskHumanTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        if (!expanded) {
            Text(
                text = question.text,
                color = colors.heading,
                style = AskHumanTextStyles.subheadline.copy(fontWeight = FontWeight.Medium),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        } else if (isMarkdown) {
            NativeMarkdownView(
                markdown = question.text,
                baseStyle = AskHumanTextStyles.subheadline.copy(fontWeight = FontWeight.Medium),
                onTodoClick = onTodoClick,
                onLinkClick = onLinkClick,
                modifier = Modifier.fillMaxWidth(),
            )
        } else {
            Text(
                text = question.text,
                color = colors.heading,
                style = AskHumanTextStyles.subheadline.copy(fontWeight = FontWeight.Medium),
            )
        }

        val written = question.input?.takeIf { it.isNotBlank() }
        if (!question.hasAnswer) {
            Text(
                text = stringResource(DesignR.string.not_answered),
                color = colors.marker,
                style = AskHumanTextStyles.subheadline,
            )
        } else if (expanded) {
            question.selected.forEach { option ->
                Text(
                    text = "\u2713 $option",
                    color = colors.secondaryForeground,
                    style = AskHumanTextStyles.subheadline,
                )
            }
            if (written != null) {
                Text(
                    text = written,
                    color = colors.secondaryForeground,
                    style = AskHumanTextStyles.subheadline,
                )
            }
        } else if (question.selected.isNotEmpty() || written != null) {
            val combined = (question.selected.map { "\u2713 $it" } + listOfNotNull(written)).joinToString(" \u00b7 ")
            Text(
                text = combined,
                color = colors.secondaryForeground,
                style = AskHumanTextStyles.subheadline,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }

        if (expanded && question.pictures.isNotEmpty()) {
            Spacer(modifier = Modifier.height(2.dp))
            HistoryPictureGrid(
                pictures = question.pictures,
                hydratedFilesByAssetId = hydratedFilesByAssetId,
                annotationCountsByAssetId = markCounts,
                onPictureClick = onPictureClick,
                idPrefix = "session-reply-picture",
            )
        }

        if (expanded || (question.selected.isEmpty() && written == null)) {
            val images = maxOf(question.images, question.pictures.size.toLong())
            val unshownImages = if (expanded) (images - question.pictures.size).toInt() else images.toInt()
            val fileCount = question.files.toInt()
            val countLine = buildList {
                if (unshownImages > 0) add(pluralStringResource(DesignR.plurals.arg_images, unshownImages, unshownImages))
                if (fileCount > 0) add(pluralStringResource(DesignR.plurals.arg_files, fileCount, fileCount))
            }.joinToString(" \u00b7 ")
            if (countLine.isNotEmpty()) {
                Text(
                    text = countLine,
                    color = colors.secondaryForeground,
                    style = AskHumanTextStyles.footnote,
                )
            }
        }
    }
}

/**
 * Teal `"Received"` capsule badge matching iOS `HistoryNoteReceived`.
 */
@Composable
fun HistoryNoteReceivedChip(modifier: Modifier = Modifier) {
    val colors = AskHumanTheme.colors
    Row(
        modifier = modifier
            .background(colors.noteTint.copy(alpha = 0.14f), CircleShape)
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .semantics { testTag = "history-note-received" },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(
            imageVector = Icons.Rounded.Check,
            contentDescription = null,
            tint = colors.noteInk,
            modifier = Modifier.size(13.dp),
        )
        Text(
            text = stringResource(DesignR.string.note_received),
            color = colors.noteInk,
            style = AskHumanTextStyles.caption2.copy(fontWeight = FontWeight.SemiBold),
        )
    }
}

/**
 * Note reply presentation matching iOS `HistoryNoteReply` (`Interjected` / `Woke the Agent`).
 */
@Composable
fun HistoryNoteReplyBlock(
    text: String,
    modifier: Modifier = Modifier,
    delivery: SessionNoteReplyDelivery? = null,
    expanded: Boolean = true,
    findState: HistoryFindState = HistoryFindState(),
    matchStartOffset: Int = 0,
    details: (@Composable () -> Unit)? = null,
) {
    val colors = AskHumanTheme.colors
    val deliveryChipLabel = when (delivery) {
        SessionNoteReplyDelivery.Interject -> stringResource(DesignR.string.interjected)
        SessionNoteReplyDelivery.Wake -> stringResource(DesignR.string.woke_the_agent)
        is SessionNoteReplyDelivery.Unknown -> delivery.rawValue
        null -> null
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .semantics { testTag = "history-note-reply" },
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = stringResource(DesignR.string.your_reply),
                color = colors.secondaryForeground,
                style = AskHumanTextStyles.caption2.copy(fontWeight = FontWeight.SemiBold),
            )
            if (deliveryChipLabel != null) {
                if (delivery is SessionNoteReplyDelivery.Unknown) {
                    Text(
                        text = deliveryChipLabel,
                        color = colors.secondaryForeground,
                        style = AskHumanTextStyles.caption2,
                    )
                } else {
                    AHChip(
                        text = deliveryChipLabel,
                        tint = colors.noteInk,
                        fill = colors.noteTint,
                    )
                }
            }
        }
        if (text.isNotEmpty()) {
            if (expanded) {
                FindableText(
                    text = text,
                    findState = findState,
                    matchStartOffset = matchStartOffset,
                    color = colors.foreground,
                    style = MaterialTheme.typography.bodyMedium,
                    selectable = true,
                )
            } else {
                Text(
                    text = text,
                    color = colors.foreground,
                    style = AskHumanTextStyles.subheadline,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        details?.invoke()
    }
}

@Composable
internal fun SessionExchangeNoteChip(
    isAwayReport: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = AskHumanTheme.colors
    if (isAwayReport) {
        AHChip(
            text = stringResource(DesignR.string.away_report),
            icon = Icons.Rounded.DarkMode,
            tint = colors.awayReportInk,
            fill = colors.awayReportTint,
            modifier = modifier,
        )
    } else {
        AHChip(
            text = stringResource(DesignR.string.note),
            icon = Icons.Rounded.MailOutline,
            tint = colors.noteInk,
            fill = colors.noteTint,
            modifier = modifier,
        )
    }
}

@Composable
internal fun localizedChannelLabel(rawChannel: String, kind: SessionChannelKind): String = when (kind) {
    SessionChannelKind.MAC_POPUP -> stringResource(DesignR.string.desktop_popup)
    SessionChannelKind.DINGTALK -> stringResource(DesignR.string.dingtalk)
    SessionChannelKind.FEISHU -> stringResource(DesignR.string.feishu)
    SessionChannelKind.TELEGRAM -> "Telegram"
    SessionChannelKind.SLACK -> "Slack"
    SessionChannelKind.MOBILE -> stringResource(DesignR.string.mobile_device)
    SessionChannelKind.AWAY_MODE -> stringResource(DesignR.string.away_mode)
    SessionChannelKind.MUTE_MODE -> stringResource(DesignR.string.mute_mode)
    SessionChannelKind.CUSTOM -> rawChannel
}

private fun foldMessageText(text: String): String {
    if (text.length <= 700) return text
    val head = text.take(600)
    val lastBreak = head.lastIndexOf('\n')
    return if (lastBreak > 0) head.substring(0, lastBreak) else head
}
