package com.naituw.humaninloop.engine

import com.naituw.humaninloop.protocol.Wire

/**
 * Clock abstraction enabling deterministic JVM tests for replay windows, backoff, watch leases,
 * and pairing deadlines.
 */
interface EngineClock {
    /** Wall-clock Unix timestamp in milliseconds. */
    fun nowMs(): Long

    /** Monotonic elapsed time in milliseconds (never goes backward). */
    fun monoMs(): Long
}

object SystemEngineClock : EngineClock {
    override fun nowMs(): Long = System.currentTimeMillis()
    override fun monoMs(): Long = System.nanoTime() / 1_000_000L
}

class TestEngineClock(
    private var currentNowMs: Long = 1_792_900_000_000L,
    private var currentMonoMs: Long = 0L,
) : EngineClock {
    override fun nowMs(): Long = currentNowMs
    override fun monoMs(): Long = currentMonoMs

    fun setNowMs(ms: Long) {
        currentNowMs = ms
    }

    fun advanceBy(deltaMs: Long) {
        require(deltaMs >= 0L) { "deltaMs must be non-negative" }
        currentNowMs += deltaMs
        currentMonoMs += deltaMs
    }
}

/**
 * Per-Mac replay protection and fail-closed message-id deduplication table.
 * Mirrors `AHCore/Dedup.swift` and `Wire.CLOCK_SKEW_MS` / `Wire.DEDUP_WINDOW_*`.
 */
class ReplayTable(
    private val maxCount: Int = Wire.DEDUP_WINDOW_COUNT,
    private val windowMs: Long = Wire.DEDUP_WINDOW_SECS * 1_000L,
    private val clockSkewMs: Long = Wire.CLOCK_SKEW_MS,
) {
    enum class Result {
        ACCEPTED,
        CLOCK_SKEW,
        DUPLICATE,
        INVALID_ID,
        TABLE_FULL,
    }

    private data class Entry(val id: String, val atMs: Long)

    private val order = ArrayDeque<Entry>()
    private val seen = HashSet<String>()

    val size: Int get() = seen.size

    /**
     * Validates timestamp skew (`|msgTsMs - nowMs| <= clockSkewMs`) and inserts [msgId].
     */
    fun checkAndInsert(msgId: String, msgTsMs: Long, nowMs: Long): Result {
        if (msgTsMs !in (nowMs - clockSkewMs)..(nowMs + clockSkewMs)) {
            return Result.CLOCK_SKEW
        }
        return insertId(msgId, nowMs)
    }

    /**
     * Inserts [msgId] into the bounded deduplication window.
     * Fails closed (`TABLE_FULL`) when [maxCount] unexpired entries are already active so flooding
     * cannot evict active ids inside the replay window.
     */
    fun insertId(msgId: String, nowMs: Long): Result {
        if (msgId.isEmpty() || msgId.toByteArray(Charsets.UTF_8).size > 64) {
            return Result.INVALID_ID
        }
        pruneExpired(nowMs)
        if (msgId in seen) return Result.DUPLICATE
        if (seen.size >= maxCount) return Result.TABLE_FULL
        seen.add(msgId)
        order.addLast(Entry(msgId, nowMs))
        return Result.ACCEPTED
    }

    fun clear() {
        order.clear()
        seen.clear()
    }

    private fun pruneExpired(nowMs: Long) {
        while (order.isNotEmpty() && nowMs - order.first().atMs > windowMs) {
            val expired = order.removeFirst()
            seen.remove(expired.id)
        }
    }
}
