package com.naituw.humaninloop.feature.macssettings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.naituw.humaninloop.crypto.Bytes
import com.naituw.humaninloop.design.AHCard
import com.naituw.humaninloop.design.AHChip
import com.naituw.humaninloop.design.AHInsetDivider
import com.naituw.humaninloop.design.AskHumanSpacing
import com.naituw.humaninloop.design.AskHumanTextStyles
import com.naituw.humaninloop.design.AskHumanTheme
import com.naituw.humaninloop.design.SkeletonRows
import com.naituw.humaninloop.engine.BackendException
import com.naituw.humaninloop.engine.EngineState
import com.naituw.humaninloop.engine.MacLink
import com.naituw.humaninloop.engine.MacState
import com.naituw.humaninloop.engine.RemoteBackend
import com.naituw.humaninloop.engine.TodoFailure
import com.naituw.humaninloop.engine.TodoListedProject
import com.naituw.humaninloop.engine.TodoMode
import com.naituw.humaninloop.engine.TodoRows
import com.naituw.humaninloop.engine.TodoSection
import com.naituw.humaninloop.engine.TodoSource
import com.naituw.humaninloop.engine.TodoSourceChoice
import com.naituw.humaninloop.engine.TodoSources
import com.naituw.humaninloop.engine.TodoText
import com.naituw.humaninloop.protocol.TodoOperation
import com.naituw.humaninloop.protocol.TodoProjects
import com.naituw.humaninloop.protocol.Wire
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import com.naituw.humaninloop.design.R as DesignR

/** Target project where quick-added todos are sent (local Mac project or synced iCloud repo). */
data class QuickTodoTarget(
    val macId: String,
    val macName: String,
    val projectId: String,
    val projectName: String,
    val projectHint: String? = null,
    val icloudRepo: String? = null,
) {
    val viaICloud: Boolean get() = icloudRepo != null
}

/** A timeout leaves the original Mac as the only authority on whether this add succeeded. */
internal data class QuickTodoAttempt(
    val target: QuickTodoTarget,
    val routeMacId: String,
    val operation: TodoOperation,
) {
    fun matches(next: QuickTodoTarget, text: String): Boolean =
        target.macId == next.macId && target.projectId == next.projectId &&
            target.icloudRepo == next.icloudRepo && operation.text == text
}

internal suspend fun quickTodoAttempt(
    previous: QuickTodoAttempt?,
    target: QuickTodoTarget,
    text: String,
    resolveRoute: suspend () -> Pair<String, String>?,
): QuickTodoAttempt? {
    if (previous != null && previous.matches(target, text)) return previous
    val (macId, projectId) = resolveRoute() ?: return null
    return QuickTodoAttempt(target, macId, TodoOperation(Bytes.newMsgId(), projectId, "add", text = text))
}

private enum class QuickTodoPickerStep {
    COMPOSER,
    SOURCES,
    PROJECTS,
}

/**
 * Modal bottom sheet wrapper presenting [QuickTodoView] over any active screen or sheet.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickTodoOverlay(
    visible: Boolean,
    engine: EngineState,
    backend: RemoteBackend,
    onDismiss: () -> Unit,
    onTodoAdded: (projectName: String) -> Unit,
    modifier: Modifier = Modifier,
    initialTarget: QuickTodoTarget? = null,
    onTargetChanged: (QuickTodoTarget?) -> Unit = {},
) {
    if (!visible) return
    val colors = AskHumanTheme.colors
    var sending by remember { mutableStateOf(false) }
    val sheetState = rememberModalBottomSheetState(
        skipPartiallyExpanded = true,
        confirmValueChange = { !sending },
    )

    ModalBottomSheet(
        onDismissRequest = { if (!sending) onDismiss() },
        sheetState = sheetState,
        containerColor = colors.groupedBackground,
        modifier = modifier,
    ) {
        QuickTodoView(
            engine = engine,
            backend = backend,
            initialTarget = initialTarget,
            onTargetChanged = onTargetChanged,
            onSendingChanged = { sending = it },
            onCancel = { if (!sending) onDismiss() },
            onTodoAdded = { projectName ->
                onTodoAdded(projectName)
                onDismiss()
            },
        )
    }
}

/**
 * Compact Quick Todo composer matching iOS `QuickTodoView` + `QuickTodoProjectPicker`:
 * - Two-step target picker (`Source`: iCloud / Macs -> `Projects` with search & collapsible empty section)
 * - Multiline todo input enforcing [Wire.TODO_TEXT_MAX_CHARS] (4000)
 * - Idempotent retry under the same `clientMsgId` after timeout
 * - Clear inline unavailable and error banners
 */
