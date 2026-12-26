package com.naituw.humaninloop.feature.agents

import android.content.Context
import android.content.ContextWrapper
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tag
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.naituw.humaninloop.android.AndroidBiometricGate
import com.naituw.humaninloop.android.BiometricOutcome
import com.naituw.humaninloop.design.AHCard
import com.naituw.humaninloop.design.AHChip
import com.naituw.humaninloop.design.AHDetailTopHeader
import com.naituw.humaninloop.design.AHInsetDivider
import com.naituw.humaninloop.design.AgentBadge
import com.naituw.humaninloop.design.AskHumanSpacing
import com.naituw.humaninloop.design.AskHumanTextStyles
import com.naituw.humaninloop.design.AskHumanTheme
import com.naituw.humaninloop.design.rememberIsHeaderScrolled
import com.naituw.humaninloop.design.EmptyStateView
import com.naituw.humaninloop.design.FlowChipRow
import com.naituw.humaninloop.design.MarkTile
import com.naituw.humaninloop.design.R as DesignR
import com.naituw.humaninloop.engine.EngineState
import com.naituw.humaninloop.engine.MacLink
import com.naituw.humaninloop.engine.RemoteBackend
import com.naituw.humaninloop.engine.TaskSkillsState
import com.naituw.humaninloop.engine.TaskDraft
import com.naituw.humaninloop.engine.TaskLaunchLocation
import com.naituw.humaninloop.engine.TaskOptionsState
import com.naituw.humaninloop.engine.TaskProgress
import com.naituw.humaninloop.engine.TaskSkillsKey
import com.naituw.humaninloop.protocol.AgentOption
import com.naituw.humaninloop.protocol.SkillOption
import com.naituw.humaninloop.protocol.SkillScope
import com.naituw.humaninloop.protocol.TaskCreate
import com.naituw.humaninloop.protocol.TaskSpeed
import com.naituw.humaninloop.protocol.Wire
import com.naituw.humaninloop.store.DraftStore
import com.naituw.humaninloop.store.NewTaskDraft
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Modal composer for starting a new Agent task on a paired Mac, complete with Workspace/Agent/Model/
 * Effort/Speed/Permission pickers, `/skill` inline autocomplete (max 8), Start-from-Todo picker,
 * `markPreset`-gated Session Mark preset, attachments, and `AndroidBiometricGate` confirmation.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NewTaskSheet(
    engineState: EngineState,
    backend: RemoteBackend,
    onDismiss: () -> Unit,
    onTaskCreated: (taskId: String) -> Unit,
    preferredMacId: String? = null,
    initialWorkspaceId: String? = null,
    initialTodoId: String? = null,
    initialPrompt: String = "",
    draftStore: DraftStore? = null,
    rejectedDraft: TaskDraft? = null,
    rejectedTaskId: String? = null,
) {
    val session = agentsViewModel(backend)
    var submitting by remember { mutableStateOf(false) }
    val sheetState = rememberModalBottomSheetState(
        skipPartiallyExpanded = true,
        confirmValueChange = { !submitting },
    )
    ModalBottomSheet(
        onDismissRequest = { if (!submitting) onDismiss() },
        sheetState = sheetState,
        containerColor = AskHumanTheme.colors.groupedBackground,
    ) {
        NewTaskFormContent(
            engineState = engineState,
            backend = backend,
            onDismiss = onDismiss,
            onTaskCreated = { id, draft ->
                session.retainUntilResolved(backend, id, draft)
                onTaskCreated(id)
            },
            preferredMacId = preferredMacId,
            initialWorkspaceId = initialWorkspaceId,
            initialTodoId = initialTodoId,
            initialPrompt = initialPrompt,
            draftStore = draftStore,
            rejectedDraft = rejectedDraft,
            rejectedTaskId = rejectedTaskId,
            submitting = submitting,
            onSubmitting = { submitting = it },
        )
    }
}

