package com.naituw.humaninloop.feature.todos

import com.naituw.humaninloop.design.backPreview
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderShared
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.naituw.humaninloop.feature.todos.R as TodoR
import com.naituw.humaninloop.design.AHCard
import com.naituw.humaninloop.design.AHGlassActionPill
import com.naituw.humaninloop.design.AHGlassIconButton
import com.naituw.humaninloop.design.AHInsetDivider
import com.naituw.humaninloop.design.AHRootTopHeader
import com.naituw.humaninloop.design.AdaptiveSplitLayout
import com.naituw.humaninloop.design.AskHumanSpacing
import com.naituw.humaninloop.design.AskHumanTextStyles
import com.naituw.humaninloop.design.AskHumanTheme
import com.naituw.humaninloop.design.EmptyStateView
import com.naituw.humaninloop.design.LocalFloatingTabBarInset
import com.naituw.humaninloop.design.NoticeBanner
import com.naituw.humaninloop.design.R
import com.naituw.humaninloop.design.SidebarRowSurface
import com.naituw.humaninloop.design.SkeletonRows
import com.naituw.humaninloop.design.StatusDot
import com.naituw.humaninloop.design.computeContentBottomClearanceDp
import com.naituw.humaninloop.design.rememberIsHeaderScrolled
import com.naituw.humaninloop.engine.MacLink
import com.naituw.humaninloop.engine.RemoteBackend
import com.naituw.humaninloop.engine.TodoFailure
import com.naituw.humaninloop.engine.TodoListedProject
import com.naituw.humaninloop.engine.TodoLoadState
import com.naituw.humaninloop.engine.EngineEvent
import com.naituw.humaninloop.engine.TodoMode
import com.naituw.humaninloop.engine.TodoSection
import com.naituw.humaninloop.engine.TodoSource
import com.naituw.humaninloop.engine.TodosStore
import com.naituw.humaninloop.engine.TodosUiState
import kotlinx.coroutines.launch

/**
 * Root Todos tab (`ios/AskHuman/Views/Todos/TodosScreen.swift`) backed by [TodosStore]:
 * - Top bar with iCloud / per-Mac source switcher menu ([TodoSource]) and Add Todo CTA
 * - Search bar filtering project metadata
 * - Collapsible empty-projects section (`setEmptyExpanded`)
 * - Project cards showing open count, scope icon, and live Agent activity dot
 * - Adaptive split-pane layout on wide screens (`AdaptiveSplitLayout`) and compact navigation stack
 *   on phones
 */
