@file:OptIn(ExperimentalSerializationApi::class)

package com.naituw.humaninloop.protocol

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import java.time.Instant
import java.util.Locale

/**
 * One device's cumulative MQTT traffic counters for a broker and UTC month (`YYYY-MM`).
 * Mirrors `AHProtocol/Traffic.swift`.
 */
@Serializable
data class TrafficRecord(
    val deviceKind: String? = null,
    val recordedFrom: Long? = null,
    val uncertain: Boolean = false,
    val broker: String,
    val month: String,
    val macId: String,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val bytesIn: Long = 0,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val bytesOut: Long = 0,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val msgsIn: Long = 0,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val msgsOut: Long = 0,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val updatedAt: Long,
    val macName: String? = null,
) {
    val kind: String get() = deviceKind ?: "mac"
    val key: String get() = "$broker|$month|$kind|$macId"

    companion object {
        fun monthStart(month: String): Long? = try {
            Instant.parse("$month-01T00:00:00Z").toEpochMilli()
        } catch (_: Exception) {
            null
        }

        fun brokerId(host: String): String =
            host.trim().trim('.').lowercase(Locale.ROOT)
    }
}

/**
 * Out-of-registry wire message (`traffic.usage`) exchanging monthly broker traffic usage records.
 */
@Serializable
data class TrafficSync(
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val records: List<TrafficRecord>,
    val want: Boolean = false,
) : WireMessage {
    override val wireType: String get() = TYPE

    companion object {
        const val TYPE = Wire.T.TRAFFIC_USAGE
    }
}
