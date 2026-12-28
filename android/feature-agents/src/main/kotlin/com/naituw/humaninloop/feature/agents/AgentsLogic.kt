package com.naituw.humaninloop.feature.agents

import androidx.annotation.StringRes
import com.naituw.humaninloop.design.CollaborationRailKind
import com.naituw.humaninloop.design.R as DesignR
import com.naituw.humaninloop.design.SessionMarkDisplay
import com.naituw.humaninloop.engine.AgentItem
import com.naituw.humaninloop.engine.EngineState
import com.naituw.humaninloop.engine.MacLink
import com.naituw.humaninloop.engine.MacState
import com.naituw.humaninloop.engine.TaskDraft
import com.naituw.humaninloop.engine.TaskLaunchLocation
import com.naituw.humaninloop.engine.TaskOptionsState
import com.naituw.humaninloop.engine.TaskProgress
import com.naituw.humaninloop.engine.TaskSkillsKey
import com.naituw.humaninloop.engine.TaskSkillsState
import com.naituw.humaninloop.engine.WatchFrameData
import com.naituw.humaninloop.engine.WatchLatestText
import com.naituw.humaninloop.protocol.AgentOption
import com.naituw.humaninloop.protocol.MarkView
import com.naituw.humaninloop.protocol.SkillOption
import com.naituw.humaninloop.protocol.SkillScope
import com.naituw.humaninloop.protocol.TaskCreate
import com.naituw.humaninloop.protocol.TaskOptions
import com.naituw.humaninloop.protocol.TaskSpeed
import com.naituw.humaninloop.protocol.TodoOption
import com.naituw.humaninloop.protocol.Wire
import com.naituw.humaninloop.protocol.WorkspaceOption

/**
 * Converts a wire [MarkView] into `:core-design`'s [SessionMarkDisplay].
 * `MarkIconRegistry` natively resolves both `i:<name>` and `icon:<name>` prefixes.
 */
fun MarkView.toMarkDisplay(): SessionMarkDisplay = SessionMarkDisplay(
    glyph = glyph,
    color = color,
    label = label,
)

enum class AgentSectionKind {
    STARTING,
    WAITING,
    WORKING,
    IDLE,
    ENDED,
}

/**
 * Flattened row in the Agents collaboration tree with exact rail style and D13 badge flags.
 */
data class AgentTreeRow(
    val agent: AgentItem,
    val depth: Int,
    val railKind: CollaborationRailKind?,
    val hasMoreSiblings: Boolean,
    val isSilent: Boolean,
    val isSupervised: Boolean,
    val isWaitingForParent: Boolean,
    val isDetachedProvenance: Boolean,
    val isSubAgent: Boolean,
    val spawnLabel: String?,
    val ancestorRails: List<CollaborationRailKind?> = emptyList(),
    val lineageParent: AgentItem? = null,
) {
    /**
     * Per Architecture Invariant D13, orange attention indicators are strictly reserved for
     * sessions actively waiting for the human (never supervised children waiting on parent or silent sessions).
     */
    val requiresHumanAttention: Boolean
        get() = agent.waitsForHuman
}

data class AgentSectionGroup(
    val kind: AgentSectionKind,
    val rows: List<AgentTreeRow> = emptyList(),
    val startingTasks: List<TaskProgress> = emptyList(),
) {
    val count: Int
        get() = when (kind) {
            AgentSectionKind.STARTING -> startingTasks.size
            AgentSectionKind.WAITING -> rows.filter { it.requiresHumanAttention }
                .distinctBy { it.agent.macId to (it.agent.view.waitingRequestId ?: it.agent.agentKey) }.size
            else -> rows.size
        }
}

internal val AgentItem.waitsForHuman: Boolean
    get() = isWaiting && !view.waitingSupervisor && !view.silent

/**
 * Builds grouped, cycle-safe collaboration tree sections for [AgentsScreen].
 *
 * Hierarchy rules (Architecture Invariant D3/D13):
 * - Silent child (`silent && parentSessionId != null`) with a visible parent nests under its parent
 *   with a **solid** rail and is never marked detached.
 * - Dynamically adopted child (`supervisorSessionId != null` pointing to a visible supervisor)
 *   nests under its supervisor with a **dashed** rail when supervisor differs from birth parent
 *   (or with a **solid** rail when supervised by its own birth parent).
 * - Detached child (`parentSessionId != null`, not nested under parent or supervisor) is promoted
 *   to top level (`depth = 0`, `railKind = null`) carrying a detached provenance badge.
 */
