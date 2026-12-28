@file:OptIn(ExperimentalSerializationApi::class)

package com.naituw.humaninloop.protocol

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable

// Direct TCP transfer and localhost preview wire messages.

@Serializable
data class DirectRequest(
    val id: String,
    val close: Boolean = false,
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.DIRECT_REQUEST
    }
}

@Serializable
data class DirectOffer(
    val id: String,
    val hosts: List<String>,
    val port: Int,
    val secret: String,
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.DIRECT_OFFER
    }
}

@Serializable
data class PreviewStart(
    val id: String,
    val broker: Boolean,
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.PREVIEW_START
    }
}

@Serializable
data class PreviewReady(
    val id: String,
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.PREVIEW_READY
    }
}

@Serializable
data class PreviewData(
    val id: String,
    val seq: Long,
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.PREVIEW_DATA
    }
}

@Serializable
data class PreviewEnd(
    val id: String,
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.PREVIEW_END
    }
}
