package com.naituw.humaninloop.feature.agents

import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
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
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Tag
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import com.naituw.humaninloop.android.AndroidBiometricGate
import com.naituw.humaninloop.android.BiometricOutcome
import com.naituw.humaninloop.android.MediaAttachmentHelper
import com.naituw.humaninloop.android.MediaAttachmentLimits
import com.naituw.humaninloop.android.MediaReadResult
import com.naituw.humaninloop.design.AHCard
import com.naituw.humaninloop.design.AHChip
import com.naituw.humaninloop.design.AgentBadge
import com.naituw.humaninloop.design.AskHumanSpacing
import com.naituw.humaninloop.design.AskHumanTextStyles
import com.naituw.humaninloop.design.AskHumanTheme
import com.naituw.humaninloop.design.EmptyStateView
import com.naituw.humaninloop.design.FlowChipRow
import com.naituw.humaninloop.design.MarkLabelPill
import com.naituw.humaninloop.design.MarkTile
import com.naituw.humaninloop.design.R as DesignR
import com.naituw.humaninloop.engine.EngineState
import com.naituw.humaninloop.engine.RemoteBackend
import com.naituw.humaninloop.engine.TaskDraft
import com.naituw.humaninloop.engine.TaskLaunchLocation
import com.naituw.humaninloop.engine.TaskOptionsState
import com.naituw.humaninloop.engine.TaskProgress
import com.naituw.humaninloop.engine.TaskSkillsKey
import com.naituw.humaninloop.engine.TaskSkillsState
import com.naituw.humaninloop.engine.UploadSource
import com.naituw.humaninloop.protocol.AgentOption
import com.naituw.humaninloop.protocol.MarkView
import com.naituw.humaninloop.protocol.SkillOption
import com.naituw.humaninloop.protocol.SkillScope
import com.naituw.humaninloop.protocol.TaskCreate
import com.naituw.humaninloop.protocol.TaskSpeed
import com.naituw.humaninloop.protocol.Wire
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
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = AskHumanTheme.colors.groupedBackground,
    ) {
        NewTaskFormContent(
            engineState = engineState,
            backend = backend,
            onDismiss = onDismiss,
            onTaskCreated = onTaskCreated,
            preferredMacId = preferredMacId,
            initialWorkspaceId = initialWorkspaceId,
            initialTodoId = initialTodoId,
            initialPrompt = initialPrompt,
        )
    }
}

