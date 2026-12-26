package com.naituw.humaninloop.feature.history

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.naituw.humaninloop.design.AHChip
import com.naituw.humaninloop.design.AdaptiveSplitLayout
import com.naituw.humaninloop.design.AgentBadge
import com.naituw.humaninloop.design.AskHumanColumns
import com.naituw.humaninloop.design.AskHumanSpacing
import com.naituw.humaninloop.design.AskHumanTextStyles
import com.naituw.humaninloop.design.AskHumanTheme
import com.naituw.humaninloop.design.DestructiveConfirmDialog
import com.naituw.humaninloop.design.DeviceIconRegistry
import com.naituw.humaninloop.design.EmptyStateView
import com.naituw.humaninloop.design.FlowChipRow
import com.naituw.humaninloop.design.LocalIsSidebarOverlay
import com.naituw.humaninloop.design.MarkLabelPill
import com.naituw.humaninloop.design.SectionHeader
import com.naituw.humaninloop.design.SessionMarkDisplay
import com.naituw.humaninloop.design.SidebarRowSurface
import com.naituw.humaninloop.engine.AppStore
import com.naituw.humaninloop.engine.AppUiSnapshot
import com.naituw.humaninloop.engine.HistoryEntry
import com.naituw.humaninloop.engine.RemoteBackend
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.naituw.humaninloop.design.R as DesignR
import com.naituw.humaninloop.feature.history.R as HistoryR

/**
 * Top-level History tab screen supporting adaptive compact stack and wide tablet/foldable
 * split-pane layouts (`AdaptiveSplitLayout`), backed by [AppStore].
 *
 * Cross-feature navigation is delegated via [onOpenTodoRef], [onOpenAgent], and [onOpenLink].
 */
@Composable
fun HistoryScreen(
    store: AppStore,
    modifier: Modifier = Modifier,
    initialSelectedId: String? = null,
    revealSidebarRequestKey: Int = 0,
    onOpenTodoRef: (macId: String, todoId: String) -> Unit = { _, _ -> },
    onOpenAgent: (macId: String, agentKey: String) -> Unit = { _, _ -> },
    onOpenLink: (url: String) -> Unit = { _ -> },
    onSelectionChanged: ((String?) -> Unit)? = null,
) {
    val snapshot by store.snapshot.collectAsState()
    HistoryScreen(
        snapshot = snapshot,
        backend = store.backend,
        store = store,
        modifier = modifier,
        initialSelectedId = initialSelectedId,
        revealSidebarRequestKey = revealSidebarRequestKey,
        onOpenTodoRef = onOpenTodoRef,
        onOpenAgent = onOpenAgent,
        onOpenLink = onOpenLink,
        onSelectionChanged = onSelectionChanged,
    )
}

/**
 * Overload accepting [AppUiSnapshot] and [RemoteBackend] directly for decoupled hosting/testing.
 */