object AgentTreeBuilder {
    private const val MAX_GRAPH_DEPTH = 16

    fun buildSections(
        agents: List<AgentItem>,
        tasks: List<TaskProgress> = emptyList(),
        macFilterId: String? = null,
    ): List<AgentSectionGroup> {
        val filteredAgents = if (macFilterId != null) {
            agents.filter { it.macId == macFilterId }
        } else {
            agents
        }
        val filteredTasks = tasks.filter { task ->
            (macFilterId == null || task.macId == macFilterId) && (task.isActive || task.canRetry || task.unmatched || task.stage == "failed")
        }

        val byMacAndSession = filteredAgents.associateBy { it.macId to it.view.sessionId }

        data class Attachment(
            val parentId: String,
            val railKind: CollaborationRailKind,
        )

        val attachments = HashMap<String, Attachment>()
        val childrenByParent = HashMap<String, MutableList<Pair<AgentItem, CollaborationRailKind>>>()

        // First determine tentative nesting attachment for every agent.
        for (item in filteredAgents) {
            val view = item.view
            val birthParent = view.parentSessionId?.let { byMacAndSession[item.macId to it] }
                ?.takeIf { it.id != item.id }
            val supervisor = view.supervisorSessionId?.let { byMacAndSession[item.macId to it] }
                ?.takeIf { it.id != item.id }

            val attachment = when {
                // Silent child nested under its birth parent with solid rail (never detached).
                view.silent && birthParent != null ->
                    Attachment(birthParent.id, CollaborationRailKind.Solid)
                // Dynamically adopted session under a non-parent supervisor -> dashed rail.
                supervisor != null && supervisor.id != birthParent?.id ->
                    Attachment(supervisor.id, CollaborationRailKind.Dashed)
                // Supervised birth child -> solid rail under its birth parent/supervisor.
                supervisor != null && birthParent != null && supervisor.id == birthParent.id ->
                    Attachment(birthParent.id, CollaborationRailKind.Solid)
                else -> null
            }
            if (attachment != null) {
                attachments[item.id] = attachment
            }
        }

        // Break any cycles so malformed/transient snapshots never loop infinitely.
        val validAttachments = HashMap<String, Attachment>()
        for ((nodeId, att) in attachments) {
            if (!CycleDetector.hasCycle(nodeId, parentOf = { attachments[it]?.parentId }, maxDepth = MAX_GRAPH_DEPTH)) {
                validAttachments[nodeId] = att
            }
        }

        val itemById = filteredAgents.associateBy { it.id }
        val roots = mutableListOf<AgentItem>()
        val promoted = mutableMapOf<String, AgentItem>()
        for (item in filteredAgents) {
            val att = validAttachments[item.id]
            val parent = att?.let { itemById[it.parentId] }
            if (item.waitsForHuman && parent != null && !parent.waitsForHuman) {
                promoted[item.id] = parent
                roots.add(item)
            } else if (att != null && parent != null) {
                childrenByParent.getOrPut(att.parentId) { mutableListOf() }.add(item to att.railKind)
            } else {
                roots.add(item)
            }
        }

        val sectionMap = linkedMapOf(
            AgentSectionKind.WAITING to mutableListOf<AgentTreeRow>(),
            AgentSectionKind.WORKING to mutableListOf<AgentTreeRow>(),
            AgentSectionKind.IDLE to mutableListOf<AgentTreeRow>(),
            AgentSectionKind.ENDED to mutableListOf<AgentTreeRow>(),
        )

        fun sectionFor(agent: AgentItem): AgentSectionKind = when {
            agent.waitsForHuman -> AgentSectionKind.WAITING
            agent.isWorking || agent.isWaiting -> AgentSectionKind.WORKING
            agent.isIdle -> AgentSectionKind.IDLE
            else -> AgentSectionKind.ENDED
        }

        fun emitSubtree(
            agent: AgentItem,
            depth: Int,
            railKind: CollaborationRailKind?,
            hasMoreSiblings: Boolean,
            target: MutableList<AgentTreeRow>,
            ancestors: List<CollaborationRailKind?> = emptyList(),
        ) {
            val view = agent.view
            val isNested = depth > 0
            val isSilent = view.silent
            val isSupervised = view.supervisorSessionId != null
            val isWaitingForParent = view.waitingSupervisor
            val isDetachedProvenance = view.parentSessionId != null && !isNested && !isSilent && agent.id !in promoted
            val isSubAgent = view.parentSessionId != null && isNested && !isSilent && !isSupervised

            target += AgentTreeRow(
                agent = agent,
                depth = depth,
                railKind = railKind,
                hasMoreSiblings = hasMoreSiblings,
                isSilent = isSilent,
                isSupervised = isSupervised,
                isWaitingForParent = isWaitingForParent,
                isDetachedProvenance = isDetachedProvenance,
                isSubAgent = isSubAgent,
                spawnLabel = view.spawnLabel?.takeIf { it.isNotBlank() },
                ancestorRails = ancestors,
                lineageParent = promoted[agent.id] ?: if (!isNested && agent.waitsForHuman) {
                    view.parentSessionId?.let { byMacAndSession[agent.macId to it] }?.takeIf { it.id != agent.id }
                } else null,
            )

            val children = childrenByParent[agent.id].orEmpty()
            for (idx in children.indices) {
                val (child, childRail) = children[idx]
                emitSubtree(
                    agent = child,
                    depth = (depth + 1).coerceAtMost(MAX_GRAPH_DEPTH),
                    railKind = childRail,
                    hasMoreSiblings = idx < children.lastIndex,
                    target = target,
                    ancestors = if (railKind == null) ancestors else ancestors + railKind.takeIf { hasMoreSiblings },
                )
            }
        }

        // Order roots within each section by most recent activity first.
        val sortedRoots = roots.sortedByDescending { it.view.lastActivityAt }
        for (root in sortedRoots) {
            val bucket = sectionMap.getValue(sectionFor(root))
            emitSubtree(root, depth = 0, railKind = null, hasMoreSiblings = false, target = bucket)
        }

        val groups = mutableListOf<AgentSectionGroup>()
        if (filteredTasks.isNotEmpty()) {
            groups += AgentSectionGroup(
                kind = AgentSectionKind.STARTING,
                startingTasks = filteredTasks.sortedByDescending { it.createdAtMs },
            )
        }
        for ((kind, rows) in sectionMap) {
            if (rows.isNotEmpty()) {
                groups += AgentSectionGroup(kind = kind, rows = rows)
            }
        }
        return groups
    }
}

