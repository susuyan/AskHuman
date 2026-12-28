@file:OptIn(ExperimentalSerializationApi::class)

package com.naituw.humaninloop.protocol

import com.naituw.humaninloop.crypto.Bytes
import java.util.Base64
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.buildClassSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonClassDiscriminator
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonEncoder
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

// Request inbox, answers, confirmations, inline assets, todo refs, and 4-surface annotations.

@Serializable
data class AssetRef(
    val assetId: String,
    val name: String,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val size: Long,
    val mime: String,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val isImage: Boolean,
    val thumb: String? = null,
    val tooLarge: Boolean = false,
    val gone: Boolean = false,
    val preview: Boolean = false,
    val projectFileLinks: Boolean = false,
    val sha256: String? = null,
)

/** Wire thumbnails use Base64URL. Image data URLs use standard Base64. */
fun decodeThumbnailBytes(rawThumb: String?): ByteArray? {
    val trimmed = rawThumb?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val dataUrl = trimmed.startsWith("data:", ignoreCase = true)
    val payload = if (dataUrl) trimmed.substringAfter("base64,", "") else trimmed
    val decoder = if (dataUrl) Base64.getDecoder() else Base64.getUrlDecoder()
    return try {
        decoder.decode(payload).takeIf { it.isNotEmpty() }
    } catch (_: IllegalArgumentException) {
        null
    }
}

/** WebMarkdown embeds this value in a data URL. */
fun AssetRef.thumbnailBase64(): String? = decodeThumbnailBytes(thumb)?.let(Bytes::b64Standard)

@Serializable
data class OptionView(
    val text: String,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val recommended: Boolean,
    val todo: Boolean = false,
)

@Serializable
data class QuestionView(
    val text: String,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val options: List<OptionView>,
)

@Serializable
data class MessageView(
    val text: String,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val files: List<AssetRef>,
)

enum class NoteReplyMode(val wireValue: String) {
    INTERJECT("interject"),
    WAKE("wake"),
    OFF("off");

    companion object {
        fun fromWire(raw: String?): NoteReplyMode =
            entries.firstOrNull { it.wireValue == raw } ?: OFF
    }
}

@Serializable
data class AskView(
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val isMarkdown: Boolean,
    val message: MessageView,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val questions: List<QuestionView>,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val selectOnly: Boolean,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val single: Boolean,
    val whatsNext: Boolean = false,
    val quickReplies: List<String> = emptyList(),
    val annotatable: Boolean = false,
    val todoQueue: Boolean = false,
    @SerialName("async") val isNote: Boolean = false,
    val awayReport: Boolean = false,
    val replyMode: String? = null,
) {
    val noteReplyMode: NoteReplyMode get() = NoteReplyMode.fromWire(replyMode)
    val listsTodoQueue: Boolean get() = whatsNext || todoQueue
}

@Serializable
data class ConfirmFieldView(
    val id: String,
    val label: String,
    val value: String,
    val kind: String,
)

@Serializable
data class ConfirmDetailView(
    val summary: String,
    val bodyMd: String,
)

@Serializable
data class ConfirmChoiceView(
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val wireIndex: Int,
    val label: String,
    val description: String,
    val role: String,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val recommended: Boolean,
)

@Serializable
data class ConfirmInputView(
    val id: String,
    val label: String,
    val placeholder: String,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val maxChars: Int,
    val visibleWhenIndex: Int? = null,
    val visibleWhenIndices: List<Int> = emptyList(),
    val required: Boolean = false,
)

@Serializable
data class ConfirmView(
    val title: String,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val context: List<ConfirmFieldView>,
    val detail: ConfirmDetailView,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val choices: List<ConfirmChoiceView>,
    val defaultIndex: Int? = null,
    val input: ConfirmInputView? = null,
    val dismissIndex: Int? = null,
    val submitLabel: String,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val expiresAt: Long,
)

@Serializable
data class ContextUsageView(
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val usedTokens: Long,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val windowTokens: Long,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val remainingPercent: Int,
    val estimated: Boolean = false,
)

@Serializable
data class RequestSessionInfo(
    val model: String? = null,
    val reasoning: String? = null,
    val speed: TaskSpeed? = null,
    val maxMode: Boolean? = null,
    val context: ContextUsageView? = null,
    val workspace: String? = null,
    val reportedAt: Long? = null,
)

@Serializable
enum class InlineAssetStatus {
    @SerialName("file")
    FILE,

