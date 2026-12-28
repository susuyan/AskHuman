@file:OptIn(ExperimentalSerializationApi::class)

package com.naituw.humaninloop.store

import com.naituw.humaninloop.crypto.Bytes
import com.naituw.humaninloop.protocol.AgentView
import com.naituw.humaninloop.protocol.AnnotationItem
import com.naituw.humaninloop.protocol.AnswerItem
import com.naituw.humaninloop.protocol.AttachmentAnnotationGroup
import com.naituw.humaninloop.protocol.AwayState
import com.naituw.humaninloop.protocol.Caps
import com.naituw.humaninloop.protocol.DeviceIcon
import com.naituw.humaninloop.protocol.MarkEntry
import com.naituw.humaninloop.protocol.MarkView
import com.naituw.humaninloop.protocol.PairCode
import com.naituw.humaninloop.protocol.RequestSummary
import com.naituw.humaninloop.protocol.RequestView
import com.naituw.humaninloop.protocol.TaskSpeed
import com.naituw.humaninloop.protocol.TodoProjects
import com.naituw.humaninloop.protocol.Wire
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
import kotlinx.serialization.json.JsonElement
import java.util.Locale

/** Encodes raw byte keys as unpadded base64url strings inside encrypted Vault records. */
object Base64UrlByteArraySerializer : KSerializer<ByteArray> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("Base64UrlByteArray", PrimitiveKind.STRING)

    override fun serialize(encoder: Encoder, value: ByteArray) {
        encoder.encodeString(Bytes.b64u(value))
    }

    override fun deserialize(decoder: Decoder): ByteArray {
        val raw = decoder.decodeString()
        return Bytes.b64uDecode(raw) ?: Bytes.b64StandardDecode(raw)
            ?: throw IllegalArgumentException("Invalid base64 key payload")
    }
}

/**
 * Broker credentials and relay URL shared by all Macs paired to this device.
 * Mirrors `AHStore/Models.swift` (`BrokerSettings`).
 */
@Serializable
data class BrokerSettings(
    val host: String,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val port: Int,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val wsPort: Int,
    val username: String,
    val password: String,
    val relayUrl: String = Wire.DEFAULT_RELAY_URL,
    /** Transport that worked last (`tls`, `wss`, or `tcp`); tried first on next connect. */
    val lastTransport: String? = null,
) {
    /** Same broker account (password may have rotated). */
    fun sameAccount(other: BrokerSettings): Boolean =
        host.lowercase(Locale.ROOT) == other.host.lowercase(Locale.ROOT) && username == other.username

    /** Loopback brokers are permitted over plain TCP in debug/test builds only. */
    val isLoopback: Boolean
        get() = host.lowercase(Locale.ROOT) in setOf("localhost", "127.0.0.1", "::1")

    companion object {
        fun fromPairCode(code: PairCode): BrokerSettings = BrokerSettings(
            host = code.h,
            port = code.p,
            wsPort = code.w,
            username = code.u,
            password = code.pw,
            relayUrl = code.r,
        )
    }
}

/**
 * One paired Mac stored inside [Vault]: identity, display settings, capabilities, and direction keys.
 * Mirrors `AHStore/Models.swift` (`PairingRecord`).
 */
