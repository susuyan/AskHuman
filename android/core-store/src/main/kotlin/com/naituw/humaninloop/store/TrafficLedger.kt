@file:OptIn(ExperimentalSerializationApi::class)

package com.naituw.humaninloop.store

import com.naituw.humaninloop.crypto.Bytes
import com.naituw.humaninloop.protocol.TrafficRecord
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/** Traffic category for local Android byte breakdown (control/broker frames vs binary asset chunks). */
@Serializable
enum class TrafficCategory {
    @SerialName("broker")
    BROKER,

    @SerialName("asset")
    ASSET,
}

/** Per-UTC-day local traffic counters (`YYYY-MM-DD`) supporting rolling 30-day summaries. */
@Serializable
data class DailyTrafficBucket(
    val broker: String,
    val day: String,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val wireBytesIn: Long = 0L,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val wireBytesOut: Long = 0L,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val payloadBytesIn: Long = 0L,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val payloadBytesOut: Long = 0L,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val assetBytesIn: Long = 0L,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val assetBytesOut: Long = 0L,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val msgsIn: Long = 0L,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val msgsOut: Long = 0L,
) {
    val totalWireBytes: Long get() = BrokerTraffic.saturatingAdd(wireBytesIn, wireBytesOut)
    val totalPayloadBytes: Long get() = BrokerTraffic.saturatingAdd(payloadBytesIn, payloadBytesOut)
    val totalAssetBytes: Long get() = BrokerTraffic.saturatingAdd(assetBytesIn, assetBytesOut)
}

/**
 * Rolling 30-day summary computed from [TrafficLedger.daily].
 */
data class RollingTrafficSummary(
    val days: Int,
    val wireBytesIn: Long,
    val wireBytesOut: Long,
    val payloadBytesIn: Long,
    val payloadBytesOut: Long,
    val assetBytesIn: Long,
    val assetBytesOut: Long,
    val msgsIn: Long,
    val msgsOut: Long,
) {
    val totalWireBytes: Long get() = BrokerTraffic.saturatingAdd(wireBytesIn, wireBytesOut)
    val totalPayloadBytes: Long get() = BrokerTraffic.saturatingAdd(payloadBytesIn, payloadBytesOut)
    val totalAssetBytes: Long get() = BrokerTraffic.saturatingAdd(assetBytesIn, assetBytesOut)
}

/**
 * Multi-device monthly traffic ledger synchronized via `traffic.usage` plus local daily buckets
 * for rolling 30-day breakdown (wire vs payload, broker vs asset).
 *
 * Mirrors `ios/Packages/AskHumanKit/Sources/AHStore/TrafficLedger.swift`.
 */