    @SerialName("directory")
    DIRECTORY,

    @SerialName("missing")
    MISSING,

    @SerialName("too_large")
    TOO_LARGE,
}

@Serializable
data class InlineAssetRef(
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val refKeys: List<String>,
    val status: InlineAssetStatus,
    val asset: AssetRef? = null,
    val name: String? = null,
)

@Serializable
data class RefView(
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val kind: String = "todo",
    val id: String,
    val state: String,
    val project: String? = null,
)

@Serializable
data class RequestView(
    val id: String,
    val sequence: Long? = null,
    val kind: String,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val createdAt: Long,
    val agent: AgentRef,
    val project: ProjectRef,
    val sessionTitle: String? = null,
    val agentKey: String? = null,
    val sessionInfo: RequestSessionInfo? = null,
    val source: String,
    val contentHash: String,
    val truncated: Boolean = false,
    val escalated: Boolean = false,
    val noteAlert: Boolean = false,
    val ask: AskView? = null,
    val confirm: ConfirmView? = null,
    val inlineAssets: List<InlineAssetRef> = emptyList(),
    val refs: List<RefView> = emptyList(),
) {
    val isQuietNote: Boolean get() = ask?.isNote == true && !noteAlert
}

@Serializable
data class RequestSummary(
    val id: String,
    val kind: String,
    val project: ProjectRef,
    val agent: AgentRef,
    val sessionTitle: String? = null,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val createdAt: Long,
    val preview: String,
    val contentHash: String,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val size: Long,
    val escalated: Boolean = false,
    val noteAlert: Boolean = false,
)

@Serializable
data class InboxSnapshot(
    val epoch: String,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val rev: Long,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val items: List<RequestSummary>,
    val inlineViews: List<RequestView> = emptyList(),
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.INBOX_SNAPSHOT
    }
}

@Serializable
data class RequestNew(
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val rev: Long,
    val request: RequestView,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val full: Boolean,
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.REQUEST_NEW
    }
}

@Serializable
data class RequestGet(
    val requestId: String,
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.REQUEST_GET
    }
}

@Serializable
data class RequestFull(
    val request: RequestView,
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.REQUEST_FULL
    }
}

@Serializable
data class RequestAck(
    val requestId: String,
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.REQUEST_ACK
    }
}

@Serializable
data class RequestSeen(
    val requestId: String,
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.REQUEST_SEEN
    }
}

@Serializable
data class RequestResolved(
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val rev: Long,
    val requestId: String,
    val how: String,
    val by: String? = null,
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.REQUEST_RESOLVED
    }
}

@Serializable
data class AnswerItem(
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val q: Int,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val sel: List<Int> = emptyList(),
    val text: String? = null,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val images: List<String> = emptyList(),
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val files: List<String> = emptyList(),
)

@Serializable
data class AnnotationItem(
    val quote: String,
    val note: String,
)

@Serializable
@JsonClassDiscriminator("kind")
sealed class AttachmentAnnotationTarget {
    abstract val stableKey: String
    abstract val displayName: String

    @Serializable
    @SerialName("attachment")
    data class Attachment(
        val index: Int? = null,
        val path: String? = null,
        val assetId: String? = null,
        val name: String? = null,
    ) : AttachmentAnnotationTarget() {
        override val stableKey: String
            get() = when {
                !assetId.isNullOrEmpty() -> "att:asset:$assetId"
                !path.isNullOrEmpty() -> "att:path:$path"
                else -> "att:idx:${index ?: 0}"
            }

        override val displayName: String
            get() = when {
                !name.isNullOrEmpty() -> name
                !path.isNullOrEmpty() -> path.substringAfterLast('/')
                else -> "Attachment ${(index ?: 0) + 1}"
            }
    }

    @Serializable
    @SerialName("linkedFile")
    data class LinkedFile(
        val path: String,
        val name: String? = null,
    ) : AttachmentAnnotationTarget() {
        override val stableKey: String get() = "link:$path"
        override val displayName: String
            get() = if (!name.isNullOrEmpty()) name else path.substringAfterLast('/')
    }

