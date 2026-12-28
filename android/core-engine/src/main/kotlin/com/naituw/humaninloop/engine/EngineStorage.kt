package com.naituw.humaninloop.engine

import com.naituw.humaninloop.crypto.Bytes
import com.naituw.humaninloop.protocol.Caps
import com.naituw.humaninloop.protocol.MarkEntry
import com.naituw.humaninloop.protocol.RequestSummary
import com.naituw.humaninloop.protocol.RequestView
import com.naituw.humaninloop.protocol.SessionTitleChange
import com.naituw.humaninloop.protocol.TrafficRecord
import com.naituw.humaninloop.transport.BrokerConfig
import java.io.File

/**
 * Persisted pairing record for one Mac, including its symmetric directional keys.
 */
data class StoredPushRegistration(
    val handle: String,
    val env: String,
    val expiresAtSec: Long,
    val tokenDigest: String,
    val provider: String? = null,
    val p256dh: String? = null,
    val auth: String? = null,
)

data class StoredPairing(
    val macId: String,
    val macName: String,
    val alias: String? = null,
    val macIcon: String? = null,
    val iconOverride: String? = null,
    val m2pKey: ByteArray,
    val p2mKey: ByteArray,
    val caps: Caps,
    val pairedAtMs: Long,
    val direct: Boolean = false,
    val directHosts: List<String> = emptyList(),
    val directPort: Int = 0,
    val directFixedHost: String? = null,
) {
    val displayName: String get() = alias?.takeIf { it.isNotBlank() } ?: macName
    val isDirect: Boolean get() = direct

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is StoredPairing) return false
        return macId == other.macId &&
            macName == other.macName &&
            alias == other.alias &&
            macIcon == other.macIcon &&
            iconOverride == other.iconOverride &&
            m2pKey.contentEquals(other.m2pKey) &&
            p2mKey.contentEquals(other.p2mKey) &&
            caps == other.caps &&
            pairedAtMs == other.pairedAtMs &&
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
        result = 31 * result + m2pKey.contentHashCode()
        result = 31 * result + p2mKey.contentHashCode()
        result = 31 * result + caps.hashCode()
        result = 31 * result + pairedAtMs.hashCode()
        result = 31 * result + direct.hashCode()
        result = 31 * result + directHosts.hashCode()
        result = 31 * result + directPort
        result = 31 * result + (directFixedHost?.hashCode() ?: 0)
        return result
    }
}

/**
 * Broker settings persisted in the secure vault (extends transport [BrokerConfig] with relay URL).
 */
data class StoredBrokerSettings(
    val host: String,
    val port: Int = BrokerConfig.DEFAULT_TLS_PORT,
    val wsPort: Int = BrokerConfig.DEFAULT_WSS_PORT,
    val username: String,
    val password: String,
    val relayUrl: String = "",
    val lastTransport: String? = null,
) {
    fun toBrokerConfig(
        allowPlainLoopback: Boolean = false,
        fastFallbackTimeoutMs: Long = BrokerConfig.DEFAULT_FAST_FALLBACK_TIMEOUT_MS,
        keepAliveSecs: Int = BrokerConfig.DEFAULT_KEEP_ALIVE_SECS,
    ): BrokerConfig = BrokerConfig(
        host = host,
        port = port,
        wsPort = wsPort,
        username = username,
        password = password,
        lastTransport = lastTransport,
        allowPlainLoopback = allowPlainLoopback,
        keepAliveSecs = keepAliveSecs,
        fastFallbackTimeoutMs = fastFallbackTimeoutMs,
    )
}

data class PendingPairing(
    val broker: StoredBrokerSettings,
    val record: StoredPairing,
    val expiresAtMs: Long,
)

/**
 * Per-Mac non-secret metadata persisted across restarts.
 */
data class StoredMacMeta(
    val lastEpoch: String? = null,
    val lastSeenAtMs: Long? = null,
    val marks: List<MarkEntry> = emptyList(),
    val lastPushGeneration: Long? = null,
)

/**
 * Cached pending request persisted across restarts.
 */
data class StoredCachedRequest(
    val macId: String,
    val requestId: String,
    val summary: RequestSummary,
    val view: RequestView? = null,
    val receivedAtMs: Long,
    val unread: Boolean,
) {
    val id: String get() = InboxItem.key(macId, requestId)
}

/**
 * Durable outbox submission persisted so answers/confirmations survive reconnects and restarts
 * under the exact same `clientMsgId` for idempotency.
 */