@Serializable
data class TrafficLedger(
    val records: List<TrafficRecord> = emptyList(),
    val syncedAt: Map<String, Long>? = null,
    val localPhoneId: String? = null,
    val observedSince: Map<String, Long>? = null,
    val daily: List<DailyTrafficBucket> = emptyList(),
) {
    fun recordsFor(broker: String, month: String): List<TrafficRecord> =
        records.filter { it.broker == broker && it.month == month }.sortedBy { it.key }

    /**
     * Merges incoming [TrafficRecord]s for [broker] and [month] monotonically (taking max counters
     * per `(broker, month, kind, macId)`). Returns the updated ledger and whether anything changed.
     */
    fun merged(
        incoming: List<TrafficRecord>,
        broker: String,
        month: String,
    ): Pair<TrafficLedger, Boolean> {
        val next = records.toMutableList()
        var changed = false
        for (record in incoming) {
            if (record.broker != broker || record.month != month) continue
            if (record.updatedAt < 0L) continue
            if (record.kind != "mac" && record.kind != "phone") continue
            if (record.recordedFrom != null && record.recordedFrom!! < 0L) continue
            if (!Bytes.isValidId(record.macId)) continue

            val idx = next.indexOfFirst {
                it.broker == broker && it.month == month && it.macId == record.macId && it.kind == record.kind
            }
            if (idx >= 0) {
                val before = next[idx]
                val mergedName = if (record.updatedAt >= before.updatedAt && record.macName != null) {
                    record.macName
                } else {
                    before.macName
                }
                val mergedRecordedFrom = if (before.recordedFrom != null && record.recordedFrom != null) {
                    minOf(before.recordedFrom!!, record.recordedFrom!!)
                } else {
                    null
                }
                val updated = before.copy(
                    bytesIn = maxOf(before.bytesIn, record.bytesIn),
                    bytesOut = maxOf(before.bytesOut, record.bytesOut),
                    msgsIn = maxOf(before.msgsIn, record.msgsIn),
                    msgsOut = maxOf(before.msgsOut, record.msgsOut),
                    macName = mergedName,
                    updatedAt = maxOf(before.updatedAt, record.updatedAt),
                    recordedFrom = mergedRecordedFrom,
                    uncertain = before.uncertain || record.uncertain,
                )
                if (updated != before) {
                    next[idx] = updated
                    changed = true
                }
            } else {
                next.add(record)
                changed = true
            }
        }
        return if (changed) copy(records = next) to true else this to false
    }

    /**
     * Records a local phone packet (TX or RX) into both the monthly `TrafficRecord` for [phoneId]
     * and the UTC daily bucket (pruned to keep at most 62 recent days per broker).
     */
    fun recordLocalTraffic(
        broker: String,
        phoneId: String,
        outbound: Boolean,
        wireBytes: Long,
        payloadBytes: Long = wireBytes,
        category: TrafficCategory = TrafficCategory.BROKER,
        nowMs: Long = System.currentTimeMillis(),
    ): TrafficLedger {
        val safeWire = wireBytes.coerceAtLeast(0L)
        val safePayload = payloadBytes.coerceAtLeast(0L)
        val month = utcMonth(nowMs)
        val day = utcDay(nowMs)

        // Update monthly phone record.
        val nextRecords = records.toMutableList()
        val recIdx = nextRecords.indexOfFirst {
            it.broker == broker && it.month == month && it.kind == "phone" && it.macId == phoneId
        }
        if (recIdx >= 0) {
            val cur = nextRecords[recIdx]
            nextRecords[recIdx] = cur.copy(
                bytesIn = if (outbound) cur.bytesIn else BrokerTraffic.saturatingAdd(cur.bytesIn, safeWire),
                bytesOut = if (outbound) BrokerTraffic.saturatingAdd(cur.bytesOut, safeWire) else cur.bytesOut,
                msgsIn = if (outbound) cur.msgsIn else BrokerTraffic.saturatingAdd(cur.msgsIn, 1L),
                msgsOut = if (outbound) BrokerTraffic.saturatingAdd(cur.msgsOut, 1L) else cur.msgsOut,
                updatedAt = maxOf(cur.updatedAt, nowMs),
            )
        } else {
            val observedKey = "$broker|$month"
            val since = observedSince?.get(observedKey) ?: nowMs
            nextRecords.add(
                TrafficRecord(
                    deviceKind = "phone",
                    recordedFrom = since,
                    uncertain = false,
                    broker = broker,
                    month = month,
                    macId = phoneId,
                    bytesIn = if (outbound) 0L else safeWire,
                    bytesOut = if (outbound) safeWire else 0L,
                    msgsIn = if (outbound) 0L else 1L,
                    msgsOut = if (outbound) 1L else 0L,
                    updatedAt = nowMs,
                ),
            )
        }

        // Update daily bucket and prune entries older than 62 days.
        val nextDaily = daily.toMutableList()
        val dayIdx = nextDaily.indexOfFirst { it.broker == broker && it.day == day }
        val base = if (dayIdx >= 0) nextDaily[dayIdx] else DailyTrafficBucket(broker = broker, day = day)
        val isAsset = category == TrafficCategory.ASSET
        val updatedBucket = base.copy(
            wireBytesIn = if (outbound) base.wireBytesIn else BrokerTraffic.saturatingAdd(base.wireBytesIn, safeWire),
            wireBytesOut = if (outbound) BrokerTraffic.saturatingAdd(base.wireBytesOut, safeWire) else base.wireBytesOut,
            payloadBytesIn = if (outbound) base.payloadBytesIn else BrokerTraffic.saturatingAdd(base.payloadBytesIn, safePayload),
            payloadBytesOut = if (outbound) BrokerTraffic.saturatingAdd(base.payloadBytesOut, safePayload) else base.payloadBytesOut,
            assetBytesIn = if (!outbound && isAsset) BrokerTraffic.saturatingAdd(base.assetBytesIn, safePayload) else base.assetBytesIn,
            assetBytesOut = if (outbound && isAsset) BrokerTraffic.saturatingAdd(base.assetBytesOut, safePayload) else base.assetBytesOut,
            msgsIn = if (outbound) base.msgsIn else BrokerTraffic.saturatingAdd(base.msgsIn, 1L),
            msgsOut = if (outbound) BrokerTraffic.saturatingAdd(base.msgsOut, 1L) else base.msgsOut,
        )
        if (dayIdx >= 0) nextDaily[dayIdx] = updatedBucket else nextDaily.add(updatedBucket)

        val cutoffDay = Instant.ofEpochMilli(nowMs).atZone(ZoneOffset.UTC).toLocalDate().minusDays(62)
        val prunedDaily = nextDaily.filter { bucket ->
            val parsed = runCatching { LocalDate.parse(bucket.day, DAY_FORMATTER) }.getOrNull()
            parsed == null || !parsed.isBefore(cutoffDay)
        }

        val nextObserved = (observedSince ?: emptyMap()).toMutableMap()
        nextObserved.putIfAbsent("$broker|$month", nowMs)

        return copy(
            records = nextRecords,
            localPhoneId = phoneId,
            observedSince = nextObserved,
            daily = prunedDaily,
        )
    }

    /** Classify an already-counted MQTT payload once the encrypted message type is known. */
    fun classifyAsset(broker: String, outbound: Boolean, bytes: Long, nowMs: Long): TrafficLedger {
        val day = utcDay(nowMs)
        return copy(daily = daily.map {
            when {
                it.broker != broker || it.day != day -> it
                outbound -> it.copy(assetBytesOut = BrokerTraffic.saturatingAdd(it.assetBytesOut, bytes))
                else -> it.copy(assetBytesIn = BrokerTraffic.saturatingAdd(it.assetBytesIn, bytes))
            }
        })
    }

    /** Summarizes local traffic over the trailing [days] UTC days (inclusive of today). */
    fun rollingSummary(
        broker: String,
        days: Int = 30,
        nowMs: Long = System.currentTimeMillis(),
    ): RollingTrafficSummary {
        val today = Instant.ofEpochMilli(nowMs).atZone(ZoneOffset.UTC).toLocalDate()
        val oldest = today.minusDays((days - 1).coerceAtLeast(0).toLong())
        var wireIn = 0L
        var wireOut = 0L
        var payloadIn = 0L
        var payloadOut = 0L
        var assetIn = 0L
        var assetOut = 0L
        var msgsIn = 0L
        var msgsOut = 0L
        for (bucket in daily) {
            if (bucket.broker != broker) continue
            val date = runCatching { LocalDate.parse(bucket.day, DAY_FORMATTER) }.getOrNull() ?: continue
            if (date.isBefore(oldest) || date.isAfter(today)) continue
            wireIn = BrokerTraffic.saturatingAdd(wireIn, bucket.wireBytesIn)
            wireOut = BrokerTraffic.saturatingAdd(wireOut, bucket.wireBytesOut)
            payloadIn = BrokerTraffic.saturatingAdd(payloadIn, bucket.payloadBytesIn)
            payloadOut = BrokerTraffic.saturatingAdd(payloadOut, bucket.payloadBytesOut)
            assetIn = BrokerTraffic.saturatingAdd(assetIn, bucket.assetBytesIn)
            assetOut = BrokerTraffic.saturatingAdd(assetOut, bucket.assetBytesOut)
            msgsIn = BrokerTraffic.saturatingAdd(msgsIn, bucket.msgsIn)
            msgsOut = BrokerTraffic.saturatingAdd(msgsOut, bucket.msgsOut)
        }
        return RollingTrafficSummary(
            days = days,
            wireBytesIn = wireIn,
            wireBytesOut = wireOut,
            payloadBytesIn = payloadIn,
            payloadBytesOut = payloadOut,
            assetBytesIn = assetIn,
            assetBytesOut = assetOut,
            msgsIn = msgsIn,
            msgsOut = msgsOut,
        )
    }

    companion object {
        private val MONTH_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM").withZone(ZoneOffset.UTC)
        private val DAY_FORMATTER = DateTimeFormatter.ISO_LOCAL_DATE

        fun utcMonth(nowMs: Long = System.currentTimeMillis()): String =
            MONTH_FORMATTER.format(Instant.ofEpochMilli(nowMs))

        fun utcDay(nowMs: Long = System.currentTimeMillis()): String =
            Instant.ofEpochMilli(nowMs).atZone(ZoneOffset.UTC).toLocalDate().format(DAY_FORMATTER)
    }
}

