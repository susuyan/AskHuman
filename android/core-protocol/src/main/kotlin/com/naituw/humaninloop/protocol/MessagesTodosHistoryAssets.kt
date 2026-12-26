@file:OptIn(ExperimentalSerializationApi::class)

package com.naituw.humaninloop.protocol

import com.naituw.humaninloop.crypto.Bytes
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

// Todos, todo collaboration, session history, history pictures, assets, links, and uploads.

// MARK: Todos & Collaboration

@Serializable
data object TodoProjectsGet : WireMessage {
    const val TYPE = Wire.T.TODO_PROJECTS_GET
    override val wireType: String get() = TYPE
}

@Serializable
data class TodoProjectRow(
    val id: String,
    val name: String,
    val hint: String? = null,
    val repo: String? = null,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val pending: Long = 0,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val history: Long = 0,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val scope: String = "local",
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val section: String = "withTodos",
    val agent: String? = null,
    val macs: List<String> = emptyList(),
)

@Serializable
data class TodoSyncDevice(
    val name: String,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val lastSyncMs: Long,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val thisMac: Boolean,
)

@Serializable
data class TodoSyncInfo(
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val syncing: Boolean = false,
    val paused: String? = null,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val helper: String = "running",
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val unsynced: Long = 0,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val lastPullMs: Long = 0,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val lastPushMs: Long = 0,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val devices: List<TodoSyncDevice> = emptyList(),
)

@Serializable
data class TodoProjects(
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val rev: Long,
    val mode: String,
    val sync: TodoSyncInfo? = null,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val projects: List<TodoProjectRow>,
    val truncated: Boolean = false,
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.TODO_PROJECTS
    }
}

@Serializable
data class TodoListGet(
    val id: String,
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.TODO_LIST_GET
    }
}

@Serializable
data class TodoAttachmentHint(
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val n: Long,
    val dev: String,
)

@Serializable
data class TodoItem(
    val id: String,
    val text: String,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val createdAtMs: Long = 0,
    val agent: String? = null,
    val auto: Boolean = false,
    val att: Long = 0,
    val by: String? = null,
    val attOn: TodoAttachmentHint? = null,
    val claimedBy: String? = null,
    val reminderOnly: Boolean = false,
    val waiting: Boolean = false,
    val thread: Long = 0,
)

@Serializable
data class TodoDoneItem(
    val id: String,
    val text: String,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val createdAtMs: Long = 0,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val doneAtMs: Long = 0,
    val agent: String? = null,
    val att: Long = 0,
    val doneOn: String? = null,
    val doneBy: String? = null,
    val thread: Long = 0,
)

@Serializable
data class ProjectTodos(
    val id: String,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val found: Boolean = true,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val rev: Long = 0,
    val name: String,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val canAuto: Boolean = true,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val pending: List<TodoItem> = emptyList(),
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val pendingTotal: Long = pending.size.toLong(),
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val history: List<TodoDoneItem> = emptyList(),
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val historyTotal: Long = history.size.toLong(),
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.TODO_LIST
    }
}

@Serializable
data class TodoOperation(
    val clientMsgId: String,
    val id: String,
    val op: String,
    val todoId: String? = null,
    val text: String? = null,
    val auto: Boolean? = null,
    val order: List<String>? = null,
    val on: Boolean? = null,
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.TODO_OP
        const val OP_ADD = "add"
        const val OP_EDIT = "edit"
        const val OP_COMPLETE = "complete"
        const val OP_RESTORE = "restore"
        const val OP_REMOVE = "remove"
        const val OP_REORDER = "reorder"
        const val OP_NOTE = "note"
        const val OP_RELEASE = "release"
        const val OP_REMIND = "remind"
        val VALID_OPS: Set<String> = setOf(
            OP_ADD,
            OP_EDIT,
            OP_COMPLETE,
            OP_RESTORE,
            OP_REMOVE,
            OP_REORDER,
            OP_NOTE,
            OP_RELEASE,
            OP_REMIND,
        )
    }
}

/**
 * Computes the 16-hex-character SHA-256 prefix used by the Mac gateway (`todos_view::project_id`)
 * to identify a project on the wire in `todo.list.get` and `todo.op`.
 */
object TodoProjectId {
    fun of(key: String): String {
        val digest = Bytes.sha256(key.toByteArray(Charsets.UTF_8))
        val sb = StringBuilder(16)
        for (i in 0 until 8) {
            val b = digest[i].toInt() and 0xFF
            sb.append(HEX_CHARS[b ushr 4])
            sb.append(HEX_CHARS[b and 0x0F])
        }
        return sb.toString()
    }