data class StoredOutboxItem(
    val clientMsgId: String,
    val macId: String,
    val subject: String,
    val kind: Kind,
    val payloadJson: String,
    val action: String? = null,
    val createdAtMs: Long,
    val answerSummary: String? = null,
) {
    val key: SubmissionKey get() = SubmissionKey(macId, subject, clientMsgId)
    enum class Kind { ANSWER, CONFIRM }
}

/**
 * Persistence boundary used by [PhoneEngine].
 * Backed by `:core-store` (`Vault`, `LocalStore`, `AssetCache`, `HtmlBlockCache`, `TrafficLedger`)
 * in production and [InMemoryEngineStorage] in isolated unit tests.
 */
interface EngineStorage : HtmlBlockLookup {
    fun phoneId(): String
    fun loadBroker(): StoredBrokerSettings?
    fun saveBroker(settings: StoredBrokerSettings?)
    fun loadPairings(): List<StoredPairing>
    fun readPairings(): Result<List<StoredPairing>> = Result.success(loadPairings())
    fun savePairing(record: StoredPairing)
    fun deletePairing(macId: String)
    fun clearAllSecrets()
    fun loadCandidate(): PendingPairing? = null
    fun saveCandidate(candidate: PendingPairing?) {
        if (candidate != null) throw BackendException.Unavailable("Pairing storage unavailable")
    }
    fun commitPairing(candidate: PendingPairing) {
        saveBroker(candidate.broker)
        savePairing(candidate.record)
        saveCandidate(null)
    }
    fun deleteAllMacData() {
        (loadPairings().map { it.macId } + loadOutbox().map { it.macId } +
            loadCachedRequests().map { it.macId }).distinct().forEach(::deleteMacData)
        clearHistory()
    }

    fun loadMacMeta(macId: String): StoredMacMeta
    fun saveMacMeta(macId: String, meta: StoredMacMeta)
    fun deleteMacData(macId: String)

    fun loadCachedRequests(): List<StoredCachedRequest>
    fun saveCachedRequest(item: StoredCachedRequest)
    fun deleteCachedRequest(macId: String, requestId: String)

    fun loadOutbox(): List<StoredOutboxItem>
    fun loadOutbox(pairedMacIds: Set<String>): List<StoredOutboxItem> = loadOutbox().filter {
        val paired = it.macId in pairedMacIds
        if (!paired) deleteOutboxItem(it.clientMsgId)
        paired
    }
    fun saveOutboxItem(item: StoredOutboxItem)
    fun deleteOutboxItem(clientMsgId: String)

    fun loadHistory(): List<HistoryEntry>
    fun appendHistory(entry: HistoryEntry)
    fun deleteHistory(id: String)
    fun clearHistory()

    fun loadTitleTimelines(): Map<String, List<SessionTitleChange>>
    fun saveTitleTimeline(macId: String, agentKey: String, changes: List<SessionTitleChange>)

    fun getCachedAsset(macId: String, assetId: String, sha256: String?, preview: Boolean): File?
    fun saveCachedAsset(macId: String, assetId: String, sha256: String?, preview: Boolean, bytes: ByteArray): File
    fun recordHtmlManifest(macId: String, assetId: String, manifestBytes: ByteArray, fileBytes: ByteArray)

    fun recordTraffic(brokerHost: String, nowMs: Long, bytesIn: Long, bytesOut: Long, msgsIn: Long, msgsOut: Long)
    fun recordPacket(host: String, nowMs: Long, outbound: Boolean, wireBytes: Long, payloadBytes: Long) {
        if (outbound) recordTraffic(host, nowMs, 0, wireBytes, 0, 1)
        else recordTraffic(host, nowMs, wireBytes, 0, 1, 0)
    }
    fun classifyAsset(host: String, nowMs: Long, outbound: Boolean, payloadBytes: Long) = Unit
    fun persistTraffic(): Boolean = true
    fun loadPushRegistration(): StoredPushRegistration? = null
    fun savePushRegistration(registration: StoredPushRegistration?) = Unit

    fun mergeRemoteTraffic(records: List<TrafficRecord>)
    fun trafficRecordsForBroker(brokerHost: String, month: String): List<TrafficRecord>
    fun localPhoneTraffic(brokerHost: String, month: String): TrafficStats?
    fun trafficLimitBytes(): Long?
    fun trafficReminderPercent(brokerHost: String, month: String): Int?
}

/**
 * Pure in-memory [EngineStorage] implementation for fast JVM tests and previews.
 */