/**
 * Cleanly typed cycle detector used by [AgentTreeBuilder].
 */
internal object CycleDetector {
    fun hasCycle(startId: String, parentOf: (String) -> String?, maxDepth: Int = 16): Boolean {
        val visited = HashSet<String>()
        var current: String? = startId
        var depth = 0
        while (current != null && depth <= maxDepth) {
            if (!visited.add(current)) return true
            current = parentOf(current)
            depth += 1
        }
        return current != null
    }
}

/**
 * `/skill` inline slash autocomplete parser & grouped filter matching iOS `SkillSlashHelper.swift`.
 */
object SkillSlashParser {
    const val MAX_INLINE_SUGGESTIONS: Int = Wire.MAX_TASK_SKILLS // 8

    data class SlashQuery(
        val startIndex: Int,
        val endIndex: Int,
        val query: String,
    )

    data class SkillGroup(
        val scope: SkillScope,
        val skills: List<SkillOption>,
    )

    /**
     * Detects an active `/query` token immediately preceding [cursorOffset] when there is no
     * non-empty text selection and no active IME composition.
     */
    fun detectQuery(
        text: String,
        cursorOffset: Int,
        hasSelection: Boolean = false,
        hasComposition: Boolean = false,
    ): SlashQuery? {
        if (hasSelection || hasComposition || cursorOffset <= 0 || cursorOffset > text.length) {
            return null
        }
        var start = cursorOffset
        while (start > 0) {
            val ch = text[start - 1]
            if (isSlashBoundaryWhitespace(ch)) break
            start -= 1
        }
        if (start >= cursorOffset || text[start] != '/') return null
        return SlashQuery(
            startIndex = start,
            endIndex = cursorOffset,
            query = text.substring(start + 1, cursorOffset),
        )
    }

