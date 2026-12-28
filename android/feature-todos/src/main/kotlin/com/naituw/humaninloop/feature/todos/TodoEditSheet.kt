package com.naituw.humaninloop.feature.todos

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import com.naituw.humaninloop.engine.TodoNotice
import com.naituw.humaninloop.feature.todos.R as TodoR
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.naituw.humaninloop.design.AHCard
import com.naituw.humaninloop.design.AHInsetDivider
import com.naituw.humaninloop.design.AskHumanRadii
import com.naituw.humaninloop.design.AskHumanSpacing
import com.naituw.humaninloop.design.AskHumanTextStyles
import com.naituw.humaninloop.design.AskHumanTheme
import com.naituw.humaninloop.design.DestructiveConfirmDialog
import com.naituw.humaninloop.design.R
import com.naituw.humaninloop.design.dismissKeyboardOnUserDrag
import com.naituw.humaninloop.design.imeAwareNavigationBarsPadding
import com.naituw.humaninloop.design.markdown.NativeMarkdownView
import com.naituw.humaninloop.protocol.TodoItem

/**
 * Modal sheet to create a new Todo or edit an existing Todo.
 *
 * Supports:
 * - Project selector (when creating from [TodosScreen] across multiple projects)
 * - Multiline Markdown title and description editor with live Markdown preview
 * - Reminder-only flag (`op = "remind"`)
 * - Thread link opening [TodoDetailView] when editing an existing Todo
 * - Destructive delete confirmation
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TodoEditSheet(
    visible: Boolean,
    initialItem: TodoItem? = null,
    initialProject: OpenedTodoProject? = null,
    availableProjects: List<OpenedTodoProject> = emptyList(),
    canWrite: Boolean = true,
    canOpenThread: Boolean = false,
    onDismiss: () -> Unit,
    supportsReminder: (OpenedTodoProject) -> Boolean,
    onSave: suspend (project: OpenedTodoProject, text: String, reminderOnly: Boolean) -> TodoNotice?,
    onDelete: (() -> Unit)? = null,
    onOpenThread: (() -> Unit)? = null,
) {
    if (!visible) return

    val colors = AskHumanTheme.colors
    val isEditing = initialItem != null

    val scope = rememberCoroutineScope()
    var saving by remember { mutableStateOf(false) }
    val sheetState = rememberModalBottomSheetState(
        skipPartiallyExpanded = true,
        confirmValueChange = { it != SheetValue.Hidden || !saving },
    )
    var error by remember { mutableStateOf<TodoNotice?>(null) }
    var selectedProject by remember {
        mutableStateOf(initialProject ?: availableProjects.firstOrNull())
    }
    var text by remember(initialItem?.id) {
        mutableStateOf(initialItem?.text.orEmpty())
    }
    var reminderOnly by remember(initialItem?.id, selectedProject?.key) {
        mutableStateOf(initialItem?.reminderOnly ?: false)
    }
    var previewMarkdown by remember(initialItem?.id) { mutableStateOf(false) }
    var projectMenuExpanded by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    val validation = remember(text) { TodoTextValidation.evaluate(text) }
    val trimmedText = text.trim()
    val hasChanges = if (isEditing) {
        trimmedText != initialItem!!.text || reminderOnly != initialItem.reminderOnly
    } else {
        trimmedText.isNotEmpty()
    }
    val canRemind = selectedProject?.let(supportsReminder) == true
    val validTarget = availableProjects.isEmpty() || availableProjects.any { it.key == selectedProject?.key }
    val canSave = canWrite && validTarget && !saving && selectedProject != null && validation.isValid && hasChanges

    ModalBottomSheet(
        onDismissRequest = { if (!saving) onDismiss() },
        sheetState = sheetState,
        containerColor = colors.groupedBackground,
        contentWindowInsets = { WindowInsets(0) },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .imeAwareNavigationBarsPadding()
                .padding(horizontal = AskHumanSpacing.pageMargin),
        ) {
            // Pinned sheet top bar: Cancel | Title | Save/Add (stays visible while keyboard is open)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(
                    onClick = onDismiss,
                    enabled = !saving,
                    modifier = Modifier.semantics { testTag = "todo-edit-cancel" },
                ) {
                    Text(
                        text = stringResource(R.string.cancel),
                        color = colors.secondaryForeground,
                    )
                }
                Text(
                    text = stringResource(if (isEditing) R.string.edit_todo else R.string.add_todo),
                    color = colors.heading,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 8.dp),
                )
                TextButton(
                    onClick = {
                        val project = selectedProject ?: return@TextButton
                        if (canSave) {
                            saving = true
                            error = null
                            scope.launch {
                                try {
                                    error = onSave(project, trimmedText, canRemind && reminderOnly)
                                    if (error == null) onDismiss()
                                } finally {
                                    saving = false
                                }
                            }
                        }
                    },
                    enabled = canSave,
                    modifier = Modifier.semantics { testTag = "todo-edit-save" },
                ) {
                    Text(
                        text = stringResource(if (isEditing) R.string.save else R.string.add),
                        color = if (canSave) colors.accent else colors.marker,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .dismissKeyboardOnUserDrag()
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = AskHumanSpacing.lg),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {

            error?.let { TodoWriteError(it) }

            // Project selector (interactive on create when multiple projects exist, read-only on edit)
            if (selectedProject != null || availableProjects.isNotEmpty()) {
                val selectable = !saving && !isEditing && (availableProjects.size > 1 || !validTarget)
                AHCard(padding = 12.dp) {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(
                                    if (selectable) {
                                        Modifier.clickable { projectMenuExpanded = true }
                                    } else {
                                        Modifier
                                    },
                                )
                                .semantics { testTag = "todo-edit-project" },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            val current = selectedProject
                            Icon(
                                imageVector = if (current?.row?.scope == "cloudOnly") {
                                    Icons.Rounded.Cloud
                                } else {
                                    Icons.Rounded.Folder
                                },
                                contentDescription = null,
                                tint = if (current?.row?.scope == "cloudOnly") colors.accent else colors.secondaryForeground,
                                modifier = Modifier.size(20.dp),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.project),
                                    color = colors.secondaryForeground,
                                    style = AskHumanTextStyles.caption2,
                                )
                                Text(
                                    text = current?.row?.name ?: stringResource(R.string.choose_a_project),
                                    color = colors.heading,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (!current?.macName.isNullOrBlank()) {
                                    Text(
                                        text = current!!.macName,
                                        color = colors.secondaryForeground,
                                        style = AskHumanTextStyles.caption2,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            if (selectable) {
                                Icon(
                                    imageVector = Icons.Rounded.KeyboardArrowDown,
                                    contentDescription = stringResource(R.string.choose_a_project),
                                    tint = colors.secondaryForeground,
                                )
                            }
                        }
                        if (selectable) {
                            DropdownMenu(
                                expanded = projectMenuExpanded,
                                onDismissRequest = { projectMenuExpanded = false },
                            ) {
                                for (project in availableProjects) {
                                    DropdownMenuItem(
                                        text = {
                                            Column {
                                                Text(
                                                    text = project.row.name,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                val subtitle = project.row.repo
                                                    ?: project.macName.takeIf { it.isNotBlank() }
                                                if (subtitle != null) {
                                                    Text(
                                                        text = subtitle,
                                                        style = AskHumanTextStyles.caption2,
                                                        color = colors.secondaryForeground,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                }
                                            }
                                        },
                                        onClick = {
                                            error = null
                                            selectedProject = project
                                            projectMenuExpanded = false
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Markdown title & notes editor + live preview toggle
            AHCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(R.string.todo_41e2ed),
                        color = colors.secondaryForeground,
                        style = AskHumanTextStyles.footnote.copy(fontWeight = FontWeight.SemiBold),
                    )
                    SingleChoiceSegmentedButtonRow {
                        SegmentedButton(
                            selected = !previewMarkdown,
                            onClick = { previewMarkdown = false },
                            shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                        ) {
                            Text(
                                text = stringResource(R.string.edit),
                                style = AskHumanTextStyles.caption2,
                            )
                        }
                        SegmentedButton(
                            selected = previewMarkdown,
                            onClick = { previewMarkdown = true },
                            shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                        ) {
                            Text(
                                text = stringResource(R.string.preview),
                                style = AskHumanTextStyles.caption2,
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                if (previewMarkdown) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(AskHumanRadii.option))
                            .background(colors.secondaryBackground)
                            .border(0.5.dp, colors.hairline, RoundedCornerShape(AskHumanRadii.option))
                            .padding(12.dp),
                    ) {
                        if (trimmedText.isEmpty()) {
                            Text(
                                text = stringResource(R.string.nothing_to_show_yet),
                                color = colors.secondaryForeground,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        } else {
                            NativeMarkdownView(
                                markdown = text,
                                baseStyle = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                } else {
                    OutlinedTextField(
                        value = text,
                        onValueChange = { text = it },
                        placeholder = {
                            Text(
                                text = stringResource(R.string.new_todo),
                                color = colors.secondaryForeground,
                            )
                        },
                        minLines = 3,
                        maxLines = 12,
                        enabled = !saving,
                        isError = validation.isOverLimit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics { testTag = "todo-edit-field" },
                    )
                }

                if (validation.showCounter) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = stringResource(
                            R.string.arg_arg_536897,
                            validation.trimmedCount,
                            validation.maxChars,
                        ),
                        color = if (validation.isOverLimit) colors.danger else colors.secondaryForeground,
                        style = AskHumanTextStyles.caption2.copy(fontFeatureSettings = "tnum"),
                        modifier = Modifier.align(Alignment.End),
                    )
                }
            }

            // Reminder-only flag
            AHCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.reminder_only),
                            color = colors.heading,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                        )
                        Text(
                            text = stringResource(R.string.agents_will_not_claim_or_complete_it),
                            color = colors.secondaryForeground,
                            style = AskHumanTextStyles.footnote,
                        )
                    }
                    Switch(
                        checked = reminderOnly && (canRemind || isEditing),
                        onCheckedChange = { reminderOnly = it },
                        enabled = canWrite && canRemind && !saving,
                        modifier = Modifier.semantics { testTag = "todo-edit-reminder" },
                    )
                }
            }

            // Thread link (when editing an existing todo whose Mac supports todo detail pages)
            if (isEditing && canOpenThread && onOpenThread != null) {
                AHCard(padding = 0.dp) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !saving, onClick = onOpenThread)
                            .padding(horizontal = AskHumanSpacing.cardPadding, vertical = 14.dp)
                            .semantics { testTag = "todo-edit-thread" },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Forum,
                            contentDescription = null,
                            tint = colors.accent,
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            text = stringResource(R.string.thread),
                            color = colors.heading,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                        if (initialItem!!.thread > 0L) {
                            Text(
                                text = initialItem.thread.toString(),
                                color = colors.secondaryForeground,
                                style = AskHumanTextStyles.subheadline,
                            )
                        }
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = null,
                            tint = colors.marker,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }

            // Delete todo action (when editing an existing todo)
            if (isEditing && onDelete != null) {
                AHCard(padding = 0.dp) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = canWrite && !saving) { confirmDelete = true }
                            .padding(horizontal = AskHumanSpacing.cardPadding, vertical = 14.dp)
                            .semantics { testTag = "todo-edit-delete" },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Delete,
                            contentDescription = null,
                            tint = if (canWrite) colors.danger else colors.marker,
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            text = stringResource(R.string.delete_todo),
                            color = if (canWrite) colors.danger else colors.marker,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                        )
                    }
                }
            }

            if (!canWrite) {
                AHInsetDivider(startIndent = 0.dp)
                Text(
                    text = stringResource(R.string.todos_can_be_changed_when_the_computer_is_reachable),
                    color = colors.secondaryForeground,
                    style = AskHumanTextStyles.footnote,
                )
            }
            }
        }
    }

    DestructiveConfirmDialog(
        visible = confirmDelete,
        title = stringResource(R.string.delete_this_todo),
        message = initialItem?.text.orEmpty().take(160),
        confirmLabel = stringResource(R.string.delete),
        onConfirm = {
            confirmDelete = false
            onDelete?.invoke()
            onDismiss()
        },
        onDismiss = { confirmDelete = false },
    )
}

@Composable
internal fun TodoWriteError(notice: TodoNotice) {
    Text(
        text = if (notice == TodoNotice.Unconfirmed) {
            stringResource(TodoR.string.todo_pending_confirmation)
        } else todoNoticeMessage(notice),
        color = AskHumanTheme.colors.danger,
        style = AskHumanTextStyles.footnote,
    )
}