@Composable
private fun NewTaskFormContent(
    engineState: EngineState,
    backend: RemoteBackend,
    onDismiss: () -> Unit,
    onTaskCreated: (taskId: String) -> Unit,
    preferredMacId: String?,
    initialWorkspaceId: String?,
    initialTodoId: String?,
    initialPrompt: String,
) {
    val colors = AskHumanTheme.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val capableMacs = remember(engineState.macs) {
        AgentCapabilityGating.taskCapableMacs(engineState.macs)
    }
    var selectedMacId by remember(preferredMacId, capableMacs) {
        mutableStateOf(
            preferredMacId?.takeIf { id -> capableMacs.any { it.id == id } }
                ?: capableMacs.firstOrNull()?.id,
        )
    }
    val selectedMac = capableMacs.firstOrNull { it.id == selectedMacId }
    val optionsState = selectedMacId?.let { engineState.taskOptions[it] }
    val options = (optionsState as? TaskOptionsState.Ready)?.options

    var selectedWorkspaceId by remember(selectedMacId, initialWorkspaceId) {
        mutableStateOf(initialWorkspaceId)
    }
    var selectedAgentKind by remember(selectedMacId) { mutableStateOf<String?>(null) }
    var selectedModelId by remember(selectedMacId, selectedAgentKind) { mutableStateOf<String?>(null) }
    var selectedEffort by remember(selectedMacId, selectedAgentKind, selectedModelId) { mutableStateOf<String?>(null) }
    var allowMax by remember(selectedMacId, selectedAgentKind) { mutableStateOf(false) }
    var fastSpeed by remember(selectedMacId, selectedAgentKind, selectedModelId) { mutableStateOf(false) }
    var selectedPermission by remember(selectedMacId) { mutableStateOf(TaskCreate.PERMISSION_DEFAULT) }
    var selectedTodoId by remember(selectedMacId, initialTodoId) { mutableStateOf(initialTodoId) }
    var presetMark by remember(selectedMacId, selectedAgentKind) { mutableStateOf<MarkView?>(null) }
    var promptField by remember { mutableStateOf(TextFieldValue(initialPrompt)) }
    val selectedSkills = remember { mutableStateListOf<String>() }
    val attachments = remember { mutableStateListOf<UploadSource>() }

    var showSkillPicker by remember { mutableStateOf(false) }
    var showMarkPresetPicker by remember { mutableStateOf(false) }
    var submitting by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    // Fetch task options when Mac changes.
    LaunchedEffect(selectedMacId) {
        val macId = selectedMacId ?: return@LaunchedEffect
        runCatching { backend.loadTaskOptions(macId) }
    }

    // Populate default workspace, agent, and permission once options arrive.
    LaunchedEffect(options) {
        val opts = options ?: return@LaunchedEffect
        if (selectedWorkspaceId == null || opts.workspaces.none { it.id == selectedWorkspaceId }) {
            selectedWorkspaceId = opts.workspaces.firstOrNull()?.id
        }
        if (selectedAgentKind == null || opts.agents.none { it.kind == selectedAgentKind }) {
            selectedAgentKind = opts.agents.firstOrNull { it.ready }?.kind ?: opts.agents.firstOrNull()?.kind
        }
        val effectiveAgent = opts.agents.firstOrNull { it.kind == selectedAgentKind }
        selectedPermission = AgentCapabilityGating.resolveTaskPermission(opts, effectiveAgent, selectedPermission)
    }

    val selectedWorkspace = options?.workspaces?.firstOrNull { it.id == selectedWorkspaceId }
    val selectedAgent = options?.agents?.firstOrNull { it.kind == selectedAgentKind }

    // Fetch workspace todos and skills whenever workspace / agent changes.
    LaunchedEffect(selectedMacId, selectedWorkspaceId) {
        val macId = selectedMacId ?: return@LaunchedEffect
        val wsId = selectedWorkspaceId ?: return@LaunchedEffect
        runCatching { backend.loadTaskTodos(macId, wsId) }
    }
    LaunchedEffect(selectedMacId, selectedWorkspaceId, selectedAgentKind, selectedMac?.caps?.taskSkills) {
        val macId = selectedMacId ?: return@LaunchedEffect
        val wsId = selectedWorkspaceId ?: return@LaunchedEffect
        val kind = selectedAgentKind ?: return@LaunchedEffect
        if (selectedMac?.caps?.taskSkills == true) {
            runCatching { backend.loadTaskSkills(macId, wsId, kind) }
        }
    }

    val skillsKey = if (selectedMacId != null && selectedWorkspaceId != null && selectedAgentKind != null) {
        TaskSkillsKey(selectedMacId!!, selectedWorkspaceId!!, selectedAgentKind!!)
    } else {
        null
    }
    val skillsState = skillsKey?.let { engineState.taskSkills[it] }
    val allSkills = (skillsState as? TaskSkillsState.Ready)?.skills?.skills.orEmpty()
    val workspaceTodos = if (selectedMacId != null && selectedWorkspaceId != null) {
        engineState.todos(selectedMacId!!, selectedWorkspaceId!!).orEmpty()
    } else {
        emptyList()
    }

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

    val tooLargeMsg = stringResource(R.string.agents_attachment_too_large)
    val authCancelledMsg = stringResource(R.string.agents_auth_cancelled)
    val authRequiredMsg = stringResource(R.string.agents_auth_required)
    val createFailedMsg = stringResource(DesignR.string.could_not_start_the_task)

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null || attachments.size >= Wire.MAX_REPLY_ATTACHMENTS) return@rememberLauncherForActivityResult
        scope.launch {
            val res = withContext(Dispatchers.IO) { MediaAttachmentHelper.prepareImageAttachment(context, uri) }
            when (res) {
                is MediaReadResult.Success -> attachments += UploadSource(
                    name = res.attachment.name,
                    mime = res.attachment.mimeType,
                    data = res.attachment.data,
                    isImage = true,
                )
                is MediaReadResult.TooLarge -> errorMessage = tooLargeMsg
                is MediaReadResult.Unreadable -> errorMessage = res.reason
            }
        }
    }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null || attachments.size >= Wire.MAX_REPLY_ATTACHMENTS) return@rememberLauncherForActivityResult
        scope.launch {
            val res = withContext(Dispatchers.IO) {
                MediaAttachmentHelper.readBoundedFile(context, uri, MediaAttachmentLimits.MAX_ASSET_BYTES)
            }
            when (res) {
                is MediaReadResult.Success -> attachments += UploadSource(
                    name = res.attachment.name,
                    mime = res.attachment.mimeType,
                    data = res.attachment.data,
                    isImage = res.attachment.mimeType.startsWith("image/"),
                )
                is MediaReadResult.TooLarge -> errorMessage = tooLargeMsg
                is MediaReadResult.Unreadable -> errorMessage = res.reason
            }
        }
    }

    val biometricTitle = stringResource(DesignR.string.new_task)
    val biometricSubtitle = stringResource(DesignR.string.confirm_that_it_is_you_before_an_agent_is_started_75159a)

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
                scope.launch { runCatching { backend.loadTaskSkills(macId, wsId, kind, forceReload = true) } }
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
            IconButton(onClick = onDismiss) {
                Icon(Icons.Rounded.Close, contentDescription = stringResource(DesignR.string.cancel))
            }
        }

        if (capableMacs.isEmpty()) {
            EmptyStateView(
                title = stringResource(R.string.agents_no_mac_ready_title),
                description = stringResource(R.string.agents_no_mac_ready_desc),
            )
            return@Column
        }

        if (capableMacs.size > 1) {
            DropdownPickerRow(
                label = stringResource(DesignR.string.mac),
                value = selectedMac?.name ?: stringResource(DesignR.string.select_a_mac),
                options = capableMacs.map { it.id to it.name },
                onSelect = { selectedMacId = it },
            )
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
                                scope.launch { backend.loadTaskOptions(id, forceReload = true) }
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
                        value = selectedWorkspace?.label ?: stringResource(DesignR.string.select_a_project),
                        options = opts.workspaces.map { it.id to "${it.label} (${it.subtitle})" },
                        onSelect = { selectedWorkspaceId = it },
                    )

                    AgentOptionSelector(
                        agents = opts.agents,
                        selectedKind = selectedAgentKind,
                        onSelect = { selectedAgentKind = it },
                    )

                    // Model / Effort / Max / Speed / Permissions
                    val models = selectedAgent?.models.orEmpty()
                    if (models.isNotEmpty()) {
                        val defaultLabel = selectedAgent?.defaultModel?.label
                            ?: stringResource(DesignR.string.agents_own_setting)
                        DropdownPickerRow(
                            label = stringResource(DesignR.string.model),
                            value = models.firstOrNull { it.id == selectedModelId }?.label ?: defaultLabel,
                            options = listOf("" to defaultLabel) + models.map { it.id to it.label },
                            onSelect = { id ->
                                selectedModelId = id.ifEmpty { null }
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
                                    selected = selectedEffort == null,
                                    onClick = { selectedEffort = null },
                                    label = { Text(stringResource(DesignR.string.str_default)) },
                                )
                                efforts.forEach { effort ->
                                    FilterChip(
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
                                Switch(checked = allowMax, onCheckedChange = { allowMax = it })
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
                                Switch(checked = fastSpeed, onCheckedChange = { fastSpeed = it })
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

                    if (workspaceTodos.isNotEmpty()) {
                        val activeTodo = workspaceTodos.firstOrNull { it.id == selectedTodoId }
                        val noneLabel = stringResource(DesignR.string.none)
                        DropdownPickerRow(
                            label = stringResource(R.string.agents_start_from_todo),
                            value = activeTodo?.text ?: noneLabel,
                            options = listOf("" to noneLabel) + workspaceTodos.map { it.id to it.text },
                            onSelect = { id -> selectedTodoId = id.ifEmpty { null } },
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
                                    .clickable { showMarkPresetPicker = true },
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
                                    IconButton(onClick = { presetMark = null }) {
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
                            onValueChange = { promptField = it },
                            placeholder = { Text(stringResource(R.string.agents_prompt_placeholder)) },
                            minLines = 3,
                            maxLines = 8,
                            modifier = Modifier
                                .fillMaxWidth()
                                .semantics { testTag = "new-task-prompt" },
                        )

                        if (inlineSkillSuggestions.isNotEmpty() && slashQuery != null) {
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
                                        if (idx > 0) HorizontalDivider(color = colors.separator)
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable {
                                                    if (skill.name !in selectedSkills && selectedSkills.size < Wire.MAX_TASK_SKILLS) {
                                                        selectedSkills.add(skill.name)
                                                    }
                                                    val (nextText, nextCursor) = SkillSlashParser.consumeSlashToken(
                                                        promptField.text,
                                                        slashQuery,
                                                    )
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

                        if (opts.attachmentsSupported != false) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = {
                                        imagePicker.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                        )
                                    },
                                    enabled = attachments.size < Wire.MAX_REPLY_ATTACHMENTS,
                                ) {
                                    Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(stringResource(R.string.agents_photo))
                                }
                                OutlinedButton(
                                    onClick = { filePicker.launch(arrayOf("*/*")) },
                                    enabled = attachments.size < Wire.MAX_REPLY_ATTACHMENTS,
                                ) {
                                    Icon(Icons.Rounded.AttachFile, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(stringResource(R.string.agents_file))
                                }
                            }
                            if (attachments.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(6.dp))
                                FlowChipRow {
                                    attachments.forEachIndexed { idx, file ->
                                        FilterChip(
                                            selected = true,
                                            onClick = { attachments.removeAt(idx) },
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
                    }

                    errorMessage?.let { err ->
                        Text(err, style = AskHumanTextStyles.footnote, color = colors.dangerInk)
                    }

                    val canSubmit = selectedMacId != null &&
                        AgentCapabilityGating.canSubmitTask(
                            options = opts,
                            hasWorkspace = selectedWorkspace != null,
                            agent = selectedAgent,
                            promptText = promptField.text,
                            selectedTodoId = selectedTodoId,
                            selectedSkills = selectedSkills,
                            submitting = submitting,
                        )

                    Button(
                        onClick = {
                            val macId = selectedMacId ?: return@Button
                            val ws = selectedWorkspace ?: return@Button
                            val ag = selectedAgent ?: return@Button
                            scope.launch {
                                submitting = true
                                errorMessage = null
                                try {
                                    val activity = context.findFragmentActivity()
                                    if (activity != null) {
                                        val auth = AndroidBiometricGate.confirm(
                                            activity = activity,
                                            title = biometricTitle,
                                            subtitle = biometricSubtitle,
                                        )
                                        if (!auth.isAllowed) {
                                            errorMessage = when (auth) {
                                                is BiometricOutcome.Cancelled -> authCancelledMsg
                                                is BiometricOutcome.Failed -> auth.message
                                                else -> authRequiredMsg
                                            }
                                            return@launch
                                        }
                                    }
                                    val draft = TaskDraft(
                                        workspaceId = ws.id,
                                        workspaceName = ws.label,
                                        agentKind = ag.kind,
                                        agentLabel = ag.label,
                                        permission = AgentCapabilityGating.resolveTaskPermission(opts, ag, selectedPermission),
                                        todoId = selectedTodoId,
                                        model = selectedModelId,
                                        effort = selectedEffort,
                                        modelLabel = ag.models?.firstOrNull { it.id == selectedModelId }?.label,
                                        speed = AgentCapabilityGating.resolveTaskSpeed(ag, selectedModelId, fastSpeed),
                                        allowMax = AgentCapabilityGating.resolveAllowMax(ag, allowMax),
                                        files = attachments.toList(),
                                        skills = selectedSkills.toList(),
                                        mark = if (AgentCapabilityGating.showMarkPresetRow(ag)) presetMark else null,
                                        text = promptField.text.trim(),
                                    )
                                    val taskId = backend.createTask(macId, draft)
                                    onTaskCreated(taskId)
                                } catch (err: Throwable) {
                                    errorMessage = err.message ?: createFailedMsg
                                } finally {
                                    submitting = false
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

@Composable
private fun AgentOptionSelector(
    agents: List<AgentOption>,
    selectedKind: String?,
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
                            .clickable(enabled = option.ready) { onSelect(option.kind) },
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
    onSelect: (String) -> Unit,
) {
    val colors = AskHumanTheme.colors
    var expanded by remember { mutableStateOf(false) }

    AHCard(padding = 12.dp) {
        Box {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = options.isNotEmpty()) { expanded = true },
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
                            modifier = Modifier.clickable { onToggle(skill.name) },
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
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TaskProgressScreen(
    task: TaskProgress?,
    backend: RemoteBackend,
    onBack: () -> Unit,
    onOpenAgent: (macId: String, agentKey: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AskHumanTheme.colors
    val scope = rememberCoroutineScope()

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = colors.groupedBackground,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = colors.groupedBackground),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.agents_back_cd),
                        )
                    }
                },
                title = { Text(stringResource(DesignR.string.new_task)) },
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
                .verticalScroll(rememberScrollState())
                .padding(horizontal = AskHumanSpacing.pageMargin, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AHCard {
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

            // 3-stage launch indicator: Sent -> Creating session -> Live
            val stageIndex = when (task.stage) {
                "sending" -> 0
                "starting", "launched" -> if (task.agentKey != null) 2 else 1
                "watching" -> 2
                else -> 1
            }
            val failed = task.stage == "failed" || task.stage == "lost" || task.stage == "unmatched"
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
                    done = stageIndex > 0,
                    active = stageIndex == 0 && !failed,
                    failed = false,
                )
                Spacer(modifier = Modifier.height(10.dp))
                TaskStageRow(
                    title = hostLabel,
                    done = stageIndex > 1,
                    active = stageIndex == 1 && !failed,
                    failed = failed,
                )
                Spacer(modifier = Modifier.height(10.dp))
                TaskStageRow(
                    title = stringResource(DesignR.string.waiting_for_the_session_to_appear),
                    done = task.foundAgent,
                    active = stageIndex == 2 && !task.foundAgent && !failed,
                    failed = false,
                )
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
                        onClick = { scope.launch { backend.retryTask(task.id) } },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(stringResource(DesignR.string.try_again))
                    }
                }
                OutlinedButton(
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
