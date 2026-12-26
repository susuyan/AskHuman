package com.naituw.humaninloop.engine

import com.naituw.humaninloop.protocol.AgentView
import com.naituw.humaninloop.protocol.MarkView
import com.naituw.humaninloop.protocol.TaskOptions
import com.naituw.humaninloop.protocol.TaskSkills
import com.naituw.humaninloop.protocol.TaskSpeed
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull

// Agents, collaboration lineage, live watch, reading lease, interjections, and new tasks.

data class AgentItem(
    val macId: String,
    val macName: String,
    val view: AgentView,
) {
    val id: String get() = key(macId, view.key)
    val agentKey: String get() = view.key
    val isWorking: Boolean get() = view.state == "working"
    val isWaiting: Boolean get() = view.state == "waiting"
    val isIdle: Boolean get() = view.state == "idle"
    val isEnded: Boolean get() = view.state == "ended"
    val showsLastResult: Boolean get() = !isWorking && !isWaiting
    val lastTurnFellShort: Boolean
        get() = view.lastTurnResult?.let { it.outcome == "failed" || it.outcome == "incomplete" }
            ?: view.lastTurnFailed

    companion object {
        fun key(macId: String, agentKey: String): String = "$macId|$agentKey"

        fun split(id: String): Pair<String, String>? {
            val idx = id.indexOf('|')
            if (idx < 0) return null
            return id.substring(0, idx) to id.substring(idx + 1)
        }
    }
}

/**
 * Computed collaboration hierarchy metadata for an [AgentItem] within its Mac's agent list.
 */
data class AgentCollaborationInfo(
    val agent: AgentItem,
    val parentItemId: String?,
    val supervisorItemId: String?,
    val spawnDepth: Int,
    val isNestedUnderParent: Boolean,
    val isDetachedChild: Boolean,
    val isAdoptedSupervised: Boolean,
)

/**
 * Computes birth-lineage depth and parent/supervisor attachment for the Agents list.
 * - Silent child (`silent && parentSessionId != null`) with a visible parent nests under its parent.
 * - Detached child (`parentSessionId != null`, parent absent or non-silent) surfaces provenance chip.
 * - Dynamic supervision (`supervisorSessionId != null`) tracks adopted supervisor relationship.
 */
object AgentLineage {
    fun resolve(agents: List<AgentItem>): List<AgentCollaborationInfo> {
        val byMacAndSession = agents.associateBy { it.macId to it.view.sessionId }

        fun depthOf(item: AgentItem): Int {
            var depth = 0
            var current: AgentItem? = item
            val visited = HashSet<String>()
            while (current != null && depth < 16) {
                visited.add(current.id)
                val parentSid = current.view.parentSessionId ?: break
                val parent = byMacAndSession[current.macId to parentSid] ?: break
                if (parent.id in visited) break
                depth += 1
                current = parent
            }
            return depth
        }

        return agents.map { item ->
            val parent = item.view.parentSessionId?.let { byMacAndSession[item.macId to it] }
            val supervisor = item.view.supervisorSessionId?.let { byMacAndSession[item.macId to it] }
            val nested = item.view.silent && parent != null
            val detached = item.view.parentSessionId != null && !nested
            val adopted = supervisor != null && supervisor.id != parent?.id
            AgentCollaborationInfo(
                agent = item,
                parentItemId = parent?.id,
                supervisorItemId = supervisor?.id,
                spawnDepth = depthOf(item),
                isNestedUnderParent = nested,
                isDetachedChild = detached,
                isAdoptedSupervised = adopted,
            )
        }
    }
}

// MARK: Live Watch & Reading Lease

data class WatchStep(
    val kind: String,
    val name: String? = null,
    val objectLabel: String? = null,
    val state: String,
)

data class WatchTodo(
    val content: String,
    val state: String,
)