    @Serializable
    @SerialName("replyImage")
    data class ReplyImage(
        @EncodeDefault(EncodeDefault.Mode.ALWAYS) val questionIndex: Int,
        val imageIndex: Int? = null,
        val imageId: String? = null,
        val uploadId: String? = null,
        val filename: String? = null,
    ) : AttachmentAnnotationTarget() {
        override val stableKey: String
            get() = when {
                !imageId.isNullOrEmpty() -> "reply:id:$imageId"
                !uploadId.isNullOrEmpty() -> "reply:upload:$uploadId"
                else -> "reply:$questionIndex:${imageIndex ?: 0}"
            }

        override val displayName: String
            get() = if (!filename.isNullOrEmpty()) filename else "Reply image ${(imageIndex ?: 0) + 1}"
    }

    @Serializable
    @SerialName("inlineHtml")
    data class InlineHtml(
        @EncodeDefault(EncodeDefault.Mode.ALWAYS) val blockIndex: Int,
        val label: String? = null,
    ) : AttachmentAnnotationTarget() {
        override val stableKey: String get() = "inline-html:$blockIndex"
        override val displayName: String
            get() = if (!label.isNullOrEmpty()) label else "HTML preview #${blockIndex + 1}"
    }
}

@Serializable
enum class TextAnnotationViewMode {
    @SerialName("rendered")
    RENDERED,

    @SerialName("raw")
    RAW,
}

@Serializable
enum class DiffSide {
    @SerialName("old")
    OLD,

    @SerialName("new")
    NEW,
}

@Serializable
data class TextAttachmentEntry(
    val quote: String,
    val note: String,
    val viewMode: TextAnnotationViewMode? = null,
    val lineStart: Int? = null,
    val lineEnd: Int? = null,
    val heading: String? = null,
    val diffSide: DiffSide? = null,
    val start: Int? = null,
    val end: Int? = null,
)

@Serializable
@JsonClassDiscriminator("kind")
sealed class ImageMarkGeometry {
    abstract val kindName: String

    @Serializable
    @SerialName("box")
    data class Box(
        @EncodeDefault(EncodeDefault.Mode.ALWAYS) val x: Double,
        @EncodeDefault(EncodeDefault.Mode.ALWAYS) val y: Double,
        @EncodeDefault(EncodeDefault.Mode.ALWAYS) val w: Double,
        @EncodeDefault(EncodeDefault.Mode.ALWAYS) val h: Double,
    ) : ImageMarkGeometry() {
        override val kindName: String get() = "box"
    }

    @Serializable
    @SerialName("arrow")
    data class Arrow(
        @EncodeDefault(EncodeDefault.Mode.ALWAYS) val x1: Double,
        @EncodeDefault(EncodeDefault.Mode.ALWAYS) val y1: Double,
        @EncodeDefault(EncodeDefault.Mode.ALWAYS) val x2: Double,
        @EncodeDefault(EncodeDefault.Mode.ALWAYS) val y2: Double,
    ) : ImageMarkGeometry() {
        override val kindName: String get() = "arrow"
    }

    @Serializable
    @SerialName("pin")
    data class Pin(
        @EncodeDefault(EncodeDefault.Mode.ALWAYS) val x: Double,
        @EncodeDefault(EncodeDefault.Mode.ALWAYS) val y: Double,
    ) : ImageMarkGeometry() {
        override val kindName: String get() = "pin"
    }
}

@Serializable
data class ImageMark(
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val number: Int,
    val geometry: ImageMarkGeometry,
    val note: String? = null,
)

@Serializable
data class HtmlRect(
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val x: Int,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val y: Int,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val w: Int,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val h: Int,
)

@Serializable
data class HtmlViewport(
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val width: Int,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val height: Int,
)

@Serializable
data class HtmlAreaElement(
    val label: String,
    val selector: String,
)

sealed class HtmlAnnotationKind {
    abstract val kindName: String

    data class Element(
        val label: String,
        val selector: String,
        val htmlSnippet: String? = null,
        val bbox: HtmlRect,
    ) : HtmlAnnotationKind() {
        override val kindName: String get() = "element"
    }

    data class Area(
        val bbox: HtmlRect,
        val container: String? = null,
        val elements: List<HtmlAreaElement> = emptyList(),
        val totalElements: Int = 0,
    ) : HtmlAnnotationKind() {
        override val kindName: String get() = "area"
    }

    data class Text(
        val quote: String,
        val prefix: String? = null,
        val suffix: String? = null,
        val label: String,
        val selector: String,
        val bbox: HtmlRect? = null,
    ) : HtmlAnnotationKind() {
        override val kindName: String get() = "text"
    }
}

