@file:OptIn(ExperimentalSerializationApi::class)

package com.naituw.humaninloop.protocol

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// Shared shapes, pairing, handshake, lifecycle, and push wire messages.

@Serializable
data class Caps(
    val trafficUsage: Boolean = false,
    val trafficSync: Boolean = false,
    val liveUpdate: Boolean = false,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val newTask: Boolean,
    val taskSkills: Boolean = false,
    val taskWorkspacesManage: Boolean = false,
    val taskWorkspaceBrowse: Boolean = false,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val interject: Boolean,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val watch: Boolean,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val todos: Boolean = false,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val answerTodos: Boolean = false,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val away: Boolean = false,
    val annotations: Boolean = false,
    val attachmentAnnotations: Boolean = false,
    val htmlAnnotations: Boolean = false,
    val notes: Boolean = false,
    val sessionHistory: Boolean = false,
    val historyPictures: Boolean = false,
    val leanAgents: Boolean = false,
    val binary: Boolean = false,
    val assetPreview: Boolean = false,
    val htmlBlocks: Boolean = false,
    val attachmentLinks: Boolean = false,
    val attachmentImages: Boolean = false,
    val inlineAssets: Boolean = false,
    val messageRefs: Boolean = false,
    val sessionMarks: Boolean = false,
    val agentMute: Boolean = false,
)

@Serializable
data class SlotInfo(
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val active: Boolean,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val autoActivation: Boolean,
)

@Serializable
data class AgentRef(
    val kind: String,
    val label: String,
)

@Serializable
data class ProjectRef(
    val key: String,
    val name: String,
    val repo: String? = null,
)

@Serializable
enum class TaskSpeed {
    @SerialName("standard")
    STANDARD,

    @SerialName("fast")
    FAST,
}

// MARK: Pairing

@Serializable
data class PairRequest(
    val phoneId: String,
    val name: String,
    val ek: String,
    val appVer: String,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val proto: Int = Wire.PROTO,
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.PAIR_REQUEST
    }
}

@Serializable
data class PairPending(
    val macId: String,
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.PAIR_PENDING
    }
}

@Serializable
data class PairReject(
    val reason: String,
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.PAIR_REJECT
    }
}

@Serializable
data class PairAccept(
    val macId: String,
    val macName: String,
    val macIcon: String? = null,
    val caps: Caps,
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.PAIR_ACCEPT
    }
}

@Serializable
data class PairDone(
    val name: String,
    val handle: String? = null,
    val env: String? = null,
    val expiresAt: Long? = null,
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.PAIR_DONE
    }
}

// MARK: Handshake, Lifecycle & Push

@Serializable
data class Hello(
    val nonce: String,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val proto: Int = Wire.PROTO,
    val appVer: String,
    val deviceName: String,
    val deviceIcon: String? = null,
    @SerialName("platform") val platform: String? = null,
    val trafficUsage: Boolean = false,
    val lifecycleResults: Boolean = false,
    val trafficSync: Boolean = false,
    val leanWatch: Boolean = false,
    val leanAgents: Boolean = false,
    val compression: Boolean = false,
    val binary: Boolean = false,
    val inlineSnapshot: Boolean = false,
    val inlineAssets: Boolean = false,
    val messageRefs: Boolean = false,
    val sessionMarks: Boolean = false,
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.HELLO
    }
}

@Serializable
data class HelloAck(
    val nonce: String,
    val epoch: String,
    val macName: String,
    val macIcon: String? = null,
    val caps: Caps,
    val slot: SlotInfo,
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.HELLO_ACK
    }
}

@Serializable
data class ErrorBody(
    @SerialName("ref") val ref: String,
    val code: String,
    val message: String? = null,
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.ERROR
    }
}

@Serializable
data class Resync(
    val stream: String,
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.RESYNC
    }
}

@Serializable
data class Ping(
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val t: Long,
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.PING
    }
}

@Serializable
data class Pong(
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val t: Long,
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.PONG
    }
}

@Serializable
data class MacInfo(
    val macName: String,
    val macIcon: String? = null,
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.MAC_INFO
    }
}

@Serializable
data object Unpair : WireMessage {
    const val TYPE = Wire.T.UNPAIR
    override val wireType: String get() = TYPE
}

@Serializable
data object Unpaired : WireMessage {
    const val TYPE = Wire.T.UNPAIRED
    override val wireType: String get() = TYPE
}

@Serializable
data class PushRegister(
    val handle: String,
    val env: String,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val expiresAt: Long,
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.PUSH_REGISTER
    }
}

@Serializable
data class PushState(
    val status: String,
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.PUSH_STATE
    }
}
