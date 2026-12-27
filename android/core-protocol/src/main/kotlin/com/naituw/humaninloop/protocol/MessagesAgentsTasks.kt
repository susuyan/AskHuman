@file:OptIn(ExperimentalSerializationApi::class)

package com.naituw.humaninloop.protocol

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonEncoder

// Agents, follow, watch, interject, tasks, slot, away mode, and session marks wire messages.

// MARK: Agents, Follow, Watch, Interject

@Serializable
data class CanInterject(
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val ok: Boolean,
    val reason: String? = null,
)

@Serializable
data class AgentTurnResult(
    val id: String? = null,
    val source: String? = null,
    val outcome: String,
    val turnId: String? = null,
    val reason: String? = null,
    val summary: String? = null,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val at: Long = 0,
)

@Serializable
data class AgentView(
    val key: String,
    val kind: String,
    val kindLabel: String,
    val sessionId: String,
    val title: String,
    val project: ProjectRef,
    val state: String,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val startedAt: Long,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val lastActivityAt: Long,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val activeElapsedSecs: Long = 0,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val turnSteps: Long = 0,
    val currentTool: String? = null,
    val waitingRequestId: String? = null,
    val waitingPreview: String? = null,
    val pendingInterject: Long = 0,
    val lastTurnFailed: Boolean = false,
    val lastTurnResult: AgentTurnResult? = null,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val canInterject: CanInterject = CanInterject(ok = false),
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val followed: Boolean = false,
    val parentSessionId: String? = null,
    val spawnLabel: String? = null,
    val supervisorSessionId: String? = null,
    val waitingSupervisor: Boolean = false,
    val silent: Boolean = false,
    val placementLabel: String? = null,
)

@Serializable
data class AgentsSnapshot(
    val epoch: String,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val rev: Long,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val agents: List<AgentView>,
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.AGENTS_SNAPSHOT
    }
}

@Serializable
data class AgentsDelta(
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val rev: Long,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val upsert: List<AgentView> = emptyList(),
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val remove: List<String> = emptyList(),
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.AGENTS_DELTA
    }
}

@Serializable
data class FollowSet(
    val clientMsgId: String,
    val agentKey: String,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val on: Boolean,
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.FOLLOW_SET
    }
}

@Serializable
data class FollowState(
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val rev: Long,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val keys: List<String>,
    val error: String? = null,
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.FOLLOW_STATE
    }
}

@Serializable
data class FollowEvent(
    val agentKey: String,
    val kind: String,
    val title: String,
    val project: String,
    val preview: String,
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.FOLLOW_EVENT
    }
}

@Serializable
data class WatchOpen(
    val agentKey: String,
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.WATCH_OPEN
    }
}

@Serializable
data class WatchClose(
    val agentKey: String,
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.WATCH_CLOSE
    }
}

@Serializable
data class WatchFrame(
    val agentKey: String,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val seq: Long,
    val frame: JsonElement,
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.WATCH_FRAME
    }
}

@Serializable
data class WatchClosed(
    val agentKey: String,
    val reason: String,
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.WATCH_CLOSED
    }
}

@Serializable
data class InterjectSend(
    val clientMsgId: String,
    val agentKey: String,
    val text: String,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val files: List<String> = emptyList(),
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.INTERJECT_SEND
    }
}

@Serializable
data class InterjectAck(
    val clientMsgId: String,
    val agentKey: String,
    val status: String,
    val reason: String? = null,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val pending: Long,
    val notificationRegistered: Boolean? = null,
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.INTERJECT_ACK
    }
}

@Serializable
data class InterjectClear(
    val clientMsgId: String,
    val agentKey: String,
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.INTERJECT_CLEAR
    }
}

@Serializable
data class InterjectQuery(
    val agentKey: String,
    val clientMsgId: String? = null,
    val editable: Boolean = false,
    val take: Boolean = false,
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.INTERJECT_QUERY
    }
}