/** Aggregated monthly broker traffic view across all endpoints for one month. */
data class BrokerTraffic(
    val month: String,
    val records: List<TrafficRecord>,
    val syncedAt: Map<String, Long> = emptyMap(),
) {
    /** True iff every endpoint has non-uncertain history covering from the start of [month]. */
    val hasCompleteHistory: Boolean
        get() {
            val start = TrafficRecord.monthStart(month) ?: return false
            if (records.none { it.kind == "phone" }) return false
            return records.all { !it.uncertain && (it.recordedFrom != null && it.recordedFrom!! <= start) }
        }

    val stats: TrafficStats
        get() {
            var sentBytes = 0L
            var receivedBytes = 0L
            var sentMessages = 0L
            var receivedMessages = 0L
            for (record in records) {
                sentBytes = saturatingAdd(sentBytes, record.bytesOut)
                receivedBytes = saturatingAdd(receivedBytes, record.bytesIn)
                sentMessages = saturatingAdd(sentMessages, record.msgsOut)
                receivedMessages = saturatingAdd(receivedMessages, record.msgsIn)
            }
            return TrafficStats(
                month = month,
                sentBytes = sentBytes,
                receivedBytes = receivedBytes,
                sentMessages = sentMessages,
                receivedMessages = receivedMessages,
            )
        }

    val recordedBytes: Long get() = stats.brokerEstimateBytes

    companion object {
        fun saturatingAdd(left: Long, right: Long): Long {
            val a = left.coerceAtLeast(0L)
            val b = right.coerceAtLeast(0L)
            return if (Long.MAX_VALUE - a < b) Long.MAX_VALUE else a + b
        }
    }
}