class InMemoryEngineStorage(
    private val phoneIdValue: String = Bytes.newId(),
    private val tempDir: File = File(System.getProperty("java.io.tmpdir"), "askhuman-engine-$phoneIdValue"),
) : EngineStorage {
    private val lock = Any()
    private var broker: StoredBrokerSettings? = null
    private var pending: PendingPairing? = null
    private val pairings = LinkedHashMap<String, StoredPairing>()
    private val macMeta = HashMap<String, StoredMacMeta>()
    private val cachedRequests = LinkedHashMap<String, StoredCachedRequest>()
    private val outbox = LinkedHashMap<String, StoredOutboxItem>()
    private val history = mutableListOf<HistoryEntry>()
    private val timelines = LinkedHashMap<String, List<SessionTitleChange>>()
    private val assetFiles = HashMap<String, File>()
    private val htmlBlocksByMac = HashMap<String, LinkedHashMap<String, ByteArray>>()
    private val trafficByKey = LinkedHashMap<String, TrafficRecord>()
    private var pushRegistration: StoredPushRegistration? = null

    override fun phoneId(): String = phoneIdValue

    override fun loadBroker(): StoredBrokerSettings? = synchronized(lock) { broker }
    override fun saveBroker(settings: StoredBrokerSettings?) = synchronized(lock) { broker = settings }
    override fun loadPushRegistration(): StoredPushRegistration? = synchronized(lock) { pushRegistration }
    override fun savePushRegistration(registration: StoredPushRegistration?) = synchronized(lock) {
        pushRegistration = registration
    }

    override fun loadCandidate() = synchronized(lock) { pending }
    override fun saveCandidate(candidate: PendingPairing?) = synchronized(lock) { pending = candidate }
    override fun commitPairing(candidate: PendingPairing) = synchronized(lock) {
        super.commitPairing(candidate)
    }
    override fun loadPairings(): List<StoredPairing> = synchronized(lock) { pairings.values.toList() }
    override fun savePairing(record: StoredPairing) = synchronized(lock) { pairings[record.macId] = record }
    override fun deletePairing(macId: String) = synchronized(lock) { pairings.remove(macId); Unit }
    override fun clearAllSecrets() = synchronized(lock) {
        broker = null
        pending = null
        pairings.clear()
    }

    override fun loadMacMeta(macId: String): StoredMacMeta = synchronized(lock) { macMeta[macId] ?: StoredMacMeta() }
    override fun saveMacMeta(macId: String, meta: StoredMacMeta) = synchronized(lock) { macMeta[macId] = meta }
    override fun deleteMacData(macId: String) = synchronized(lock) {
        macMeta.remove(macId)
        history.removeAll { it.macId == macId }
        timelines.keys.removeAll { it.startsWith("$macId|") }
        htmlBlocksByMac.remove(macId)
        cachedRequests.keys.removeAll { it.startsWith("$macId|") }
        outbox.values.removeAll { it.macId == macId }
        Unit
    }

    override fun loadCachedRequests(): List<StoredCachedRequest> = synchronized(lock) { cachedRequests.values.toList() }
    override fun saveCachedRequest(item: StoredCachedRequest) = synchronized(lock) { cachedRequests[item.id] = item }
    override fun deleteCachedRequest(macId: String, requestId: String) = synchronized(lock) {
        cachedRequests.remove(InboxItem.key(macId, requestId))
        Unit
    }

    override fun loadOutbox(): List<StoredOutboxItem> = synchronized(lock) { outbox.values.toList() }
    override fun saveOutboxItem(item: StoredOutboxItem) = synchronized(lock) { outbox[item.clientMsgId] = item }
    override fun deleteOutboxItem(clientMsgId: String) = synchronized(lock) { outbox.remove(clientMsgId); Unit }

    override fun loadHistory(): List<HistoryEntry> = synchronized(lock) { history.toList() }
    override fun appendHistory(entry: HistoryEntry) = synchronized(lock) {
        history.removeAll { it.id == entry.id }
        history.add(0, entry)
        if (history.size > 500) history.subList(500, history.size).clear()
    }
    override fun deleteHistory(id: String) = synchronized(lock) { history.removeAll { it.id == id }; Unit }
    override fun clearHistory() = synchronized(lock) {
        history.clear()
        timelines.clear()
    }

    override fun loadTitleTimelines(): Map<String, List<SessionTitleChange>> = synchronized(lock) { timelines.toMap() }
    override fun saveTitleTimeline(macId: String, agentKey: String, changes: List<SessionTitleChange>) = synchronized(lock) {
        val cleaned = com.naituw.humaninloop.protocol.SessionTitleChange.clean(changes)
        if (cleaned.isNotEmpty()) {
            timelines["$macId|$agentKey"] = cleaned
        }
    }

    override fun getCachedAsset(macId: String, assetId: String, sha256: String?, preview: Boolean): File? = synchronized(lock) {
        val suffix = if (preview) ".preview" else ""
        val byHash = sha256?.let { assetFiles["$it$suffix"] }
        if (byHash != null && byHash.isFile) return byHash
        val byId = assetFiles["$assetId$suffix"]
        if (byId != null && byId.isFile) return byId
        null
    }

    override fun saveCachedAsset(macId: String, assetId: String, sha256: String?, preview: Boolean, bytes: ByteArray): File = synchronized(lock) {
        tempDir.mkdirs()
        val suffix = if (preview) ".preview" else ""
        val key = (sha256 ?: assetId) + suffix
        val file = File(tempDir, key.replace('/', '_'))
        file.writeBytes(bytes)
        assetFiles["$assetId$suffix"] = file
        if (sha256 != null) assetFiles["$sha256$suffix"] = file
        file
    }

    override fun recordHtmlManifest(macId: String, assetId: String, manifestBytes: ByteArray, fileBytes: ByteArray) = synchronized(lock) {
        val blocks = try {
            com.naituw.humaninloop.protocol.HtmlBlock.parseManifest(manifestBytes)
        } catch (_: Exception) {
            return
        }
        val bucket = htmlBlocksByMac.getOrPut(macId) { LinkedHashMap() }
        for (block in blocks) {
            if (block.endExclusive <= fileBytes.size) {
                bucket[Bytes.hex(block.hash)] = fileBytes.copyOfRange(block.start, block.endExclusive)
            }
        }
    }

    override fun reuseBlocks(macId: String, neededDigestsHex: Set<String>): Map<String, ByteArray> = synchronized(lock) {
        val bucket = htmlBlocksByMac[macId] ?: return emptyMap()
        val out = HashMap<String, ByteArray>()
        for (digest in neededDigestsHex) {
            bucket[digest]?.let { out[digest] = it }
        }
        out
    }

    override fun recordTraffic(brokerHost: String, nowMs: Long, bytesIn: Long, bytesOut: Long, msgsIn: Long, msgsOut: Long) = synchronized(lock) {
        val broker = TrafficRecord.brokerId(brokerHost)
        val month = utcMonth(nowMs)
        val key = "$broker|$month|phone|$phoneIdValue"
        val cur = trafficByKey[key] ?: TrafficRecord(
            deviceKind = "phone",
            broker = broker,
            month = month,
            macId = phoneIdValue,
            updatedAt = nowMs,
        )
        trafficByKey[key] = cur.copy(
            bytesIn = cur.bytesIn + bytesIn,
            bytesOut = cur.bytesOut + bytesOut,
            msgsIn = cur.msgsIn + msgsIn,
            msgsOut = cur.msgsOut + msgsOut,
            updatedAt = nowMs,
        )
    }

    override fun mergeRemoteTraffic(records: List<TrafficRecord>) = synchronized(lock) {
        for (rec in records) {
            val existing = trafficByKey[rec.key]
            if (existing == null || rec.updatedAt >= existing.updatedAt) {
                trafficByKey[rec.key] = rec
            }
        }
    }

    override fun trafficRecordsForBroker(brokerHost: String, month: String): List<TrafficRecord> = synchronized(lock) {
        val broker = TrafficRecord.brokerId(brokerHost)
        trafficByKey.values.filter { it.broker == broker && it.month == month }
    }

    override fun localPhoneTraffic(brokerHost: String, month: String): TrafficStats? = synchronized(lock) {
        val broker = TrafficRecord.brokerId(brokerHost)
        val rec = trafficByKey["$broker|$month|phone|$phoneIdValue"] ?: return null
        TrafficStats(
            month = rec.month,
            bytesIn = rec.bytesIn,
            bytesOut = rec.bytesOut,
            msgsIn = rec.msgsIn,
            msgsOut = rec.msgsOut,
        )
    }

    override fun trafficLimitBytes(): Long? = null
    override fun trafficReminderPercent(brokerHost: String, month: String): Int? = null

    private fun utcMonth(nowMs: Long): String {
        val instant = java.time.Instant.ofEpochMilli(nowMs)
        val zdt = instant.atZone(java.time.ZoneOffset.UTC)
        return "%04d-%02d".format(zdt.year, zdt.monthValue)
    }
}