    /**
     * Returns up to [limit] (default 8) skills matching [query], excluding [alreadySelected] names.
     */
    fun filterSuggestions(
        skills: List<SkillOption>,
        query: String,
        alreadySelected: Set<String> = emptySet(),
        limit: Int = MAX_INLINE_SUGGESTIONS,
    ): List<SkillOption> {
        if (alreadySelected.size >= Wire.MAX_TASK_SKILLS) return emptyList()
        val needle = query.trim()
        return skills
            .asSequence()
            .filter { it.name !in alreadySelected }
            .filter { option ->
                needle.isEmpty() ||
                    option.name.contains(needle, ignoreCase = true) ||
                    (option.displayName?.contains(needle, ignoreCase = true) == true) ||
                    (option.description?.contains(needle, ignoreCase = true) == true)
            }
            .take(limit.coerceAtLeast(0))
            .toList()
    }

    /**
     * Groups matching skills in canonical scope order: Project -> User -> Plugin -> Built-in.
     */
    fun groupedSkills(skills: List<SkillOption>, query: String): List<SkillGroup> {
        val needle = query.trim()
        val matching = if (needle.isEmpty()) {
            skills
        } else {
            skills.filter { option ->
                option.name.contains(needle, ignoreCase = true) ||
                    (option.displayName?.contains(needle, ignoreCase = true) == true) ||
                    (option.description?.contains(needle, ignoreCase = true) == true)
            }
        }
        val byScope = matching.groupBy { it.scope }
        return listOf(SkillScope.PROJECT, SkillScope.USER, SkillScope.PLUGIN, SkillScope.BUILTIN)
            .mapNotNull { scope -> byScope[scope]?.takeIf { it.isNotEmpty() }?.let { SkillGroup(scope, it) } }
    }

    /**
     * Removes the `/query` span from [text] after picking a skill chip, returning `(updatedText, newCursor)`.
     */
    fun consumeSlashToken(text: String, slash: SlashQuery): Pair<String, Int> {
        val before = text.substring(0, slash.startIndex)
        val after = text.substring(slash.endIndex)
        val merged = before + after
        return merged to slash.startIndex.coerceIn(0, merged.length)
    }

    fun pick(selected: MutableList<String>, name: String, text: String, slash: SlashQuery): Pair<String, Int>? {
        if (selected.size >= Wire.MAX_TASK_SKILLS || name in selected) return null
        selected.add(name)
        return consumeSlashToken(text, slash)
    }

    private fun isSlashBoundaryWhitespace(ch: Char): Boolean {
        if (ch == '\u0085' || ch == '\u200B') return false
        return ch.isWhitespace() || ch == '\uFEFF'
    }
}

enum class SessionMarkEditBlockReason(@get:StringRes val messageRes: Int) {
    MAC_UNAVAILABLE(R.string.agents_mac_not_available),
    MAC_OFFLINE(R.string.agents_mark_edit_offline),
    UNSUPPORTED_MAC(R.string.agents_mark_edit_unsupported),
}

/**
 * Capability & form gating helpers for New Task creation and Session Mark editing.
 */
object AgentCapabilityGating {

    fun canCreateTaskOnAnyMac(macs: List<MacState>): Boolean =
        macs.any { it.link == MacLink.ONLINE && it.caps.newTask }

    fun taskCapableMacs(macs: List<MacState>): List<MacState> =
        macs.filter { it.link == MacLink.ONLINE && it.caps.newTask }

    /**
     * Per Architecture Invariant (Session marks): only show the New Task mark preset row for an
     * Agent whose `task.options` explicitly declares `markPreset == true`.
     */
    fun showMarkPresetRow(agent: AgentOption?): Boolean = agent?.markPreset == true

    /**
     * The phone may offer a permission choice only when the Mac asks per task (`permissionMode == "ask"`)
     * and the selected Agent supports selectable permissions (`permissionSelectable == true`).
     */
    fun offersPermissionChoice(options: TaskOptions?, agent: AgentOption?): Boolean =
        options?.permissionMode == "ask" && agent?.permissionSelectable == true