data class WatchLatestText(
    val id: String,
    val revision: String,
    val kind: String,
    val text: String,
    val truncated: Boolean = false,
) {
    companion object {
        fun fromJson(element: JsonElement?): WatchLatestText? {
            val obj = element as? JsonObject ?: return null
            val text = obj.stringOrNull("text")?.takeIf { it.isNotEmpty() } ?: return null
            val kind = obj.stringOrNull("kind")?.takeIf { it == "assistant" || it == "thinking" } ?: return null
            val revision = obj.stringOrNull("revision") ?: return null
            val id = obj.stringOrNull("id") ?: revision
            val truncated = obj.boolOrNull("truncated") ?: false
            return WatchLatestText(id = id, revision = revision, kind = kind, text = text, truncated = truncated)
        }
    }
}

data class WatchLatestReference(
    val kind: String,
    val revision: String,
)

data class WatchFrameData(
    val phase: String,
    val title: String? = null,
    val project: String? = null,
    val text: String? = null,
    val latestText: WatchLatestText? = null,
    val latestReference: WatchLatestReference? = null,
    val supportsLatestText: Boolean = latestText != null || latestReference != null,
    val steps: List<WatchStep> = emptyList(),
    val stepsOmitted: Int = 0,
    val todos: List<WatchTodo> = emptyList(),
    val activeElapsedSecs: Long? = null,
    val atSec: Long? = null,
    val model: String? = null,
    val reasoning: String? = null,
    val speed: TaskSpeed? = null,
) {
    companion object {
        fun fromJson(element: JsonElement): WatchFrameData? {
            val obj = element as? JsonObject ?: return null
            val steps = (obj["steps"] as? JsonArray).orEmpty().mapNotNull { el ->
                val s = el as? JsonObject ?: return@mapNotNull null
                WatchStep(
                    kind = s.stringOrNull("kind") ?: "other",
                    name = s.stringOrNull("name"),
                    objectLabel = s.stringOrNull("object"),
                    state = s.stringOrNull("state") ?: "done",
                )
            }
            val todos = (obj["todos"] as? JsonArray).orEmpty().mapNotNull { el ->
                val t = el as? JsonObject ?: return@mapNotNull null
                val content = t.stringOrNull("content") ?: return@mapNotNull null
                WatchTodo(content = content, state = t.stringOrNull("state") ?: "pending")
            }
            val latestEl = obj["latestText"]
            val latestText = WatchLatestText.fromJson(latestEl)
            val latestRef = parseLatestReference(latestEl)
            val speed = obj.stringOrNull("speed")?.let { raw ->
                when (raw) {
                    "standard" -> TaskSpeed.STANDARD
                    "fast" -> TaskSpeed.FAST
                    else -> null
                }
            }
            return WatchFrameData(
                phase = obj.stringOrNull("phase") ?: "working",
                title = obj.nonEmptyStringOrNull("title"),
                project = obj.nonEmptyStringOrNull("project"),
                text = obj.nonEmptyStringOrNull("text"),
                latestText = latestText,
                latestReference = latestRef,
                supportsLatestText = (latestEl != null),
                steps = steps,
                stepsOmitted = (obj["stepsOmitted"] as? JsonPrimitive)?.intOrNull ?: 0,
                todos = todos,
                activeElapsedSecs = (obj["activeElapsedSecs"] as? JsonPrimitive)?.longOrNull?.coerceAtLeast(0L),
                atSec = (obj["at"] as? JsonPrimitive)?.longOrNull,
                model = obj.nonEmptyStringOrNull("model"),
                reasoning = obj.nonEmptyStringOrNull("reasoning"),
                speed = speed,
            )
        }

        private fun parseLatestReference(element: JsonElement?): WatchLatestReference? {
            val obj = element as? JsonObject ?: return null
            if (obj.boolOrNull("same") != true) return null
            val kind = obj.stringOrNull("kind") ?: return null
            val revision = obj.stringOrNull("revision") ?: return null
            return WatchLatestReference(kind = kind, revision = revision)
        }
    }
}