@Serializable(with = HtmlAnnotationEntrySerializer::class)
data class HtmlAnnotationEntry(
    val number: Int,
    val payload: HtmlAnnotationKind,
    val note: String? = null,
)

object HtmlAnnotationEntrySerializer : KSerializer<HtmlAnnotationEntry> {
    override val descriptor: SerialDescriptor = buildClassSerialDescriptor("HtmlAnnotationEntry")
    private val elementsListSerializer = ListSerializer(HtmlAreaElement.serializer())

    override fun deserialize(decoder: Decoder): HtmlAnnotationEntry {
        val jsonDecoder = decoder as? JsonDecoder
            ?: throw SerializationException("HtmlAnnotationEntry requires JsonDecoder")
        val obj = jsonDecoder.decodeJsonElement().jsonObject
        val number = obj["number"]?.jsonPrimitive?.int
            ?: throw SerializationException("HtmlAnnotationEntry missing 'number'")
        val note = obj["note"]?.jsonPrimitive?.content
        val kind = obj["kind"]?.jsonPrimitive?.content
            ?: throw SerializationException("HtmlAnnotationEntry missing 'kind'")
        val payload = when (kind) {
            "element" -> HtmlAnnotationKind.Element(
                label = obj["label"]?.jsonPrimitive?.content
                    ?: throw SerializationException("element missing 'label'"),
                selector = obj["selector"]?.jsonPrimitive?.content
                    ?: throw SerializationException("element missing 'selector'"),
                htmlSnippet = obj["htmlSnippet"]?.jsonPrimitive?.content,
                bbox = jsonDecoder.json.decodeFromJsonElement(
                    HtmlRect.serializer(),
                    obj["bbox"] ?: throw SerializationException("element missing 'bbox'"),
                ),
            )
            "area" -> HtmlAnnotationKind.Area(
                bbox = jsonDecoder.json.decodeFromJsonElement(
                    HtmlRect.serializer(),
                    obj["bbox"] ?: throw SerializationException("area missing 'bbox'"),
                ),
                container = obj["container"]?.jsonPrimitive?.content,
                elements = obj["elements"]?.let {
                    jsonDecoder.json.decodeFromJsonElement(elementsListSerializer, it)
                } ?: emptyList(),
                totalElements = obj["totalElements"]?.jsonPrimitive?.int ?: 0,
            )
            "text" -> HtmlAnnotationKind.Text(
                quote = obj["quote"]?.jsonPrimitive?.content
                    ?: throw SerializationException("text missing 'quote'"),
                prefix = obj["prefix"]?.jsonPrimitive?.content,
                suffix = obj["suffix"]?.jsonPrimitive?.content,
                label = obj["label"]?.jsonPrimitive?.content
                    ?: throw SerializationException("text missing 'label'"),
                selector = obj["selector"]?.jsonPrimitive?.content
                    ?: throw SerializationException("text missing 'selector'"),
                bbox = obj["bbox"]?.let {
                    jsonDecoder.json.decodeFromJsonElement(HtmlRect.serializer(), it)
                },
            )
            else -> throw SerializationException("Unknown html annotation kind '$kind'")
        }
        return HtmlAnnotationEntry(number = number, payload = payload, note = note)
    }

    override fun serialize(encoder: Encoder, value: HtmlAnnotationEntry) {
        val jsonEncoder = encoder as? JsonEncoder
            ?: throw SerializationException("HtmlAnnotationEntry requires JsonEncoder")
        val obj: JsonObject = buildJsonObject {
            put("number", value.number)
            when (val p = value.payload) {
                is HtmlAnnotationKind.Element -> {
                    put("kind", "element")
                    put("label", p.label)
                    put("selector", p.selector)
                    p.htmlSnippet?.let { put("htmlSnippet", it) }
                    put("bbox", jsonEncoder.json.encodeToJsonElement(HtmlRect.serializer(), p.bbox))
                }
                is HtmlAnnotationKind.Area -> {
                    put("kind", "area")
                    put("bbox", jsonEncoder.json.encodeToJsonElement(HtmlRect.serializer(), p.bbox))
                    p.container?.let { put("container", it) }
                    if (p.elements.isNotEmpty()) {
                        put("elements", jsonEncoder.json.encodeToJsonElement(elementsListSerializer, p.elements))
                    }
                    put("totalElements", p.totalElements)
                }
                is HtmlAnnotationKind.Text -> {
                    put("kind", "text")
                    put("quote", p.quote)
                    p.prefix?.let { put("prefix", it) }
                    p.suffix?.let { put("suffix", it) }
                    put("label", p.label)
                    put("selector", p.selector)
                    p.bbox?.let { put("bbox", jsonEncoder.json.encodeToJsonElement(HtmlRect.serializer(), it)) }
                }
            }
            value.note?.let { put("note", JsonPrimitive(it)) }
        }
        jsonEncoder.encodeJsonElement(obj)
    }
}