    private const val HEX_CHARS = "0123456789abcdef"
}

@Serializable
data class TodoAck(
    val clientMsgId: String,
    val status: String,
    val reason: String? = null,
    val todoId: String? = null,
    val list: ProjectTodos? = null,
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.TODO_ACK
    }
}

@Serializable
data class TodoGet(
    val todoId: String,
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.TODO_GET
    }
}

@Serializable
data class TodoThreadFile(
    val name: String,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val size: Long,
)

@Serializable
data class TodoThreadOption(
    val text: String,
    val recommended: Boolean = false,
)

@Serializable
data class TodoThreadAnswer(
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val atMs: Long,
    val human: Boolean = false,
    val by: String? = null,
    val selected: List<String> = emptyList(),
    val text: String? = null,
)

@Serializable
data class TodoThreadEntry(
    val id: String,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val atMs: Long,
    val human: Boolean = false,
    val by: String? = null,
    val kind: String,
    val text: String,
    val files: List<TodoThreadFile> = emptyList(),
    val options: List<TodoThreadOption> = emptyList(),
    val answer: TodoThreadAnswer? = null,
)

@Serializable
data class TodoDetailProject(
    val id: String,
    val name: String,
)

@Serializable
data class TodoDetail(
    val todoId: String,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val found: Boolean = true,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val rev: Long = 0,
    val state: String,
    val project: TodoDetailProject? = null,
    val text: String,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val createdAtMs: Long = 0,
    val agent: String? = null,
    val att: Long = 0,
    val claimedBy: String? = null,
    val claimUntilMs: Long = 0,
    val reminderOnly: Boolean = false,
    val doneAtMs: Long = 0,
    val doneBy: String? = null,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val thread: List<TodoThreadEntry> = emptyList(),
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val threadTotal: Long = thread.size.toLong(),
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.TODO_DETAIL
    }
}

@Serializable
data class TodoWatch(
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val on: Boolean,
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.TODO_WATCH
    }
}

@Serializable
data class TodoChanged(
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val rev: Long,
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.TODO_CHANGED
    }
}

// MARK: Session History & Pictures

@Serializable
data class SessionHistoryGet(
    val reqId: String,
    val agentKey: String,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val beforeMs: Long,
    val beforeId: String? = null,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val limit: Int,
    val pictures: Boolean = false,
    val inlineAssets: Boolean = false,
    val refs: Boolean = false,
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.HISTORY_SESSION_GET
    }
}

@Serializable
data class SessionQuestion(
    val text: String,
    val selected: List<String> = emptyList(),
    val input: String? = null,
    val images: Long = 0,
    val files: Long = 0,
    val pictures: List<AssetRef> = emptyList(),
)

@Serializable(with = SessionNoteReplyDeliverySerializer::class)
sealed class SessionNoteReplyDelivery {
    abstract val rawValue: String

    data object Interject : SessionNoteReplyDelivery() {
        override val rawValue: String = "interject"
    }

    data object Wake : SessionNoteReplyDelivery() {
        override val rawValue: String = "wake"
    }

    data class Unknown(override val rawValue: String) : SessionNoteReplyDelivery()

    companion object {
        fun fromRaw(raw: String): SessionNoteReplyDelivery = when (raw) {
            "interject" -> Interject
            "wake" -> Wake
            else -> Unknown(raw)
        }
    }
}

object SessionNoteReplyDeliverySerializer : KSerializer<SessionNoteReplyDelivery> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("SessionNoteReplyDelivery", PrimitiveKind.STRING)

    override fun deserialize(decoder: Decoder): SessionNoteReplyDelivery =
        SessionNoteReplyDelivery.fromRaw(decoder.decodeString())

    override fun serialize(encoder: Encoder, value: SessionNoteReplyDelivery) {
        encoder.encodeString(value.rawValue)
    }
}

@Serializable
data class SessionNoteReply(
    val delivery: SessionNoteReplyDelivery,
    val text: String,
    val attachments: Long = 0,
    val notes: Long = 0,
)

@Serializable
data class SessionTextAnnotation(
    val quote: String,
    val note: String,
    val location: String? = null,
)

@Serializable
data class SessionAttachmentAnnotation(
    val kind: String,
    val name: String,
    val pictureId: String? = null,
    val blockIndex: Int? = null,
    val viewport: HtmlViewport? = null,
    val entries: List<SessionTextAnnotation> = emptyList(),
    val marks: List<ImageMark> = emptyList(),
    val htmlEntries: List<HtmlAnnotationEntry> = emptyList(),
)

