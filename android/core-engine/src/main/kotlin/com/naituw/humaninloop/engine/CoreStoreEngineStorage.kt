package com.naituw.humaninloop.engine

import com.naituw.humaninloop.crypto.Bytes
import com.naituw.humaninloop.protocol.AhJson
import com.naituw.humaninloop.protocol.AnswerSubmit
import com.naituw.humaninloop.protocol.ConfirmDecide
import com.naituw.humaninloop.protocol.HtmlBlock
import com.naituw.humaninloop.protocol.SessionTitleChange
import com.naituw.humaninloop.protocol.TrafficRecord
import com.naituw.humaninloop.store.AssetVariant
import com.naituw.humaninloop.store.BrokerSettings
import com.naituw.humaninloop.store.CachedRequest
import com.naituw.humaninloop.store.LocalStore
import com.naituw.humaninloop.store.OutboxItem
import com.naituw.humaninloop.store.OutboxKind
import com.naituw.humaninloop.store.PairingRecord
import com.naituw.humaninloop.store.TrafficCategory
import com.naituw.humaninloop.store.TrafficReminder
import com.naituw.humaninloop.store.TrafficReminderStep
import com.naituw.humaninloop.store.Vault
import kotlinx.serialization.json.jsonObject
import java.io.File
import com.naituw.humaninloop.store.HistoryEntry as StoreHistoryEntry
import com.naituw.humaninloop.store.HistoryOutcome as StoreHistoryOutcome

/**
 * Production [EngineStorage] adapter wiring [PhoneEngine] directly to `:core-store`'s
 * [Vault], [LocalStore], `AssetCache`, `HtmlBlockCache`, `TrafficLedger`, and `TrafficReminder`.
 */