@Serializable
data class PairingRecord(
    val macId: String,
    val macName: String,
    val alias: String? = null,
    val macIcon: String? = null,
    val iconOverride: String? = null,
    val phoneId: String,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val kid: Int = Wire.KID_PAIR,
    /** 32-byte key for messages from Mac to Phone (`k_m2p`). */
    @Serializable(with = Base64UrlByteArraySerializer::class)
    val m2p: ByteArray,
    /** 32-byte key for messages from Phone to Mac (`k_p2m`). */
    @Serializable(with = Base64UrlByteArraySerializer::class)
    val p2m: ByteArray,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val pairedAtMs: Long,
    val caps: Caps,
    val lastEpoch: String? = null,
    val lastRev: Long? = null,
    val lastMarksRev: Long? = null,
    val direct: Boolean = false,
    val directHosts: List<String> = emptyList(),
    val directPort: Int = 0,
    val directFixedHost: String? = null,
) {
    val displayName: String get() = alias?.takeIf { it.isNotEmpty() } ?: macName
    val isDirect: Boolean get() = direct

    val effectiveIcon: DeviceIcon
        get() = DeviceIcon.effective(override = iconOverride, reported = macIcon, fallback = DeviceIcon.IMAC)

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is PairingRecord) return false
        return macId == other.macId &&
            macName == other.macName &&
            alias == other.alias &&
            macIcon == other.macIcon &&
            iconOverride == other.iconOverride &&
            phoneId == other.phoneId &&
            kid == other.kid &&
            m2p.contentEquals(other.m2p) &&
            p2m.contentEquals(other.p2m) &&
            pairedAtMs == other.pairedAtMs &&
            caps == other.caps &&
            lastEpoch == other.lastEpoch &&
            lastRev == other.lastRev &&
            lastMarksRev == other.lastMarksRev &&
            direct == other.direct &&
            directHosts == other.directHosts &&
            directPort == other.directPort &&
            directFixedHost == other.directFixedHost
    }

    override fun hashCode(): Int {
        var result = macId.hashCode()
        result = 31 * result + macName.hashCode()
        result = 31 * result + (alias?.hashCode() ?: 0)
        result = 31 * result + (macIcon?.hashCode() ?: 0)
        result = 31 * result + (iconOverride?.hashCode() ?: 0)
        result = 31 * result + phoneId.hashCode()
        result = 31 * result + kid
        result = 31 * result + m2p.contentHashCode()
        result = 31 * result + p2m.contentHashCode()
        result = 31 * result + pairedAtMs.hashCode()
        result = 31 * result + caps.hashCode()
        result = 31 * result + (lastEpoch?.hashCode() ?: 0)
        result = 31 * result + (lastRev?.hashCode() ?: 0)
        result = 31 * result + (lastMarksRev?.hashCode() ?: 0)
        result = 31 * result + direct.hashCode()
        result = 31 * result + directHosts.hashCode()
        result = 31 * result + directPort
        result = 31 * result + (directFixedHost?.hashCode() ?: 0)
        return result
    }
}

/** Push registration of this device with the push relay. */
@Serializable
data class PushRegistration(
    val handle: String,
    val env: String,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val expiresAt: Long,
    /** Lowercase hex SHA-256 of the push token this handle was issued for. */
    val tokenDigest: String,
    val provider: String? = null,
    val p256dh: String? = null,
    val auth: String? = null,
    val privateKeyPkcs8: String? = null,
)

/** Staged attachment file inside a draft's local attachment directory. */
@Serializable
data class DraftAttachment(
    val id: String,
    val name: String,
    val mime: String,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val size: Long,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val isImage: Boolean,
    /** File name inside the draft's local files directory. */
    val localName: String,
)

/** Typed-in state of one question so half-written answers survive navigation and process death. */
@Serializable
data class DraftAnswer(
    val selected: List<Int> = emptyList(),
    val text: String = "",
    val attachments: List<DraftAttachment> = emptyList(),
) {
    val isEmpty: Boolean get() = selected.isEmpty() && text.isEmpty() && attachments.isEmpty()
}

/** A passage annotation kept in a draft until the answer is sent. */
@Serializable
data class DraftAnnotation(
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val id: Int,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val start: Int,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val end: Int,
    val quote: String,
    val note: String,
)

/** Full persisted reply draft for one request. */
@Serializable
data class Draft(
    val answers: List<DraftAnswer> = emptyList(),
    val todoIds: List<String> = emptyList(),
    val annotations: List<DraftAnnotation> = emptyList(),
    val attachmentAnnotations: List<AttachmentAnnotationGroup> = emptyList(),
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val updatedAtMs: Long = System.currentTimeMillis(),
) {
    val isEmpty: Boolean
        get() = answers.all { it.isEmpty } &&
            todoIds.isEmpty() &&
            annotations.isEmpty() &&
            attachmentAnnotations.isEmpty()
}

/** Persisted draft for an agent interjection message. */
@Serializable
data class InterjectDraft(
    val agentKey: String,
    val text: String = "",
    val attachments: List<DraftAttachment> = emptyList(),
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val updatedAtMs: Long = System.currentTimeMillis(),
) {
    val isEmpty: Boolean get() = text.isEmpty() && attachments.isEmpty()
}

/** Persisted draft for the New Task composer sheet on a given Mac. */
@Serializable
data class NewTaskDraft(
    val macId: String,
    val workspaceId: String? = null,
    val agentKind: String? = null,
    val permission: String? = null,
    val todoId: String? = null,
    val text: String = "",
    val model: String? = null,
    val effort: String? = null,
    val speed: TaskSpeed? = null,
    val allowMax: Boolean = false,
    val skills: List<String> = emptyList(),
    val mark: MarkView? = null,
    val attachments: List<DraftAttachment> = emptyList(),
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val updatedAtMs: Long = System.currentTimeMillis(),
) {
    val isEmpty: Boolean
        get() = text.isEmpty() && todoId == null && skills.isEmpty() && mark == null && attachments.isEmpty()
}

