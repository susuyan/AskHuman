package com.naituw.humaninloop.feature.agents

import com.naituw.humaninloop.design.CollaborationRailKind
import com.naituw.humaninloop.design.SessionMarkDisplay
import com.naituw.humaninloop.engine.AgentItem
import com.naituw.humaninloop.engine.MacLink
import com.naituw.humaninloop.engine.MacState
import com.naituw.humaninloop.engine.TaskProgress
import com.naituw.humaninloop.protocol.AgentOption
import com.naituw.humaninloop.protocol.MarkView
import com.naituw.humaninloop.protocol.SkillOption
import com.naituw.humaninloop.protocol.SkillScope
import com.naituw.humaninloop.protocol.TaskCreate
import com.naituw.humaninloop.protocol.TaskOptions
import com.naituw.humaninloop.protocol.TaskSpeed
import com.naituw.humaninloop.protocol.Wire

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
) {
    /**
     * Per Architecture Invariant D13, orange attention indicators are strictly reserved for
     * sessions actively waiting for the human (never supervised children waiting on parent or silent sessions).
     */
    val requiresHumanAttention: Boolean
        get() = agent.isWaiting && !isWaitingForParent && !isSilent
}

data class AgentSectionGroup(
    val kind: AgentSectionKind,
    val rows: List<AgentTreeRow> = emptyList(),
    val startingTasks: List<TaskProgress> = emptyList(),
)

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
            (macFilterId == null || task.macId == macFilterId) && (task.isActive || task.canRetry)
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
        for (item in filteredAgents) {
            val att = validAttachments[item.id]
            if (att != null && itemById.containsKey(att.parentId)) {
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
            agent.isWaiting -> AgentSectionKind.WAITING
            agent.isWorking -> AgentSectionKind.WORKING
            agent.isIdle -> AgentSectionKind.IDLE
            else -> AgentSectionKind.ENDED
        }

        fun emitSubtree(
            agent: AgentItem,
            depth: Int,
            railKind: CollaborationRailKind?,
            hasMoreSiblings: Boolean,
            target: MutableList<AgentTreeRow>,
        ) {
            val view = agent.view
            val isNested = depth > 0
            val isSilent = view.silent
            val isSupervised = view.supervisorSessionId != null
            val isWaitingForParent = view.waitingSupervisor
            val isDetachedProvenance = view.parentSessionId != null && !isNested && !isSilent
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

    private fun isSlashBoundaryWhitespace(ch: Char): Boolean {
        if (ch == '\u0085' || ch == '\u200B') return false
        return ch.isWhitespace() || ch == '\uFEFF'
    }
}

enum class SessionMarkEditBlockReason {
    MAC_UNAVAILABLE,
    MAC_OFFLINE,
    UNSUPPORTED_MAC,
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

    /**
     * Returns `(enabled, disabledReason)` for Session Mark / Title editing on [mac].
     */
    fun sessionMarkEditAvailability(mac: MacState?): Pair<Boolean, String?> = when (sessionMarkEditBlockReason(mac)) {
        null -> true to null
        SessionMarkEditBlockReason.MAC_UNAVAILABLE -> false to "Mac is not available."
        SessionMarkEditBlockReason.MAC_OFFLINE -> false to "Connect to ${mac?.name.orEmpty()} to edit marks or titles."
        SessionMarkEditBlockReason.UNSUPPORTED_MAC -> false to "Update AskHuman on ${mac?.name.orEmpty()} to edit session marks."
    }
}