@Serializable
data class SessionExchange(
    val id: String,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val at: Long,
    val askedAt: Long? = null,
    val channel: String,
    val markdown: Boolean = false,
    val message: String,
    val attachments: Long = 0,
    val pictures: List<AssetRef> = emptyList(),
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val qs: List<SessionQuestion>,
    val notes: Long = 0,
    val attachmentAnnotations: List<SessionAttachmentAnnotation> = emptyList(),
    @SerialName("async") val isNote: Boolean = false,
    val awayReport: Boolean = false,
    val noteReply: SessionNoteReply? = null,
    val inlineAssets: List<InlineAssetRef> = emptyList(),
    val refs: List<RefView> = emptyList(),
)

@Serializable
data class SessionTitleChange(
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val t: Long,
    val title: String,
    val src: String,
) {
    companion object {
        /**
         * Cleans and caps a title timeline: sorted oldest-first (stable), single-line clipped to
         * [Wire.SESSION_TITLE_MAX_CHARS] with `…`, removing empties and consecutive duplicates,
         * keeping at most the latest [Wire.SESSION_TITLE_HISTORY_MAX] entries.
         */
        fun clean(changes: List<SessionTitleChange>): List<SessionTitleChange> {
            val ordered = changes.withIndex()
                .sortedWith(compareBy<IndexedValue<SessionTitleChange>> { it.value.t }.thenBy { it.index })
                .map { it.value }
            val kept = ArrayList<SessionTitleChange>()
            for (change in ordered) {
                var title = change.title.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ")
                if (title.codePointCount(0, title.length) > Wire.SESSION_TITLE_MAX_CHARS) {
                    val endOffset = title.offsetByCodePoints(0, Wire.SESSION_TITLE_MAX_CHARS)
                    title = title.substring(0, endOffset).trim() + "…"
                }
                if (title.isEmpty() || title == kept.lastOrNull()?.title) continue
                kept.add(SessionTitleChange(t = change.t, title = title, src = change.src))
            }
            return if (kept.size <= Wire.SESSION_TITLE_HISTORY_MAX) {
                kept
            } else {
                kept.subList(kept.size - Wire.SESSION_TITLE_HISTORY_MAX, kept.size).toList()
            }
        }
    }
}

@Serializable
data class SessionHistory(
    val reqId: String,
    val agentKey: String,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val items: List<SessionExchange> = emptyList(),
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val more: Boolean = false,
    val titleHistory: List<SessionTitleChange> = emptyList(),
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.HISTORY_SESSION
    }
}

@Serializable
data class HistoryExchangeGet(
    val reqId: String,
    val id: String,
    val inlineAssets: Boolean = false,
    val refs: Boolean = false,
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.HISTORY_EXCHANGE_GET
    }
}

@Serializable
data class HistoryExchange(
    val reqId: String,
    val id: String,
    val item: SessionExchange? = null,
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.HISTORY_EXCHANGE
    }
}

// MARK: Assets, Links & Uploads

@Serializable
data class AssetLinkGet(
    val reqId: String,
    val assetId: String,
    val refKey: String,
    val image: Boolean = false,
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.ASSET_LINK_GET
    }
}

@Serializable
data class AssetLink(
    val reqId: String,
    val asset: AssetRef? = null,
    val reason: String? = null,
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.ASSET_LINK
    }
}

@Serializable
data class AssetGet(
    val assetId: String,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val from: Long,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val count: Long,
    val variant: String? = null,
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.ASSET_GET
    }
}

@Serializable
data class AssetChunk(
    val assetId: String,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val index: Long,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val total: Long,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val size: Long,
    val sha256: String? = null,
    val variant: String? = null,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val data: String = "",
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.ASSET_CHUNK
    }
}

@Serializable
data class AssetError(
    val assetId: String,
    val reason: String,
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.ASSET_ERROR
    }
}

@Serializable
data class UploadScope(
    val requestId: String? = null,
    val agentKey: String? = null,
    val taskId: String? = null,
)

@Serializable
data class UploadBegin(
    val uploadId: String,
    val name: String,
    val mime: String,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val size: Long,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val chunks: Long,
    val sha256: String,
    val scope: UploadScope,
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.UPLOAD_BEGIN
    }
}

@Serializable
data class UploadChunk(
    val uploadId: String,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val index: Long,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val data: String = "",
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.UPLOAD_CHUNK
    }
}

@Serializable
data class UploadAck(
    val uploadId: String,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val nextIndex: Long,
    val status: String,
    val reason: String? = null,
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.UPLOAD_ACK
    }
}

@Serializable
data class UploadCancel(
    val uploadId: String,
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.UPLOAD_CANCEL
    }
}