@Serializable
data class InterjectState(
    val agentKey: String,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val pending: Long,
    val text: String? = null,
    val clientMsgId: String? = null,
    val editable: Long? = null,
    val revision: Long? = null,
    val recalled: Long? = null,
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.INTERJECT_STATE
    }
}

@Serializable
data class InterjectConsumed(
    val agentKey: String,
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.INTERJECT_CONSUMED
    }
}

// MARK: Tasks & Slot

@Serializable
data class TaskOptionsGet(
    val reqId: String? = null,
    val forceReload: Boolean? = null,
    val agentKind: String? = null,
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.TASK_OPTIONS_GET
    }
}

@Serializable
data class WorkspaceOption(
    val id: String,
    val label: String,
    val subtitle: String,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val pinned: Boolean = false,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val lastUsedAt: Long = 0,
)

@Serializable
data class ModelOption(
    val id: String,
    val label: String,
    val note: String? = null,
    val efforts: List<String>? = null,
    val defaultEffort: String? = null,
    val fastSupported: Boolean? = null,
    val maxRequired: Boolean? = null,
)

@Serializable
data class DefaultModel(
    val label: String? = null,
    val efforts: List<String>? = null,
    val defaultEffort: String? = null,
    val fastSupported: Boolean? = null,
    val maxRequired: Boolean? = null,
)

/**
 * Lossy list serializer for [AgentOption.models] so one malformed model element is skipped
 * rather than failing the entire `task.options` payload.
 */
object LossyModelOptionListSerializer : KSerializer<List<ModelOption>> {
    private val delegate = ListSerializer(ModelOption.serializer())
    override val descriptor: SerialDescriptor = delegate.descriptor

    override fun deserialize(decoder: Decoder): List<ModelOption> {
        val jsonDecoder = decoder as? JsonDecoder ?: return delegate.deserialize(decoder)
        val arr = jsonDecoder.decodeJsonElement() as? JsonArray ?: return emptyList()
        val result = ArrayList<ModelOption>(arr.size)
        for (elem in arr) {
            try {
                result.add(jsonDecoder.json.decodeFromJsonElement(ModelOption.serializer(), elem))
            } catch (_: Exception) {
                // Skip malformed entry.
            }
        }
        return result
    }

    override fun serialize(encoder: Encoder, value: List<ModelOption>) {
        delegate.serialize(encoder, value)
    }
}

@Serializable
data class AgentOption(
    val kind: String,
    val label: String,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val ready: Boolean,
    val subtitle: String,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val permissionSelectable: Boolean,
    val reason: String? = null,
    @Serializable(with = LossyModelOptionListSerializer::class)
    val models: List<ModelOption>? = null,
    val defaultModel: DefaultModel? = null,
    val speedControl: Boolean? = null,
    val maxControl: Boolean? = null,
    val markPreset: Boolean? = null,
)

@Serializable
data class TaskOptions(
    val reqId: String? = null,
    val attachmentsSupported: Boolean? = null,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val enabled: Boolean,
    val blocked: String? = null,
    val permissionMode: String,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val workspaces: List<WorkspaceOption>,
    val hiddenWorkspaces: List<WorkspaceOption>? = null,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val agents: List<AgentOption>,
    val browseSupported: Boolean? = null,
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.TASK_OPTIONS
    }
}

@Serializable
enum class TaskWorkspaceEditOp {
    @SerialName("pin")
    PIN,

    @SerialName("unpin")
    UNPIN,

    @SerialName("hide")
    HIDE,

    @SerialName("unhide")
    UNHIDE,

    @SerialName("forget")
    FORGET,
}

@Serializable
data class TaskWorkspaceEdit(
    val clientMsgId: String,
    val workspaceId: String,
    val op: TaskWorkspaceEditOp,
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.TASK_WORKSPACE_EDIT
    }
}