    /**
     * Resolves the exact wire `TaskCreate.permission` value (`"default"` or `"yolo"`), matching
     * Rust `gateway/tasks.rs` and iOS `TaskComposer.permission(in:)`.
     */
    fun resolveTaskPermission(
        options: TaskOptions?,
        agent: AgentOption?,
        chosenPermission: String?,
    ): String = when (options?.permissionMode) {
        "yolo" -> TaskCreate.PERMISSION_YOLO
        "agentDefault" -> TaskCreate.PERMISSION_DEFAULT
        else -> if (offersPermissionChoice(options, agent) && chosenPermission in TaskCreate.VALID_PERMISSIONS) {
            chosenPermission!!
        } else {
            TaskCreate.PERMISSION_DEFAULT
        }
    }

    fun availableEfforts(agent: AgentOption?, selectedModelId: String?): List<String> {
        if (agent == null) return emptyList()
        if (selectedModelId != null) {
            return agent.models?.firstOrNull { it.id == selectedModelId }?.efforts.orEmpty()
        }
        return agent.defaultModel?.efforts.orEmpty()
    }

    /**
     * Speed control (`standard` / `fast`) is valid only for Codex tasks when the Mac enables it.
     */
    fun offersSpeedControl(agent: AgentOption?): Boolean =
        agent?.kind == "codex" && agent.speedControl == true

    fun supportsFastSpeed(agent: AgentOption?, selectedModelId: String?): Boolean {
        if (!offersSpeedControl(agent)) return false
        return if (selectedModelId != null) {
            agent?.models?.firstOrNull { it.id == selectedModelId }?.fastSupported == true
        } else {
            agent?.defaultModel?.fastSupported == true
        }
    }

    /**
     * Resolves the wire `TaskCreate.speed` field: `null` for non-Codex or non-speedControl agents,
     * otherwise `FAST` when enabled on a fast-capable model or `STANDARD`.
     */
    fun resolveTaskSpeed(
        agent: AgentOption?,
        selectedModelId: String?,
        fastMode: Boolean,
    ): TaskSpeed? {
        if (!offersSpeedControl(agent)) return null
        return if (fastMode && supportsFastSpeed(agent, selectedModelId)) {
            TaskSpeed.FAST
        } else {
            TaskSpeed.STANDARD
        }
    }

    /**
     * Max mode (`allowMax`) is valid only for Cursor tasks when the Mac enables it.
     */
    fun supportsMaxMode(agent: AgentOption?): Boolean =
        agent?.kind == "cursor" && agent.maxControl == true

    fun resolveAllowMax(agent: AgentOption?, allowMax: Boolean): Boolean =
        supportsMaxMode(agent) && allowMax

    fun canSubmitTask(
        options: TaskOptions?,
        hasWorkspace: Boolean,
        agent: AgentOption?,
        promptText: String,
        selectedTodoId: String?,
        selectedSkills: List<String>,
        submitting: Boolean,
    ): Boolean = !submitting &&
        options?.enabled == true &&
        hasWorkspace &&
        agent?.ready == true &&
        validPrompt(promptText) && selectedSkills.size <= Wire.MAX_TASK_SKILLS &&
        (promptText.isNotBlank() || selectedTodoId != null || selectedSkills.isNotEmpty())

    /**
     * Returns why Session Mark / Title editing is blocked on [mac], or `null` when editing is allowed.
     */
    fun sessionMarkEditBlockReason(mac: MacState?): SessionMarkEditBlockReason? = when {
        mac == null -> SessionMarkEditBlockReason.MAC_UNAVAILABLE
        mac.link != MacLink.ONLINE -> SessionMarkEditBlockReason.MAC_OFFLINE
        !mac.caps.sessionMarks -> SessionMarkEditBlockReason.UNSUPPORTED_MAC
        else -> null
    }

    @StringRes
    fun sessionMarkDisabledReasonRes(mac: MacState?): Int? = sessionMarkEditBlockReason(mac)?.messageRes

    /** Keeps the original English API for callers without a resource context. */
    fun sessionMarkEditAvailability(mac: MacState?): Pair<Boolean, String?> = when (sessionMarkEditBlockReason(mac)) {
        null -> true to null
        SessionMarkEditBlockReason.MAC_UNAVAILABLE -> false to "Mac is not available."
        SessionMarkEditBlockReason.MAC_OFFLINE -> false to "Connect to ${mac?.name.orEmpty()} to edit marks or titles."
        SessionMarkEditBlockReason.UNSUPPORTED_MAC -> false to "Update AskHuman on ${mac?.name.orEmpty()} to edit session marks."
    }
}

