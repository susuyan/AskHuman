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
import com.naituw.humaninloop.store.PairingCandidate
import com.naituw.humaninloop.store.PairingRecord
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

    private fun BrokerSettings.stored() =
        StoredBrokerSettings(host, port, wsPort, username, password, relayUrl, lastTransport)

    private fun StoredBrokerSettings.persisted() =
        BrokerSettings(host, port, wsPort, username, password, relayUrl, lastTransport)

    private fun PairingRecord.stored() =
        StoredPairing(
            macId, macName, alias, macIcon, iconOverride, m2p, p2m, caps, pairedAtMs,
            direct, directHosts, directPort, directFixedHost,
        )

    private fun StoredPairing.persisted(): PairingRecord {
        val existing = vault.pairing(macId)
        return PairingRecord(
            macId = macId, macName = macName, alias = alias, macIcon = macIcon, iconOverride = iconOverride,
            phoneId = vault.phoneId(), m2p = m2pKey, p2m = p2mKey, pairedAtMs = pairedAtMs, caps = caps,
            lastEpoch = existing?.lastEpoch, lastRev = existing?.lastRev, lastMarksRev = existing?.lastMarksRev,
            direct = direct, directHosts = directHosts, directPort = directPort, directFixedHost = directFixedHost,
        )
    }

    private fun PendingPairing.persisted() = PairingCandidate(broker.persisted(), record.persisted(), expiresAtMs)

    override fun loadCandidate(): PendingPairing? = vault.candidate?.let {
        PendingPairing(it.broker.stored(), it.record.stored(), it.expiresAtMs)
    }

    override fun saveCandidate(candidate: PendingPairing?) {
        vault.candidate = candidate?.persisted()
    }

    override fun commitPairing(candidate: PendingPairing) = vault.commitPairing(candidate.persisted())
    override fun deleteAllMacData() = localStore.forgetAll()
    override fun loadPushRegistration(): StoredPushRegistration? = vault.push?.let {
        StoredPushRegistration(
            handle = it.handle,
            env = it.env,
            expiresAtSec = it.expiresAt,
            tokenDigest = it.tokenDigest,
            provider = it.provider,
            p256dh = it.p256dh,
            auth = it.auth,
        )
    }

    override fun savePushRegistration(registration: StoredPushRegistration?) {
        val previous = vault.push
        vault.push = registration?.let {
            com.naituw.humaninloop.store.PushRegistration(
                handle = it.handle,
                env = it.env,
                expiresAt = it.expiresAtSec,
                tokenDigest = it.tokenDigest,
                provider = it.provider,
                p256dh = it.p256dh,
                auth = it.auth,
                privateKeyPkcs8 = previous?.privateKeyPkcs8,
            )
        }
    }

    override fun loadBroker(): StoredBrokerSettings? = vault.broker?.stored()
    override fun saveBroker(settings: StoredBrokerSettings?) {
        vault.broker = settings?.persisted()
    }

    override fun loadPairings(): List<StoredPairing> = vault.pairings().map { it.stored() }
    override fun readPairings(): Result<List<StoredPairing>> =
        vault.readPairings().map { records -> records.map { it.stored() } }
    override fun savePairing(record: StoredPairing) = vault.savePairing(record.persisted())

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
            lastPushGeneration = meta.lastPushGeneration,
        )
    }

    override fun saveMacMeta(macId: String, meta: StoredMacMeta) {
        val existing = localStore.meta(macId)
        localStore.saveMeta(
            existing.copy(
                lastEpoch = meta.lastEpoch,
                lastSeenAtMs = meta.lastSeenAtMs,
                marks = meta.marks,
                lastPushGeneration = meta.lastPushGeneration ?: existing.lastPushGeneration,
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

    override fun loadOutbox(): List<StoredOutboxItem> = readOutbox(null)

    override fun loadOutbox(pairedMacIds: Set<String>): List<StoredOutboxItem> = readOutbox(pairedMacIds)

    private fun readOutbox(pairedMacIds: Set<String>?) = localStore.outboxItems().mapNotNull { item ->
        if (pairedMacIds != null && item.macId !in pairedMacIds) {
            localStore.removeOutbox(item.clientMsgId)
            return@mapNotNull null
        }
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
        val saved = localStore.saveOutbox(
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
        if (!saved) throw BackendException.Unavailable("Cannot save submission")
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
            answerSummary = (listOfNotNull(e.confirmChoice, e.confirmInput) + e.answers.mapNotNull { it.text })
                .joinToString(" · ").ifEmpty { null },
            answers = e.answers,
            annotations = e.annotations,
            attachmentAnnotations = e.attachmentAnnotations,
            confirmChoice = e.confirmChoice,
            confirmWireIndex = e.confirmWireIndex,
            confirmInput = e.confirmInput,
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
                answers = entry.answers,
                annotations = entry.annotations,
                attachmentAnnotations = entry.attachmentAnnotations,
                confirmChoice = entry.confirmChoice,
                confirmWireIndex = entry.confirmWireIndex,
                confirmInput = entry.confirmInput,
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
        if (bytesOut > 0 || msgsOut > 0) recordPacket(brokerHost, nowMs, true, bytesOut, bytesOut)
        if (bytesIn > 0 || msgsIn > 0) recordPacket(brokerHost, nowMs, false, bytesIn, bytesIn)
    }

    override fun recordPacket(host: String, nowMs: Long, outbound: Boolean, wireBytes: Long, payloadBytes: Long) {
        localStore.updateTrafficLedger { ledger ->
            ledger.recordLocalTraffic(TrafficRecord.brokerId(host), phoneId(), outbound, wireBytes, payloadBytes, nowMs = nowMs)
        }
    }

    override fun classifyAsset(host: String, nowMs: Long, outbound: Boolean, payloadBytes: Long) {
        localStore.updateTrafficLedger { ledger ->
            ledger.classifyAsset(TrafficRecord.brokerId(host), outbound, payloadBytes, nowMs)
        }
    }

    override fun persistTraffic(): Boolean = localStore.persistTrafficLedger()

    override fun mergeRemoteTraffic(records: List<TrafficRecord>) {
        val groups = records.groupBy { it.broker to it.month }
        localStore.updateTrafficLedger { current ->
            groups.entries.fold(current) { ledger, (key, group) ->
                ledger.merged(group, broker = key.first, month = key.second).first
            }
        }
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