@Composable
fun QuickTodoView(
    engine: EngineState,
    backend: RemoteBackend,
    onCancel: () -> Unit,
    onTodoAdded: (projectName: String) -> Unit,
    modifier: Modifier = Modifier,
    initialTarget: QuickTodoTarget? = null,
    onTargetChanged: (QuickTodoTarget?) -> Unit = {},
    onSendingChanged: (Boolean) -> Unit = {},
) {
    val colors = AskHumanTheme.colors
    val scope = rememberCoroutineScope()

    var target by remember(initialTarget) { mutableStateOf(initialTarget) }
    var text by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var failureText by remember { mutableStateOf<String?>(null) }
    var pendingAttempt by remember(backend) { mutableStateOf<QuickTodoAttempt?>(null) }

    var step by remember { mutableStateOf(QuickTodoPickerStep.COMPOSER) }
    var activeSource by remember { mutableStateOf<TodoSource?>(null) }
    var searchQuery by remember { mutableStateOf("") }
    var emptyExpanded by remember { mutableStateOf(false) }

    var loadingProjects by remember { mutableStateOf(false) }
    var projectsByMac by remember { mutableStateOf<Map<String, TodoProjects>>(emptyMap()) }
    var modesByMac by remember { mutableStateOf<Map<String, TodoMode>>(emptyMap()) }
    var failureByMac by remember { mutableStateOf<Map<String, TodoFailure>>(emptyMap()) }

    fun setSendingState(value: Boolean) {
        sending = value
        onSendingChanged(value)
    }

    fun refreshAllProjects() {
        val usable = engine.macs.filter { it.link == MacLink.ONLINE && it.caps.todos }
        if (usable.isEmpty()) return
        scope.launch {
            loadingProjects = true
            val nextProjects = HashMap(projectsByMac)
            val nextModes = HashMap(modesByMac)
            val nextFailures = HashMap<String, TodoFailure>()
            for (mac in usable) {
                try {
                    val reply = backend.todoProjects(mac.id)
                    nextProjects[mac.id] = reply
                    TodoMode.fromWire(reply.mode)?.let { nextModes[mac.id] = it }
                } catch (t: Throwable) {
                    nextFailures[mac.id] = TodoFailure.of(t)
                }
            }
            projectsByMac = nextProjects
            modesByMac = nextModes
            failureByMac = nextFailures
            loadingProjects = false
        }
    }

    fun openPicker() {
        refreshAllProjects()
        val choices = TodoSources.choices(engine.macs, modesByMac)
        val available = choices.filter { it.availability == TodoSourceChoice.Availability.AVAILABLE }
        if (available.size == 1) {
            activeSource = available.first().source
            step = QuickTodoPickerStep.PROJECTS
        } else {
            step = QuickTodoPickerStep.SOURCES
        }
    }

    LaunchedEffect(Unit) {
        if (target == null && engine.macs.isNotEmpty()) {
            refreshAllProjects()
        }
    }

    // Resolve live target with up-to-date Mac display name.
    val resolvedTarget = remember(target, engine.macs) {
        val t = target ?: return@remember null
        val matched = engine.macs.firstOrNull { it.id == t.macId }
        when {
            matched != null -> t.copy(macName = matched.name)
            t.viaICloud && engine.macs.isNotEmpty() -> t
            else -> null
        }
    }

    val charCount = remember(text) {
        val trimmed = text.trim()
        trimmed.codePointCount(0, trimmed.length)
    }
    val unavailableMessage: String? = when {
        engine.macs.isEmpty() -> stringResource(R.string.ms_quick_todo_no_macs)
        resolvedTarget == null -> stringResource(DesignR.string.choose_a_project_first)
        resolvedTarget.viaICloud -> {
            val candidates = TodoSources.icloudCandidates(engine.macs, modesByMac, resolvedTarget.macId)
            if (candidates.isEmpty()) stringResource(DesignR.string.no_mac_with_icloud_sync_is_reachable_right_now) else null
        }
        else -> {
            val mac = engine.macs.firstOrNull { it.id == resolvedTarget.macId }
            when {
                mac == null -> stringResource(DesignR.string.choose_a_project_first)
                mac.link != MacLink.ONLINE -> stringResource(DesignR.string.arg_is_not_reachable_right_now, mac.name)
                !mac.caps.todos -> stringResource(DesignR.string.update_askhuman_on_arg_to_add_todos_from_here, mac.name)
                else -> null
            }
        }
    } ?: if (charCount > Wire.TODO_TEXT_MAX_CHARS) {
        stringResource(DesignR.string.that_is_too_long_arg_of_arg_characters, charCount, Wire.TODO_TEXT_MAX_CHARS)
    } else {
        null
    }

    val canSend = !sending && unavailableMessage == null && TodoText.validate(text).isSuccess

    val errOffline = stringResource(DesignR.string.the_computer_is_offline_try_again_when_it_is_back)
    val errTimeout = stringResource(DesignR.string.the_computer_did_not_answer_in_time_check_that_it_2c3cfb)
    val errProjectGone = stringResource(DesignR.string.this_project_is_no_longer_there)
    val errNotSaved = stringResource(DesignR.string.the_computer_could_not_save_that)

    fun submitQuickTodo() {
        if (!canSend) return
        val currentTarget = resolvedTarget ?: return
        val validated = TodoText.validate(text).getOrNull() ?: return
        scope.launch {
            setSendingState(true)
            failureText = null
            try {
                val attempt = quickTodoAttempt(pendingAttempt, currentTarget, validated) {
                    if (!currentTarget.viaICloud) return@quickTodoAttempt currentTarget.macId to currentTarget.projectId
                    val candidates = TodoSources.icloudCandidates(engine.macs, modesByMac, currentTarget.macId)
                    if (currentTarget.macId in candidates) return@quickTodoAttempt currentTarget.macId to currentTarget.projectId
                    for (cid in candidates) {
                        val reply = try {
                            backend.todoProjects(cid)
                        } catch (_: BackendException.MacOffline) {
                            continue
                        }
                        if (reply.mode != "icloud") continue
                        val row = reply.projects.firstOrNull { it.repo == currentTarget.icloudRepo } ?: continue
                        return@quickTodoAttempt cid to row.id
                    }
                    null
                }
                if (attempt == null) {
                    failureText = errOffline
                    return@launch
                }
                // Save the actual wire operation before suspension, including any iCloud reroute.
                pendingAttempt = attempt
                val ack = backend.todoApply(attempt.routeMacId, attempt.operation)
                pendingAttempt = null
                when (ack.status) {
                    "ok" -> {
                        text = ""
                        AppDiagnostics.note("dev", "quick todo added")
                        onTodoAdded(currentTarget.projectName)
                    }
                    "notFound" -> {
                        target = null
                        onTargetChanged(null)
                        failureText = errProjectGone
                        openPicker()
                    }
                    else -> {
                        failureText = errNotSaved
                    }
                }
            } catch (e: BackendException) {
                when (e) {
                    is BackendException.TimedOut -> {
                        failureText = errTimeout
                    }
                    is BackendException.MacOffline, is BackendException.UnknownMac -> {
                        failureText = errOffline
                    }
                    else -> {
                        failureText = errNotSaved
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                failureText = errNotSaved
            } finally {
                setSendingState(false)
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = AskHumanSpacing.pageMargin)
            .padding(bottom = 20.dp)
            .semantics { testTag = "quick-todo-view" },
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        when (step) {
            QuickTodoPickerStep.COMPOSER -> {
                // Header bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(
                        onClick = onCancel,
                        enabled = !sending,
                        modifier = Modifier.semantics { testTag = "quick-todo-cancel" },
                    ) {
                        Text(
                            text = stringResource(DesignR.string.cancel),
                            color = colors.secondaryForeground,
                        )
                    }
                    Text(
                        text = stringResource(DesignR.string.quick_todo),
                        color = colors.heading,
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (sending) {
                        CircularProgressIndicator(
                            modifier = Modifier
                                .size(20.dp)
                                .semantics { testTag = "quick-todo-sending" },
                            strokeWidth = 2.dp,
                            color = colors.accent,
                        )
                    } else {
                        Button(
                            onClick = ::submitQuickTodo,
                            enabled = canSend,
                            modifier = Modifier.semantics { testTag = "quick-todo-send" },
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Send,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.size(6.dp))
                            Text(text = stringResource(DesignR.string.add))
                        }
                    }
                }

                // Target project row
                AHCard {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = AskHumanSpacing.minTouchTarget)
                            .clickable(enabled = !sending) { openPicker() }
                            .semantics { testTag = "quick-todo-project" },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            imageVector = if (resolvedTarget == null) Icons.Rounded.FolderOff else Icons.Rounded.Folder,
                            contentDescription = null,
                            tint = if (resolvedTarget == null) colors.secondaryForeground else colors.accent,
                            modifier = Modifier.size(22.dp),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            if (resolvedTarget != null) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = resolvedTarget.projectName,
                                        color = colors.heading,
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    resolvedTarget.projectHint?.let { hint ->
                                        Text(
                                            text = hint,
                                            color = colors.secondaryForeground,
                                            style = AskHumanTextStyles.footnote,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                Text(
                                    text = if (resolvedTarget.viaICloud) {
                                        stringResource(DesignR.string.icloud)
                                    } else {
                                        resolvedTarget.macName
                                    },
                                    color = colors.secondaryForeground,
                                    style = AskHumanTextStyles.caption2,
                                )
                            } else {
                                Text(
                                    text = stringResource(DesignR.string.choose_a_project),
                                    color = colors.accent,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                )
                            }
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = null,
                            tint = colors.secondaryForeground,
                        )
                    }
                }

                // Todo text input
                AHCard {
                    OutlinedTextField(
                        value = text,
                        onValueChange = {
                            text = it
                            failureText = null
                        },
                        enabled = !sending,
                        placeholder = { Text(stringResource(DesignR.string.new_todo)) },
                        minLines = 3,
                        maxLines = 8,
                        isError = charCount > Wire.TODO_TEXT_MAX_CHARS,
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics { testTag = "quick-todo-field" },
                    )
                    if (charCount >= Wire.TODO_TEXT_MAX_CHARS - 500) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "$charCount / ${Wire.TODO_TEXT_MAX_CHARS}",
                            color = if (charCount > Wire.TODO_TEXT_MAX_CHARS) colors.danger else colors.secondaryForeground,
                            style = AskHumanTextStyles.caption2,
                        )
                    }
                }

                // Failure or unavailable notice
                val noteText = failureText ?: unavailableMessage
                if (noteText != null) {
                    Text(
                        text = noteText,
                        color = if (failureText != null) colors.danger else colors.secondaryForeground,
                        style = AskHumanTextStyles.footnote,
                        modifier = Modifier
                            .padding(horizontal = 4.dp)
                            .semantics { testTag = "quick-todo-note" },
                    )
                }
            }

            QuickTodoPickerStep.SOURCES -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = { step = QuickTodoPickerStep.COMPOSER }) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.ms_dev_back),
                            tint = colors.accent,
                        )
                    }
                    Text(
                        text = stringResource(DesignR.string.source),
                        color = colors.heading,
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = ::refreshAllProjects, enabled = !loadingProjects) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = stringResource(DesignR.string.refresh),
                            tint = colors.accent,
                        )
                    }
                }

                val choices = remember(engine.macs, modesByMac) {
                    TodoSources.choices(engine.macs, modesByMac)
                }
                if (loadingProjects && projectsByMac.isEmpty()) {
                    SkeletonRows(count = 2, showHeader = false)
                } else {
                    AHCard(padding = 0.dp) {
                        choices.forEachIndexed { idx, choice ->
                            if (idx > 0) {
                                AHInsetDivider(startIndent = 48.dp)
                            }
                            val enabled = choice.availability == TodoSourceChoice.Availability.AVAILABLE
                            val title = choice.title ?: stringResource(DesignR.string.icloud)
                            val subtitle = when (choice.availability) {
                                TodoSourceChoice.Availability.AVAILABLE -> null
                                TodoSourceChoice.Availability.OFFLINE -> stringResource(DesignR.string.offline)
                                TodoSourceChoice.Availability.NEEDS_UPDATE -> stringResource(DesignR.string.needs_an_update)
                                TodoSourceChoice.Availability.NO_SYNC -> stringResource(DesignR.string.no_mac_has_icloud_sync_on)
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = AskHumanSpacing.minTouchTarget)
                                    .clickable(enabled = enabled) {
                                        activeSource = choice.source
                                        searchQuery = ""
                                        emptyExpanded = false
                                        step = QuickTodoPickerStep.PROJECTS
                                    }
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Icon(
                                    imageVector = if (choice.source == TodoSource.ICloud) {
                                        Icons.Rounded.Cloud
                                    } else {
                                        Icons.Rounded.Computer
                                    },
                                    contentDescription = null,
                                    tint = if (enabled) colors.accent else colors.secondaryForeground,
                                    modifier = Modifier.size(22.dp),
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = title,
                                        color = if (enabled) colors.heading else colors.secondaryForeground,
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                    )
                                    if (subtitle != null) {
                                        Text(
                                            text = subtitle,
                                            color = colors.secondaryForeground,
                                            style = AskHumanTextStyles.caption2,
                                        )
                                    }
                                }
                                if (enabled) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                        contentDescription = null,
                                        tint = colors.secondaryForeground,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            QuickTodoPickerStep.PROJECTS -> {
                val src = activeSource ?: TodoSource.ICloud
                val sourceTitle = when (src) {
                    TodoSource.ICloud -> stringResource(DesignR.string.icloud)
                    is TodoSource.Mac -> engine.macs.firstOrNull { it.id == src.macId }?.name
                        ?: stringResource(DesignR.string.computer)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = { step = QuickTodoPickerStep.SOURCES }) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.ms_dev_back),
                            tint = colors.accent,
                        )
                    }
                    Text(
                        text = sourceTitle,
                        color = colors.heading,
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    IconButton(onClick = ::refreshAllProjects, enabled = !loadingProjects) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = stringResource(DesignR.string.refresh),
                            tint = colors.accent,
                        )
                    }
                }

                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text(stringResource(DesignR.string.search_projects)) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                val listedProjects = remember(src, projectsByMac, engine.macs, modesByMac) {
                    computeListedProjects(src, projectsByMac, engine.macs, modesByMac)
                }
                val sections = remember(listedProjects, src, searchQuery, emptyExpanded) {
                    TodoRows.sections(listedProjects, src, searchQuery, emptyExpanded)
                }

                if (loadingProjects && listedProjects.isEmpty()) {
                    SkeletonRows(count = 3, showHeader = false)
                } else if (sections.isEmpty()) {
                    AHCard {
                        Text(
                            text = if (searchQuery.isBlank()) {
                                stringResource(DesignR.string.no_projects_yet)
                            } else {
                                stringResource(DesignR.string.no_results)
                            },
                            color = colors.secondaryForeground,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 360.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        for (section in sections) {
                            item(key = "header-${section.id}") {
                                QuickTodoSectionHeader(
                                    section = section,
                                    macs = engine.macs,
                                    emptyExpanded = emptyExpanded,
                                    onToggleEmpty = { emptyExpanded = !emptyExpanded },
                                )
                            }
                            if (!section.collapsed) {
                                items(section.rows, key = { it.key }) { project ->
                                    val isCurrent = resolvedTarget?.let { t ->
                                        if (t.icloudRepo != null) {
                                            src == TodoSource.ICloud && project.repo == t.icloudRepo
                                        } else {
                                            t.macId == project.macId && t.projectId == project.id
                                        }
                                    } == true

                                    AHCard(padding = 12.dp) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable {
                                                    val repo = if (src == TodoSource.ICloud && !project.isOnlyOnItsMac) {
                                                        project.repo
                                                    } else {
                                                        null
                                                    }
                                                    val chosen = QuickTodoTarget(
                                                        macId = project.macId,
                                                        macName = project.macName,
                                                        projectId = project.id,
                                                        projectName = project.name,
                                                        projectHint = project.hint,
                                                        icloudRepo = repo,
                                                    )
                                                    target = chosen
                                                    onTargetChanged(chosen)
                                                    failureText = null
                                                    step = QuickTodoPickerStep.COMPOSER
                                                },
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        ) {
                                            Icon(
                                                imageVector = if (project.scope == "cloudOnly") {
                                                    Icons.Rounded.Cloud
                                                } else {
                                                    Icons.Rounded.Folder
                                                },
                                                contentDescription = null,
                                                tint = if (project.scope == "cloudOnly") {
                                                    colors.accent
                                                } else {
                                                    colors.secondaryForeground
                                                },
                                                modifier = Modifier.size(20.dp),
                                            )
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = project.name,
                                                    color = colors.heading,
                                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                val sub = project.repo
                                                    ?: project.hint
                                                    ?: if (project.scope == "cloudOnly") {
                                                        stringResource(DesignR.string.only_in_icloud)
                                                    } else {
                                                        null
                                                    }
                                                if (!sub.isNullOrBlank()) {
                                                    Text(
                                                        text = sub,
                                                        color = colors.secondaryForeground,
                                                        style = AskHumanTextStyles.caption2,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                }
                                            }
                                            if (project.pending > 0) {
                                                AHChip(
                                                    text = project.pending.toString(),
                                                    tint = colors.secondaryForeground,
                                                )
                                            }
                                            if (isCurrent) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Check,
                                                    contentDescription = null,
                                                    tint = colors.accent,
                                                    modifier = Modifier.size(18.dp),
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
    }
}

@Composable
private fun QuickTodoSectionHeader(
    section: TodoSection,
    macs: List<MacState>,
    emptyExpanded: Boolean,
    onToggleEmpty: () -> Unit,
) {
    val colors = AskHumanTheme.colors
    val title = when (section.kind) {
        TodoSection.Kind.WITH_TODOS -> stringResource(DesignR.string.todo_projects)
        TodoSection.Kind.SYNCED -> stringResource(DesignR.string.synced_with_icloud)
        TodoSection.Kind.RECENT -> stringResource(DesignR.string.recent_projects)
        TodoSection.Kind.EMPTY -> stringResource(DesignR.string.no_todos_yet)
        TodoSection.Kind.LOCAL_ONLY -> {
            val macName = macs.firstOrNull { it.id == section.macId }?.name.orEmpty()
            stringResource(DesignR.string.only_on_arg, macName)
        }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (section.kind == TodoSection.Kind.EMPTY) {
                    Modifier.clickable(onClick = onToggleEmpty)
                } else {
                    Modifier
                },
            )
            .padding(horizontal = 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            color = colors.secondaryForeground,
            style = AskHumanTextStyles.footnote.copy(fontWeight = FontWeight.SemiBold),
            modifier = Modifier.weight(1f),
        )
        if (section.kind == TodoSection.Kind.EMPTY) {
            Icon(
                imageVector = if (emptyExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                contentDescription = null,
                tint = colors.secondaryForeground,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

private fun computeListedProjects(
    source: TodoSource,
    projectsByMac: Map<String, TodoProjects>,
    macs: List<MacState>,
    modes: Map<String, TodoMode>,
): List<TodoListedProject> = when (source) {
    is TodoSource.Mac -> {
        val reply = projectsByMac[source.macId] ?: return emptyList()
        TodoRows.listed(reply, source, source.macId, macs, emptyMap())
    }
    TodoSource.ICloud -> {
        val candidates = TodoSources.icloudCandidates(macs, modes, null)
        val serverId = candidates.firstOrNull { projectsByMac[it]?.mode == "icloud" } ?: return emptyList()
        val reply = projectsByMac[serverId] ?: return emptyList()
        val others = projectsByMac.filterKeys { it != serverId }.filterValues { it.mode == "icloud" }
        TodoRows.listed(reply, TodoSource.ICloud, serverId, macs, others)
    }
}