internal fun WatchFrameData.readingText(): WatchLatestText? = latestText ?: text?.takeIf { it.isNotBlank() }?.let {
    WatchLatestText(id = "legacy", revision = it, kind = "assistant", text = it)
}

internal val TaskProgress.isConfirmedRejection: Boolean
    get() = stage == "failed" && !canRetry && reason != "interrupted" && reason != "conflict"

internal fun taskDestinationId(pinnedId: String?, macs: List<MacState>): String? =
    pinnedId ?: AgentCapabilityGating.taskCapableMacs(macs).firstOrNull()?.id

/**
 * Resolves the active workspace ID once a Mac's [workspaces] arrive:
 * 1. Keeps [currentId] when it is still offered (or when [preserveMissingCurrent] guards a
 *    Todo-pinned launch from silently switching to an unrelated repository).
 * 2. Falls back to [rememberedId] when still offered on this Mac.
 * 3. Falls back to the first pinned workspace, then the first workspace overall.
 */
internal fun resolveTaskWorkspaceId(
    currentId: String?,
    rememberedId: String?,
    workspaces: List<WorkspaceOption>,
    preserveMissingCurrent: Boolean = false,
): String? {
    if (currentId != null && workspaces.any { it.id == currentId }) return currentId
    if (currentId != null && preserveMissingCurrent) return currentId
    return workspaces.firstOrNull { it.id == rememberedId }?.id
        ?: workspaces.firstOrNull { it.pinned }?.id
        ?: workspaces.firstOrNull()?.id
}

internal data class WorkspaceSection(
    val pinned: Boolean,
    val workspaces: List<WorkspaceOption>,
)

/** Filters workspaces by case-insensitive substring match on label or subtitle, preserving order. */
internal fun filterWorkspaces(
    workspaces: List<WorkspaceOption>,
    query: String,
): List<WorkspaceOption> {
    val needle = query.trim()
    if (needle.isEmpty()) return workspaces
    return workspaces.filter { ws ->
        ws.label.contains(needle, ignoreCase = true) ||
            ws.subtitle.contains(needle, ignoreCase = true)
    }
}

/** Splits filtered workspaces into non-empty Pinned and Recent sections while preserving Mac order. */
internal fun groupWorkspaces(
    workspaces: List<WorkspaceOption>,
    query: String,
): List<WorkspaceSection> {
    val matching = filterWorkspaces(workspaces, query)
    val pinned = matching.filter { it.pinned }
    val recent = matching.filterNot { it.pinned }
    return buildList {
        if (pinned.isNotEmpty()) add(WorkspaceSection(pinned = true, workspaces = pinned))
        if (recent.isNotEmpty()) add(WorkspaceSection(pinned = false, workspaces = recent))
    }
}

/** A Todo launch may supply a project ID before the Mac reports its workspace IDs. */
internal fun workspaceTodoId(requested: String?, initial: String?, todos: List<TodoOption>?): String? =
    requested?.takeIf { id -> id != initial || todos == null || todos.any { it.id == id } }

internal class TaskAgentChoices {
    data class Choice(val permission: String = TaskCreate.PERMISSION_DEFAULT, val mark: MarkView? = null)

    private val byAgent = mutableMapOf<Pair<String, String>, Choice>()

    operator fun get(macId: String, kind: String?): Choice = kind?.let { byAgent[macId to it] } ?: Choice()

    fun save(macId: String, kind: String?, permission: String, mark: MarkView?) {
        if (kind != null) byAgent[macId to kind] = Choice(permission, mark)
    }
}

internal fun validPrompt(text: String): Boolean =
    '\u0000' !in text && text.codePointCount(0, text.length) <= 3000

internal enum class TaskIssue { DESTINATION, OPTIONS, PROMPT, MAX, TODO, SKILLS, ATTACHMENTS }