@Serializable
enum class OutboxKind {
    @SerialName("answer")
    ANSWER,

    @SerialName("confirm")
    CONFIRM,

    @SerialName("interject")
    INTERJECT,

    @SerialName("task")
    TASK,
}

/**
 * A submission waiting for its Mac acknowledgement. Persisted across restarts so retries reuse
 * the exact same [clientMsgId] for Mac-side idempotency.
 */
@Serializable
data class OutboxItem(
    val clientMsgId: String,
    val macId: String,
    val kind: OutboxKind,
    val subject: String? = null,
    val type: String,
    val body: JsonElement,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val createdAtMs: Long,
    val attempts: Int = 0,
    val failure: String? = null,
)

@Serializable
enum class HistoryOutcome {
    @SerialName("answered")
    ANSWERED,

    @SerialName("cancelled")
    CANCELLED,

    @SerialName("expired")
    EXPIRED,

    @SerialName("answeredElsewhere")
    ANSWERED_ELSEWHERE,

    @SerialName("dismissed")
    DISMISSED,

    @SerialName("ended")
    ENDED,
}

/** Locally cached terminal request record (retained up to 500 entries / 90 days). */
@Serializable
data class HistoryEntry(
    val id: String,
    val macId: String,
    val macName: String,
    val request: RequestView,
    val outcome: HistoryOutcome,
    val by: String? = null,
    val answers: List<AnswerItem> = emptyList(),
    val annotations: List<AnnotationItem> = emptyList(),
    val attachmentAnnotations: List<AttachmentAnnotationGroup> = emptyList(),
    val confirmChoice: String? = null,
    val confirmInput: String? = null,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val receivedAtMs: Long,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val finishedAtMs: Long,
    val confirmWireIndex: Int? = null,
)

/**
 * A pending request kept locally while in the inbox.
 * [model] tracks the wire schema revision ([CURRENT_MODEL]) so views saved by an older build
 * are automatically refetched once on upgrade.
 */
@Serializable
data class CachedRequest(
    val macId: String,
    val requestId: String,
    val summary: RequestSummary,
    val view: RequestView? = null,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val receivedAtMs: Long,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val unread: Boolean = true,
    val acked: Boolean = false,
    val removedForNow: Boolean = false,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val model: Int = CURRENT_MODEL,
) {
    val id: String get() = key(macId, requestId)

    companion object {
        const val CURRENT_MODEL: Int = 3
        fun key(macId: String, requestId: String): String = "$macId/$requestId"
    }
}

/** Non-secret per-Mac state cached across launches for instant cold-start rendering. */
@Serializable
data class MacMeta(
    val lastSeenAtMs: Long? = null,
    val lastEpoch: String? = null,
    val lastRev: Long? = null,
    val lastMarksRev: Long? = null,
    val lastPushGeneration: Long? = null,
    val follow: List<String> = emptyList(),
    val marks: List<MarkEntry>? = null,
    val agents: List<AgentView> = emptyList(),
    val away: AwayState? = null,
    val todoProjects: TodoProjects? = null,
    val quickReplies: List<String> = emptyList(),
)

/** Non-secret app-level user preferences persisted in [LocalStore]. */
@Serializable
data class AppPreferences(
    val themeMode: String = "system",
    val language: String = "system",
    val developerMode: Boolean = false,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val backgroundServiceEnabled: Boolean = true,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val unifiedPushEnabled: Boolean = false,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val notificationsEnabled: Boolean = true,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val trafficReminderStepGb: Int = TrafficReminderStep.STANDARD.gigabytes,
    val closedTrafficReminder: String? = null,
    val lastSelectedMacId: String? = null,
    val lastSelectedTab: String? = null,
    val lastTaskWorkspaces: Map<String, String> = emptyMap(),
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val autoCheckUpdates: Boolean = true,
    val lastUpdateCheckMs: Long = 0L,
    val skippedUpdateVersionCode: Long? = null,
    val hasLaunched: Boolean = false,
)

/** Monthly broker traffic counters for one device or summed across endpoints. */
@Serializable
data class TrafficStats(
    val month: String,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val sentBytes: Long = 0L,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val receivedBytes: Long = 0L,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val sentMessages: Long = 0L,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val receivedMessages: Long = 0L,
) {
    /** Total bytes across this endpoint's broker-facing leg (saturating at [Long.MAX_VALUE]). */
    val brokerEstimateBytes: Long get() = BrokerTraffic.saturatingAdd(sentBytes, receivedBytes)
}