@Composable
private fun NewTaskFormContent(
    engineState: EngineState,
    backend: RemoteBackend,
    onDismiss: () -> Unit,
    onTaskCreated: (taskId: String, draft: TaskDraft) -> Unit,
    preferredMacId: String?,
    initialWorkspaceId: String?,
    initialTodoId: String?,
    initialPrompt: String,
    draftStore: DraftStore?,
    rejectedDraft: TaskDraft?,
    rejectedTaskId: String?,
    submitting: Boolean,
    onSubmitting: (Boolean) -> Unit,
) {
    val colors = AskHumanTheme.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val choices = remember { TaskAgentChoices() }
    val capableMacs = remember(engineState.macs) {
        AgentCapabilityGating.taskCapableMacs(engineState.macs)
    }
    var selectedMacId by rememberSaveable(preferredMacId) {
        mutableStateOf(taskDestinationId(preferredMacId, engineState.macs))
    }
    LaunchedEffect(capableMacs.firstOrNull()?.id) {
        if (selectedMacId == null) selectedMacId = capableMacs.firstOrNull()?.id
    }
    val ownerId = selectedMacId.orEmpty()
    val pinnedMac = engineState.macs.firstOrNull { it.id == ownerId }
    val selectedMac = capableMacs.firstOrNull { it.id == ownerId }
    val pinnedName = rememberSaveable(ownerId) { pinnedMac?.name ?: ownerId }
    val optionsState = engineState.taskOptions[ownerId]
    val options = (optionsState as? TaskOptionsState.Ready)?.options
    var initialMacId by rememberSaveable { mutableStateOf(selectedMacId) }
    LaunchedEffect(selectedMacId) {
        if (initialMacId == null) initialMacId = selectedMacId
    }
    val useInitialTarget = initialMacId == null || ownerId == initialMacId
    val originTodo = initialTodoId.takeIf { useInitialTarget }
    val draftOrigin = rejectedTaskId?.let(::rejectedDraftKey) ?: originTodo
    var seed by remember(rejectedTaskId) {
        mutableStateOf(rejectedDraft?.takeIf { useInitialTarget }?.let { TaskSeed.rejected(ownerId, it) })
    }
    val editor = remember(draftStore, ownerId, draftOrigin) {
        AgentDraftSession(draftStore.takeIf { selectedMacId != null }, ownerId, originTodo = draftOrigin, seed = seed)
    }
    LaunchedEffect(editor) { editor.restore() }
    if (!editor.ready) {
        CircularProgressIndicator(modifier = Modifier.padding(16.dp))
        return
    }

    val saved = editor.restoredTask
    var selectedWorkspaceId by remember(editor) {
        mutableStateOf(saved?.workspaceId ?: initialWorkspaceId.takeIf { useInitialTarget })
    }
    var selectedAgentKind by remember(editor) { mutableStateOf(saved?.agentKind) }
    var selectedModelId by remember(editor) { mutableStateOf(saved?.model) }
    var selectedEffort by remember(editor) { mutableStateOf(saved?.effort) }
    var allowMax by remember(editor) { mutableStateOf(saved?.allowMax == true) }
    var fastSpeed by remember(editor) { mutableStateOf(saved?.speed == TaskSpeed.FAST) }
    var selectedPermission by remember(editor) { mutableStateOf(saved?.permission ?: TaskCreate.PERMISSION_DEFAULT) }
    var requestedTodoId by remember(editor) { mutableStateOf(if (saved == null) originTodo else saved.todoId) }
    var presetMark by remember(editor) { mutableStateOf(saved?.mark) }
    var promptField by remember(editor) {
        val text = editor.restoredText ?: initialPrompt.takeIf { useInitialTarget }.orEmpty()
        mutableStateOf(TextFieldValue(text, TextRange(text.length)))
    }
    val selectedSkills = remember(editor) { mutableStateListOf<String>().apply { addAll(saved?.skills.orEmpty()) } }
    val attachments = editor.attachments
    LaunchedEffect(editor) {
        editor.observe({ promptField.text }) {
            NewTaskDraft(
                macId = ownerId, workspaceId = selectedWorkspaceId, agentKind = selectedAgentKind,
                permission = selectedPermission, todoId = requestedTodoId, model = selectedModelId,
                effort = selectedEffort, speed = if (fastSpeed) TaskSpeed.FAST else null,
                allowMax = allowMax, skills = selectedSkills.toList(), mark = presetMark,
                updatedAtMs = 0L,
            )
        }
    }

    fun selectAgent(kind: String?) {
        if (selectedAgentKind == kind) return
        choices.save(ownerId, selectedAgentKind, selectedPermission, presetMark)
        selectedAgentKind = kind
        selectedModelId = null
        selectedEffort = null
        fastSpeed = false
        allowMax = false
        val choice = choices[ownerId, kind]
        presetMark = choice.mark
        selectedPermission = choice.permission
    }

    var showSkillPicker by remember { mutableStateOf(false) }
    var showMarkPresetPicker by remember { mutableStateOf(false) }
    var errorMessage by remember(editor) { mutableStateOf<String?>(null) }
    val picker = rememberAgentAttachmentPicker(editor, submitting) { errorMessage = it }
    val createFailedMsg = stringResource(DesignR.string.could_not_start_the_task)
    suspend fun load(action: suspend () -> Unit) {
        try {
            action()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            errorMessage = error.message ?: createFailedMsg
        }
    }

    // Fetch task options when Mac changes.
    LaunchedEffect(selectedMac?.id) {
        val macId = selectedMac?.id ?: return@LaunchedEffect
        load { backend.loadTaskOptions(macId) }
    }

    // Populate default workspace, agent, and permission once options arrive.
    LaunchedEffect(editor, options) {
        val opts = options ?: return@LaunchedEffect
        if (selectedWorkspaceId == null) {
            selectedWorkspaceId = opts.workspaces.firstOrNull()?.id
        }
        if (selectedAgentKind == null) {
            selectAgent(opts.agents.firstOrNull { it.ready }?.kind ?: opts.agents.firstOrNull()?.kind)
        }
        val effectiveAgent = opts.agents.firstOrNull { it.kind == selectedAgentKind }
        if (effectiveAgent?.models.orEmpty().none { it.id == selectedModelId }) selectedModelId = null
        if (selectedEffort !in AgentCapabilityGating.availableEfforts(effectiveAgent, selectedModelId)) selectedEffort = null
        if (!AgentCapabilityGating.offersPermissionChoice(opts, effectiveAgent)) {
            selectedPermission = TaskCreate.PERMISSION_DEFAULT
        }
    }

    val selectedWorkspace = options?.workspaces?.firstOrNull { it.id == selectedWorkspaceId }
    val selectedAgent = options?.agents?.firstOrNull { it.kind == selectedAgentKind }

    // Fetch workspace todos and skills whenever workspace / agent changes.
    LaunchedEffect(selectedMac?.id, selectedWorkspace?.id) {
        val macId = selectedMac?.id ?: return@LaunchedEffect
        val wsId = selectedWorkspace?.id ?: return@LaunchedEffect
        load { backend.loadTaskTodos(macId, wsId) }
    }
    LaunchedEffect(selectedMac?.id, selectedWorkspace?.id, selectedAgent?.kind, selectedMac?.caps?.taskSkills) {
        val macId = selectedMac?.id ?: return@LaunchedEffect
        val wsId = selectedWorkspace?.id ?: return@LaunchedEffect
        val kind = selectedAgent?.kind ?: return@LaunchedEffect
        if (selectedMac?.caps?.taskSkills == true) {
            load { backend.loadTaskSkills(macId, wsId, kind) }
        }
    }

    val skillsKey = if (selectedMacId != null && selectedWorkspaceId != null && selectedAgentKind != null) {
        TaskSkillsKey(selectedMacId!!, selectedWorkspaceId!!, selectedAgentKind!!)
    } else {
        null
    }
    val skillsState = skillsKey?.let { engineState.taskSkills[it] }
    val allSkills = (skillsState as? TaskSkillsState.Ready)?.skills?.skills.orEmpty()
    val todoCatalog = selectedWorkspace?.let { engineState.todos(ownerId, it.id) }
    val workspaceTodos = todoCatalog.orEmpty()
    val selectedTodoId = workspaceTodoId(requestedTodoId, originTodo, todoCatalog)

    val slashQuery = remember(promptField) {
        SkillSlashParser.detectQuery(
            text = promptField.text,
            cursorOffset = promptField.selection.start,
            hasSelection = !promptField.selection.collapsed,
            hasComposition = promptField.composition != null,
        )
    }
    val inlineSkillSuggestions = remember(allSkills, slashQuery, selectedSkills.toList()) {
        if (slashQuery == null) {
            emptyList()
        } else {
            SkillSlashParser.filterSuggestions(
                skills = allSkills,
                query = slashQuery.query,
                alreadySelected = selectedSkills.toSet(),
                limit = SkillSlashParser.MAX_INLINE_SUGGESTIONS,
            )
        }
    }

    val authCancelledMsg = stringResource(R.string.agents_auth_cancelled)
    val authRequiredMsg = stringResource(R.string.agents_auth_required)
    val biometricTitle = stringResource(DesignR.string.new_task)
    val biometricSubtitle = stringResource(DesignR.string.confirm_that_it_is_you_before_an_agent_is_started_75159a)

    val payload = if (selectedWorkspace != null && selectedAgent != null) {
        TaskDraft(
            workspaceId = selectedWorkspace.id,
            workspaceName = selectedWorkspace.label,
            agentKind = selectedAgent.kind,
            agentLabel = selectedAgent.label,
            permission = AgentCapabilityGating.resolveTaskPermission(options, selectedAgent, selectedPermission),
            todoId = selectedTodoId,
            model = selectedModelId,
            effort = selectedEffort,
            modelLabel = selectedAgent.models?.firstOrNull { it.id == selectedModelId }?.label,
            speed = AgentCapabilityGating.resolveTaskSpeed(selectedAgent, selectedModelId, fastSpeed),
            allowMax = AgentCapabilityGating.resolveAllowMax(selectedAgent, allowMax),
            files = attachments.toList(),
            skills = selectedSkills.toList(),
            mark = presetMark.takeIf { AgentCapabilityGating.showMarkPresetRow(selectedAgent) },
            text = promptField.text.trim(),
        )
    } else null
    val issue = when {
        !validPrompt(promptField.text) -> TaskIssue.PROMPT
        selectedWorkspaceId != null && selectedWorkspace == null -> TaskIssue.OPTIONS
        selectedAgentKind != null && selectedAgent == null -> TaskIssue.OPTIONS
        else -> payload?.let { taskIssue(engineState, ownerId, it) }
    }

    if (showSkillPicker) {
        SkillPickerDialog(
            skills = allSkills,
            selectedNames = selectedSkills.toSet(),
            onToggle = { name ->
                if (name in selectedSkills) {
                    selectedSkills.remove(name)
                } else if (selectedSkills.size < Wire.MAX_TASK_SKILLS) {
                    selectedSkills.add(name)
                }
            },
            onRefresh = {
                val macId = selectedMacId ?: return@SkillPickerDialog
                val wsId = selectedWorkspaceId ?: return@SkillPickerDialog
                val kind = selectedAgentKind ?: return@SkillPickerDialog
                scope.launch { load { backend.loadTaskSkills(macId, wsId, kind, forceReload = true) } }
            },
            onDismiss = { showSkillPicker = false },
        )
    }

    if (showMarkPresetPicker && selectedMacId != null && selectedAgent != null) {
        SessionMarkEditorSheet(
            macId = selectedMacId!!,
            macName = selectedMac?.name.orEmpty(),
            agentKind = selectedAgent.kind,
            agentLabel = selectedAgent.label,
            initialMark = presetMark,
            initialTitle = "",
            markBook = engineState.marks,
            titleEditable = false,
            onSaveMark = { mark ->
                presetMark = mark
                showMarkPresetPicker = false
            },
            onDismiss = { showMarkPresetPicker = false },
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = AskHumanSpacing.pageMargin, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(DesignR.string.new_task),
                style = MaterialTheme.typography.titleLarge,
                color = colors.heading,
            )
            IconButton(onClick = onDismiss, enabled = !submitting) {
                Icon(Icons.Rounded.Close, contentDescription = stringResource(DesignR.string.cancel))
            }
        }

        DropdownPickerRow(
            label = stringResource(DesignR.string.mac),
            value = pinnedMac?.name ?: pinnedName.ifBlank { stringResource(DesignR.string.select_a_mac) },
            options = capableMacs.map { it.id to it.name },
            enabled = !submitting && !picker.preparing,
            onSelect = { id ->
                if (id != ownerId) {
                    choices.save(ownerId, selectedAgentKind, selectedPermission, presetMark)
                    seed = if (attachments.isNotEmpty() || promptField.text.isNotEmpty()) {
                        TaskSeed(NewTaskDraft(id, text = promptField.text), attachments.toList())
                    } else null
                    selectedMacId = id
                }
            },
        )
        DraftSaveWarning(editor)
        if (editor.openedExistingTask && rejectedTaskId == null) {
            Text(stringResource(R.string.agents_existing_draft), style = AskHumanTextStyles.footnote)
        }
        if (selectedMac == null) {
            val message = when {
                selectedMacId == null -> stringResource(R.string.agents_no_mac_ready_desc)
                pinnedMac == null -> stringResource(R.string.agents_task_mac_missing, pinnedName)
                pinnedMac.link != MacLink.ONLINE -> stringResource(R.string.agents_task_mac_offline, pinnedMac.name)
                else -> stringResource(R.string.agents_task_mac_unsupported, pinnedMac.name)
            }
            Text(message, color = colors.warningInk, style = AskHumanTextStyles.footnote)
            selectedWorkspaceId?.let {
                Text(stringResource(R.string.agents_pinned_workspace, selectedWorkspace?.label ?: it))
            }
            if (options == null) {
                Text(promptField.text, style = AskHumanTextStyles.footnote)
                attachments.forEach { Text(it.name, style = AskHumanTextStyles.caption2) }
                Button(onClick = {}, enabled = false) { Text(stringResource(R.string.agents_start_agent_task)) }
                return@Column
            }
        }
        if (editor.missingFiles) Text(stringResource(R.string.agents_attachment_unreadable), color = colors.dangerInk)
        if (options == null) {
            errorMessage?.let { Text(it, style = AskHumanTextStyles.footnote, color = colors.dangerInk) }
        }
        when (optionsState) {
            null, TaskOptionsState.Loading -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(vertical = 8.dp),
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Text(
                        stringResource(R.string.agents_loading_mac_options),
                        style = AskHumanTextStyles.footnote,
                        color = colors.secondaryForeground,
                    )
                }
            }

            is TaskOptionsState.Failed -> {
                AHCard(tint = colors.danger) {
                    Text(optionsState.message, style = AskHumanTextStyles.footnote, color = colors.dangerInk)
                    TextButton(
                        onClick = {
                            selectedMacId?.let { id ->
                                scope.launch { load { backend.loadTaskOptions(id, forceReload = true) } }
                            }
                        },
                    ) {
                        Text(stringResource(DesignR.string.try_again))
                    }
                }
            }

            is TaskOptionsState.Ready -> {
                val opts = optionsState.options
                if (!opts.enabled) {
                    AHCard(tint = colors.warning) {
                        Text(
                            text = opts.blocked ?: stringResource(DesignR.string.agent_tasks_are_turned_off_in_askhuman_settings_on_33bdc9),
                            style = AskHumanTextStyles.footnote,
                            color = colors.warningInk,
                        )
                    }
                } else {
                    DropdownPickerRow(
                        label = stringResource(DesignR.string.workspace),
                        value = selectedWorkspace?.label ?: selectedWorkspaceId ?: stringResource(DesignR.string.select_a_project),
                        options = opts.workspaces.map { it.id to "${it.label} (${it.subtitle})" },
                        enabled = !submitting,
                        onSelect = {
                            if (selectedWorkspaceId != it) {
                                selectedWorkspaceId = it
                                if (requestedTodoId != originTodo) requestedTodoId = null
                            }
                        },
                    )

                    AgentOptionSelector(
                        agents = opts.agents,
                        selectedKind = selectedAgentKind,
                        onSelect = ::selectAgent,
                        enabled = !submitting,
                    )

                    // Model / Effort / Max / Speed / Permissions
                    val models = selectedAgent?.models.orEmpty()
                    if (models.isNotEmpty()) {
                        val defaultLabel = selectedAgent?.defaultModel?.label
                            ?: stringResource(DesignR.string.agents_own_setting)
                        DropdownPickerRow(
                            label = stringResource(DesignR.string.model),
                            enabled = !submitting,
                            value = models.firstOrNull { it.id == selectedModelId }?.label ?: defaultLabel,
                            options = listOf("" to defaultLabel) + models.map { it.id to it.label },
                            onSelect = { id ->
                                selectedModelId = id.ifEmpty { null }
                                if (selectedEffort !in AgentCapabilityGating.availableEfforts(selectedAgent, selectedModelId)) {
                                    selectedEffort = null
                                }
                                if (!AgentCapabilityGating.supportsFastSpeed(selectedAgent, selectedModelId)) {
                                    fastSpeed = false
                                }
                            },
                        )
                    }

                    val efforts = AgentCapabilityGating.availableEfforts(selectedAgent, selectedModelId)
                    if (efforts.isNotEmpty()) {
                        AHCard(padding = 12.dp) {
                            Text(
                                text = stringResource(DesignR.string.effort),
                                style = AskHumanTextStyles.footnote.copy(fontWeight = FontWeight.SemiBold),
                                color = colors.secondaryForeground,
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            FlowChipRow {
                                FilterChip(
                                    enabled = !submitting,
                                    selected = selectedEffort == null,
                                    onClick = { selectedEffort = null },
                                    label = { Text(stringResource(DesignR.string.str_default)) },
                                )
                                efforts.forEach { effort ->
                                    FilterChip(
                                        enabled = !submitting,
                                        selected = selectedEffort == effort,
                                        onClick = { selectedEffort = effort },
                                        label = { Text(effort) },
                                    )
                                }
                            }
                        }
                    }

                    if (AgentCapabilityGating.supportsMaxMode(selectedAgent)) {
                        AHCard(padding = 12.dp) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = stringResource(DesignR.string.allow_max),
                                    style = AskHumanTextStyles.subheadline,
                                    color = colors.heading,
                                    modifier = Modifier.weight(1f),
                                )
                                Switch(enabled = !submitting, checked = allowMax, onCheckedChange = { allowMax = it })
                            }
                        }
                    }

                    if (AgentCapabilityGating.supportsFastSpeed(selectedAgent, selectedModelId)) {
                        AHCard(padding = 12.dp) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(DesignR.string.fast_mode),
                                        style = AskHumanTextStyles.subheadline,
                                        color = colors.heading,
                                    )
                                    Text(
                                        text = stringResource(DesignR.string.fast_is_quicker_but_uses_more_of_your_allowance_it_f4571b),
                                        style = AskHumanTextStyles.caption2,
                                        color = colors.secondaryForeground,
                                    )
                                }
                                Switch(enabled = !submitting, checked = fastSpeed, onCheckedChange = { fastSpeed = it })
                            }
                        }
                    }

                    when (opts.permissionMode) {
                        "yolo" -> {
                            AHCard(tint = colors.warning, padding = 12.dp) {
                                Text(
                                    text = stringResource(DesignR.string.your_mac_lets_new_tasks_skip_permission_prompts),
                                    style = AskHumanTextStyles.footnote,
                                    color = colors.warningInk,
                                )
                            }
                        }

                        "agentDefault" -> {
                            AHCard(padding = 12.dp) {
                                Text(
                                    text = stringResource(DesignR.string.the_agent_asks_before_it_acts_as_its_own_settings_3d0730),
                                    style = AskHumanTextStyles.footnote,
                                    color = colors.secondaryForeground,
                                )
                            }
                        }

                        else -> {
                            if (AgentCapabilityGating.offersPermissionChoice(opts, selectedAgent)) {
                                val permOptions = listOf(
                                    TaskCreate.PERMISSION_DEFAULT to stringResource(DesignR.string.ask_before_acting),
                                    TaskCreate.PERMISSION_YOLO to stringResource(DesignR.string.skip_permission_prompts),
                                )
                                DropdownPickerRow(
                                    label = stringResource(DesignR.string.permissions),
                                    enabled = !submitting,
                                    value = permOptions.firstOrNull { it.first == selectedPermission }?.second
                                        ?: permOptions.first().second,
                                    options = permOptions,
                                    onSelect = { selectedPermission = it },
                                )
                            } else {
                                AHCard(padding = 12.dp) {
                                    Text(
                                        text = stringResource(DesignR.string.this_agent_follows_its_own_permission_settings),
                                        style = AskHumanTextStyles.footnote,
                                        color = colors.secondaryForeground,
                                    )
                                }
                            }
                        }
                    }

                    if (workspaceTodos.isNotEmpty() || selectedTodoId != null) {
                        val activeTodo = workspaceTodos.firstOrNull { it.id == selectedTodoId }
                        val noneLabel = stringResource(DesignR.string.none)
                        DropdownPickerRow(
                            label = stringResource(R.string.agents_start_from_todo),
                            enabled = !submitting,
                            value = activeTodo?.text ?: selectedTodoId ?: noneLabel,
                            options = listOf("" to noneLabel) + workspaceTodos.map { it.id to it.text },
                            onSelect = { id -> requestedTodoId = id.ifEmpty { null } },
                        )
                    }

                    // Architecture invariant: show Mark Preset row ONLY when agentOption.markPreset == true.
                    if (AgentCapabilityGating.showMarkPresetRow(selectedAgent)) {
                        AHCard(
                            padding = 12.dp,
                            modifier = Modifier.semantics { testTag = "new-task-mark-preset-row" },
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = !submitting) { showMarkPresetPicker = true },
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                val display = presetMark?.toMarkDisplay()
                                if (display != null) {
                                    MarkTile(mark = display, side = 26.dp)
                                } else {
                                    Icon(Icons.Rounded.Tag, contentDescription = null, tint = colors.secondaryForeground)
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(R.string.agents_session_mark),
                                        style = AskHumanTextStyles.subheadline,
                                        color = colors.heading,
                                    )
                                    Text(
                                        text = display?.spokenLabel
                                            ?: stringResource(
                                                if (display != null) R.string.agents_custom_mark else R.string.agents_optional,
                                            ),
                                        style = AskHumanTextStyles.caption2,
                                        color = colors.secondaryForeground,
                                    )
                                }
                                if (presetMark != null) {
                                    IconButton(onClick = { presetMark = null }, enabled = !submitting) {
                                        Icon(Icons.Rounded.Close, contentDescription = stringResource(DesignR.string.clear_mark))
                                    }
                                } else {
                                    Icon(Icons.Rounded.ExpandMore, contentDescription = null, tint = colors.secondaryForeground)
                                }
                            }
                        }
                    }

                    // Prompt + /skill inline autocomplete
                    AHCard(padding = 12.dp) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = stringResource(R.string.agents_task_prompt),
                                style = AskHumanTextStyles.footnote.copy(fontWeight = FontWeight.SemiBold),
                                color = colors.secondaryForeground,
                            )
                            if (selectedMac?.caps?.taskSkills == true) {
                                TextButton(
                                    onClick = { showSkillPicker = true },
                                    enabled = !submitting,
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                ) {
                                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(stringResource(DesignR.string.add_skill))
                                }
                            }
                        }

                        if (selectedSkills.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(6.dp))
                            FlowChipRow {
                                selectedSkills.forEach { name ->
                                    FilterChip(
                                        selected = true,
                                        onClick = { selectedSkills.remove(name) },
                                        enabled = !submitting,
                                        label = { Text("/$name") },
                                        trailingIcon = {
                                            Icon(
                                                Icons.Rounded.Close,
                                                contentDescription = stringResource(R.string.agents_remove_cd),
                                                modifier = Modifier.size(14.dp),
                                            )
                                        },
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(6.dp))
                        OutlinedTextField(
                            value = promptField,
                            enabled = !submitting,
                            onValueChange = { promptField = it },
                            placeholder = { Text(stringResource(R.string.agents_prompt_placeholder)) },
                            minLines = 3,
                            maxLines = 8,
                            modifier = Modifier
                                .fillMaxWidth()
                                .semantics { testTag = "new-task-prompt" },
                        )

                        if (selectedSkills.size >= Wire.MAX_TASK_SKILLS) {
                            Text(
                                stringResource(R.string.agents_skills_limit, Wire.MAX_TASK_SKILLS),
                                style = AskHumanTextStyles.caption2,
                                color = colors.secondaryForeground,
                            )
                        }
                        if (!submitting && inlineSkillSuggestions.isNotEmpty() && slashQuery != null) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = colors.secondaryBackground,
                                tonalElevation = 2.dp,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .semantics { testTag = "new-task-skill-suggestions" },
                            ) {
                                Column {
                                    inlineSkillSuggestions.forEachIndexed { idx, skill ->
                                        if (idx > 0) AHInsetDivider(startIndent = 12.dp)
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable {
                                                    val (nextText, nextCursor) = SkillSlashParser.pick(
                                                        selectedSkills, skill.name, promptField.text, slashQuery,
                                                    ) ?: return@clickable
                                                    promptField = TextFieldValue(nextText, TextRange(nextCursor))
                                                }
                                                .padding(horizontal = 12.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = "/${skill.name}",
                                                    style = AskHumanTextStyles.subheadline.copy(fontWeight = FontWeight.SemiBold),
                                                    color = colors.heading,
                                                )
                                                skill.description?.takeIf { it.isNotBlank() }?.let { desc ->
                                                    Text(
                                                        text = desc,
                                                        style = AskHumanTextStyles.caption2,
                                                        color = colors.secondaryForeground,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                }
                                            }
                                            AHChip(text = localizedSkillScopeLabel(skill.scope))
                                        }
                                    }
                                }
                            }
                        }

                        if (picker.preparing) Text(stringResource(R.string.agents_preparing_attachment))
                        if (opts.attachmentsSupported == true) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = picker.photo,
                                    enabled = picker.enabled,
                                ) {
                                    Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(stringResource(R.string.agents_photo))
                                }
                                OutlinedButton(
                                    onClick = picker.file,
                                    enabled = picker.enabled,
                                ) {
                                    Icon(Icons.Rounded.AttachFile, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(stringResource(R.string.agents_file))
                                }
                            }
                        }
                        if (attachments.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(6.dp))
                            FlowChipRow {
                                attachments.forEachIndexed { idx, file ->
                                    FilterChip(
                                        selected = true,
                                        onClick = { attachments.removeAt(idx) },
                                        enabled = !submitting,
                                        label = { Text(file.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                        trailingIcon = {
                                            Icon(
                                                Icons.Rounded.Close,
                                                contentDescription = stringResource(R.string.agents_remove_cd),
                                                modifier = Modifier.size(14.dp),
                                            )
                                        },
                                    )
                                }
                            }
                        }
                    }

                    errorMessage?.let { Text(it, style = AskHumanTextStyles.footnote, color = colors.dangerInk) }
                    if (issue != null && issue != TaskIssue.DESTINATION) {
                        Text(stringResource(issue.messageId()), color = colors.dangerInk, style = AskHumanTextStyles.footnote)
                    }
                    if (selectedMac != null && selectedWorkspace != null) {
                        Text(
                            text = "${selectedMac.name} · ${selectedWorkspace.label}",
                            style = AskHumanTextStyles.footnote.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.heading,
                        )
                    }
                    val canSubmit = selectedMac != null && payload != null && issue == null &&
                        AgentCapabilityGating.canSubmitTask(
                            options = opts,
                            hasWorkspace = selectedWorkspace != null,
                            agent = selectedAgent,
                            promptText = promptField.text,
                            selectedTodoId = selectedTodoId,
                            selectedSkills = selectedSkills,
                            submitting = submitting || picker.preparing,
                        )
                    Button(
                        onClick = {
                            val draft = payload ?: return@Button
                            val activity = context.findFragmentActivity()
                            if (activity == null) {
                                errorMessage = authRequiredMsg
                                return@Button
                            }
                            taskIssue(backend.state.value, ownerId, draft)?.let {
                                errorMessage = context.getString(it.messageId())
                                return@Button
                            }
                            onSubmitting(true)
                            errorMessage = null
                            scope.launch {
                                try {
                                    val auth = AndroidBiometricGate.confirm(activity, biometricTitle, biometricSubtitle)
                                    if (!auth.isAllowed) {
                                        errorMessage = when (auth) {
                                            is BiometricOutcome.Cancelled -> authCancelledMsg
                                            is BiometricOutcome.Failed -> auth.message
                                            else -> authRequiredMsg
                                        }
                                        return@launch
                                    }
                                    taskIssue(backend.state.value, ownerId, draft)?.let {
                                        errorMessage = context.getString(it.messageId())
                                        return@launch
                                    }
                                    val taskId = backend.createTask(ownerId, draft)
                                    editor.finishTask()
                                    onTaskCreated(taskId, draft)
                                } catch (error: CancellationException) {
                                    throw error
                                } catch (error: Exception) {
                                    errorMessage = error.message ?: createFailedMsg
                                } finally {
                                    onSubmitting(false)
                                }
                            }
                        },
                        enabled = canSubmit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .semantics { testTag = "new-task-submit" },
                    ) {
                        if (submitting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = Color.White,
                            )
                        } else {
                            Text(stringResource(R.string.agents_start_agent_task))
                        }
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                }
            }
        }
    }
}