@Serializable
@JsonClassDiscriminator("kind")
sealed class AttachmentAnnotationGroup {
    abstract val target: AttachmentAnnotationTarget
    abstract val itemCount: Int

    @Serializable
    @SerialName("text")
    data class Text(
        override val target: AttachmentAnnotationTarget,
        @EncodeDefault(EncodeDefault.Mode.ALWAYS) val entries: List<TextAttachmentEntry> = emptyList(),
    ) : AttachmentAnnotationGroup() {
        override val itemCount: Int get() = entries.size
    }

    @Serializable
    @SerialName("image")
    data class Image(
        override val target: AttachmentAnnotationTarget,
        @EncodeDefault(EncodeDefault.Mode.ALWAYS) val marks: List<ImageMark> = emptyList(),
        val annotatedPath: String? = null,
        val originalPath: String? = null,
        val bakedWidth: Int? = null,
        val bakedHeight: Int? = null,
        val naturalWidth: Int? = null,
        val naturalHeight: Int? = null,
    ) : AttachmentAnnotationGroup() {
        override val itemCount: Int get() = marks.size
    }

    @Serializable
    @SerialName("html")
    data class Html(
        override val target: AttachmentAnnotationTarget,
        val viewport: HtmlViewport? = null,
        @EncodeDefault(EncodeDefault.Mode.ALWAYS) val entries: List<HtmlAnnotationEntry> = emptyList(),
    ) : AttachmentAnnotationGroup() {
        override val itemCount: Int get() = entries.size
    }
}

@Serializable
data class AnswerDirective(
    val kind: String,
    val scope: String,
    val note: String? = null,
) {
    companion object {
        const val KIND_AWAY = "away"
        const val KIND_MUTE = "mute"
        const val SCOPE_GLOBAL = "global"
        const val SCOPE_SESSION = "session"
        val VALID_KINDS: Set<String> = setOf(KIND_AWAY, KIND_MUTE)
        val VALID_SCOPES: Set<String> = setOf(SCOPE_GLOBAL, SCOPE_SESSION)
    }
}

@Serializable
data class AnswerSubmit(
    val clientMsgId: String,
    val requestId: String,
    val action: String,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val answers: List<AnswerItem> = emptyList(),
    val todoIds: List<String> = emptyList(),
    val directive: AnswerDirective? = null,
    val annotations: List<AnnotationItem> = emptyList(),
    val attachmentAnnotations: List<AttachmentAnnotationGroup> = emptyList(),
    val wake: Boolean = false,
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.ANSWER_SUBMIT
        const val ACTION_SEND = "send"
        const val ACTION_CANCEL = "cancel"
        val VALID_ACTIONS: Set<String> = setOf(ACTION_SEND, ACTION_CANCEL)
    }
}

@Serializable
data class AnswerAck(
    val clientMsgId: String,
    val requestId: String,
    val status: String,
    val reason: String? = null,
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.ANSWER_ACK
    }
}

@Serializable
data class NoteAckBatch(
    val clientMsgId: String,
    val requestIds: List<String>,
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.NOTE_ACK_BATCH
    }
}

@Serializable
data class NoteAckBatchItem(
    val requestId: String,
    val status: String,
    val reason: String? = null,
)

@Serializable
data class NoteAckBatchAck(
    val clientMsgId: String,
    val results: List<NoteAckBatchItem>,
    val rev: Long? = null,
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.NOTE_ACK_BATCH_ACK
    }
}

@Serializable
data class ConfirmDecide(
    val clientMsgId: String,
    val requestId: String,
    val wireIndex: Int? = null,
    val dismiss: Boolean = false,
    val input: String? = null,
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.CONFIRM_DECIDE
    }
}

@Serializable
data class ConfirmAck(
    val clientMsgId: String,
    val requestId: String,
    val status: String,
    val reason: String? = null,
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.CONFIRM_ACK
    }
}