data class WatchState(
    val macId: String,
    val agentKey: String,
    val seq: Long = 0L,
    val frame: WatchFrameData? = null,
    val latestHeld: WatchLatestText? = null,
    val closed: String? = null,
    val receivedAtMs: Long,
) {
    fun resetStream(reason: String? = null): WatchState =
        copy(seq = 0L, frame = null, latestHeld = null, closed = reason)

    /**
     * Merges a newly arrived lean watch frame (`Hello.leanWatch == true`):
     * - Full `latestText` updates [latestHeld].
     * - Reference `{ same: true, kind, revision }` restores [latestHeld] when kind & revision match.
     */
    fun mergingFrame(seq: Long, incoming: WatchFrameData, receivedAtMs: Long): WatchState {
        if (seq <= this.seq && this.frame != null) return this
        var nextHeld = latestHeld
        var resolved = incoming
        if (incoming.latestText != null) {
            nextHeld = incoming.latestText
        } else if (incoming.latestReference != null) {
            val held = latestHeld
            if (held != null &&
                held.kind == incoming.latestReference.kind &&
                held.revision == incoming.latestReference.revision
            ) {
                resolved = incoming.copy(latestText = held, latestReference = null)
            }
        }
        return copy(
            seq = seq,
            frame = resolved,
            latestHeld = nextHeld,
            closed = null,
            receivedAtMs = receivedAtMs,
        )
    }
}

/**
 * Reading-lease presentation state machine for live watch latest text.
 * Mirrors `AHCore/WatchTextPresentation.swift`:
 * - Replaces displayed text at most every [INTERVAL_MS] (10s).
 * - Touching holds updates indefinitely; lifting finger grants a [LEASE_MS] (3s) grace lease.
 */
data class WatchTextPresentation(
    val displayed: WatchLatestText? = null,
    val pending: WatchLatestText? = null,
    val expanded: Boolean = false,
    val touching: Boolean = false,
    private val heldUntilMs: Long? = null,
    private val lastShownMs: Long? = null,
) {
    val reading: Boolean get() = touching || heldUntilMs != null
    val hasNewContent: Boolean get() = pending != null

    val deadlineMs: Long?
        get() {
            if (pending == null || touching || lastShownMs == null) return null
            val due = lastShownMs + INTERVAL_MS
            return if (heldUntilMs != null) maxOf(due, heldUntilMs) else due
        }

    val wakeMs: Long?
        get() = listOfNotNull(deadlineMs, heldUntilMs).minOrNull()

    fun receive(candidate: WatchLatestText?, nowMs: Long): WatchTextPresentation {
        if (candidate == null || candidate.text.isEmpty()) return this
        if (displayed?.revision == candidate.revision && displayed.kind == candidate.kind) {
            return copy(pending = null)
        }
        val withPending = copy(pending = candidate)
        return if (displayed == null) withPending.showLatest(nowMs) else withPending.tick(nowMs)
    }

    fun tick(nowMs: Long): WatchTextPresentation {
        val next = if (heldUntilMs != null && nowMs >= heldUntilMs) copy(heldUntilMs = null) else this
        val dl = next.deadlineMs
        return if (dl != null && nowMs >= dl) next.showLatest(nowMs) else next
    }

    fun touchBegan(): WatchTextPresentation = copy(touching = true, heldUntilMs = null)

    fun touchEnded(nowMs: Long): WatchTextPresentation {
        if (!touching) return this
        return copy(touching = false, heldUntilMs = nowMs + LEASE_MS)
    }

    fun toggleExpanded(nowMs: Long): WatchTextPresentation {
        val nextExpanded = !expanded
        return if (nextExpanded) {
            copy(expanded = true, heldUntilMs = if (touching) null else nowMs + LEASE_MS)
        } else {
            copy(expanded = false, heldUntilMs = null).showLatest(nowMs)
        }
    }

    fun updateNow(nowMs: Long): WatchTextPresentation =
        copy(heldUntilMs = null).showLatest(nowMs)

    private fun showLatest(nowMs: Long): WatchTextPresentation {
        val next = pending ?: return this
        return copy(displayed = next, pending = null, lastShownMs = nowMs)
    }

    companion object {
        const val INTERVAL_MS = 10_000L
        const val LEASE_MS = 3_000L
    }
}