private fun TaskIssue.messageId() = when (this) {
    TaskIssue.DESTINATION -> R.string.agents_no_mac_ready_desc
    TaskIssue.OPTIONS -> R.string.agents_task_options_changed
    TaskIssue.PROMPT -> R.string.agents_prompt_invalid
    TaskIssue.MAX -> R.string.agents_max_required
    TaskIssue.TODO -> R.string.agents_todo_invalid
    TaskIssue.SKILLS -> R.string.agents_skills_invalid
    TaskIssue.ATTACHMENTS -> R.string.agents_attachments_unsupported
}

@Composable
private fun AgentOptionSelector(
    agents: List<AgentOption>,
    selectedKind: String?,
    enabled: Boolean,
    onSelect: (String) -> Unit,
) {
    val colors = AskHumanTheme.colors
    AHCard(padding = 12.dp) {
        Text(
            text = stringResource(DesignR.string.agents),
            style = AskHumanTextStyles.footnote.copy(fontWeight = FontWeight.SemiBold),
            color = colors.secondaryForeground,
        )
        Spacer(modifier = Modifier.height(8.dp))
        if (agents.isEmpty()) {
            Text(
                text = stringResource(DesignR.string.no_agent_on_this_mac_is_ready_to_start_tasks),
                style = AskHumanTextStyles.footnote,
                color = colors.secondaryForeground,
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                agents.forEach { option ->
                    val chosen = option.kind == selectedKind
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (chosen) colors.accent.copy(alpha = 0.14f) else colors.secondaryBackground,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = enabled && option.ready) { onSelect(option.kind) },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            AgentBadge(kind = option.kind, label = option.label, size = 30.dp)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = option.label,
                                    style = AskHumanTextStyles.subheadline.copy(fontWeight = FontWeight.Medium),
                                    color = if (option.ready) colors.heading else colors.secondaryForeground,
                                )
                                Text(
                                    text = option.reason?.takeIf { !option.ready } ?: option.subtitle,
                                    style = AskHumanTextStyles.caption2,
                                    color = colors.secondaryForeground,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (chosen) {
                                Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = colors.accent)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DropdownPickerRow(
    label: String,
    value: String,
    options: List<Pair<String, String>>,
    enabled: Boolean = true,
    onSelect: (String) -> Unit,
) {
    val colors = AskHumanTheme.colors
    var expanded by remember { mutableStateOf(false) }

    AHCard(padding = 12.dp) {
        Box {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = enabled && options.isNotEmpty()) { expanded = true },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = label,
                        style = AskHumanTextStyles.caption2,
                        color = colors.secondaryForeground,
                    )
                    Text(
                        text = value,
                        style = AskHumanTextStyles.subheadline.copy(fontWeight = FontWeight.Medium),
                        color = colors.heading,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Icon(Icons.Rounded.ExpandMore, contentDescription = null, tint = colors.secondaryForeground)
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                options.forEach { (id, display) ->
                    DropdownMenuItem(
                        text = { Text(display, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                        onClick = {
                            expanded = false
                            onSelect(id)
                        },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SkillPickerDialog(
    skills: List<SkillOption>,
    selectedNames: Set<String>,
    onToggle: (String) -> Unit,
    onRefresh: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = AskHumanTheme.colors
    var query by remember { mutableStateOf("") }
    val groups = remember(skills, query) { SkillSlashParser.groupedSkills(skills, query) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = colors.groupedBackground,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = AskHumanSpacing.pageMargin, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(
                        R.string.agents_skills_count,
                        stringResource(DesignR.string.skills),
                        selectedNames.size,
                        Wire.MAX_TASK_SKILLS,
                    ),
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.heading,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onRefresh) {
                    Icon(Icons.Rounded.Refresh, contentDescription = stringResource(DesignR.string.refresh_skills))
                }
                TextButton(onClick = onDismiss) {
                    Text(stringResource(DesignR.string.done))
                }
            }

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text(stringResource(DesignR.string.search_skills)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(360.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                groups.forEach { group ->
                    item(key = "scope-${group.scope.name}") {
                        Text(
                            text = localizedSkillScopeLabel(group.scope),
                            style = AskHumanTextStyles.caption2.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.secondaryForeground,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                    items(group.skills, key = { "${group.scope.name}-${it.name}" }) { skill ->
                        val picked = skill.name in selectedNames
                        AHCard(
                            padding = 10.dp,
                            tint = if (picked) colors.accent else null,
                            modifier = Modifier.clickable(enabled = picked || selectedNames.size < Wire.MAX_TASK_SKILLS) {
                                onToggle(skill.name)
                            },
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "/${skill.name}",
                                        style = AskHumanTextStyles.subheadline.copy(fontWeight = FontWeight.SemiBold),
                                        color = colors.heading,
                                    )
                                    skill.description?.takeIf { it.isNotBlank() }?.let { desc ->
                                        Text(
                                            text = desc,
                                            style = AskHumanTextStyles.caption2,
                                            color = colors.secondaryForeground,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                if (picked) {
                                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = colors.accent)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * 3-stage progress screen tracking a newly created Agent task (`Queued/Sent -> Starting -> Live`)
 * with Open Agent, Retry, and Dismiss actions.
 */
@Composable
fun TaskProgressScreen(
    task: TaskProgress?,
    backend: RemoteBackend,
    onBack: () -> Unit,
    onOpenAgent: (macId: String, agentKey: String) -> Unit,
    modifier: Modifier = Modifier,
    draftStore: DraftStore? = null,
) {
    val colors = AskHumanTheme.colors
    val scope = rememberCoroutineScope()
    val scrollState = rememberScrollState()
    val isScrolled = rememberIsHeaderScrolled(scrollState)
    val engine by backend.state.collectAsStateWithLifecycle()
    val session = agentsViewModel(backend)
    var editing by rememberSaveable(task?.id) { mutableStateOf(false) }
    val rejected = task?.takeIf { it.isConfirmedRejection }
    val draft = rejected?.let { session.taskDrafts[it.id] }
    var storedEdit by remember(draftStore, rejected?.id) { mutableStateOf(false) }
    LaunchedEffect(draftStore, rejected?.id, draft != null) {
        if (draftStore != null && rejected != null && draft == null) {
            storedEdit = withContext(Dispatchers.IO) {
                draftStore.flush()
                draftStore.newTaskDraft(rejected.macId, rejectedDraftKey(rejected.id)) != null
            }
        }
    }
    val canEdit = draft != null || storedEdit
    if (editing && rejected != null && canEdit) {
        NewTaskSheet(
            engineState = engine,
            backend = backend,
            preferredMacId = rejected.macId,
            draftStore = draftStore,
            rejectedDraft = draft,
            rejectedTaskId = rejected.id,
            onDismiss = { editing = false },
            onTaskCreated = {
                editing = false
                scope.launch {
                    backend.dismissTask(rejected.id)
                    onBack()
                }
            },
        )
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = colors.groupedBackground,
        topBar = {
            AHDetailTopHeader(
                title = stringResource(DesignR.string.new_task),
                isScrolled = task != null && isScrolled,
                onBack = onBack,
                backContentDescription = stringResource(R.string.agents_back_cd),
            )
        },
    ) { innerPadding ->
        if (task == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center,
            ) {
                EmptyStateView(title = stringResource(R.string.agents_task_dismissed))
            }
            return@Scaffold
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(scrollState)
                .padding(horizontal = AskHumanSpacing.pageMargin, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AHCard {
                engine.macs.firstOrNull { it.id == task.macId }?.let {
                    Text(it.name, style = AskHumanTextStyles.footnote, color = colors.secondaryForeground)
                }
                Text(
                    text = "${task.agentLabel} · ${task.workspace}",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.heading,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = task.text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.foreground,
                )
                if (task.hasModelPick || task.speed == TaskSpeed.FAST || task.skills.isNotEmpty() || task.attachmentNames.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    FlowChipRow {
                        task.modelLabel?.let { AHChip(text = it) }
                        task.effort?.let { AHChip(text = it) }
                        if (task.speed == TaskSpeed.FAST) {
                            AHChip(text = stringResource(DesignR.string.fast), tint = colors.accent)
                        }
                        task.skills.forEach { skill -> AHChip(text = "/$skill", tint = colors.accent) }
                        task.attachmentNames.forEach { name -> AHChip(text = name) }
                    }
                }
            }

            val created = session.creationComplete(task)
            val sending = task.stage == "sending"
            val failed = task.isConfirmedRejection
            val busy = task.id in session.retrying
            val online = engine.macs.any { it.id == task.macId && it.link == MacLink.ONLINE }
            val retryFailed = stringResource(DesignR.string.could_not_start_the_task)
            val hostLabel = when (task.launchLocation) {
                TaskLaunchLocation.TERMINAL -> stringResource(DesignR.string.creating_a_session_in_a_terminal)
                TaskLaunchLocation.CODEX_DESKTOP -> stringResource(DesignR.string.creating_a_session_in_codex_desktop)
                TaskLaunchLocation.CURSOR_AGENTS -> stringResource(DesignR.string.creating_a_session_in_cursors_agents_window)
                TaskLaunchLocation.ANTIGRAVITY_APP -> stringResource(DesignR.string.creating_a_session_in_the_antigravity_app)
                TaskLaunchLocation.CONNECTED_HARNESS -> stringResource(DesignR.string.creating_a_session_in_the_connected_deepseek_harness)
                null -> stringResource(DesignR.string.creating_a_session)
            }

            AHCard {
                TaskStageRow(
                    title = stringResource(DesignR.string.sent_to_your_mac),
                    done = created || (!sending && !task.canRetry),
                    active = sending && !created,
                    failed = false,
                )
                Spacer(modifier = Modifier.height(10.dp))
                TaskStageRow(
                    title = hostLabel,
                    done = created,
                    active = !created && !sending && !task.isFinal && !task.canRetry,
                    failed = failed,
                )
                Spacer(modifier = Modifier.height(10.dp))
                TaskStageRow(
                    title = stringResource(if (task.unmatched) R.string.agents_check_mac else R.string.agents_waiting_for_agent),
                    done = task.foundAgent,
                    active = created && !task.foundAgent && !task.unmatched,
                    failed = false,
                )
            }

            if (task.unmatched) {
                Text(
                    stringResource(DesignR.string.no_session_appeared_within_a_minute_check_whether_7e83e8),
                    color = colors.warningInk,
                )
            }
            if (task.canRetry) {
                Text(
                    session.retryErrors[task.id] ?: stringResource(
                        when {
                            !online -> DesignR.string.mac_offline
                            created -> R.string.agents_task_match_unconfirmed
                            else -> R.string.agents_task_unconfirmed
                        },
                    ),
                    color = colors.warningInk,
                )
            }
            if (task.stage == "failed" && !failed && !task.canRetry) {
                Text(stringResource(R.string.agents_check_mac), color = colors.warningInk)
            }
            if (failed && !task.reason.isNullOrBlank()) {
                AHCard(tint = colors.danger) {
                    Text(
                        text = task.reason!!,
                        style = AskHumanTextStyles.footnote,
                        color = colors.dangerInk,
                    )
                }
            }

            val agentKey = task.agentKey
            if (task.foundAgent && agentKey != null) {
                Button(
                    onClick = { onOpenAgent(task.macId, agentKey) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(DesignR.string.open_agent))
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (task.canRetry) {
                    Button(
                        onClick = { session.retry(backend, task, retryFailed) },
                        enabled = online && !busy,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(stringResource(DesignR.string.try_again))
                    }
                }
                if (canEdit) {
                    Button(onClick = { editing = true }, modifier = Modifier.weight(1f)) {
                        Text(stringResource(DesignR.string.edit_task))
                    }
                }
                OutlinedButton(
                    enabled = !busy,
                    onClick = {
                        scope.launch {
                            backend.dismissTask(task.id)
                            onBack()
                        }
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(DesignR.string.dismiss))
                }
            }
        }
    }
}

@Composable
private fun TaskStageRow(
    title: String,
    done: Boolean,
    active: Boolean,
    failed: Boolean,
) {
    val colors = AskHumanTheme.colors
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        when {
            failed -> Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = colors.danger, modifier = Modifier.size(20.dp))
            done -> Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = colors.success, modifier = Modifier.size(20.dp))
            active -> CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = colors.accent)
            else -> Icon(Icons.Rounded.RadioButtonUnchecked, contentDescription = null, tint = colors.secondaryForeground, modifier = Modifier.size(20.dp))
        }
        Text(
            text = title,
            style = AskHumanTextStyles.subheadline,
            color = when {
                failed -> colors.dangerInk
                done || active -> colors.heading
                else -> colors.secondaryForeground
            },
        )
    }
}

@Composable
private fun localizedSkillScopeLabel(scope: SkillScope): String = when (scope) {
    SkillScope.PROJECT -> stringResource(DesignR.string.project)
    SkillScope.USER -> stringResource(DesignR.string.user)
    SkillScope.PLUGIN -> stringResource(DesignR.string.plugin)
    SkillScope.BUILTIN -> stringResource(DesignR.string.built_in)
}

private tailrec fun Context.findFragmentActivity(): FragmentActivity? = when (this) {
    is FragmentActivity -> this
    is ContextWrapper -> baseContext.findFragmentActivity()
    else -> null
}