/** Validate the exact payload both before authentication and immediately before uploads. */
internal fun taskIssue(state: EngineState, macId: String, draft: TaskDraft): TaskIssue? {
    val mac = state.macs.firstOrNull { it.id == macId && it.link == MacLink.ONLINE && it.caps.newTask }
        ?: return TaskIssue.DESTINATION
    val options = (state.taskOptions[macId] as? TaskOptionsState.Ready)?.options ?: return TaskIssue.OPTIONS
    val agent = options.agents.firstOrNull { it.kind == draft.agentKind && it.ready } ?: return TaskIssue.OPTIONS
    val model = agent.models?.firstOrNull { it.id == draft.model }
    if (!options.enabled || options.workspaces.none { it.id == draft.workspaceId } ||
        (draft.model != null && model == null) ||
        (draft.effort != null && draft.effort !in AgentCapabilityGating.availableEfforts(agent, draft.model)) ||
        draft.permission != AgentCapabilityGating.resolveTaskPermission(options, agent, draft.permission) ||
        draft.speed != AgentCapabilityGating.resolveTaskSpeed(agent, draft.model, draft.speed == TaskSpeed.FAST) ||
        (draft.allowMax && !AgentCapabilityGating.supportsMaxMode(agent)) ||
        (draft.mark != null && !AgentCapabilityGating.showMarkPresetRow(agent))
    ) return TaskIssue.OPTIONS
    if (!validPrompt(draft.text)) return TaskIssue.PROMPT
    val maxRequired = if (draft.model == null) agent.defaultModel?.maxRequired else model?.maxRequired
    if (maxRequired == true && !draft.allowMax) return TaskIssue.MAX
    if (draft.files.isNotEmpty() && options.attachmentsSupported != true) return TaskIssue.ATTACHMENTS
    if (draft.todoId != null && state.todos(macId, draft.workspaceId).orEmpty().none { it.id == draft.todoId }) {
        return TaskIssue.TODO
    }
    if (draft.skills.isNotEmpty()) {
        val key = TaskSkillsKey(macId, draft.workspaceId, agent.kind)
        val catalog = (state.taskSkills[key] as? TaskSkillsState.Ready)?.skills ?: return TaskIssue.SKILLS
        if (!mac.caps.taskSkills || catalog.workspaceId != key.workspaceId || catalog.agentKind != key.agentKind ||
            catalog.status != "ok" || draft.skills.size > Wire.MAX_TASK_SKILLS ||
            draft.skills.any { name -> catalog.skills.none { it.name == name } }
        ) return TaskIssue.SKILLS
    }
    return null
}

internal enum class TitleSyncState { DONE, FAILED, SKIPPED, UNSUPPORTED, QUEUED, UNKNOWN }
internal enum class TitleSyncSummary { SYNCED, FAILED, PARTIAL, SAVED }

internal fun titleSyncState(state: String): TitleSyncState = when (state) {
    "done" -> TitleSyncState.DONE
    "failed" -> TitleSyncState.FAILED
    "skipped" -> TitleSyncState.SKIPPED
    "unsupported" -> TitleSyncState.UNSUPPORTED
    "queued" -> TitleSyncState.QUEUED
    else -> TitleSyncState.UNKNOWN
}

internal fun titleSyncSummary(states: List<String>): TitleSyncSummary = when {
    "failed" in states -> TitleSyncSummary.FAILED
    "done" !in states -> TitleSyncSummary.SAVED
    states.all { it == "done" } -> TitleSyncSummary.SYNCED
    else -> TitleSyncSummary.PARTIAL
}

/**
 * Maps a `task.options` blocked code or load failure code to its localized string resource,
 * matching iOS `TaskTexts.blocked(_:)`.
 */
@StringRes
internal fun taskBlockedReasonRes(reason: String?): Int = when (reason) {
    "disabled" -> DesignR.string.agent_tasks_are_turned_off_in_askhuman_settings_on_505b8f
    "notReady" -> DesignR.string.to_start_tasks_run_the_askhuman_background_service_58493f
    "noTerminal" -> DesignR.string.no_supported_terminal_desktop_app_or_connected_b38af8
    "noWorkspace" -> DesignR.string.this_computer_has_no_workspace_to_start_a_task_in_ab1c78
    "noAgent" -> DesignR.string.no_agent_on_this_computer_is_ready_to_start_tasks
    "timeout" -> DesignR.string.the_computer_did_not_answer_in_time
    "offline", "Mac is offline" -> DesignR.string.the_computer_is_offline_try_again_when_it_is_back
    else -> DesignR.string.this_computer_cannot_start_tasks_right_now
}

/**
 * Maps a known `task.status` rejection reason code to its localized string resource, matching iOS
 * `TaskTexts.failure(_:)`. Returns `null` for unknown non-empty server text so custom messages pass
 * through verbatim.
 */