class CoreStoreEngineStorage(
    val vault: Vault,
    val localStore: LocalStore,
    private val clock: EngineClock = SystemEngineClock,
) : EngineStorage {

    override fun phoneId(): String = vault.phoneId()

    override fun loadBroker(): StoredBrokerSettings? = vault.broker?.let {
        StoredBrokerSettings(
            host = it.host,
            port = it.port,
            wsPort = it.wsPort,
            username = it.username,
            password = it.password,
            relayUrl = it.relayUrl,
            lastTransport = it.lastTransport,
        )
    }

    override fun saveBroker(settings: StoredBrokerSettings?) {
        vault.broker = settings?.let {
            BrokerSettings(
                host = it.host,
                port = it.port,
                wsPort = it.wsPort,
                username = it.username,
                password = it.password,
                relayUrl = it.relayUrl,
                lastTransport = it.lastTransport,
            )
        }
    }

    override fun loadPairings(): List<StoredPairing> = vault.pairings().map { rec ->
        StoredPairing(
            macId = rec.macId,
            macName = rec.macName,
            alias = rec.alias,
            macIcon = rec.macIcon,
            iconOverride = rec.iconOverride,
            m2pKey = rec.m2p,
            p2mKey = rec.p2m,
            caps = rec.caps,
            pairedAtMs = rec.pairedAtMs,
        )
    }

    override fun savePairing(record: StoredPairing) {
        val existing = vault.pairing(record.macId)
        vault.savePairing(
            PairingRecord(
                macId = record.macId,
                macName = record.macName,
                alias = record.alias,
                macIcon = record.macIcon,
                iconOverride = record.iconOverride,
                phoneId = vault.phoneId(),
                m2p = record.m2pKey,
                p2m = record.p2mKey,
                pairedAtMs = record.pairedAtMs,
                caps = record.caps,
                lastEpoch = existing?.lastEpoch,
                lastRev = existing?.lastRev,
                lastMarksRev = existing?.lastMarksRev,
            ),
        )
    }

    override fun deletePairing(macId: String) {
        vault.removePairing(macId)
    }

    override fun clearAllSecrets() {
        vault.forgetAll(keepPhoneId = true)
    }

    override fun loadMacMeta(macId: String): StoredMacMeta {
        val meta = localStore.meta(macId)
        return StoredMacMeta(
            lastEpoch = meta.lastEpoch,
            lastSeenAtMs = meta.lastSeenAtMs,
            marks = meta.marks.orEmpty(),
        )
    }

    override fun saveMacMeta(macId: String, meta: StoredMacMeta) {
        val existing = localStore.meta(macId)
        localStore.saveMeta(
            existing.copy(
                lastEpoch = meta.lastEpoch,
                lastSeenAtMs = meta.lastSeenAtMs,
                marks = meta.marks,
            ),
            macId,
        )
    }

    override fun deleteMacData(macId: String) {
        localStore.forget(macId)
    }

    override fun loadCachedRequests(): List<StoredCachedRequest> = localStore.cachedRequests().map { c ->
        StoredCachedRequest(
            macId = c.macId,
            requestId = c.requestId,
            summary = c.summary,
            view = if (c.model == CachedRequest.CURRENT_MODEL) c.view else null,
            receivedAtMs = c.receivedAtMs,
            unread = c.unread,
        )
    }

    override fun saveCachedRequest(item: StoredCachedRequest) {
        localStore.saveRequest(
            CachedRequest(
                macId = item.macId,
                requestId = item.requestId,
                summary = item.summary,
                view = item.view,
                receivedAtMs = item.receivedAtMs,
                unread = item.unread,
            ),
        )
    }

    override fun deleteCachedRequest(macId: String, requestId: String) {
        localStore.removeRequest(macId, requestId)
    }

    override fun loadOutbox(): List<StoredOutboxItem> = localStore.outboxItems().mapNotNull { item ->
        val kind = when (item.kind) {
            OutboxKind.ANSWER -> StoredOutboxItem.Kind.ANSWER
            OutboxKind.CONFIRM -> StoredOutboxItem.Kind.CONFIRM
            else -> return@mapNotNull null
        }
        val subject = item.subject ?: return@mapNotNull null
        val payloadJson = item.body.toString()
        val action = (item.body.jsonObject["action"] as? kotlinx.serialization.json.JsonPrimitive)?.content
        StoredOutboxItem(
            clientMsgId = item.clientMsgId,
            macId = item.macId,
            subject = subject,
            kind = kind,
            payloadJson = payloadJson,
            action = action,
            createdAtMs = item.createdAtMs,
        )
    }

    override fun saveOutboxItem(item: StoredOutboxItem) {
        val kind = when (item.kind) {
            StoredOutboxItem.Kind.ANSWER -> OutboxKind.ANSWER
            StoredOutboxItem.Kind.CONFIRM -> OutboxKind.CONFIRM
        }
        val type = when (item.kind) {
            StoredOutboxItem.Kind.ANSWER -> AnswerSubmit.TYPE
            StoredOutboxItem.Kind.CONFIRM -> ConfirmDecide.TYPE
        }
        localStore.saveOutbox(
            OutboxItem(
                clientMsgId = item.clientMsgId,
                macId = item.macId,
                kind = kind,
                subject = item.subject,
                type = type,
                body = AhJson.parseToJsonElement(item.payloadJson),
                createdAtMs = item.createdAtMs,
            ),
        )
    }

    override fun deleteOutboxItem(clientMsgId: String) {
        localStore.removeOutbox(clientMsgId)
    }

    override fun loadHistory(): List<HistoryEntry> = localStore.history().map { e ->
        HistoryEntry(
            id = e.id,
            macId = e.macId,
            macName = e.macName,
            request = e.request,
            outcome = mapOutcomeFromStore(e.outcome),
            answeredBy = e.by,
            answeredAtMs = e.finishedAtMs,
            answerSummary = e.confirmInput ?: e.answers.mapNotNull { it.text }.joinToString(" · ").ifEmpty { null },
        )
    }

    override fun appendHistory(entry: HistoryEntry) {
        localStore.appendHistory(
            StoreHistoryEntry(
                id = entry.id,
                macId = entry.macId,
                macName = entry.macName,
                request = entry.request,
                outcome = mapOutcomeToStore(entry.outcome),
                by = entry.answeredBy,
                confirmInput = entry.answerSummary,
                receivedAtMs = entry.request.createdAt,
                finishedAtMs = entry.answeredAtMs,
            ),
            nowMs = clock.nowMs(),
        )
    }

    override fun deleteHistory(id: String) {
        localStore.removeHistory(id)
    }

    override fun clearHistory() {
        localStore.clearHistory()
    }

    override fun loadTitleTimelines(): Map<String, List<SessionTitleChange>> = localStore.titleTimelines()

    override fun saveTitleTimeline(macId: String, agentKey: String, changes: List<SessionTitleChange>) {
        val cleaned = SessionTitleChange.clean(changes)
        if (cleaned.isNotEmpty()) {
            localStore.saveTitleTimeline(cleaned, macId, agentKey, nowMs = clock.nowMs())
        }
    }

    override fun getCachedAsset(macId: String, assetId: String, sha256: String?, preview: Boolean): File? =
        localStore.assets.fileFor(
            assetId = assetId,
            sha256 = sha256,
            variant = if (preview) AssetVariant.PREVIEW else AssetVariant.ORIGINAL,
        )

    override fun saveCachedAsset(macId: String, assetId: String, sha256: String?, preview: Boolean, bytes: ByteArray): File =
        localStore.assets.put(
            bytes = bytes,
            assetId = assetId,
            sha256 = sha256,
            variant = if (preview) AssetVariant.PREVIEW else AssetVariant.ORIGINAL,
            nowMs = clock.nowMs(),
        )

    override fun recordHtmlManifest(macId: String, assetId: String, manifestBytes: ByteArray, fileBytes: ByteArray) {
        if (Bytes.isValidId(assetId)) {
            localStore.assets.htmlBlockCache(macId).record(assetId, manifestBytes)
        }
    }

    override fun reuseBlocks(macId: String, neededDigestsHex: Set<String>): Map<String, ByteArray> {
        if (neededDigestsHex.isEmpty()) return emptyMap()
        val cache = localStore.assets.htmlBlockCache(macId)
        // Build synthetic descriptors carrying the needed SHA-256 digests so HtmlBlockCache verifies on disk.
        val descriptors = neededDigestsHex.mapNotNull { hex ->
            val raw = Bytes.fromHex(hex)?.takeIf { it.size == 32 } ?: return@mapNotNull null
            HtmlBlock(start = 0, endExclusive = 1, hash = raw)
        }
        return cache.reuse(descriptors)
    }

    override fun recordTraffic(brokerHost: String, nowMs: Long, bytesIn: Long, bytesOut: Long, msgsIn: Long, msgsOut: Long) {
        val broker = TrafficRecord.brokerId(brokerHost)
        val phoneId = vault.phoneId()
        var ledger = localStore.trafficLedger()
        if (bytesOut > 0 || msgsOut > 0) {
            ledger = ledger.recordLocalTraffic(
                broker = broker,
                phoneId = phoneId,
                outbound = true,
                wireBytes = bytesOut,
                payloadBytes = bytesOut,
                category = TrafficCategory.BROKER,
                nowMs = nowMs,
            )
        }
        if (bytesIn > 0 || msgsIn > 0) {
            ledger = ledger.recordLocalTraffic(
                broker = broker,
                phoneId = phoneId,
                outbound = false,
                wireBytes = bytesIn,
                payloadBytes = bytesIn,
                category = TrafficCategory.BROKER,
                nowMs = nowMs,
            )
        }
        localStore.saveTrafficLedger(ledger)
    }

    override fun mergeRemoteTraffic(records: List<TrafficRecord>) {
        if (records.isEmpty()) return
        var ledger = localStore.trafficLedger()
        var anyChanged = false
        val byBrokerMonth = records.groupBy { it.broker to it.month }
        for ((key, group) in byBrokerMonth) {
            val (next, changed) = ledger.merged(group, broker = key.first, month = key.second)
            ledger = next
            if (changed) anyChanged = true
        }
        if (anyChanged) localStore.saveTrafficLedger(ledger)
    }

    override fun trafficRecordsForBroker(brokerHost: String, month: String): List<TrafficRecord> =
        localStore.trafficLedger().recordsFor(TrafficRecord.brokerId(brokerHost), month)

    override fun localPhoneTraffic(brokerHost: String, month: String): TrafficStats? {
        val stats = localStore.traffic(month, TrafficRecord.brokerId(brokerHost), vault.phoneId())
        if (stats.sentBytes == 0L && stats.receivedBytes == 0L && stats.sentMessages == 0L && stats.receivedMessages == 0L) {
            return null
        }
        return TrafficStats(
            month = stats.month,
            bytesIn = stats.receivedBytes,
            bytesOut = stats.sentBytes,
            msgsIn = stats.receivedMessages,
            msgsOut = stats.sentMessages,
        )
    }

    override fun trafficLimitBytes(): Long? {
        val step = TrafficReminderStep.fromGigabytes(localStore.preferences().trafficReminderStepGb)
        return if (step == TrafficReminderStep.OFF) null else step.gigabytes.toLong() * TrafficReminder.GIGABYTE
    }

    override fun trafficReminderPercent(brokerHost: String, month: String): Int? {
        val step = TrafficReminderStep.fromGigabytes(localStore.preferences().trafficReminderStepGb)
        val total = trafficRecordsForBroker(brokerHost, month).sumOf { it.bytesIn + it.bytesOut }
        val due = TrafficReminder.due(total, step) ?: return null
        return if (due.reached) 100 else 80
    }

    private fun mapOutcomeToStore(outcome: HistoryOutcome): StoreHistoryOutcome = when (outcome) {
        HistoryOutcome.ANSWERED -> StoreHistoryOutcome.ANSWERED
        HistoryOutcome.ANSWERED_ELSEWHERE -> StoreHistoryOutcome.ANSWERED_ELSEWHERE
        HistoryOutcome.CANCELLED -> StoreHistoryOutcome.CANCELLED
        HistoryOutcome.EXPIRED -> StoreHistoryOutcome.EXPIRED
    }

    private fun mapOutcomeFromStore(outcome: StoreHistoryOutcome): HistoryOutcome = when (outcome) {
        StoreHistoryOutcome.ANSWERED -> HistoryOutcome.ANSWERED
        StoreHistoryOutcome.ANSWERED_ELSEWHERE -> HistoryOutcome.ANSWERED_ELSEWHERE
        StoreHistoryOutcome.CANCELLED -> HistoryOutcome.CANCELLED
        StoreHistoryOutcome.EXPIRED -> HistoryOutcome.EXPIRED
        StoreHistoryOutcome.DISMISSED, StoreHistoryOutcome.ENDED -> HistoryOutcome.CANCELLED
    }
}
