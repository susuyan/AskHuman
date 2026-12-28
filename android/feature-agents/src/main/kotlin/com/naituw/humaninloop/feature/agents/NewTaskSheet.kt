package com.naituw.humaninloop.feature.agents

import android.content.Context
import android.content.ContextWrapper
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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.GppGood
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Tag
import androidx.compose.material.icons.rounded.WarningAmber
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
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.naituw.humaninloop.android.AndroidBiometricGate
import com.naituw.humaninloop.android.BiometricOutcome
import com.naituw.humaninloop.design.AHAnchoredComposerMenu
import com.naituw.humaninloop.design.AHCard
import com.naituw.humaninloop.design.AHChip
import com.naituw.humaninloop.design.AHComposerCard
import com.naituw.humaninloop.design.AHComposerMenuItem
import com.naituw.humaninloop.design.AHComposerPlusButton
import com.naituw.humaninloop.design.AHComposerSelectorPill
import com.naituw.humaninloop.design.AHComposerSendButton
import com.naituw.humaninloop.design.AHComposerTextField
import com.naituw.humaninloop.design.AHDetailTopHeader
import com.naituw.humaninloop.design.AHGlassIconButton
import com.naituw.humaninloop.design.AHInsetDivider
import com.naituw.humaninloop.design.AgentBadge
import com.naituw.humaninloop.design.AskHumanSpacing
import com.naituw.humaninloop.design.AskHumanTextStyles
import com.naituw.humaninloop.design.AskHumanTheme
import com.naituw.humaninloop.design.dismissKeyboardOnTapOutside
import com.naituw.humaninloop.design.dismissKeyboardOnUserDrag
import com.naituw.humaninloop.design.imeAwareNavigationBarsPadding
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
import com.naituw.humaninloop.protocol.TaskWorkspaceBrowseResult
import com.naituw.humaninloop.protocol.TaskWorkspaceEditOp
import com.naituw.humaninloop.protocol.Wire
import com.naituw.humaninloop.protocol.WorkspaceOption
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
    lastWorkspaceByMac: Map<String, String> = emptyMap(),
    onRememberWorkspace: ((macId: String, workspaceId: String) -> Unit)? = null,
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
        dragHandle = null,
        shape = RectangleShape,
        containerColor = Color.Transparent,
        scrimColor = Color.Black.copy(alpha = 0.52f),
        tonalElevation = 0.dp,
        contentWindowInsets = { WindowInsets(0) },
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
            lastWorkspaceByMac = lastWorkspaceByMac,
            onRememberWorkspace = onRememberWorkspace,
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
    lastWorkspaceByMac: Map<String, String>,
    onRememberWorkspace: ((macId: String, workspaceId: String) -> Unit)?,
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
    val promptState = key(editor) {
        val text = editor.restoredText ?: initialPrompt.takeIf { useInitialTarget }.orEmpty()
        rememberTextFieldState(initialText = text)
    }
    val promptText = promptState.text.toString()
    val selectedSkills = remember(editor) { mutableStateListOf<String>().apply { addAll(saved?.skills.orEmpty()) } }
    val attachments = editor.attachments
    LaunchedEffect(editor) {
        editor.observe({ promptState.text.toString() }) {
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

    var showWorkspacePicker by remember { mutableStateOf(false) }
    var workspacePickerShowHidden by remember { mutableStateOf(false) }
    var showWorkspaceBrowser by remember { mutableStateOf(false) }
    var showSkillPicker by remember { mutableStateOf(false) }
    var showMarkPresetPicker by remember { mutableStateOf(false) }
    var showModelSettingsSheet by remember { mutableStateOf(false) }
    var showTodoPickerSheet by remember { mutableStateOf(false) }
    var macMenuExpanded by remember { mutableStateOf(false) }
    var plusMenuExpanded by remember { mutableStateOf(false) }
    var permissionMenuExpanded by remember { mutableStateOf(false) }
    var promptFocused by remember { mutableStateOf(false) }
    val promptFocusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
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
    val rememberedWorkspaceId = lastWorkspaceByMac[ownerId]
    LaunchedEffect(editor, options, rememberedWorkspaceId) {
        val opts = options ?: return@LaunchedEffect
        val resolvedWorkspaceId = resolveTaskWorkspaceId(
            currentId = selectedWorkspaceId,
            rememberedId = rememberedWorkspaceId,
            workspaces = opts.workspaces,
            preserveMissingCurrent = originTodo != null && selectedWorkspaceId == initialWorkspaceId,
        )
        if (resolvedWorkspaceId != selectedWorkspaceId) {
            selectedWorkspaceId = resolvedWorkspaceId
            if (requestedTodoId != originTodo) requestedTodoId = null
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

    val slashQuery = remember(promptText, promptState.selection, promptState.composition) {
        SkillSlashParser.detectQuery(
            text = promptText,
            cursorOffset = promptState.selection.start,
            hasSelection = !promptState.selection.collapsed,
            hasComposition = promptState.composition != null,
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
    val biometricSubtitle = stringResource(DesignR.string.confirm_that_it_is_you_before_an_agent_is_started_5233de)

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
            text = promptText.trim(),
        )
    } else null
    val issue = when {
        !validPrompt(promptText) -> TaskIssue.PROMPT
        selectedWorkspaceId != null && selectedWorkspace == null -> TaskIssue.OPTIONS
        selectedAgentKind != null && selectedAgent == null -> TaskIssue.OPTIONS
        else -> payload?.let { taskIssue(engineState, ownerId, it) }
    }

    val canManageWorkspaces = selectedMac?.caps?.taskWorkspacesManage == true
    val canBrowseWorkspaces = selectedMac?.caps?.taskWorkspaceBrowse == true && options?.browseSupported == true
    val macSupportsBrowseCap = selectedMac?.caps?.taskWorkspaceBrowse == true
    val workspaceEditFailedMsg = stringResource(R.string.agents_workspace_edit_failed)
    if (showWorkspacePicker && options != null) {
        WorkspacePickerSheet(
            workspaces = options.workspaces,
            hiddenWorkspaces = options.hiddenWorkspaces.orEmpty(),
            selectedWorkspaceId = selectedWorkspaceId,
            canManage = canManageWorkspaces,
            canBrowse = canBrowseWorkspaces,
            showBrowseDisabledHint = macSupportsBrowseCap && !canBrowseWorkspaces,
            initialShowHidden = workspacePickerShowHidden,
            onSelect = { id ->
                if (selectedWorkspaceId != id) {
                    selectedWorkspaceId = id
                    if (requestedTodoId != originTodo) requestedTodoId = null
                }
                showWorkspacePicker = false
            },
            onOpenBrowser = {
                showWorkspacePicker = false
                workspacePickerShowHidden = false
                showWorkspaceBrowser = true
            },
            onManage = { workspaceId, op ->
                val macId = selectedMacId ?: return@WorkspacePickerSheet workspaceEditFailedMsg
                try {
                    backend.editTaskWorkspace(macId, workspaceId, op)
                    null
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    error.message ?: workspaceEditFailedMsg
                }
            },
            onRefresh = {
                val macId = selectedMacId ?: return@WorkspacePickerSheet
                scope.launch { load { backend.loadTaskOptions(macId, forceReload = true) } }
            },
            onDismiss = {
                showWorkspacePicker = false
                workspacePickerShowHidden = false
            },
        )
    }

    if (showWorkspaceBrowser && selectedMacId != null) {
        WorkspaceBrowseSheet(
            macId = selectedMacId!!,
            backend = backend,
            onAdded = { added ->
                selectedWorkspaceId = added.id
                if (requestedTodoId != originTodo) requestedTodoId = null
                showWorkspaceBrowser = false
            },
            onDismiss = { showWorkspaceBrowser = false },
        )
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

    if (showModelSettingsSheet && options != null) {
        TaskModelSettingsSheet(
            options = options,
            selectedAgentKind = selectedAgentKind,
            selectedModelId = selectedModelId,
            selectedEffort = selectedEffort,
            allowMax = allowMax,
            fastSpeed = fastSpeed,
            submitting = submitting,
            onSelectAgent = ::selectAgent,
            onSelectModel = { id ->
                selectedModelId = id.ifEmpty { null }
                if (selectedEffort !in AgentCapabilityGating.availableEfforts(selectedAgent, selectedModelId)) {
                    selectedEffort = null
                }
                if (!AgentCapabilityGating.supportsFastSpeed(selectedAgent, selectedModelId)) {
                    fastSpeed = false
                }
            },
            onSelectEffort = { selectedEffort = it },
            onAllowMaxChanged = { allowMax = it },
            onFastSpeedChanged = { fastSpeed = it },
            onDismiss = { showModelSettingsSheet = false },
        )
    }

    if (showTodoPickerSheet) {
        TaskTodoPickerSheet(
            todos = workspaceTodos,
            selectedTodoId = selectedTodoId,
            onSelect = { id ->
                requestedTodoId = id
                showTodoPickerSheet = false
            },
            onDismiss = { showTodoPickerSheet = false },
        )
    }

    val opts = options
    val canSubmit = selectedMac != null && opts != null && payload != null && issue == null &&
        AgentCapabilityGating.canSubmitTask(
            options = opts,
            hasWorkspace = selectedWorkspace != null,
            agent = selectedAgent,
            promptText = promptText,
            selectedTodoId = selectedTodoId,
            selectedSkills = selectedSkills,
            submitting = submitting || picker.preparing,
        )

    fun submitTask() {
        val draft = payload ?: return
        val activity = context.findFragmentActivity()
        if (activity == null) {
            errorMessage = authRequiredMsg
            return
        }
        taskIssue(backend.state.value, ownerId, draft)?.let {
            errorMessage = context.getString(it.messageId())
            return
        }
        keyboard?.hide()
        focusManager.clearFocus()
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
                onRememberWorkspace?.invoke(ownerId, draft.workspaceId)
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
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .imePadding()
            .imeAwareNavigationBarsPadding(),
    ) {
        // Floating status / warnings / linked todo / skill autocomplete above the composer card
        // (occupies zero vertical space when idle so the floating writing card stays clean like Grok Build).
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .dismissKeyboardOnTapOutside()
                .dismissKeyboardOnUserDrag()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            DraftSaveWarning(editor)
            if (editor.openedExistingTask && rejectedTaskId == null) {
                AHCard(padding = 10.dp) {
                    Text(
                        text = stringResource(R.string.agents_existing_draft),
                        style = AskHumanTextStyles.footnote,
                        color = colors.secondaryForeground,
                    )
                }
            }
            if (selectedMac == null) {
                val message = when {
                    selectedMacId == null -> stringResource(R.string.agents_no_mac_ready_desc)
                    pinnedMac == null -> stringResource(R.string.agents_task_mac_missing, pinnedName)
                    pinnedMac.link != MacLink.ONLINE -> stringResource(R.string.agents_task_mac_offline, pinnedMac.name)
                    else -> stringResource(R.string.agents_task_mac_unsupported, pinnedMac.name)
                }
                AHCard(tint = colors.warning, padding = 12.dp) {
                    Text(message, color = colors.warningInk, style = AskHumanTextStyles.footnote)
                    selectedWorkspaceId?.let {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            stringResource(R.string.agents_pinned_workspace, selectedWorkspace?.label ?: it),
                            style = AskHumanTextStyles.caption2,
                            color = colors.secondaryForeground,
                        )
                    }
                }
            }
            if (editor.missingFiles) {
                AHCard(tint = colors.danger, padding = 10.dp) {
                    Text(
                        text = stringResource(R.string.agents_attachment_unreadable),
                        style = AskHumanTextStyles.footnote,
                        color = colors.dangerInk,
                    )
                }
            }
            errorMessage?.let {
                AHCard(tint = colors.danger, padding = 10.dp) {
                    Text(it, style = AskHumanTextStyles.footnote, color = colors.dangerInk)
                }
            }
            if (issue != null && issue != TaskIssue.DESTINATION && (issue != TaskIssue.PROMPT || promptText.isNotEmpty())) {
                AHCard(tint = colors.danger, padding = 10.dp) {
                    Text(
                        text = stringResource(issue.messageId()),
                        color = colors.dangerInk,
                        style = AskHumanTextStyles.footnote,
                    )
                }
            }

            when (optionsState) {
                null, TaskOptionsState.Loading -> {
                    Surface(
                        shape = CircleShape,
                        color = if (colors.isDark) Color(0xFF1D1D20) else colors.surface,
                        modifier = Modifier.border(
                            0.75.dp,
                            if (colors.isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.08f),
                            CircleShape,
                        ),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(15.dp), strokeWidth = 2.dp)
                            Text(
                                stringResource(R.string.agents_loading_mac_options),
                                style = AskHumanTextStyles.footnote,
                                color = colors.secondaryForeground,
                            )
                        }
                    }
                }

                is TaskOptionsState.Failed -> {
                    AHCard(tint = colors.danger) {
                        Text(
                            text = stringResource(taskBlockedReasonRes(optionsState.message)),
                            style = AskHumanTextStyles.footnote,
                            color = colors.dangerInk,
                        )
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
                    val readyOpts = optionsState.options
                    if (!readyOpts.enabled) {
                        AHCard(tint = colors.warning) {
                            Text(
                                text = stringResource(taskBlockedReasonRes(readyOpts.blocked)),
                                style = AskHumanTextStyles.footnote,
                                color = colors.warningInk,
                            )
                            if (readyOpts.blocked == "noWorkspace" && canBrowseWorkspaces) {
                                TextButton(
                                    onClick = { showWorkspaceBrowser = true },
                                    enabled = !submitting,
                                ) {
                                    Text(stringResource(R.string.agents_browse_workspaces_title))
                                }
                            }
                            if (readyOpts.blocked == "noWorkspace" && canManageWorkspaces && !readyOpts.hiddenWorkspaces.isNullOrEmpty()) {
                                TextButton(
                                    onClick = {
                                        workspacePickerShowHidden = true
                                        showWorkspacePicker = true
                                    },
                                    enabled = !submitting,
                                ) {
                                    Text(stringResource(R.string.agents_manage_hidden_workspaces))
                                }
                            }
                        }
                    } else {
                        // Active linked Todo chip if starting from a Todo
                        val activeTodo = workspaceTodos.firstOrNull { it.id == selectedTodoId }
                        if (selectedTodoId != null) {
                            AHCard(padding = 10.dp) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable(enabled = !submitting) { showTodoPickerSheet = true },
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Checklist,
                                        contentDescription = null,
                                        tint = colors.accent,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = stringResource(R.string.agents_start_from_todo),
                                            style = AskHumanTextStyles.caption2,
                                            color = colors.secondaryForeground,
                                        )
                                        Text(
                                            text = activeTodo?.text ?: selectedTodoId,
                                            style = AskHumanTextStyles.footnote,
                                            color = colors.heading,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    IconButton(
                                        onClick = { requestedTodoId = null },
                                        enabled = !submitting,
                                        modifier = Modifier.size(28.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = stringResource(R.string.agents_remove_cd),
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                }
                            }
                        }

                        if (readyOpts.permissionMode == "yolo") {
                            AHCard(tint = colors.warning, padding = 10.dp) {
                                Text(
                                    text = stringResource(DesignR.string.your_computer_lets_new_tasks_skip_permission_prompts),
                                    style = AskHumanTextStyles.caption2,
                                    color = colors.warningInk,
                                )
                            }
                        }

                        if (selectedSkills.size >= Wire.MAX_TASK_SKILLS) {
                            AHCard(padding = 10.dp) {
                                Text(
                                    stringResource(R.string.agents_skills_limit, Wire.MAX_TASK_SKILLS),
                                    style = AskHumanTextStyles.caption2,
                                    color = colors.secondaryForeground,
                                )
                            }
                        }

                        // Inline /skill autocomplete suggestions directly above composer
                        if (!submitting && inlineSkillSuggestions.isNotEmpty() && slashQuery != null) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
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
                                                        selectedSkills, skill.name, promptText, slashQuery,
                                                    ) ?: return@clickable
                                                    promptState.edit {
                                                        replace(0, length, nextText)
                                                        selection = TextRange(nextCursor.coerceIn(0, length))
                                                    }
                                                }
                                                .padding(horizontal = 12.dp, vertical = 9.dp),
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
                    }
                }
            }
        }

        // Pinned floating Grok Build writing card directly above the keyboard.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 10.dp, top = 4.dp, bottom = 8.dp),
        ) {
            val macLabel = pinnedMac?.name ?: pinnedName.ifBlank { stringResource(DesignR.string.select_a_computer) }
            val latestPromptText by rememberUpdatedState(promptText)
            val latestSelectedAgentKind by rememberUpdatedState(selectedAgentKind)
            val latestSelectedPermission by rememberUpdatedState(selectedPermission)
            val latestPresetMark by rememberUpdatedState(presetMark)
            val latestPicker by rememberUpdatedState(picker)
            val macMenuItems = remember(capableMacs, ownerId, colors) {
                capableMacs.map { mac ->
                    val selected = mac.id == ownerId
                    AHComposerMenuItem(
                        label = mac.name,
                        icon = Icons.Rounded.Computer,
                        iconTint = if (selected) colors.accent else colors.secondaryForeground,
                        labelColor = if (selected) colors.accent else null,
                        selected = selected,
                        onClick = {
                            if (mac.id != ownerId) {
                                choices.save(ownerId, latestSelectedAgentKind, latestSelectedPermission, latestPresetMark)
                                seed = if (attachments.isNotEmpty() || latestPromptText.isNotEmpty()) {
                                    TaskSeed(NewTaskDraft(mac.id, text = latestPromptText), attachments.toList())
                                } else null
                                selectedMacId = mac.id
                            }
                        },
                    )
                }
            }
            val composerEnabled = !submitting && selectedMac != null && opts?.enabled == true
            var didAutoFocusPrompt by remember(editor) { mutableStateOf(false) }
            LaunchedEffect(composerEnabled) {
                if (composerEnabled && !didAutoFocusPrompt) {
                    didAutoFocusPrompt = true
                    runCatching { promptFocusRequester.requestFocus() }
                    keyboard?.show()
                }
            }
            val contextHeader = stringResource(DesignR.string.context)
            val addHeader = stringResource(DesignR.string.add)
            val photosLabel = stringResource(DesignR.string.photo_library)
            val cameraLabel = stringResource(DesignR.string.take_photo)
            val filesLabel = stringResource(DesignR.string.choose_file)
            val addSkillLabel = stringResource(DesignR.string.add_skill)
            val todoLabel = stringResource(R.string.agents_start_from_todo)
            val markLabel = stringResource(R.string.agents_session_mark)
            val showMark = AgentCapabilityGating.showMarkPresetRow(selectedAgent)
            val supportsSkills = selectedMac?.caps?.taskSkills == true
            val hasTodos = workspaceTodos.isNotEmpty() || selectedTodoId != null
            val supportsAtts = opts?.attachmentsSupported == true
            val selectedSkillCount = selectedSkills.size
            val hasTodoSelected = selectedTodoId != null
            val hasMarkSelected = presetMark != null

            val plusMenuItems = remember(
                contextHeader, addHeader, photosLabel, cameraLabel, filesLabel, addSkillLabel, todoLabel, markLabel,
                supportsAtts, supportsSkills, hasTodos, showMark, picker.enabled, submitting,
                selectedSkillCount, hasTodoSelected, hasMarkSelected,
            ) {
                buildList {
                    val hasContextSection = supportsSkills || hasTodos || showMark
                    var wroteContextHeader = false
                    fun nextContextHeader(): String? = if (!wroteContextHeader && supportsAtts) {
                        wroteContextHeader = true
                        contextHeader
                    } else {
                        null
                    }
                    if (supportsSkills) {
                        add(
                            AHComposerMenuItem(
                                label = addSkillLabel,
                                icon = Icons.Rounded.AutoAwesome,
                                sectionHeader = nextContextHeader(),
                                trailingBadge = selectedSkillCount.takeIf { it > 0 }?.toString(),
                                enabled = !submitting,
                                onClick = { showSkillPicker = true },
                            ),
                        )
                    }
                    if (hasTodos) {
                        add(
                            AHComposerMenuItem(
                                label = todoLabel,
                                icon = Icons.Rounded.Checklist,
                                sectionHeader = nextContextHeader(),
                                selected = hasTodoSelected,
                                enabled = !submitting,
                                onClick = { showTodoPickerSheet = true },
                            ),
                        )
                    }
                    if (showMark) {
                        add(
                            AHComposerMenuItem(
                                label = markLabel,
                                icon = Icons.Rounded.Tag,
                                sectionHeader = nextContextHeader(),
                                selected = hasMarkSelected,
                                enabled = !submitting,
                                onClick = { showMarkPresetPicker = true },
                            ),
                        )
                    }
                    if (supportsAtts) {
                        val addSectionHeader = if (hasContextSection) addHeader else null
                        add(
                            AHComposerMenuItem(
                                label = photosLabel,
                                icon = Icons.Rounded.PhotoLibrary,
                                sectionHeader = addSectionHeader,
                                enabled = picker.enabled,
                                onClick = { latestPicker.photo() },
                            ),
                        )
                        add(
                            AHComposerMenuItem(
                                label = cameraLabel,
                                icon = Icons.Rounded.PhotoCamera,
                                enabled = picker.enabled,
                                onClick = { latestPicker.camera() },
                            ),
                        )
                        add(
                            AHComposerMenuItem(
                                label = filesLabel,
                                icon = Icons.Rounded.AttachFile,
                                enabled = picker.enabled,
                                onClick = { latestPicker.file() },
                            ),
                        )
                    }
                }
            }

            val offersPermChoice = opts != null && AgentCapabilityGating.offersPermissionChoice(opts, selectedAgent)
            val askPermLabel = stringResource(DesignR.string.ask_before_acting)
            val skipPermLabel = stringResource(DesignR.string.skip_permission_prompts)
            val permMenuItems = remember(askPermLabel, skipPermLabel, selectedPermission, colors) {
                val askSelected = selectedPermission == TaskCreate.PERMISSION_DEFAULT
                val skipSelected = selectedPermission == TaskCreate.PERMISSION_YOLO
                listOf(
                    AHComposerMenuItem(
                        label = askPermLabel,
                        icon = Icons.Rounded.GppGood,
                        iconTint = if (askSelected) colors.accent else colors.secondaryForeground,
                        labelColor = if (askSelected) colors.accent else null,
                        selected = askSelected,
                        onClick = { selectedPermission = TaskCreate.PERMISSION_DEFAULT },
                    ),
                    AHComposerMenuItem(
                        label = skipPermLabel,
                        icon = Icons.Rounded.WarningAmber,
                        iconTint = if (skipSelected) colors.warningInk else colors.secondaryForeground,
                        labelColor = if (skipSelected) colors.warningInk else null,
                        selected = skipSelected,
                        onClick = { selectedPermission = TaskCreate.PERMISSION_YOLO },
                    ),
                )
            }

            val modelSummary = remember(selectedAgent, selectedModelId, selectedEffort, allowMax, fastSpeed) {
                val agentName = selectedAgent?.label.orEmpty()
                val modelName = selectedAgent?.models.orEmpty().firstOrNull { it.id == selectedModelId }?.label
                    ?: selectedAgent?.defaultModel?.label
                val base = modelName ?: agentName
                val extras = buildList {
                    selectedEffort?.takeIf { it.isNotBlank() }?.let(::add)
                    if (allowMax) add("Max")
                    if (fastSpeed) add("Fast")
                }
                if (extras.isEmpty()) base else "$base · ${extras.joinToString(" ")}"
            }

            AHComposerCard(
                focused = promptFocused,
                expanded = true,
                showHandle = true,
                onCollapse = {
                    keyboard?.hide()
                    focusManager.clearFocus()
                    if (!submitting) onDismiss()
                },
                header = {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (opts != null && opts.enabled) {
                            AHComposerSelectorPill(
                                label = selectedWorkspace?.label ?: stringResource(DesignR.string.select_a_project),
                                leadingIcon = if (selectedWorkspace?.pinned == true) Icons.Rounded.PushPin else null,
                                leadingIconTint = if (selectedWorkspace?.pinned == true) colors.accent else null,
                                trailingIcon = Icons.Rounded.ExpandMore,
                                accent = selectedWorkspace != null,
                                enabled = !submitting && opts.workspaces.isNotEmpty(),
                                onClick = { showWorkspacePicker = true },
                                modifier = Modifier.semantics { testTag = "new-task-workspace-row" },
                            )
                        }

                        AHAnchoredComposerMenu(
                            expanded = macMenuExpanded && capableMacs.size > 1 && !submitting && !picker.preparing,
                            onDismiss = { macMenuExpanded = false },
                            items = macMenuItems,
                        ) {
                            AHComposerSelectorPill(
                                label = macLabel,
                                leadingIcon = Icons.Rounded.Computer,
                                trailingIcon = if (capableMacs.size > 1) Icons.Rounded.ExpandMore else null,
                                accent = true,
                                enabled = !submitting && !picker.preparing && capableMacs.size > 1,
                                onClick = { macMenuExpanded = !macMenuExpanded },
                            )
                        }

                        // Architecture invariant: show Mark Preset row ONLY when agentOption.markPreset == true.
                        if (opts != null && opts.enabled && AgentCapabilityGating.showMarkPresetRow(selectedAgent)) {
                            val display = presetMark?.toMarkDisplay()
                            AHComposerSelectorPill(
                                label = display?.spokenLabel
                                    ?: stringResource(if (display != null) R.string.agents_custom_mark else R.string.agents_session_mark),
                                leadingIcon = Icons.Rounded.Tag,
                                accent = display != null,
                                enabled = !submitting,
                                onClick = { showMarkPresetPicker = true },
                                modifier = Modifier.semantics { testTag = "new-task-mark-preset-row" },
                            )
                        }
                    }
                },
                topContent = if (selectedSkills.isNotEmpty() || attachments.isNotEmpty() || picker.preparing) {
                    {
                        if (picker.preparing) {
                            Text(
                                text = stringResource(R.string.agents_preparing_attachment),
                                style = AskHumanTextStyles.caption2,
                                color = colors.secondaryForeground,
                            )
                        }
                        if (selectedSkills.isNotEmpty() || attachments.isNotEmpty()) {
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
                } else {
                    null
                },
                leadingAction = if (plusMenuItems.isNotEmpty()) {
                    {
                        AHAnchoredComposerMenu(
                            expanded = plusMenuExpanded && composerEnabled,
                            onDismiss = { plusMenuExpanded = false },
                            items = plusMenuItems,
                        ) {
                            AHComposerPlusButton(
                                onClick = { plusMenuExpanded = !plusMenuExpanded },
                                contentDescription = stringResource(DesignR.string.attachments),
                                enabled = composerEnabled,
                                active = plusMenuExpanded,
                                badgeCount = attachments.size + selectedSkills.size,
                            )
                        }
                    }
                } else {
                    null
                },
                middleActions = {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (opts != null && opts.enabled && opts.agents.isNotEmpty()) {
                            AHComposerSelectorPill(
                                label = modelSummary.ifBlank { stringResource(DesignR.string.agents) },
                                trailingIcon = Icons.Rounded.ExpandMore,
                                accent = true,
                                enabled = !submitting,
                                onClick = { showModelSettingsSheet = true },
                            )
                        }
                        if (offersPermChoice) {
                            val isYolo = selectedPermission == TaskCreate.PERMISSION_YOLO
                            AHAnchoredComposerMenu(
                                expanded = permissionMenuExpanded && !submitting,
                                onDismiss = { permissionMenuExpanded = false },
                                items = permMenuItems,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (isYolo) colors.warning.copy(alpha = 0.18f)
                                            else if (colors.isDark) Color.White.copy(alpha = 0.08f)
                                            else Color.Black.copy(alpha = 0.05f),
                                            CircleShape,
                                        )
                                        .clickable(enabled = !submitting) {
                                            permissionMenuExpanded = !permissionMenuExpanded
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = if (isYolo) Icons.Rounded.WarningAmber else Icons.Rounded.Shield,
                                        contentDescription = stringResource(DesignR.string.permissions),
                                        tint = if (isYolo) colors.warningInk else colors.secondaryForeground,
                                        modifier = Modifier.size(17.dp),
                                    )
                                }
                            }
                        }
                    }
                },
                trailingAction = {
                    AHComposerSendButton(
                        onClick = ::submitTask,
                        contentDescription = stringResource(R.string.agents_start_agent_task),
                        enabled = canSubmit,
                        sending = submitting,
                        modifier = Modifier.semantics { testTag = "new-task-submit" },
                    )
                },
            ) {
                AHComposerTextField(
                    state = promptState,
                    placeholder = stringResource(R.string.agents_prompt_placeholder),
                    enabled = composerEnabled,
                    minLines = 3,
                    maxLines = 8,
                    textStyle = MaterialTheme.typography.bodyLarge,
                    contentPadding = PaddingValues(
                        start = 18.dp,
                        end = 18.dp,
                        top = 10.dp,
                        bottom = 10.dp,
                    ),
                    focusRequester = promptFocusRequester,
                    onFocusChanged = { promptFocused = it },
                    revealCaretOnEdit = false,
                    modifier = Modifier.semantics { testTag = "new-task-prompt" },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TaskModelSettingsSheet(
    options: com.naituw.humaninloop.protocol.TaskOptions,
    selectedAgentKind: String?,
    selectedModelId: String?,
    selectedEffort: String?,
    allowMax: Boolean,
    fastSpeed: Boolean,
    submitting: Boolean,
    onSelectAgent: (String?) -> Unit,
    onSelectModel: (String) -> Unit,
    onSelectEffort: (String?) -> Unit,
    onAllowMaxChanged: (Boolean) -> Unit,
    onFastSpeedChanged: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = AskHumanTheme.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val selectedAgent = options.agents.firstOrNull { it.kind == selectedAgentKind }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.groupedBackground,
        contentWindowInsets = { WindowInsets(0) },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .imeAwareNavigationBarsPadding()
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
                    text = stringResource(DesignR.string.model),
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.heading,
                )
                TextButton(onClick = onDismiss) {
                    Text(stringResource(DesignR.string.done))
                }
            }

            AgentOptionSelector(
                agents = options.agents,
                selectedKind = selectedAgentKind,
                onSelect = { onSelectAgent(it) },
                enabled = !submitting,
            )

            val models = selectedAgent?.models.orEmpty()
            if (models.isNotEmpty()) {
                val defaultLabel = selectedAgent?.defaultModel?.label
                    ?: stringResource(DesignR.string.agents_own_setting)
                DropdownPickerRow(
                    label = stringResource(DesignR.string.model),
                    enabled = !submitting,
                    value = models.firstOrNull { it.id == selectedModelId }?.label ?: defaultLabel,
                    options = listOf("" to defaultLabel) + models.map { it.id to it.label },
                    onSelect = onSelectModel,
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
                            onClick = { onSelectEffort(null) },
                            label = { Text(stringResource(DesignR.string.str_default)) },
                        )
                        efforts.forEach { effort ->
                            FilterChip(
                                enabled = !submitting,
                                selected = selectedEffort == effort,
                                onClick = { onSelectEffort(effort) },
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
                        Switch(enabled = !submitting, checked = allowMax, onCheckedChange = onAllowMaxChanged)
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
                        Switch(enabled = !submitting, checked = fastSpeed, onCheckedChange = onFastSpeedChanged)
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TaskTodoPickerSheet(
    todos: List<com.naituw.humaninloop.protocol.TodoOption>,
    selectedTodoId: String?,
    onSelect: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = AskHumanTheme.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.groupedBackground,
        contentWindowInsets = { WindowInsets(0) },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .imeAwareNavigationBarsPadding()
                .padding(horizontal = AskHumanSpacing.pageMargin, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(R.string.agents_start_from_todo),
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.heading,
                )
                TextButton(onClick = onDismiss) {
                    Text(stringResource(DesignR.string.done))
                }
            }
            LazyColumn(
                modifier = Modifier.heightIn(max = 380.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                item(key = "todo-none") {
                    val chosen = selectedTodoId == null
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (chosen) colors.accent.copy(alpha = 0.14f) else colors.secondaryGroupedBackground,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(null) },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(DesignR.string.none),
                                style = AskHumanTextStyles.subheadline,
                                color = colors.heading,
                                modifier = Modifier.weight(1f),
                            )
                            if (chosen) {
                                Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = colors.accent)
                            }
                        }
                    }
                }
                items(todos, key = { it.id }) { todo ->
                    val chosen = todo.id == selectedTodoId
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (chosen) colors.accent.copy(alpha = 0.14f) else colors.secondaryGroupedBackground,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(todo.id) },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = todo.text,
                                style = AskHumanTextStyles.subheadline,
                                color = colors.heading,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            if (chosen) {
                                Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = colors.accent)
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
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
                text = stringResource(DesignR.string.no_agent_on_this_computer_is_ready_to_start_tasks),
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
private fun WorkspaceSelectorRow(
    selectedWorkspace: WorkspaceOption?,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = AskHumanTheme.colors
    AHCard(
        padding = 12.dp,
        modifier = Modifier.semantics { testTag = "new-task-workspace-row" },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(enabled = enabled, onClick = onClick),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(DesignR.string.workspace),
                    style = AskHumanTextStyles.caption2,
                    color = colors.secondaryForeground,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    if (selectedWorkspace?.pinned == true) {
                        Icon(
                            imageVector = Icons.Rounded.PushPin,
                            contentDescription = stringResource(R.string.agents_pinned_workspaces),
                            tint = colors.accent,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                    Text(
                        text = selectedWorkspace?.label ?: stringResource(DesignR.string.select_a_project),
                        style = AskHumanTextStyles.subheadline.copy(fontWeight = FontWeight.Medium),
                        color = if (selectedWorkspace != null) colors.heading else colors.secondaryForeground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                selectedWorkspace?.subtitle?.takeIf { it.isNotBlank() }?.let { subtitle ->
                    Text(
                        text = subtitle,
                        style = AskHumanTextStyles.caption2,
                        color = colors.secondaryForeground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Icon(Icons.Rounded.ExpandMore, contentDescription = null, tint = colors.secondaryForeground)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WorkspacePickerSheet(
    workspaces: List<WorkspaceOption>,
    hiddenWorkspaces: List<WorkspaceOption>,
    selectedWorkspaceId: String?,
    canManage: Boolean,
    canBrowse: Boolean,
    showBrowseDisabledHint: Boolean,
    initialShowHidden: Boolean,
    onSelect: (String) -> Unit,
    onOpenBrowser: () -> Unit,
    onManage: suspend (workspaceId: String, op: TaskWorkspaceEditOp) -> String?,
    onRefresh: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = AskHumanTheme.colors
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var showHidden by remember(initialShowHidden) { mutableStateOf(initialShowHidden) }
    var busyWorkspaceId by remember { mutableStateOf<String?>(null) }
    var editError by remember { mutableStateOf<String?>(null) }
    val sections = remember(workspaces, query) { groupWorkspaces(workspaces, query) }
    val filteredHidden = remember(hiddenWorkspaces, query) { filterWorkspaces(hiddenWorkspaces, query) }
    val showSectionHeaders = sections.size > 1 || sections.singleOrNull()?.pinned == true
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    fun runEdit(workspaceId: String, op: TaskWorkspaceEditOp) {
        if (busyWorkspaceId != null) return
        busyWorkspaceId = workspaceId
        editError = null
        scope.launch {
            try {
                val err = onManage(workspaceId, op)
                if (err != null) editError = err
            } finally {
                busyWorkspaceId = null
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.groupedBackground,
        contentWindowInsets = { WindowInsets(0) },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .imeAwareNavigationBarsPadding()
                .dismissKeyboardOnUserDrag()
                .padding(horizontal = AskHumanSpacing.pageMargin, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(DesignR.string.workspace),
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.heading,
                    modifier = Modifier.weight(1f),
                )
                if (canBrowse) {
                    TextButton(
                        onClick = onOpenBrowser,
                        enabled = busyWorkspaceId == null,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(stringResource(R.string.agents_browse_workspaces))
                    }
                }
                IconButton(onClick = onRefresh, enabled = busyWorkspaceId == null) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = stringResource(R.string.agents_refresh_workspaces_cd),
                    )
                }
                TextButton(onClick = onDismiss) {
                    Text(stringResource(DesignR.string.done))
                }
            }

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text(stringResource(DesignR.string.search_projects)) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                },
                trailingIcon = if (query.isNotEmpty()) {
                    {
                        IconButton(onClick = { query = "" }) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.agents_clear_search_cd),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                } else {
                    null
                },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { testTag = "new-task-workspace-search" },
            )

            editError?.let { err ->
                Text(
                    text = err,
                    style = AskHumanTextStyles.footnote,
                    color = colors.dangerInk,
                )
            }

            if (sections.isEmpty() && (!canManage || filteredHidden.isEmpty())) {
                AHCard(padding = 14.dp) {
                    Text(
                        text = stringResource(DesignR.string.no_results),
                        style = AskHumanTextStyles.footnote,
                        color = colors.secondaryForeground,
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 120.dp, max = 380.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    sections.forEach { section ->
                        if (showSectionHeaders) {
                            item(key = "ws-section-${section.pinned}") {
                                Text(
                                    text = stringResource(
                                        if (section.pinned) R.string.agents_pinned_workspaces
                                        else DesignR.string.recent_projects,
                                    ),
                                    style = AskHumanTextStyles.caption2.copy(fontWeight = FontWeight.SemiBold),
                                    color = colors.secondaryForeground,
                                    modifier = Modifier.padding(top = 4.dp),
                                )
                            }
                        }
                        items(section.workspaces, key = { it.id }) { workspace ->
                            val picked = workspace.id == selectedWorkspaceId
                            val rowBusy = busyWorkspaceId == workspace.id
                            var menuExpanded by remember(workspace.id) { mutableStateOf(false) }
                            AHCard(
                                padding = 10.dp,
                                tint = if (picked) colors.accent else null,
                                modifier = Modifier
                                    .clickable(enabled = busyWorkspaceId == null) { onSelect(workspace.id) }
                                    .semantics { testTag = "workspace-option-${workspace.id}" },
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                                        ) {
                                            if (workspace.pinned) {
                                                Icon(
                                                    imageVector = Icons.Rounded.PushPin,
                                                    contentDescription = stringResource(R.string.agents_pinned_workspaces),
                                                    tint = if (picked) colors.accent else colors.secondaryForeground,
                                                    modifier = Modifier.size(14.dp),
                                                )
                                            }
                                            Text(
                                                text = workspace.label,
                                                style = AskHumanTextStyles.subheadline.copy(fontWeight = FontWeight.SemiBold),
                                                color = colors.heading,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        if (workspace.subtitle.isNotBlank()) {
                                            Text(
                                                text = workspace.subtitle,
                                                style = AskHumanTextStyles.caption2,
                                                color = colors.secondaryForeground,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                    if (rowBusy) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(18.dp),
                                            strokeWidth = 2.dp,
                                        )
                                    } else if (picked) {
                                        Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = colors.accent)
                                    }
                                    if (canManage) {
                                        Box {
                                            IconButton(
                                                onClick = { menuExpanded = true },
                                                enabled = busyWorkspaceId == null,
                                                modifier = Modifier
                                                    .size(32.dp)
                                                    .semantics { testTag = "workspace-actions-${workspace.id}" },
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.MoreVert,
                                                    contentDescription = stringResource(R.string.agents_workspace_actions_cd),
                                                    tint = colors.secondaryForeground,
                                                    modifier = Modifier.size(18.dp),
                                                )
                                            }
                                            DropdownMenu(
                                                expanded = menuExpanded,
                                                onDismissRequest = { menuExpanded = false },
                                            ) {
                                                DropdownMenuItem(
                                                    text = {
                                                        Text(
                                                            stringResource(
                                                                if (workspace.pinned) R.string.agents_workspace_unpin
                                                                else R.string.agents_workspace_pin,
                                                            ),
                                                        )
                                                    },
                                                    onClick = {
                                                        menuExpanded = false
                                                        runEdit(
                                                            workspace.id,
                                                            if (workspace.pinned) TaskWorkspaceEditOp.UNPIN else TaskWorkspaceEditOp.PIN,
                                                        )
                                                    },
                                                )
                                                DropdownMenuItem(
                                                    text = { Text(stringResource(R.string.agents_workspace_hide)) },
                                                    onClick = {
                                                        menuExpanded = false
                                                        runEdit(workspace.id, TaskWorkspaceEditOp.HIDE)
                                                    },
                                                )
                                                DropdownMenuItem(
                                                    text = {
                                                        Text(
                                                            stringResource(R.string.agents_workspace_forget),
                                                            color = colors.dangerInk,
                                                        )
                                                    },
                                                    onClick = {
                                                        menuExpanded = false
                                                        runEdit(workspace.id, TaskWorkspaceEditOp.FORGET)
                                                    },
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (canManage && filteredHidden.isNotEmpty()) {
                        item(key = "ws-hidden-toggle") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { showHidden = !showHidden }
                                    .padding(top = 8.dp, bottom = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = stringResource(R.string.agents_hidden_workspaces_count, filteredHidden.size),
                                    style = AskHumanTextStyles.caption2.copy(fontWeight = FontWeight.SemiBold),
                                    color = colors.secondaryForeground,
                                )
                                Icon(
                                    imageVector = Icons.Rounded.ExpandMore,
                                    contentDescription = null,
                                    tint = colors.secondaryForeground,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                        if (showHidden || query.isNotBlank()) {
                            items(filteredHidden, key = { "hidden-${it.id}" }) { workspace ->
                                val rowBusy = busyWorkspaceId == workspace.id
                                AHCard(padding = 10.dp) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(2.dp),
                                        ) {
                                            Text(
                                                text = workspace.label,
                                                style = AskHumanTextStyles.subheadline,
                                                color = colors.secondaryForeground,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            if (workspace.subtitle.isNotBlank()) {
                                                Text(
                                                    text = workspace.subtitle,
                                                    style = AskHumanTextStyles.caption2,
                                                    color = colors.secondaryForeground,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        }
                                        if (rowBusy) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(18.dp),
                                                strokeWidth = 2.dp,
                                            )
                                        } else {
                                            TextButton(
                                                onClick = { runEdit(workspace.id, TaskWorkspaceEditOp.UNHIDE) },
                                                enabled = busyWorkspaceId == null,
                                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                            ) {
                                                Text(stringResource(R.string.agents_workspace_unhide))
                                            }
                                            IconButton(
                                                onClick = { runEdit(workspace.id, TaskWorkspaceEditOp.FORGET) },
                                                enabled = busyWorkspaceId == null,
                                                modifier = Modifier.size(30.dp),
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Close,
                                                    contentDescription = stringResource(R.string.agents_workspace_forget),
                                                    tint = colors.dangerInk,
                                                    modifier = Modifier.size(16.dp),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (showBrowseDisabledHint) {
                        item(key = "ws-browse-disabled-hint") {
                            Text(
                                text = stringResource(R.string.agents_browse_disabled_hint),
                                style = AskHumanTextStyles.caption2,
                                color = colors.secondaryForeground,
                                modifier = Modifier.padding(top = 6.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WorkspaceBrowseSheet(
    macId: String,
    backend: RemoteBackend,
    onAdded: (WorkspaceOption) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = AskHumanTheme.colors
    val scope = rememberCoroutineScope()
    val browseFailedMsg = stringResource(R.string.agents_browse_failed)
    var currentToken by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(true) }
    var addingToken by remember { mutableStateOf<String?>(null) }
    var result by remember { mutableStateOf<TaskWorkspaceBrowseResult?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    suspend fun fetch(dirToken: String?, filter: String) {
        loading = true
        errorMessage = null
        try {
            result = backend.browseTaskWorkspaces(macId, dirToken, filter.trim().ifEmpty { null })
            currentToken = dirToken
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            errorMessage = error.message ?: browseFailedMsg
        } finally {
            loading = false
        }
    }

    LaunchedEffect(macId) {
        fetch(null, "")
    }

    fun addFolder(token: String, pin: Boolean) {
        if (addingToken != null) return
        addingToken = token
        errorMessage = null
        scope.launch {
            try {
                val res = backend.addTaskWorkspace(macId, token, pin = pin)
                res.workspace?.let(onAdded) ?: onDismiss()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                errorMessage = error.message ?: browseFailedMsg
            } finally {
                addingToken = null
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.groupedBackground,
        contentWindowInsets = { WindowInsets(0) },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .imeAwareNavigationBarsPadding()
                .dismissKeyboardOnUserDrag()
                .padding(horizontal = AskHumanSpacing.pageMargin, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val breadcrumb = result?.breadcrumb.orEmpty()
                if (breadcrumb.isNotEmpty()) {
                    IconButton(
                        onClick = {
                            val targetParent = if (breadcrumb.size <= 1) null else result?.parentToken
                            query = ""
                            scope.launch { fetch(targetParent, "") }
                        },
                        enabled = !loading && addingToken == null,
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.agents_browse_up_cd),
                        )
                    }
                }
                Text(
                    text = if (breadcrumb.isEmpty()) {
                        stringResource(R.string.agents_browse_workspaces_title)
                    } else {
                        breadcrumb.joinToString(" / ")
                    },
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.heading,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onDismiss) {
                    Text(stringResource(DesignR.string.done))
                }
            }

            OutlinedTextField(
                value = query,
                onValueChange = { next ->
                    query = next
                    scope.launch { fetch(currentToken, next) }
                },
                placeholder = { Text(stringResource(R.string.agents_browse_filter_placeholder)) },
                leadingIcon = {
                    Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                },
                trailingIcon = if (query.isNotEmpty()) {
                    {
                        IconButton(onClick = {
                            query = ""
                            scope.launch { fetch(currentToken, "") }
                        }) {
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.agents_clear_search_cd),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                } else {
                    null
                },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { testTag = "new-task-workspace-browse-search" },
            )

            val activeDirToken = result?.currentToken
            if (activeDirToken != null && result?.currentAlreadyAdded != true) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = { addFolder(activeDirToken, pin = false) },
                        enabled = !loading && addingToken == null,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(stringResource(R.string.agents_browse_select_current))
                    }
                    OutlinedButton(
                        onClick = { addFolder(activeDirToken, pin = true) },
                        enabled = !loading && addingToken == null,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(stringResource(R.string.agents_browse_pin_current))
                    }
                }
            }

            errorMessage?.let { err ->
                Text(err, style = AskHumanTextStyles.footnote, color = colors.dangerInk)
            }

            when {
                loading -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(vertical = 12.dp),
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Text(
                            stringResource(R.string.agents_loading_mac_options),
                            style = AskHumanTextStyles.footnote,
                            color = colors.secondaryForeground,
                        )
                    }
                }
                result?.entries.isNullOrEmpty() -> {
                    AHCard(padding = 14.dp) {
                        Text(
                            text = stringResource(R.string.agents_browse_empty),
                            style = AskHumanTextStyles.footnote,
                            color = colors.secondaryForeground,
                        )
                    }
                }
                else -> {
                    val entries = result?.entries.orEmpty()
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 120.dp, max = 380.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        items(entries, key = { it.dirToken }) { entry ->
                            val rowBusy = addingToken == entry.dirToken
                            AHCard(
                                padding = 10.dp,
                                modifier = Modifier
                                    .clickable(enabled = !loading && addingToken == null) {
                                        if (entry.hasChildren) {
                                            query = ""
                                            scope.launch { fetch(entry.dirToken, "") }
                                        } else if (!entry.alreadyAdded) {
                                            addFolder(entry.dirToken, pin = false)
                                        }
                                    }
                                    .semantics { testTag = "workspace-browse-${entry.label}" },
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Folder,
                                        contentDescription = null,
                                        tint = if (entry.isGitRepo) colors.accent else colors.secondaryForeground,
                                        modifier = Modifier.size(20.dp),
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = entry.label,
                                            style = AskHumanTextStyles.subheadline.copy(fontWeight = FontWeight.SemiBold),
                                            color = colors.heading,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (entry.isGitRepo || entry.alreadyAdded) {
                                            Spacer(modifier = Modifier.height(3.dp))
                                            FlowChipRow {
                                                if (entry.isGitRepo) {
                                                    AHChip(text = stringResource(R.string.agents_browse_git), tint = colors.accent)
                                                }
                                                if (entry.alreadyAdded) {
                                                    AHChip(text = stringResource(R.string.agents_browse_added))
                                                }
                                            }
                                        }
                                    }
                                    if (rowBusy) {
                                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                    } else {
                                        if (!entry.alreadyAdded) {
                                            IconButton(
                                                onClick = { addFolder(entry.dirToken, pin = false) },
                                                enabled = addingToken == null,
                                                modifier = Modifier.size(32.dp),
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Add,
                                                    contentDescription = stringResource(R.string.agents_browse_select_current),
                                                    tint = colors.accent,
                                                    modifier = Modifier.size(18.dp),
                                                )
                                            }
                                        }
                                        if (entry.hasChildren) {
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
                        if (result?.truncated == true) {
                            item(key = "ws-browse-truncated") {
                                Text(
                                    text = stringResource(R.string.agents_browse_truncated),
                                    style = AskHumanTextStyles.caption2,
                                    color = colors.secondaryForeground,
                                    modifier = Modifier.padding(top = 4.dp),
                                )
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
    lastWorkspaceByMac: Map<String, String> = emptyMap(),
    onRememberWorkspace: ((macId: String, workspaceId: String) -> Unit)? = null,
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
            lastWorkspaceByMac = lastWorkspaceByMac,
            onRememberWorkspace = onRememberWorkspace,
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
                    title = stringResource(DesignR.string.sent_to_your_computer),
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

            if (created && !task.foundAgent && !task.unmatched) {
                taskWaitingHintRes(task.reason)?.let { hintRes ->
                    Text(
                        stringResource(hintRes),
                        color = colors.warningInk,
                    )
                }
            }
            if (task.unmatched) {
                Text(
                    stringResource(taskUnmatchedReasonRes(task.reason, task.launchLocation)),
                    color = colors.warningInk,
                )
            }
            if (task.canRetry) {
                Text(
                    session.retryErrors[task.id] ?: stringResource(
                        when {
                            !online -> DesignR.string.computer_offline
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
            if (failed) {
                val failureMessage = taskFailureReasonRes(task.reason)?.let { stringResource(it) }
                    ?: task.reason?.takeIf { it.isNotBlank() }
                    ?: stringResource(DesignR.string.the_agent_could_not_be_started)
                AHCard(tint = colors.danger) {
                    Text(
                        text = failureMessage,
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