@Composable
fun TodosScreen(
    todosStore: TodosStore,
    backend: RemoteBackend,
    modifier: Modifier = Modifier,
    selectedProjectKey: String? = null,
    onSelectProject: ((OpenedTodoProject) -> Unit)? = null,
    onStartTaskFromTodo: ((macId: String, projectId: String, todoId: String) -> Unit)? = null,
    onOpenAgent: ((macId: String, agentKey: String) -> Unit)? = null,
    onOpenLink: ((String) -> Unit)? = null,
    onOpenTodoRef: ((macId: String?, todoId: String) -> Unit)? = null,
    onPairMac: (() -> Unit)? = null,
    showSidebarOverlay: Boolean = false,
    onDismissSidebarOverlay: () -> Unit = {},
    onProjectOpenChanged: ((Boolean) -> Unit)? = null,
    onOpenRequest: ((macId: String, requestId: String) -> Unit)? = null,
) {
    val scope = rememberCoroutineScope()
    val uiState by todosStore.uiState.collectAsState()
    val engineState by backend.state.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }

    val activityIndex = remember(engineState.agents) {
        TodoActivityIndex.fromAgents(engineState.agents)
    }

    var openedKey by androidx.compose.runtime.saveable.rememberSaveable(uiState.source?.stored) { mutableStateOf<String?>(null) }
    fun closeProject() {
        openedKey = null
    }
    var showCreateSheet by remember(uiState.source) { mutableStateOf(false) }

    val availableProjects = remember(uiState.listedProjects) {
        uiState.listedProjects.map(OpenedTodoProject::fromListed)
    }

    val openedProject = availableProjects.firstOrNull { it.key == (selectedProjectKey ?: openedKey) }

    fun selectSource(source: TodoSource) {
        closeProject()
        showCreateSheet = false
        scope.launch { todosStore.selectSource(source) }
    }

    val macIdsKey = remember(engineState.macs) {
        engineState.macs.joinToString(",") { "${it.id}:${it.link.name}:${it.caps.todos}" }
    }

    LaunchedEffect(macIdsKey, engineState.uiForeground) {
        todosStore.refresh()
    }

    LaunchedEffect(openedProject != null) {
        onProjectOpenChanged?.invoke(openedProject != null)
    }

    val watchedIds = engineState.macs.filter {
        it.link == MacLink.ONLINE && it.caps.todos && when (val source = uiState.source) {
            is TodoSource.Mac -> it.id == source.macId
            TodoSource.ICloud -> uiState.modes[it.id] != TodoMode.LOCAL
            null -> false
        }
    }.map { it.id }
    for (id in watchedIds) {
        key(id) {
            LaunchedEffect(todosStore, id) {
                todosStore.withWatch(id) {
                    backend.events.collect { event ->
                        if (event is EngineEvent.TodoChangedEvent && event.macId == id) todosStore.refresh()
                    }
                }
            }
        }
    }

    fun openProject(project: TodoListedProject) {
        val opened = OpenedTodoProject.fromListed(project)
        openedKey = opened.key
        onSelectProject?.invoke(opened)
        onDismissSidebarOverlay()
    }

    val hasPairedMacs = engineState.macs.isNotEmpty()
    val hasActiveAway = engineState.awayOverview.isGlobal
    val writableProjects = remember(availableProjects, engineState.macs, uiState.servedByMacId, uiState.listsByKey) {
        val onlineTodoMacIds = engineState.macs
            .filter { it.link == MacLink.ONLINE && it.caps.todos }
            .mapTo(HashSet()) { it.id }
        availableProjects.filter {
            uiState.servedByMacId != null && it.macId in onlineTodoMacIds && uiState.listsByKey[it.key]?.found != false
        }
    }
    val canAddTodo = writableProjects.isNotEmpty()

    AdaptiveSplitLayout(
        hasList = hasPairedMacs,
        hasSelection = openedProject != null,
        showOverlayList = showSidebarOverlay,
        onDismissOverlayList = onDismissSidebarOverlay,
        modifier = modifier.fillMaxSize().then(backPreview(openedProject != null) { closeProject() }),
        listPane = {
            TodosListPane(
                uiState = uiState,
                engineMacs = engineState.macs,
                activityIndex = activityIndex,
                selectedProjectKey = openedProject?.key,
                isSidebarColumn = true,
                canAddTodo = canAddTodo,
                hasActiveAway = hasActiveAway,
                snackbarHostState = snackbarHostState,
                onSelectSource = ::selectSource,
                onSearchChange = { todosStore.setSearchQuery(it) },
                onToggleEmptyExpanded = { todosStore.setEmptyExpanded(!uiState.emptyExpanded) },
                onRefresh = { scope.launch { todosStore.refresh() } },
                onOpenProject = ::openProject,
                onAddTodoClick = { showCreateSheet = true },
                onPairMac = onPairMac,
            )
        },
        detailPane = {
            when {
                !hasPairedMacs -> {
                    TodosUnpairedEmptyState(onPairMac = onPairMac)
                }
                openedProject != null -> key(openedProject.macId, openedProject.id) {
                    TodoProjectScreen(
                        target = openedProject,
                        todosStore = todosStore,
                        backend = backend,
                        onBack = if (com.naituw.humaninloop.design.LocalIsSidebarOverlay.current) ::closeProject else null,
                        onStartTaskFromTodo = onStartTaskFromTodo,
                        onOpenAgent = onOpenAgent,
                        onOpenLink = onOpenLink,
                        onOpenTodoRef = onOpenTodoRef,
                        onOpenRequest = onOpenRequest,
                    )
                }
                else -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(AskHumanTheme.colors.groupedBackground),
                        contentAlignment = Alignment.Center,
                    ) {
                        EmptyStateView(
                            title = stringResource(R.string.select_a_project),
                            description = stringResource(R.string.pick_one_from_the_list_to_see_and_edit_its_todos),
                            icon = Icons.Rounded.Checklist,
                        )
                    }
                }
            }
        },
        compactStack = {
            when {
                !hasPairedMacs -> {
                    TodosUnpairedEmptyState(onPairMac = onPairMac)
                }
                openedProject != null -> key(openedProject.macId, openedProject.id) {
                    TodoProjectScreen(
                        target = openedProject,
                        todosStore = todosStore,
                        backend = backend,
                        onBack = ::closeProject,
                        onStartTaskFromTodo = onStartTaskFromTodo,
                        onOpenAgent = onOpenAgent,
                        onOpenLink = onOpenLink,
                        onOpenTodoRef = onOpenTodoRef,
                        onOpenRequest = onOpenRequest,
                    )
                }
                else -> {
                    TodosListPane(
                        uiState = uiState,
                        engineMacs = engineState.macs,
                        activityIndex = activityIndex,
                        selectedProjectKey = null,
                        isSidebarColumn = false,
                        canAddTodo = canAddTodo,
                        hasActiveAway = hasActiveAway,
                        snackbarHostState = snackbarHostState,
                        onSelectSource = ::selectSource,
                        onSearchChange = { todosStore.setSearchQuery(it) },
                        onToggleEmptyExpanded = { todosStore.setEmptyExpanded(!uiState.emptyExpanded) },
                        onRefresh = { scope.launch { todosStore.refresh() } },
                        onOpenProject = ::openProject,
                        onAddTodoClick = { showCreateSheet = true },
                        onPairMac = onPairMac,
                    )
                }
            }
        },
    )

    val reminderError = stringResource(TodoR.string.todo_reminder_failed)
    val addedMessageTemplate = stringResource(R.string.added_to_arg, "%s")
    TodoEditSheet(
        visible = showCreateSheet,
        initialItem = null,
        initialProject = openedProject?.takeIf { it in writableProjects } ?: writableProjects.firstOrNull(),
        availableProjects = writableProjects,
        canWrite = canAddTodo,
        canOpenThread = false,
        onDismiss = { showCreateSheet = false },
        supportsReminder = { project -> engineState.macs.any { it.id == project.macId && it.caps.messageRefs } },
        onSave = { project, text, reminderOnly ->
            todosStore.addTodo(project, text, reminderOnly) { reminderFailed ->
                scope.launch { todosStore.refresh() }
                scope.launch {
                    snackbarHostState.showSnackbar(if (reminderFailed) reminderError else addedMessageTemplate.format(project.row.name))
                }
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TodosListPane(
    uiState: TodosUiState,
    engineMacs: List<com.naituw.humaninloop.engine.MacState>,
    activityIndex: TodoActivityIndex,
    selectedProjectKey: String?,
    isSidebarColumn: Boolean,
    canAddTodo: Boolean,
    hasActiveAway: Boolean,
    snackbarHostState: SnackbarHostState,
    onSelectSource: (TodoSource) -> Unit,
    onSearchChange: (String) -> Unit,
    onToggleEmptyExpanded: () -> Unit,
    onRefresh: () -> Unit,
    onOpenProject: (TodoListedProject) -> Unit,
    onAddTodoClick: () -> Unit,
    onPairMac: (() -> Unit)?,
) {
    val colors = AskHumanTheme.colors
    val floatingBarInset = LocalFloatingTabBarInset.current
    val listState = rememberLazyListState()
    val isScrolled = rememberIsHeaderScrolled(listState)
    val filteredSections = uiState.sections

    val searchEnabled = uiState.projects != null || !uiState.loadState.isFailed
    val isRefreshing = uiState.loadState == TodoLoadState.Loading && uiState.projects != null
    val servedMacName = remember(engineMacs, uiState.servedByMacId) {
        engineMacs.firstOrNull { it.id == uiState.servedByMacId }?.name
    }
    val currentChoice = remember(uiState.choices, uiState.source) {
        uiState.choices.firstOrNull { it.source == uiState.source }
    }
    val sourceTitle = currentChoice?.let { todoSourceTitle(it) }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .semantics { testTag = "todo-projects" },
        containerColor = colors.groupedBackground,
        snackbarHost = {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.padding(bottom = computeContentBottomClearanceDp(floatingBarInset.value, hasActiveAway, 0f).dp),
            )
        },
        topBar = {
            AHRootTopHeader(
                title = stringResource(R.string.todos),
                isScrolled = isScrolled,
                actions = {
                    if (engineMacs.isNotEmpty()) {
                        TodoSourceMenu(
                            choices = uiState.choices,
                            currentSource = uiState.source,
                            onSelectSource = onSelectSource,
                        )
                        AHGlassIconButton(
                            icon = Icons.Rounded.Add,
                            contentDescription = stringResource(R.string.add_todo),
                            onClick = onAddTodoClick,
                            enabled = canAddTodo,
                            iconTint = colors.accent,
                            modifier = Modifier.semantics { testTag = "todo-add-cta" },
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = onRefresh,
            modifier = Modifier
                .fillMaxSize()
                .padding(top = innerPadding.calculateTopPadding()),
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                if (searchEnabled) {
                    TodoSearchBar(
                        query = uiState.searchQuery,
                        onQueryChange = onSearchChange,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = AskHumanSpacing.pageMargin, vertical = 8.dp),
                    )
                }

                uiState.syncLine?.let { line ->
                    TodoSyncLineCard(
                        line = line,
                        viaMacName = if (uiState.source == TodoSource.ICloud) servedMacName else null,
                        modifier = Modifier.padding(horizontal = AskHumanSpacing.pageMargin, vertical = 4.dp),
                    )
                }
                if (uiState.partialFailure != null) {
                    NoticeBanner(
                        id = "todo-partial",
                        text = stringResource(TodoR.string.todo_partial_failure),
                        icon = Icons.Rounded.CloudOff,
                        tint = colors.attentionOrange,
                    )
                }
                val showFullFailure = uiState.projects == null && uiState.loadState is TodoLoadState.Failed
                val showLoadedEmpty = uiState.loadState == TodoLoadState.Loaded && filteredSections.isEmpty()

                when {
                    showFullFailure -> {
                        val failure = (uiState.loadState as TodoLoadState.Failed).failure
                        val display = todoFailureDisplay(failure, sourceTitle ?: servedMacName)
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            EmptyStateView(
                                title = display.title,
                                description = display.detail,
                                icon = display.icon,
                                actions = {
                                    if (failure == TodoFailure.NoMacs && onPairMac != null) {
                                        Button(onClick = onPairMac) {
                                            Text(text = stringResource(R.string.add_a_computer))
                                        }
                                    } else if (display.canRetry) {
                                        OutlinedButton(onClick = onRefresh) {
                                            Text(text = stringResource(R.string.try_again))
                                        }
                                    }
                                },
                            )
                        }
                    }
                    showLoadedEmpty -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            if (uiState.searchQuery.trim().isEmpty()) {
                                EmptyStateView(
                                    title = stringResource(R.string.no_projects_yet),
                                    description = stringResource(
                                        R.string.projects_show_up_here_once_an_agent_has_worked_in_b26ac6,
                                    ),
                                    icon = Icons.Rounded.Checklist,
                                )
                            } else {
                                EmptyStateView(
                                    title = stringResource(R.string.no_results),
                                    description = uiState.searchQuery.trim(),
                                    icon = Icons.Rounded.Search,
                                    actions = {
                                        OutlinedButton(onClick = { onSearchChange("") }) {
                                            Text(text = stringResource(R.string.clear))
                                        }
                                    },
                                )
                            }
                        }
                    }
                    else -> {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(
                                start = if (isSidebarColumn) 0.dp else AskHumanSpacing.pageMargin,
                                end = if (isSidebarColumn) 0.dp else AskHumanSpacing.pageMargin,
                                top = 6.dp,
                                bottom = innerPadding.calculateBottomPadding() + computeContentBottomClearanceDp(
                                    floatingBarInsetDp = floatingBarInset.value,
                                    awayStripVisible = hasActiveAway,
                                    extraPaddingDp = 24f,
                                ).dp,
                            ),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            // Stale notice when cached projects remain after a Mac disconnects
                            if (uiState.projects != null && uiState.loadState is TodoLoadState.Failed) {
                                val failure = (uiState.loadState as TodoLoadState.Failed).failure
                                item(key = "todo-stale-notice") {
                                    val who = sourceTitle ?: servedMacName ?: stringResource(R.string.your_computer)
                                    val staleText = when (failure) {
                                        TodoFailure.TimedOut -> stringResource(
                                            R.string.the_computer_did_not_answer_this_is_the_last_state_e975c7,
                                        )
                                        else -> stringResource(
                                            R.string.arg_is_not_reachable_this_is_the_last_state_it_a6977d,
                                            who,
                                        )
                                    }
                                    NoticeBanner(
                                        id = "todo-stale",
                                        text = staleText,
                                        icon = Icons.Rounded.CloudOff,
                                        tint = colors.secondaryForeground,
                                        modifier = if (isSidebarColumn) {
                                            Modifier.padding(horizontal = 12.dp)
                                        } else {
                                            Modifier
                                        },
                                    )
                                }
                            }

                            // Initial skeleton loading
                            if (uiState.projects == null &&
                                (uiState.loadState == TodoLoadState.Loading || uiState.loadState == TodoLoadState.Idle)
                            ) {
                                item(key = "todo-skeleton") {
                                    SkeletonRows(
                                        count = 3,
                                        modifier = if (isSidebarColumn) {
                                            Modifier.padding(horizontal = 12.dp)
                                        } else {
                                            Modifier
                                        },
                                    )
                                }
                            }

                            // Project sections
                            for (section in filteredSections) {
                                val sectionMacName = section.macId?.let { id ->
                                    engineMacs.firstOrNull { it.id == id }?.name
                                }
                                item(key = "header-${section.id}") {
                                    TodoSectionHeaderRow(
                                        section = section,
                                        macName = sectionMacName,
                                        onToggleEmpty = onToggleEmptyExpanded,
                                        modifier = if (isSidebarColumn) {
                                            Modifier.padding(horizontal = 14.dp)
                                        } else {
                                            Modifier.padding(horizontal = 4.dp)
                                        },
                                    )
                                }

                                if (isSidebarColumn) {
                                    itemsIndexed(
                                        items = section.rows,
                                        key = { _, project -> "${section.id}|${project.key}" },
                                    ) { index, project ->
                                        val picked = selectedProjectKey == project.key
                                        val nextPicked = index + 1 < section.rows.size &&
                                            selectedProjectKey == section.rows[index + 1].key
                                        val activity = activityIndex.activityOf(project)
                                        SidebarRowSurface(
                                            selected = picked,
                                            showsSeparator = index + 1 < section.rows.size && !picked && !nextPicked,
                                            separatorLeadingOffset = 40.dp,
                                            onClick = { onOpenProject(project) },
                                            modifier = Modifier.semantics { testTag = "todo-project-${project.id}" },
                                        ) {
                                            TodoProjectRowContent(
                                                project = project,
                                                sectionKind = section.kind,
                                                source = uiState.source,
                                                activity = activity,
                                                showsChevron = false,
                                            )
                                        }
                                    }
                                } else if (section.rows.isNotEmpty()) {
                                    item(key = "section-card-${section.id}") {
                                        AHCard(padding = 0.dp) {
                                            section.rows.forEachIndexed { index, project ->
                                                if (index > 0) {
                                                    AHInsetDivider(startIndent = 50.dp)
                                                }
                                                val activity = activityIndex.activityOf(project)
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .clickable { onOpenProject(project) }
                                                        .padding(horizontal = 14.dp, vertical = 12.dp)
                                                        .semantics { testTag = "todo-project-${project.id}" },
                                                ) {
                                                    TodoProjectRowContent(
                                                        project = project,
                                                        sectionKind = section.kind,
                                                        source = uiState.source,
                                                        activity = activity,
                                                        showsChevron = true,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            if (uiState.projects?.truncated == true) {
                                item(key = "todo-truncated") {
                                    Text(
                                        text = stringResource(R.string.only_the_most_recent_projects_are_listed),
                                        color = colors.secondaryForeground,
                                        style = AskHumanTextStyles.footnote,
                                        modifier = Modifier.padding(
                                            horizontal = if (isSidebarColumn) 16.dp else 4.dp,
                                            vertical = 4.dp,
                                        ),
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

@Composable
private fun TodosUnpairedEmptyState(onPairMac: (() -> Unit)?) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AskHumanTheme.colors.groupedBackground),
        contentAlignment = Alignment.Center,
    ) {
        EmptyStateView(
            title = stringResource(R.string.no_computer_paired),
            description = stringResource(R.string.add_a_computer_to_see_its_todos_here),
            icon = Icons.Rounded.Checklist,
            actions = if (onPairMac != null) {
                {
                    Button(onClick = onPairMac) {
                        Text(text = stringResource(R.string.add_a_computer))
                    }
                }
            } else {
                null
            },
        )
    }
}

@Composable
private fun TodoSourceMenu(
    choices: List<com.naituw.humaninloop.engine.TodoSourceChoice>,
    currentSource: TodoSource?,
    onSelectSource: (TodoSource) -> Unit,
) {
    val colors = AskHumanTheme.colors
    var expanded by remember { mutableStateOf(false) }
    val current = choices.firstOrNull { it.source == currentSource }
    val sourceAccessibility = stringResource(R.string.source)

    Box {
        AHGlassActionPill(
            label = current?.let { todoSourceTitle(it) } ?: stringResource(R.string.source),
            icon = current?.let { todoSourceIcon(it.source) } ?: Icons.Rounded.Checklist,
            trailingIcon = if (choices.isNotEmpty()) Icons.Rounded.KeyboardArrowDown else null,
            contentDescription = sourceAccessibility,
            enabled = choices.isNotEmpty(),
            onClick = { expanded = true },
            modifier = Modifier
                .widthIn(max = 156.dp)
                .semantics { testTag = "todo-source-menu" },
        )

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            for (choice in choices) {
                val isSelected = choice.source == currentSource
                val subtitle = todoSourceSubtitle(choice)
                DropdownMenuItem(
                    enabled = choice.isChoosable,
                    text = {
                        Column {
                            Text(
                                text = todoSourceTitle(choice),
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (subtitle != null) {
                                Text(
                                    text = subtitle,
                                    color = colors.secondaryForeground,
                                    style = AskHumanTextStyles.caption2,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = todoSourceIcon(choice.source),
                            contentDescription = null,
                            tint = if (choice.isChoosable) colors.foreground else colors.marker,
                        )
                    },
                    trailingIcon = if (isSelected) {
                        {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                tint = colors.accent,
                            )
                        }
                    } else {
                        null
                    },
                    onClick = {
                        expanded = false
                        onSelectSource(choice.source)
                    },
                    modifier = Modifier.semantics { testTag = "todo-source-${choice.id}" },
                )
            }
        }
    }
}

@Composable
private fun TodoSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AskHumanTheme.colors
    val shape = RoundedCornerShape(14.dp)
    val fill = if (colors.isDark) colors.secondaryBackground else colors.tertiaryFill
    Row(
        modifier = modifier
            .clip(shape)
            .background(fill, shape)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            imageVector = Icons.Rounded.Search,
            contentDescription = null,
            tint = colors.secondaryForeground,
            modifier = Modifier.size(18.dp),
        )
        val focusManager = LocalFocusManager.current
        val keyboard = LocalSoftwareKeyboardController.current
        BasicTextField(
            value = query,
            onValueChange = onQueryChange,
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = {
                keyboard?.hide()
                focusManager.clearFocus()
            }),
            textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.foreground),
            cursorBrush = SolidColor(colors.accent),
            decorationBox = { inner ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) {
                        Text(
                            text = stringResource(R.string.search_projects),
                            color = colors.secondaryForeground,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    inner()
                }
            },
            modifier = Modifier
                .weight(1f)
                .semantics { testTag = "todo-search-field" },
        )
        if (query.isNotEmpty()) {
            IconButton(
                onClick = { onQueryChange("") },
                modifier = Modifier
                    .size(24.dp)
                    .semantics { testTag = "todo-search-clear" },
            ) {
                Icon(
                    imageVector = Icons.Rounded.Cancel,
                    contentDescription = stringResource(R.string.clear),
                    tint = colors.marker,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
private fun TodoSyncLineCard(
    line: com.naituw.humaninloop.engine.TodoSyncLine,
    viaMacName: String?,
    modifier: Modifier = Modifier,
) {
    val colors = AskHumanTheme.colors
    val tint = if (line.isProblem) colors.danger else colors.secondaryForeground
    val textColor = if (line.isProblem) colors.danger else colors.foreground

    AHCard(
        modifier = modifier.semantics { testTag = "todo-sync-line" },
        padding = 12.dp,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = todoSyncLineIcon(line),
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(20.dp),
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                TodoSyncLineLabel(line = line, color = textColor)
                if (!viaMacName.isNullOrBlank()) {
                    Text(
                        text = stringResource(R.string.via_arg, viaMacName),
                        color = colors.secondaryForeground,
                        style = AskHumanTextStyles.caption2,
                    )
                }
            }
        }
    }
}

@Composable
private fun TodoSectionHeaderRow(
    section: TodoSection,
    macName: String?,
    onToggleEmpty: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AskHumanTheme.colors
    val title = todoSectionTitle(section, macName)
    if (section.kind == TodoSection.Kind.EMPTY) {
        val rotation by animateFloatAsState(
            targetValue = if (section.collapsed) 0f else 90f,
            label = "empty-section-chevron",
        )
        Row(
            modifier = modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onToggleEmpty)
                .padding(vertical = 6.dp)
                .semantics { testTag = "todo-empty-toggle" },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = title,
                color = colors.secondaryForeground,
                style = AskHumanTextStyles.footnote.copy(fontWeight = FontWeight.SemiBold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = section.total.toString(),
                color = colors.marker,
                style = AskHumanTextStyles.footnote,
            )
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = colors.secondaryForeground,
                modifier = Modifier
                    .size(16.dp)
                    .rotate(rotation),
            )
        }
    } else {
        Text(
            text = title,
            color = colors.secondaryForeground,
            style = AskHumanTextStyles.footnote.copy(fontWeight = FontWeight.SemiBold),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = modifier.padding(top = 6.dp, bottom = 2.dp),
        )
    }
}

@Composable
private fun TodoProjectRowContent(
    project: TodoListedProject,
    sectionKind: TodoSection.Kind,
    source: TodoSource?,
    activity: TodoActivity?,
    showsChevron: Boolean,
) {
    val colors = AskHumanTheme.colors
    val row = project.row
    val icon = when (row.scope) {
        "cloudOnly" -> Icons.Rounded.Cloud
        "synced" -> Icons.Rounded.FolderShared
        else -> Icons.Rounded.Folder
    }
    val subtitle = when {
        !row.repo.isNullOrBlank() -> row.repo
        row.scope == "cloudOnly" -> stringResource(R.string.only_in_icloud)
        sectionKind == TodoSection.Kind.EMPTY &&
            source == TodoSource.ICloud &&
            project.isOnlyOnItsMac &&
            project.macName.isNotBlank() -> stringResource(R.string.only_on_arg, project.macName)
        else -> null
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (row.scope == "cloudOnly") colors.accent else colors.secondaryForeground,
            modifier = Modifier.size(24.dp),
        )

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = row.name,
                    color = colors.heading,
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!row.hint.isNullOrBlank()) {
                    Text(
                        text = row.hint!!,
                        color = colors.secondaryForeground,
                        style = AskHumanTextStyles.subheadline,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    color = colors.secondaryForeground,
                    style = AskHumanTextStyles.caption2,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        if (activity != null) {
            val label = todoActivityLabel(activity)
            StatusDot(
                color = todoActivityColor(activity),
                size = 8.dp,
                modifier = Modifier.semantics { contentDescription = label },
            )
        }

        if (row.pending > 0L) {
            Box(
                modifier = Modifier
                    .background(colors.tertiaryFill, CircleShape)
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            ) {
                Text(
                    text = row.pending.toString(),
                    color = colors.secondaryForeground,
                    style = AskHumanTextStyles.subheadline.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontFeatureSettings = "tnum",
                    ),
                )
            }
        }

        if (showsChevron) {
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = colors.marker,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}