@Composable
fun HistoryScreen(
    snapshot: AppUiSnapshot,
    backend: RemoteBackend,
    modifier: Modifier = Modifier,
    store: AppStore? = null,
    initialSelectedId: String? = null,
    revealSidebarRequestKey: Int = 0,
    onOpenTodoRef: (macId: String, todoId: String) -> Unit = { _, _ -> },
    onOpenAgent: (macId: String, agentKey: String) -> Unit = { _, _ -> },
    onOpenLink: (url: String) -> Unit = { _ -> },
    onSelectionChanged: ((String?) -> Unit)? = null,
) {
    var selectedId by rememberSaveable { mutableStateOf(initialSelectedId) }
    var showOverlayList by remember { mutableStateOf(false) }

    val selectedEntry: HistoryEntry? = remember(selectedId, snapshot.history) {
        selectedId?.let { id -> snapshot.history.firstOrNull { it.id == id } }
    }

    // Drop selection cleanly if the currently open entry was deleted or history was cleared.
    LaunchedEffect(selectedEntry == null) {
        if (selectedEntry == null && selectedId != null) {
            selectedId = null
        }
    }

    LaunchedEffect(selectedId) {
        onSelectionChanged?.invoke(selectedId)
    }

    LaunchedEffect(revealSidebarRequestKey) {
        if (revealSidebarRequestKey > 0) {
            showOverlayList = true
        }
    }

    AdaptiveSplitLayout(
        hasList = true,
        hasSelection = selectedEntry != null,
        showOverlayList = showOverlayList,
        onDismissOverlayList = { showOverlayList = false },
        modifier = modifier,
        listPane = {
            HistoryListPane(
                snapshot = snapshot,
                backend = backend,
                selectedId = selectedEntry?.id,
                isSidebar = true,
                onSelectEntry = { id ->
                    selectedId = id
                    showOverlayList = false
                },
            )
        },
        detailPane = {
            if (selectedEntry != null) {
                HistoryDetailScreen(
                    entry = selectedEntry,
                    snapshot = snapshot,
                    backend = backend,
                    store = store,
                    onBack = null,
                    onOpenTodoRef = onOpenTodoRef,
                    onOpenAgent = onOpenAgent,
                    onOpenLink = onOpenLink,
                )
            } else {
                HistoryDetailEmptyPlaceholder(
                    canShowOverlayList = LocalIsSidebarOverlay.current,
                    onShowList = { showOverlayList = true },
                )
            }
        },
        compactStack = {
            if (selectedEntry != null) {
                BackHandler { selectedId = null }
                HistoryDetailScreen(
                    entry = selectedEntry,
                    snapshot = snapshot,
                    backend = backend,
                    store = store,
                    onBack = { selectedId = null },
                    onOpenTodoRef = onOpenTodoRef,
                    onOpenAgent = onOpenAgent,
                    onOpenLink = onOpenLink,
                )
            } else {
                HistoryListPane(
                    snapshot = snapshot,
                    backend = backend,
                    selectedId = null,
                    isSidebar = false,
                    onSelectEntry = { id -> selectedId = id },
                )
            }
        },
    )
}