@Serializable
data class TaskWorkspaceEditResult(
    val clientMsgId: String,
    val workspaceId: String,
    val op: TaskWorkspaceEditOp,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val ok: Boolean,
    val error: String? = null,
    val workspaces: List<WorkspaceOption>? = null,
    val hiddenWorkspaces: List<WorkspaceOption>? = null,
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.TASK_WORKSPACE_EDIT_RESULT
    }
}

@Serializable
data class WorkspaceBrowseEntry(
    val dirToken: String,
    val label: String,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val hasChildren: Boolean = false,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val isGitRepo: Boolean = false,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val alreadyAdded: Boolean = false,
)

@Serializable
data class TaskWorkspaceBrowse(
    val reqId: String,
    val dirToken: String? = null,
    val query: String? = null,
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.TASK_WORKSPACE_BROWSE
    }
}

@Serializable
data class TaskWorkspaceBrowseResult(
    val reqId: String,
    val status: String,
    val currentToken: String? = null,
    val currentAlreadyAdded: Boolean? = null,
    val parentToken: String? = null,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val breadcrumb: List<String> = emptyList(),
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val entries: List<WorkspaceBrowseEntry> = emptyList(),
    val truncated: Boolean? = null,
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.TASK_WORKSPACE_BROWSE_RESULT
    }
}

@Serializable
data class TaskWorkspaceAdd(
    val clientMsgId: String,
    val dirToken: String,
    val pin: Boolean? = null,
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.TASK_WORKSPACE_ADD
    }
}

@Serializable
data class TaskWorkspaceAddResult(
    val clientMsgId: String,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val ok: Boolean,
    val error: String? = null,
    val workspace: WorkspaceOption? = null,
    val workspaces: List<WorkspaceOption>? = null,
    val hiddenWorkspaces: List<WorkspaceOption>? = null,
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.TASK_WORKSPACE_ADD_RESULT
    }
}

@Serializable
data class TaskTodosGet(
    val workspaceId: String,
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.TASK_TODOS_GET
    }
}

@Serializable
data class TodoOption(
    val id: String,
    val text: String,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val auto: Boolean = false,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val attachments: Long = 0,
)

@Serializable
data class TaskTodos(
    val workspaceId: String,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val todos: List<TodoOption>,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val overflow: Long,
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.TASK_TODOS
    }
}

@Serializable
enum class SkillScope {
    @SerialName("project")
    PROJECT,

    @SerialName("user")
    USER,

    @SerialName("plugin")
    PLUGIN,

    @SerialName("builtin")
    BUILTIN,
}

@Serializable
enum class SkillDeliveryMode {
    @SerialName("nativeMulti")
    NATIVE_MULTI,

    @SerialName("firstNativeRestGuided")
    FIRST_NATIVE_REST_GUIDED,

    @SerialName("guidedAll")
    GUIDED_ALL,
}

@Serializable
data class SkillOption(
    val name: String,
    val displayName: String? = null,
    val description: String? = null,
    val scope: SkillScope,
)

@Serializable
data class TaskSkillsGet(
    val reqId: String,
    val workspaceId: String,
    val agentKind: String,
    val forceReload: Boolean? = null,
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.TASK_SKILLS_GET
    }
}

@Serializable
data class TaskSkills(
    val reqId: String,
    val workspaceId: String,
    val agentKind: String,
    val status: String,
    val deliveryMode: SkillDeliveryMode,
    val truncated: Boolean? = null,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val skills: List<SkillOption>,
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.TASK_SKILLS
    }
}

@Serializable
data class TaskCreate(
    val clientMsgId: String,
    val workspaceId: String,
    val agentKind: String,
    val permission: String,
    val todoId: String? = null,
    val text: String,
    val model: String? = null,
    val effort: String? = null,
    val speed: TaskSpeed? = null,
    val allowMax: Boolean? = null,
    val files: List<String>? = null,
    val mark: MarkView? = null,
    val skills: List<String> = emptyList(),
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.TASK_CREATE
        const val PERMISSION_DEFAULT = "default"
        const val PERMISSION_YOLO = "yolo"
        val VALID_PERMISSIONS: Set<String> = setOf(PERMISSION_DEFAULT, PERMISSION_YOLO)
    }
}