// MARK: Interjections & Tasks

data class InterjectOutcome(
    val status: String,
    val pending: Int,
    val notificationRegistered: Boolean? = null,
)

data class InterjectInfo(
    val pending: Int,
    val text: String?,
    val editable: Long? = null,
    val revision: Long? = null,
    val recalled: Long? = null,
)

sealed class TaskOptionsState {
    data object Loading : TaskOptionsState()
    data class Ready(val options: TaskOptions) : TaskOptionsState()
    data class Failed(val message: String) : TaskOptionsState()
}

data class TaskSkillsKey(
    val macId: String,
    val workspaceId: String,
    val agentKind: String,
)

sealed class TaskSkillsState {
    data object Loading : TaskSkillsState()
    data class Ready(val skills: TaskSkills) : TaskSkillsState()
    data class Failed(val message: String) : TaskSkillsState()
}

enum class TaskLaunchLocation {
    TERMINAL,
    CODEX_DESKTOP,
    CURSOR_AGENTS,
    ANTIGRAVITY_APP,
    CONNECTED_HARNESS;

    companion object {
        fun from(target: String, agentKind: String): TaskLaunchLocation? = when {
            target == "terminal" -> TERMINAL
            target == "desktop" && agentKind == "codex" -> CODEX_DESKTOP
            target == "desktop" && agentKind == "cursor" -> CURSOR_AGENTS
            target == "desktop" && agentKind == "antigravity" -> ANTIGRAVITY_APP
            target == "desktop" && agentKind == "dsh" -> CONNECTED_HARNESS
            else -> null
        }
    }
}

data class TaskProgress(
    val id: String,
    val macId: String,
    val workspace: String,
    val agentLabel: String,
    val text: String,
    val stage: String,
    val reason: String? = null,
    val agentKey: String? = null,
    val launchLocation: TaskLaunchLocation? = null,
    val createdAtMs: Long,
    val modelLabel: String? = null,
    val effort: String? = null,
    val speed: TaskSpeed? = null,
    val attachmentNames: List<String> = emptyList(),
    val skills: List<String> = emptyList(),
) {
    val launched: Boolean get() = stage == "launched"
    val unmatched: Boolean get() = stage == "unmatched"
    val hasModelPick: Boolean get() = modelLabel != null || effort != null
    val isFinal: Boolean
        get() = when (stage) {
            "watching", "unmatched", "failed" -> true
            "launched" -> agentKey != null
            else -> false
        }
    val canRetry: Boolean get() = stage == "lost" || (stage == "failed" && reason == "connection")
    val foundAgent: Boolean get() = agentKey != null && (stage == "watching" || stage == "launched")
    val isActive: Boolean get() = !isFinal && stage != "lost"
}

data class TaskDraft(
    val workspaceId: String,
    val workspaceName: String,
    val agentKind: String,
    val agentLabel: String,
    val permission: String,
    val todoId: String? = null,
    val model: String? = null,
    val effort: String? = null,
    val modelLabel: String? = null,
    val speed: TaskSpeed? = null,
    val allowMax: Boolean = false,
    val files: List<UploadSource> = emptyList(),
    val skills: List<String> = emptyList(),
    val mark: MarkView? = null,
    val text: String,
)

private fun JsonObject.stringOrNull(key: String): String? {
    val el = this[key] ?: return null
    if (el is JsonNull) return null
    return (el as? JsonPrimitive)?.takeIf { it.isString }?.content
}

private fun JsonObject.nonEmptyStringOrNull(key: String): String? =
    stringOrNull(key)?.takeIf { it.isNotEmpty() }

private fun JsonObject.boolOrNull(key: String): Boolean? =
    (this[key] as? JsonPrimitive)?.booleanOrNull