/**
 * Searchable, filterable, chronologically grouped History list with swipe-to-delete and
 * destructive Clear History confirmation.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryListPane(
    snapshot: AppUiSnapshot,
    backend: RemoteBackend,
    selectedId: String?,
    isSidebar: Boolean,
    onSelectEntry: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AskHumanTheme.colors
    val scope = rememberCoroutineScope()

    var filterState by remember { mutableStateOf(HistoryFilterState()) }
    var menuExpanded by remember { mutableStateOf(false) }
    var confirmClearVisible by remember { mutableStateOf(false) }
    var referenceNowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    // Refresh reference clock periodically so Today / Yesterday buckets stay current past midnight.
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000L)
            referenceNowMs = System.currentTimeMillis()
        }
    }

    val availableMacs = remember(snapshot.history, snapshot.engine.macs) {
        HistoryListLogic.availableMacs(snapshot.history, snapshot.engine.macs)
    }

    // Reset stale Mac filter if that Mac no longer appears in pairings or history.
    LaunchedEffect(availableMacs, filterState.macId) {
        val activeMacId = filterState.macId
        if (activeMacId != null && availableMacs.none { it.first == activeMacId }) {
            filterState = filterState.copy(macId = null)
        }
    }

    val filteredMatches = remember(snapshot, filterState) {
        HistoryListLogic.searchAndFilter(snapshot, filterState)
    }
    val sections = remember(filteredMatches, referenceNowMs) {
        HistoryListLogic.groupChronologically(filteredMatches, referenceNowMs)
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = if (isSidebar) colors.groupedBackground else colors.surface,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = if (isSidebar) colors.groupedBackground else colors.surface,
                    titleContentColor = colors.heading,
                ),
                title = {
                    Text(
                        text = stringResource(DesignR.string.history),
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                    )
                },
                actions = {
                    if (snapshot.history.isNotEmpty()) {
                        Box {
                            IconButton(
                                onClick = { menuExpanded = true },
                                modifier = Modifier.semantics { testTag = "history-more-menu" },
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.MoreVert,
                                    contentDescription = stringResource(DesignR.string.more),
                                )
                            }
                            DropdownMenu(
                                expanded = menuExpanded,
                                onDismissRequest = { menuExpanded = false },
                            ) {
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = stringResource(DesignR.string.clear_history),
                                            color = colors.danger,
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Rounded.Delete,
                                            contentDescription = null,
                                            tint = colors.danger,
                                        )
                                    },
                                    onClick = {
                                        menuExpanded = false
                                        confirmClearVisible = true
                                    },
                                )
                            }
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            if (snapshot.history.isNotEmpty()) {
                HistorySearchField(
                    query = filterState.query,
                    onQueryChange = { q -> filterState = filterState.copy(query = q) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = AskHumanSpacing.pageMargin, vertical = 6.dp),
                )

                HistoryFilterChipsRow(
                    filterState = filterState,
                    availableMacs = availableMacs,
                    pairedMacs = snapshot.engine.macs,
                    onMacChange = { macId -> filterState = filterState.copy(macId = macId) },
                    onOutcomeChange = { outcome -> filterState = filterState.copy(outcome = outcome) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(modifier = Modifier.height(4.dp))
            }

            when {
                snapshot.history.isEmpty() -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        EmptyStateView(
                            title = stringResource(DesignR.string.no_history_yet),
                            description = stringResource(
                                DesignR.string.requests_you_answer_or_cancel_are_listed_here_they_37b9a5,
                            ),
                            icon = Icons.Rounded.History,
                        )
                    }
                }

                sections.isEmpty() -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        EmptyStateView(
                            title = if (filterState.trimmedQuery.isNotEmpty() && !filterState.hasActiveFilters) {
                                stringResource(DesignR.string.no_results)
                            } else {
                                stringResource(HistoryR.string.history_no_matching_entries)
                            },
                            description = if (filterState.hasActiveFilters) {
                                stringResource(DesignR.string.change_the_filter_to_see_the_others)
                            } else {
                                null
                            },
                            icon = Icons.Rounded.Search,
                            actions = {
                                if (filterState.hasQueryOrFilters) {
                                    Button(onClick = { filterState = HistoryFilterState() }) {
                                        Text(stringResource(DesignR.string.show_all))
                                    }
                                }
                            },
                        )
                    }
                }

                else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            bottom = if (snapshot.engine.awayOverview.isGlobal) 104.dp else 24.dp,
                        ),
                    ) {
                        sections.forEach { group ->
                            item(key = "section-${group.section.name}") {
                                SectionHeader(
                                    title = sectionTitleFor(group.section),
                                    modifier = Modifier.padding(top = 6.dp),
                                )
                            }
                            itemsIndexed(
                                items = group.items,
                                key = { _, row -> row.id },
                            ) { index, rowItem ->
                                val isPicked = selectedId == rowItem.id
                                val nextIsPicked = index + 1 < group.items.size &&
                                    selectedId == group.items[index + 1].id
                                val showsSeparator = index + 1 < group.items.size && !isPicked && !nextIsPicked
                                val markDisplay = remember(snapshot.engine.marks, rowItem.entry.macId, rowItem.entry.request.agentKey) {
                                    snapshot.engine.marks.mark(rowItem.entry.macId, rowItem.entry.request.agentKey)?.let {
                                        SessionMarkDisplay(glyph = it.glyph, color = it.color, label = it.label)
                                    }
                                }
                                SwipeableHistoryRow(
                                    item = rowItem,
                                    mark = markDisplay,
                                    nowMs = referenceNowMs,
                                    showMacSubtitle = availableMacs.size > 1,
                                    isSidebar = isSidebar,
                                    selected = isPicked,
                                    showsSeparator = showsSeparator,
                                    onClick = { onSelectEntry(rowItem.id) },
                                    onDelete = {
                                        scope.launch { backend.deleteHistory(rowItem.id) }
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    DestructiveConfirmDialog(
        visible = confirmClearVisible,
        title = stringResource(DesignR.string.clear_the_whole_history),
        message = stringResource(DesignR.string.this_cannot_be_undone_nothing_is_removed_from_your_e494d5),
        confirmLabel = stringResource(DesignR.string.clear_history),
        onConfirm = {
            confirmClearVisible = false
            scope.launch { backend.clearHistory() }
        },
        onDismiss = { confirmClearVisible = false },
    )
}

@Composable
private fun HistorySearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AskHumanTheme.colors
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier = modifier
            .clip(shape)
            .background(colors.secondaryBackground, shape)
            .border(0.5.dp, colors.hairline, shape)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            imageVector = Icons.Rounded.Search,
            contentDescription = null,
            tint = colors.secondaryForeground,
            modifier = Modifier.size(18.dp),
        )
        BasicTextField(
            value = query,
            onValueChange = onQueryChange,
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.foreground),
            cursorBrush = SolidColor(colors.accent),
            decorationBox = { innerTextField ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) {
                        Text(
                            text = stringResource(DesignR.string.search_history),
                            color = colors.secondaryForeground,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                        )
                    }
                    innerTextField()
                }
            },
            modifier = Modifier
                .weight(1f)
                .semantics { testTag = "history-search-field" },
        )
        if (query.isNotEmpty()) {
            IconButton(
                onClick = { onQueryChange("") },
                modifier = Modifier
                    .size(22.dp)
                    .semantics { testTag = "history-search-clear" },
            ) {
                Icon(
                    imageVector = Icons.Rounded.Cancel,
                    contentDescription = stringResource(DesignR.string.clear),
                    tint = colors.marker,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
private fun HistoryFilterChipsRow(
    filterState: HistoryFilterState,
    availableMacs: List<Pair<String, String>>,
    pairedMacs: List<com.naituw.humaninloop.engine.MacState>,
    onMacChange: (String?) -> Unit,
    onOutcomeChange: (HistoryOutcomeFilter) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AskHumanTheme.colors
    var macMenuExpanded by remember { mutableStateOf(false) }

    Row(
        modifier = modifier
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = AskHumanSpacing.pageMargin, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Per-Mac dropdown filter chip (shown when >1 Mac is available or a Mac filter is active).
        if (availableMacs.size > 1 || filterState.macId != null) {
            val activeMacName = filterState.macId?.let { id ->
                availableMacs.firstOrNull { it.first == id }?.second
            }
            val activeIcon = filterState.macId?.let { id ->
                pairedMacs.firstOrNull { it.id == id }?.effectiveIcon
            }
            Box {
                FilterChip(
                    selected = filterState.macId != null,
                    onClick = { macMenuExpanded = true },
                    label = {
                        Text(
                            text = activeMacName ?: stringResource(HistoryR.string.history_filter_all_macs),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = activeIcon?.let { DeviceIconRegistry.iconFor(it) } ?: Icons.Rounded.Computer,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    },
                    trailingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.ArrowDropDown,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = colors.accent.copy(alpha = 0.16f),
                        selectedLabelColor = colors.accent,
                        selectedLeadingIconColor = colors.accent,
                        selectedTrailingIconColor = colors.accent,
                    ),
                    modifier = Modifier.semantics { testTag = "history-mac-filter" },
                )
                DropdownMenu(
                    expanded = macMenuExpanded,
                    onDismissRequest = { macMenuExpanded = false },
                ) {
                    DropdownMenuItem(
                        text = { Text(stringResource(HistoryR.string.history_filter_all_macs)) },
                        onClick = {
                            onMacChange(null)
                            macMenuExpanded = false
                        },
                    )
                    availableMacs.forEach { (macId, macName) ->
                        val deviceIcon = pairedMacs.firstOrNull { it.id == macId }?.effectiveIcon
                        DropdownMenuItem(
                            text = { Text(macName) },
                            leadingIcon = {
                                Icon(
                                    imageVector = deviceIcon?.let { DeviceIconRegistry.iconFor(it) } ?: Icons.Rounded.Computer,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                            },
                            onClick = {
                                onMacChange(macId)
                                macMenuExpanded = false
                            },
                        )
                    }
                }
            }
        }

        // Outcome filter chips: All / Answered / Confirmed / Handled elsewhere / Expired / Cancelled.
        HistoryOutcomeFilter.entries.forEach { option ->
            val selected = filterState.outcome == option
            FilterChip(
                selected = selected,
                onClick = { onOutcomeChange(option) },
                label = { Text(outcomeFilterLabel(option), maxLines = 1) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = colors.accent.copy(alpha = 0.16f),
                    selectedLabelColor = colors.accent,
                ),
                modifier = Modifier.semantics { testTag = "history-outcome-${option.name.lowercase()}" },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwipeableHistoryRow(
    item: HistoryRowItem,
    mark: SessionMarkDisplay?,
    nowMs: Long,
    showMacSubtitle: Boolean,
    isSidebar: Boolean,
    selected: Boolean,
    showsSeparator: Boolean,
    onClick: () -> Unit,
    onDelete: () -> Unit,
) {
    val colors = AskHumanTheme.colors
    val dismissState = rememberSwipeToDismissBoxState()

    SwipeToDismissBox(
        state = dismissState,
        enableDismissFromStartToEnd = false,
        enableDismissFromEndToStart = true,
        onDismiss = { value ->
            if (value == SwipeToDismissBoxValue.EndToStart) {
                onDelete()
            }
        },
        backgroundContent = {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(colors.danger)
                    .padding(horizontal = 20.dp),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Delete,
                        contentDescription = stringResource(DesignR.string.delete),
                        tint = Color.White,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = stringResource(DesignR.string.delete),
                        color = Color.White,
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        },
        modifier = Modifier.semantics { testTag = "history-row-${item.entry.request.id}" },
    ) {
        if (isSidebar) {
            SidebarRowSurface(
                selected = selected,
                showsSeparator = showsSeparator,
                separatorLeadingOffset = 46.dp,
                onClick = onClick,
            ) {
                HistoryRowContent(
                    item = item,
                    mark = mark,
                    nowMs = nowMs,
                    showMacSubtitle = showMacSubtitle,
                    cutoutColor = if (selected) colors.surface else colors.groupedBackground,
                )
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.surface)
                    .clickable(onClick = onClick),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = AskHumanSpacing.pageMargin, vertical = 12.dp),
                ) {
                    HistoryRowContent(
                        item = item,
                        mark = mark,
                        nowMs = nowMs,
                        showMacSubtitle = showMacSubtitle,
                        cutoutColor = colors.surface,
                    )
                }
                if (showsSeparator) {
                    HorizontalDivider(
                        modifier = Modifier.padding(start = AskHumanSpacing.pageMargin + 46.dp, end = AskHumanSpacing.pageMargin),
                        thickness = 0.5.dp,
                        color = colors.separator,
                    )
                }
            }
        }
    }
}

@Composable
private fun HistoryRowContent(
    item: HistoryRowItem,
    mark: SessionMarkDisplay?,
    nowMs: Long,
    showMacSubtitle: Boolean,
    cutoutColor: Color,
) {
    val colors = AskHumanTheme.colors
    val isAccessibilityScale = LocalDensity.current.fontScale >= AskHumanColumns.accessibilityFontScaleThreshold
    val entry = item.entry
    val timestamp = remember(entry.answeredAtMs, nowMs) {
        HistoryListLogic.formatCompactTimestamp(entry.answeredAtMs, nowMs)
    }
    val outcomeSpec = historyOutcomeVisual(entry)

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        AgentBadge(
            kind = entry.request.agent.kind,
            label = entry.request.agent.label,
            size = 34.dp,
            spoken = item.sessionTitle != null,
            mark = mark,
            cutoutColor = cutoutColor,
        )

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (isAccessibilityScale) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = item.displayTitle,
                            color = colors.heading,
                            style = AskHumanTextStyles.subheadline.copy(fontWeight = FontWeight.SemiBold),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (mark != null) {
                            MarkLabelPill(mark = mark)
                        }
                    }
                    Text(
                        text = timestamp,
                        color = colors.secondaryForeground,
                        style = AskHumanTextStyles.caption2,
                        maxLines = 1,
                    )
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = item.displayTitle,
                            color = colors.heading,
                            style = AskHumanTextStyles.subheadline.copy(fontWeight = FontWeight.SemiBold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (mark != null) {
                            MarkLabelPill(mark = mark)
                        }
                    }
                    Text(
                        text = timestamp,
                        color = colors.secondaryForeground,
                        style = AskHumanTextStyles.caption2,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }

            // Project (and optional Mac name when multiple Macs exist)
            val subtitle = remember(entry.request.project.name, entry.macName, showMacSubtitle) {
                listOfNotNull(
                    entry.request.project.name.takeIf { it.isNotBlank() },
                    entry.macName.takeIf { showMacSubtitle && it.isNotBlank() },
                ).joinToString(" \u00b7 ")
            }
            if (subtitle.isNotEmpty()) {
                Text(
                    text = subtitle,
                    color = colors.secondaryForeground,
                    style = AskHumanTextStyles.footnote,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            // 100-char PreviewLine body snippet
            if (item.previewLine.isNotEmpty()) {
                Text(
                    text = item.previewLine,
                    color = colors.secondaryForeground,
                    style = AskHumanTextStyles.subheadline,
                    maxLines = if (item.isNote) 1 else 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            // Former-session-title match badge/snippet when search matched via SessionTitleTimeline
            val formerTitle = item.matchedFormerTitle
            if (!formerTitle.isNullOrBlank()) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(colors.accent.copy(alpha = 0.12f))
                        .padding(horizontal = 7.dp, vertical = 3.dp)
                        .semantics { testTag = "history-former-name" },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.History,
                        contentDescription = null,
                        tint = colors.accent,
                        modifier = Modifier.size(13.dp),
                    )
                    Text(
                        text = stringResource(DesignR.string.former_name_arg, formerTitle),
                        color = colors.accent,
                        style = AskHumanTextStyles.footnote.copy(fontWeight = FontWeight.Medium),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            // Outcome, optional Note/Away Report, and optional attachment count chips
            FlowChipRow {
                AHChip(
                    text = outcomeSpec.label,
                    icon = outcomeSpec.icon,
                    tint = outcomeSpec.tint,
                )
                if (item.isNote) {
                    SessionExchangeNoteChip(isAwayReport = item.isAwayReport)
                }
                if (item.attachmentCount > 0) {
                    AHChip(
                        text = pluralStringResource(
                            DesignR.plurals.arg_files,
                            item.attachmentCount,
                            item.attachmentCount,
                        ),
                        icon = Icons.Rounded.AttachFile,
                        tint = colors.secondaryForeground,
                    )
                }
            }
        }
    }
}

@Composable
private fun HistoryDetailEmptyPlaceholder(
    canShowOverlayList: Boolean,
    onShowList: () -> Unit,
) {
    val colors = AskHumanTheme.colors
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.groupedBackground),
        contentAlignment = Alignment.Center,
    ) {
        EmptyStateView(
            title = stringResource(DesignR.string.select_an_entry),
            description = stringResource(
                DesignR.string.pick_one_from_the_list_to_see_what_was_asked_and_8ca87c,
            ),
            icon = Icons.Rounded.Schedule,
            actions = if (canShowOverlayList) {
                {
                    Button(onClick = onShowList) {
                        Text(stringResource(DesignR.string.show_list))
                    }
                }
            } else {
                null
            },
        )
    }
}

@Composable
private fun sectionTitleFor(section: HistoryTimeSection): String = when (section) {
    HistoryTimeSection.TODAY -> stringResource(HistoryR.string.history_section_today)
    HistoryTimeSection.YESTERDAY -> stringResource(HistoryR.string.history_section_yesterday)
    HistoryTimeSection.EARLIER -> stringResource(HistoryR.string.history_section_earlier)
}

@Composable
private fun outcomeFilterLabel(filter: HistoryOutcomeFilter): String = when (filter) {
    HistoryOutcomeFilter.ALL -> stringResource(DesignR.string.all)
    HistoryOutcomeFilter.ANSWERED -> stringResource(DesignR.string.answered)
    HistoryOutcomeFilter.CONFIRMED -> stringResource(HistoryR.string.history_filter_confirmed)
    HistoryOutcomeFilter.HANDLED_ELSEWHERE -> stringResource(DesignR.string.handled_elsewhere)
    HistoryOutcomeFilter.EXPIRED -> stringResource(DesignR.string.expired)
    HistoryOutcomeFilter.CANCELLED -> stringResource(DesignR.string.cancelled)
}