@StringRes
internal fun taskFailureReasonRes(reason: String?): Int? = when (reason) {
    "connection" -> DesignR.string.the_connection_dropped_the_computer_may_or_may_not_afeeb6
    "disabled", "notReady", "noTerminal", "noWorkspace", "noAgent", "timeout", "offline", "Mac is offline" ->
        taskBlockedReasonRes(reason)
    "workspaceGone" -> DesignR.string.the_workspace_folder_no_longer_exists_on_the_29e02e
    "workspaceExpired" -> R.string.agents_workspace_expired
    "agentNotReady" -> DesignR.string.the_agent_is_not_ready_on_the_computer
    "permissionChanged" -> DesignR.string.the_permission_setting_on_the_computer_changed_open_5bffba
    "todoGone" -> DesignR.string.that_todo_is_gone_from_the_computer
    "modelUnavailable" -> DesignR.string.the_agent_on_the_computer_no_longer_offers_that_0eebdb
    "effortUnavailable" -> DesignR.string.that_effort_is_not_available_for_the_chosen_model_4c3586
    "skillUnavailable" -> DesignR.string.a_selected_skill_is_no_longer_available_on_your_7ad3be
    "attachment" -> DesignR.string.the_task_attachments_are_not_available_your_task_638070
    "attachmentsUnsupported" -> DesignR.string.update_askhuman_on_this_computer_to_start_tasks_a00fae
    "maxRequired" -> DesignR.string.that_model_needs_max_which_this_task_does_not_allow_c7a48f
    "speedUnavailable" -> DesignR.string.that_speed_is_no_longer_available_on_the_computer_3d3ff2
    "markInvalid" -> DesignR.string.the_computer_did_not_accept_the_mark_of_this_task_e4a608
    "terminalFailed" -> DesignR.string.the_computer_could_not_open_a_terminal_for_the_agent
    "invalid", "empty" -> DesignR.string.the_computer_did_not_accept_this_task
    null, "" -> DesignR.string.the_agent_could_not_be_started
    else -> null
}

/** Advisory explanation shown while waiting for a launched terminal session to report in. */
@StringRes
internal fun taskWaitingHintRes(reason: String?): Int? = when (reason) {
    "codexTrust" -> DesignR.string.this_workspace_is_not_trusted_by_codex_yet_confirm_fa46c6
    "codexHooks" -> DesignR.string.codex_found_new_or_changed_hooks_and_is_waiting_for_2d9c1e
    "codexTrustAndHooks" -> DesignR.string.codex_needs_you_to_confirm_folder_trust_and_hooks_ccd636
    "terminalBlocked" -> DesignR.string.the_agent_in_your_macs_terminal_is_waiting_for_b6b214
    else -> null
}

/** Explanation when no session appeared within a minute, matching iOS `TaskTexts.unmatched`. */
@StringRes
internal fun taskUnmatchedReasonRes(reason: String?, location: TaskLaunchLocation?): Int = when (reason) {
    "codexTrust" -> DesignR.string.no_session_appeared_within_a_minute_codex_is_8059e4
    "codexHooks" -> DesignR.string.no_session_appeared_within_a_minute_codex_is_859be8
    "codexTrustAndHooks" -> DesignR.string.no_session_appeared_within_a_minute_codex_is_da712d
    "terminalBlocked" -> DesignR.string.no_session_appeared_within_a_minute_the_terminal_on_a64df2
    else -> when (location) {
        TaskLaunchLocation.TERMINAL -> DesignR.string.no_session_appeared_within_a_minute_check_the_f31943
        TaskLaunchLocation.CODEX_DESKTOP -> DesignR.string.no_session_appeared_within_a_minute_check_codex_a325c3
        TaskLaunchLocation.CURSOR_AGENTS -> DesignR.string.no_session_appeared_within_a_minute_check_cursors_3ed76e
        TaskLaunchLocation.ANTIGRAVITY_APP -> DesignR.string.no_session_appeared_within_a_minute_check_the_df6cc9
        TaskLaunchLocation.CONNECTED_HARNESS -> DesignR.string.no_session_appeared_within_a_minute_check_the_34eec6
        null -> DesignR.string.no_session_appeared_within_a_minute_check_whether_b76647
    }
}