@Serializable
data class TaskStatus(
    val clientMsgId: String,
    val stage: String,
    val reason: String? = null,
    val agentKey: String? = null,
    val launchTarget: String? = null,
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.TASK_STATUS
    }
}

@Serializable
data class SlotTake(
    val clientMsgId: String,
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.SLOT_TAKE
    }
}

@Serializable
data class SlotState(
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val rev: Long,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val active: Boolean,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val autoActivation: Boolean,
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.SLOT_STATE
    }
}

// MARK: Away Mode

@Serializable
data class AwayGlobal(
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val sinceMs: Long,
    val note: String? = null,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val replies: Int = 0,
)

@Serializable
data class AwaySession(
    val sessionId: String,
    val mode: String,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val sinceMs: Long,
    val note: String? = null,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val replies: Int = 0,
)

@Serializable
data class AwayState(
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val rev: Long,
    val global: AwayGlobal? = null,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val sessions: List<AwaySession> = emptyList(),
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val escalatedWaiting: Int = 0,
    val muteAll: Boolean? = null,
    val mutedAgents: List<String>? = null,
    val configuredAgents: List<String>? = null,
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.AWAY_STATE
    }
}

@Serializable
data class AwaySet(
    val clientMsgId: String,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val on: Boolean,
    val note: String? = null,
    val muteAll: Boolean? = null,
    val allAgents: Boolean? = null,
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.AWAY_SET
    }
}

@Serializable
data class AwayAgentSet(
    val clientMsgId: String,
    val agent: String,
    val muted: Boolean,
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.AWAY_AGENT_SET
    }
}

@Serializable
data class AwayMuteAck(
    val clientMsgId: String,
    val ok: Boolean,
    val reason: String? = null,
    val count: Int? = null,
    val agents: List<String>? = null,
    val firstRequestId: String? = null,
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.AWAY_MUTE_ACK
    }
}

@Serializable
enum class AwaySessionSetting(val wireValue: String) {
    @SerialName("follow")
    FOLLOW("follow"),

    @SerialName("away")
    AWAY("away"),

    @SerialName("mute")
    MUTE("mute"),

    @SerialName("normal")
    NORMAL("normal"),
}

@Serializable
data class AwaySessionSet(
    val clientMsgId: String,
    val sessionId: String,
    val setting: String,
    val note: String? = null,
) : WireMessage {
    constructor(
        clientMsgId: String,
        sessionId: String,
        setting: AwaySessionSetting,
        note: String? = null,
    ) : this(clientMsgId, sessionId, setting.wireValue, note)

    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.AWAY_SESSION_SET
    }
}

// MARK: Session Marks & Title Editing

@Serializable
data class MarksState(
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val rev: Long,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val marks: List<MarkEntry> = emptyList(),
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.MARKS_STATE
    }
}

@Serializable
enum class SessionEditOp {
    @SerialName("setMark")
    SET_MARK,

    @SerialName("setTitle")
    SET_TITLE,
}

@Serializable
data class SessionEdit(
    val clientMsgId: String,
    val agentKey: String,
    val op: SessionEditOp,
    val mark: MarkView? = null,
    val title: String? = null,
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.SESSION_EDIT
    }
}

@Serializable
data class SessionTitleLayer(
    val id: String,
    val state: String,
    val detail: String,
    val level: String? = null,
)

@Serializable
data class SessionTitleView(
    val title: String,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val layers: List<SessionTitleLayer> = emptyList(),
)

@Serializable
data class SessionEditResult(
    val clientMsgId: String,
    val agentKey: String,
    val op: SessionEditOp,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val ok: Boolean,
    val error: String? = null,
    val mark: MarkView? = null,
    val title: SessionTitleView? = null,
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.SESSION_EDIT_RESULT
    }
}
