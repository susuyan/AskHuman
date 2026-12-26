@file:OptIn(ExperimentalSerializationApi::class)

package com.naituw.humaninloop.store

import com.naituw.humaninloop.protocol.SessionTitleChange
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import java.io.File
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

@Serializable
internal data class SavedTitleTimeline(
    val key: String,
    val macId: String,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val savedAtMs: Long,
    val changes: List<SessionTitleChange>,
)

/**
 * Non-secret local disk store under [root]: request inbox cache, per-Mac snapshot metadata,
 * durable outbox, local history (500 entries / 90 days), title timelines (300 sessions / 90 days),
 * user preferences, traffic ledger, [drafts], and [assets].
 *
 * All files are written atomically and degrade gracefully on corruption; losing this directory
 * never loses a pairing (secrets live strictly in [Vault]).
 * Mirrors `ios/Packages/AskHumanKit/Sources/AHStore/LocalStore.swift`.
 */
class LocalStore(
    val root: File,
    assetCacheMaxBytes: Long = AssetCache.DEFAULT_MAX_BYTES,
) {
    companion object {
        const val HISTORY_LIMIT: Int = 500
        const val HISTORY_MAX_AGE_MS: Long = 90L * 24L * 3600L * 1000L
        const val TITLE_TIMELINE_LIMIT: Int = 300

        /** Key under which a session's title history is stored: `"$macId|$agentKey"`. */
        fun titleTimelineKey(macId: String, agentKey: String): String = "$macId|$agentKey"

        internal fun pruneHistory(entries: List<HistoryEntry>, nowMs: Long): List<HistoryEntry> =
            entries
                .filter { nowMs - it.finishedAtMs <= HISTORY_MAX_AGE_MS }
                .sortedByDescending { it.finishedAtMs }
                .take(HISTORY_LIMIT)

        internal fun pruneTitleTimelines(saved: List<SavedTitleTimeline>, nowMs: Long): List<SavedTitleTimeline> =
            saved
                .filter { nowMs - it.savedAtMs <= HISTORY_MAX_AGE_MS }
                .sortedByDescending { it.savedAtMs }
                .take(TITLE_TIMELINE_LIMIT)
    }

    val drafts: DraftStore = DraftStore(root)
    val assets: AssetCache = AssetCache(File(root, "assets"), maxBytes = assetCacheMaxBytes)

    private val requests = JsonDirectory(File(root, "requests"), CachedRequest.serializer())
    private val outbox = JsonDirectory(File(root, "outbox"), OutboxItem.serializer())
    private val metas = JsonDirectory(File(root, "macs"), MacMeta.serializer())
    private val historyFile = JsonFile(File(root, "history.json"), ListSerializer(HistoryEntry.serializer()))
    private val titleTimelinesFile = JsonFile(
        File(root, "title-timelines.json"),
        ListSerializer(SavedTitleTimeline.serializer()),
    )
    private val preferencesFile = JsonFile(File(root, "preferences.json"), AppPreferences.serializer())
    private val trafficFile = JsonFile(File(root, "traffic.json"), TrafficStats.serializer())
    private val trafficLedgerFile = JsonFile(File(root, "traffic-ledger.json"), TrafficLedger.serializer())
    private val phoneTrafficFile = JsonFile(
        File(root, "phone-traffic.json"),
        MapSerializer(String.serializer(), TrafficStats.serializer()),
    )

    private val lock = ReentrantLock()
    private var cachedHistory: List<HistoryEntry>? = null
    private var cachedTitleTimelines: List<SavedTitleTimeline>? = null
    private var cachedPreferences: AppPreferences? = null
    private var cachedTrafficLedger: TrafficLedger? = null

    // ---- Request cache ----

    fun cachedRequests(): List<CachedRequest> = requests.all()

    fun cachedRequest(macId: String, requestId: String): CachedRequest? =
        requests.load(CachedRequest.key(macId, requestId))

    fun saveRequest(item: CachedRequest): Boolean = requests.save(item, item.id)

    fun removeRequest(macId: String, requestId: String) {
        requests.remove(CachedRequest.key(macId, requestId))
    }

    fun clearRequests(macId: String) {
        for (item in requests.all()) {
            if (item.macId == macId) {
                removeRequest(item.macId, item.requestId)
            }
        }
    }

    // ---- Draft convenience delegations ----

    fun hasDraft(key: String): Boolean = drafts.hasDraft(key)
    fun draft(key: String): Draft? = drafts.draft(key)
    fun saveDraft(draft: Draft, key: String) = drafts.saveDraft(draft, key)
    fun saveDraftInBackground(draft: Draft, key: String) = drafts.saveDraftInBackground(draft, key)
    fun removeDraft(key: String) = drafts.removeDraft(key)
    fun removeDraftInBackground(key: String) = drafts.removeDraftInBackground(key)
    fun flushDrafts() = drafts.flush()
    fun draftFiles(key: String): File = drafts.draftFiles(key)

    // ---- Outbox ----

    fun outboxItems(): List<OutboxItem> = outbox.all().sortedBy { it.createdAtMs }

    fun saveOutbox(item: OutboxItem): Boolean = outbox.save(item, item.clientMsgId)

    fun removeOutbox(clientMsgId: String) {
        outbox.remove(clientMsgId)
    }

    // ---- Per-Mac snapshot & metadata ----

    fun meta(macId: String): MacMeta = metas.load(macId) ?: MacMeta()

    fun saveMeta(meta: MacMeta, macId: String): Boolean = metas.save(meta, macId)

    /** Removes all per-Mac cached state (requests, outbox, meta, history, title timelines, drafts, HTML index). */
    fun forget(macId: String) {
        clearRequests(macId)
        for (item in outbox.all()) {
            if (item.macId == macId) removeOutbox(item.clientMsgId)
        }
        metas.remove(macId)
        drafts.forgetMac(macId)
        assets.htmlBlockCache(macId).clear()
        lock.withLock {
            val current = cachedHistory ?: historyFile.load().orEmpty()
            val kept = current.filter { it.macId != macId }
            check(historyFile.save(kept)) { "Cannot remove Mac history" }
            cachedHistory = kept
        }
        removeTitleTimelines { it.macId == macId }
        lock.withLock {
            val current = cachedPreferences ?: preferencesFile.load() ?: AppPreferences()
            if (macId in current.lastTaskWorkspaces) {
                val updated = current.copy(lastTaskWorkspaces = current.lastTaskWorkspaces - macId)
                cachedPreferences = updated
                preferencesFile.save(updated)
            }
        }
    }

    /** Clear private Mac data and keep preferences and traffic counters. */
    fun forgetAll() {
        drafts.forgetAll()
        for (dir in listOf(requests.directory, outbox.directory, metas.directory, assets.directory)) {
            check(!dir.exists() || dir.deleteRecursively()) { "Cannot remove Mac data" }
        }
        lock.withLock {
            java.nio.file.Files.deleteIfExists(historyFile.file.toPath())
            java.nio.file.Files.deleteIfExists(titleTimelinesFile.file.toPath())
            cachedHistory = emptyList()
            cachedTitleTimelines = emptyList()
            val current = cachedPreferences ?: preferencesFile.load() ?: AppPreferences()
            if (current.lastTaskWorkspaces.isNotEmpty()) {
                val updated = current.copy(lastTaskWorkspaces = emptyMap())
                cachedPreferences = updated
                preferencesFile.save(updated)
            }
        }
    }

    // ---- History ----

    fun history(): List<HistoryEntry> = lock.withLock {
        cachedHistory?.let { return it }
        val loaded = historyFile.load().orEmpty().sortedByDescending { it.finishedAtMs }
        cachedHistory = loaded
        loaded
    }

    fun appendHistory(entry: HistoryEntry, nowMs: Long = System.currentTimeMillis()) {
        val snapshot = lock.withLock {
            val all = (cachedHistory ?: historyFile.load().orEmpty())
                .filter { it.id != entry.id } + entry
            val pruned = pruneHistory(all, nowMs)
            cachedHistory = pruned
            pruned
        }
        historyFile.save(snapshot)
    }

    fun removeHistory(id: String) {
        val snapshot = lock.withLock {
            val kept = (cachedHistory ?: historyFile.load().orEmpty()).filter { it.id != id }
            cachedHistory = kept
            kept
        }
        historyFile.save(snapshot)
    }

    fun clearHistory() {
        lock.withLock {
            cachedHistory = emptyList()
            historyFile.save(emptyList())
        }
        removeTitleTimelines { true }
    }

    // ---- Title timelines ----

    fun titleTimelines(): Map<String, List<SessionTitleChange>> = lock.withLock {
        val saved = loadedTitleTimelinesLocked()
        val map = LinkedHashMap<String, List<SessionTitleChange>>(saved.size)
        for (entry in saved) {
            map.putIfAbsent(entry.key, entry.changes)
        }
        map
    }

    /**
     * Replaces one session's title history; returns `true` only if the timeline actually changed
     * (so repeated pages skip unnecessary writes).
     */
    fun saveTitleTimeline(
        changes: List<SessionTitleChange>,
        macId: String,
        agentKey: String,
        nowMs: Long = System.currentTimeMillis(),
    ): Boolean {
        val key = titleTimelineKey(macId, agentKey)
        val snapshot = lock.withLock {
            val saved = loadedTitleTimelinesLocked().toMutableList()
            val existing = saved.firstOrNull { it.key == key }
            if (existing != null && existing.changes == changes) return false
            saved.removeAll { it.key == key }
            saved.add(SavedTitleTimeline(key = key, macId = macId, savedAtMs = nowMs, changes = changes))
            val kept = pruneTitleTimelines(saved, nowMs)
            cachedTitleTimelines = kept
            kept
        }
        titleTimelinesFile.save(snapshot)
        return true
    }

    private fun removeTitleTimelines(drop: (SavedTitleTimeline) -> Boolean) = lock.withLock {
        val saved = loadedTitleTimelinesLocked()
        val kept = saved.filterNot(drop)
        if (kept.size == saved.size) return@withLock
        if (kept.isEmpty()) titleTimelinesFile.remove() else check(titleTimelinesFile.save(kept)) {
            "Cannot remove title timelines"
        }
        cachedTitleTimelines = kept
    }

    private fun loadedTitleTimelinesLocked(): List<SavedTitleTimeline> {
        cachedTitleTimelines?.let { return it }
        val loaded = titleTimelinesFile.load().orEmpty()
        cachedTitleTimelines = loaded
        return loaded
    }

    // ---- App preferences ----

    fun preferences(): AppPreferences = lock.withLock {
        cachedPreferences?.let { return it }
        val loaded = preferencesFile.load() ?: AppPreferences()
        cachedPreferences = loaded
        loaded
    }

    fun savePreferences(preferences: AppPreferences): Boolean = lock.withLock {
        cachedPreferences = preferences
        preferencesFile.save(preferences)
    }

    fun updatePreferences(transform: (AppPreferences) -> AppPreferences): AppPreferences = lock.withLock {
        val updated = transform(cachedPreferences ?: preferencesFile.load() ?: AppPreferences())
        cachedPreferences = updated
        preferencesFile.save(updated)
        updated
    }

    // ---- Traffic ----

    fun traffic(month: String, broker: String? = null, phoneId: String? = null): TrafficStats = lock.withLock {
        if (broker != null) {
            val ledger = cachedTrafficLedger ?: trafficLedgerFile.load()?.also { cachedTrafficLedger = it }
            val owner = phoneId ?: ledger?.localPhoneId
            if (ledger != null && owner != null) {
                val rec = ledger.records.firstOrNull {
                    it.broker == broker && it.month == month && it.kind == "phone" && it.macId == owner
                }
                if (rec != null) {
                    return TrafficStats(
                        month = month,
                        sentBytes = rec.bytesOut,
                        receivedBytes = rec.bytesIn,
                        sentMessages = rec.msgsOut,
                        receivedMessages = rec.msgsIn,
                    )
                }
            }
            if (phoneId != null && ledger?.localPhoneId != null && ledger.localPhoneId != phoneId) {
                return TrafficStats(month = month)
            }
            val saved = phoneTrafficFile.load().orEmpty()
            saved["$broker|$month"]?.let { return it }
            if (saved.isNotEmpty()) return TrafficStats(month = month)
        }
        val legacy = trafficFile.load()
        if (legacy != null && legacy.month == month) return legacy
        TrafficStats(month = month)
    }

    fun saveTraffic(stats: TrafficStats, broker: String? = null): Boolean = lock.withLock {
        if (broker == null) return trafficFile.save(stats)
        val saved = phoneTrafficFile.load().orEmpty().toMutableMap()
        saved["$broker|${stats.month}"] = stats
        phoneTrafficFile.save(saved)
    }

    fun trafficLedger(): TrafficLedger = lock.withLock {
        cachedTrafficLedger?.let { return it }
        val loaded = trafficLedgerFile.load() ?: TrafficLedger()
        cachedTrafficLedger = loaded
        loaded
    }

    /** Updates the in-memory traffic ledger without fsyncing on every single MQTT packet. */
    fun setTrafficLedgerInMemory(ledger: TrafficLedger) = lock.withLock {
        cachedTrafficLedger = ledger
    }

    fun updateTrafficLedger(update: (TrafficLedger) -> TrafficLedger) = lock.withLock {
        cachedTrafficLedger = update(trafficLedger())
    }

    fun persistTrafficLedger(): Boolean = trafficLedgerFile.save(trafficLedger())

    fun saveTrafficLedger(ledger: TrafficLedger): Boolean = lock.withLock {
        cachedTrafficLedger = ledger
        trafficLedgerFile.save(ledger)
    }
}
