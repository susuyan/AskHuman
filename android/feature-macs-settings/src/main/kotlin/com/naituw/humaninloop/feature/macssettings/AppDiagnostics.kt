package com.naituw.humaninloop.feature.macssettings

import com.naituw.humaninloop.engine.ConnectionPhase
import com.naituw.humaninloop.engine.EngineState
import com.naituw.humaninloop.engine.MacLink
import com.naituw.humaninloop.engine.PushStatus
import com.naituw.humaninloop.protocol.Wire
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

/**
 * Thread-safe diagnostic ring buffer and sanitized report builder for AskHuman Android.
 * Mirrors `ios/Packages/AskHumanKit/Sources/AHCore/Diagnostics.swift` & `AppDiagnostics.swift`.
 *
 * Security & privacy contract:
 * - Never includes cryptographic keys (`m2p`, `p2m`, `ek`), broker passwords/usernames,
 *   pairing codes (`ahpair1.*`), push tokens/handles, user replies, Agent prose, or local paths.
 * - Records only structural states, counts, protocol versions, timestamps, and redacted event lines.
 */
class AppDiagnostics(
    private val nowMs: () -> Long = { System.currentTimeMillis() },
    private val processStartMs: Long = nowMs(),
    private val zoneId: ZoneId = ZoneId.systemDefault(),
) {
    /** One diagnostic ring-buffer event entry. */
    data class Entry(
        val uptimeSeconds: Double,
        val timestampMs: Long,
        val category: String,
        val text: String,
    )

    private data class Section(
        val title: String,
        var provider: () -> String,
    )

    private val lock = Any()
    private val log = ArrayDeque<Entry>(CAPACITY)
    private var droppedCount: Int = 0
    private val sections = mutableListOf<Section>()

    /** Appends one sanitized diagnostic line into the bounded ring buffer. */
    fun note(category: String, text: String) {
        val at = nowMs()
        val uptime = ((at - processStartMs).coerceAtLeast(0L)) / 1000.0
        val cleanCategory = sanitizeLine(category).take(32).ifEmpty { "app" }
        val cleanText = oneLine(sanitizeLine(text))
        val entry = Entry(
            uptimeSeconds = uptime,
            timestampMs = at,
            category = cleanCategory,
            text = cleanText,
        )
        synchronized(lock) {
            log.addLast(entry)
            while (log.size > CAPACITY) {
                log.removeFirst()
                droppedCount += 1
            }
        }
    }

    /** Returns a snapshot of buffered log entries, oldest first. */
    fun entries(): List<Entry> = synchronized(lock) { log.toList() }

    /** Registers (or replaces in place) a named report section read lazily on [report]. */
    fun register(title: String, provider: () -> String) {
        synchronized(lock) {
            val existing = sections.indexOfFirst { it.title == title }
            if (existing >= 0) {
                sections[existing].provider = provider
            } else {
                sections.add(Section(title = title, provider = provider))
            }
        }
    }

    /** Clears all buffered events (primarily for tests). */
    fun clearEvents() {
        synchronized(lock) {
            log.clear()
            droppedCount = 0
        }
    }

    /**
     * Builds the full plain-text diagnostics snapshot suitable for copying to the clipboard.
     * Every section output is passed through [sanitizeMultiline] so secrets can never leak.
     */
    fun report(
        engine: EngineState? = null,
        extraSections: List<Pair<String, String>> = emptyList(),
        eventLimit: Int = DEFAULT_EVENT_LIMIT,
    ): String {
        val madeMs = nowMs()
        val (registeredSections, keptEntries, dropped) = synchronized(lock) {
            Triple(sections.map { it.title to it.provider }, log.toList(), droppedCount)
        }

        val out = ArrayList<String>(32)
        out.add("AskHuman diagnostics")
        out.add("protocolVersion=${Wire.PROTO}")
        val uptimeSec = ((madeMs - processStartMs).coerceAtLeast(0L)) / 1000.0
        out.add(
            "made ${formatClock(madeMs, includeZone = true)}   " +
                "process started ${formatClock(processStartMs, includeZone = false)}   " +
                "up ${formatDuration(uptimeSec)}",
        )

        if (engine != null) {
            out.add("")
            out.add("## Engine state")
            out.add(sanitizeMultiline(formatEngineSummary(engine)))
        }

        for ((title, body) in extraSections) {
            val cleaned = sanitizeMultiline(body).trim()
            out.add("")
            out.add("## $title")
            out.add(cleaned.ifEmpty { "(nothing to say)" })
        }

        for ((title, provider) in registeredSections) {
            val raw = runCatching { provider() }.getOrElse { "(section error: ${it.javaClass.simpleName})" }
            val cleaned = sanitizeMultiline(raw).trim()
            out.add("")
            out.add("## $title")
            out.add(cleaned.ifEmpty { "(nothing to say)" })
        }

        val safeLimit = eventLimit.coerceAtLeast(0)
        val shown = if (keptEntries.size > safeLimit) {
            keptEntries.subList(keptEntries.size - safeLimit, keptEntries.size)
        } else {
            keptEntries
        }
        val older = dropped + (keptEntries.size - shown.size)
        val olderSuffix = if (older > 0) "; $older older ones are gone" else ""
        out.add("")
        out.add(
            "## Recent events (${shown.size} lines, oldest first$olderSuffix; +seconds since the process started)",
        )
        if (shown.isEmpty()) {
            out.add("(none)")
        } else {
            for (entry in shown) {
                val up = String.format(Locale.US, "%.3f", entry.uptimeSeconds)
                val ts = formatClock(entry.timestampMs, includeZone = false)
                out.add("+$up $ts [${entry.category}] ${entry.text}")
            }
        }
        return out.joinToString("\n")
    }

    fun appReport(
        engine: EngineState,
        appVersion: String,
        demoMode: Boolean,
        backgroundServiceEnabled: Boolean,
        activeRoute: String?,
    ): String {
        val summary = formatEngineSummary(engine, appVersion, demoMode, backgroundServiceEnabled, activeRoute)
        return report(extraSections = listOf("App state" to summary))
    }

    private fun formatClock(epochMs: Long, includeZone: Boolean): String {
        val zdt = Instant.ofEpochMilli(epochMs).atZone(zoneId)
        val time = TIME_FORMATTER.format(zdt)
        if (!includeZone) return time
        val date = DATE_FORMATTER.format(zdt)
        val totalOffsetSec = zdt.offset.totalSeconds
        val sign = if (totalOffsetSec < 0) "-" else "+"
        val absSec = abs(totalOffsetSec)
        val hours = absSec / 3600
        val minutes = (absSec % 3600) / 60
        return String.format(Locale.US, "%s %s UTC%s%02d:%02d", date, time, sign, hours, minutes)
    }

    companion object {
        const val CAPACITY: Int = 500
        const val LINE_LIMIT: Int = 360
        const val DEFAULT_EVENT_LIMIT: Int = 250

        /** Shared process-wide diagnostics sink used by [DeveloperOverlayHost] and [MacsScreen]. */
        val shared: AppDiagnostics = AppDiagnostics()

        private val TIME_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss.SSS", Locale.US)
        private val DATE_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.US)

        // Defense-in-depth redaction patterns ensuring secrets never leak into diagnostics text.
        private val PAIR_CODE_REGEX = Regex("""ahpair1\.[A-Za-z0-9_-]+""")
        private val SECRET_KV_REGEX = Regex(
            pattern = """(?i)\b(password|passwd|pwd|pw|secret|token|handle|m2p|p2m|k_m2p|k_p2m|ek|ts|api_?key|auth(?:orization)?)\b\s*[:=]\s*(?!Bearer\b)("[^"]*"|'[^']*'|\S+)""",
        )
        private val BEARER_REGEX = Regex("""(?i)\bBearer\s+[A-Za-z0-9._~+/=-]+""")
        private val HOME_PATH_REGEX = Regex("""(?:/Users|/home|C:\\Users)[/\\][^\s,;)\]]+""")

        /** Convenience static logger delegating to [shared]. */
        fun note(category: String, text: String) {
            shared.note(category, text)
        }

        /** Formats a compact human-readable duration (`5s`, `1m05s`, `1h02m`). */
        fun formatDuration(seconds: Double): String {
            val total = seconds.toInt().coerceAtLeast(0)
            return when {
                total >= 3600 -> String.format(Locale.US, "%dh%02dm", total / 3600, (total % 3600) / 60)
                total >= 60 -> String.format(Locale.US, "%dm%02ds", total / 60, total % 60)
                else -> "${total}s"
            }
        }

        /** Collapses newlines into ` ⏎ ` and enforces [LINE_LIMIT]. */
        fun oneLine(text: String): String {
            val collapsed = text
                .replace("\r\n", " \u23CE ")
                .replace("\n", " \u23CE ")
                .replace("\r", " \u23CE ")
            return if (collapsed.length > LINE_LIMIT) {
                collapsed.substring(0, LINE_LIMIT - 1) + "\u2026"
            } else {
                collapsed
            }
        }

        /** Redacts any secret tokens, pairing codes, key-value credentials, or user home paths. */
        fun sanitizeLine(text: String): String {
            var cleaned = PAIR_CODE_REGEX.replace(text, "ahpair1.<redacted>")
            cleaned = BEARER_REGEX.replace(cleaned, "Bearer <redacted>")
            cleaned = SECRET_KV_REGEX.replace(cleaned) { match ->
                val key = match.groupValues[1]
                "$key=<redacted>"
            }
            cleaned = HOME_PATH_REGEX.replace(cleaned, "<redacted-path>")
            return cleaned
        }

        /** Applies [sanitizeLine] line-by-line while preserving multiline formatting. */
        fun sanitizeMultiline(text: String): String =
            text.split('\n').joinToString("\n") { sanitizeLine(it) }

        /**
         * Builds a strictly non-identifying structural summary of [engine] (counts, states,
         * transport, flags, and capabilities — never Mac names, IDs, broker credentials, or prompts).
         */
        fun formatEngineSummary(
            engine: EngineState,
            appVersion: String? = null,
            demoMode: Boolean = false,
            backgroundServiceEnabled: Boolean? = null,
            activeRoute: String? = null,
        ): String {
            val lines = mutableListOf<String>()
            if (!appVersion.isNullOrBlank()) {
                lines.add("appVersion=$appVersion mode=${if (demoMode) "demo" else "live"}")
            } else {
                lines.add("mode=${if (demoMode) "demo" else "live"}")
            }
            if (!activeRoute.isNullOrBlank()) {
                lines.add("route=${sanitizeLine(activeRoute)}")
            }
            val phaseLabel = when (val p = engine.phase) {
                ConnectionPhase.Idle -> "idle"
                is ConnectionPhase.Connecting -> "connecting(${p.via})"
                is ConnectionPhase.Connected -> "connected(${p.via})"
                is ConnectionPhase.Backoff -> "backoff"
                is ConnectionPhase.Refused -> "refused"
            }
            lines.add(
                "phase=$phaseLabel sync=${engine.syncStatus.name.lowercase(Locale.ROOT)} " +
                    "brokerConfigured=${engine.brokerHost != null}",
            )
            lines.add(
                "uiForeground=${engine.uiForeground} serviceActive=${engine.serviceActive} " +
                    "bgPref=${backgroundServiceEnabled?.toString() ?: "n/a"} " +
                    "troubleNotice=${engine.troubleNotice} clockSkew=${engine.clockSkew}",
            )
            val pushLabel = when (engine.push) {
                PushStatus.NoToken -> "noToken"
                PushStatus.NoRelay -> "noRelay"
                PushStatus.Registering -> "registering"
                is PushStatus.Registered -> "registered"
                is PushStatus.Failed -> "failed"
            }
            lines.add("push=$pushLabel historyRev=${engine.historyRevision}")
            val onlineMacs = engine.macs.count { it.link == MacLink.ONLINE }
            val awayMacs = engine.macs.count { it.isGlobalAway }
            lines.add("macs=${engine.macs.size} online=$onlineMacs away=$awayMacs")
            for ((idx, mac) in engine.macs.withIndex()) {
                val slotDesc = mac.slot?.let { "active=${it.active},auto=${it.autoActivation}" } ?: "none"
                val capFlags = buildList {
                    if (mac.caps.away) add("away")
                    if (mac.caps.agentMute) add("agentMute")
                    if (mac.caps.todos) add("todos")
                    if (mac.caps.watch) add("watch")
                    if (mac.caps.interject) add("interject")
                    if (mac.caps.newTask) add("task")
                    if (mac.caps.annotations) add("ann")
                    if (mac.caps.trafficUsage) add("traffic")
                    if (mac.caps.sessionMarks) add("marks")
                    if (mac.caps.binary) add("bin")
                }.joinToString(",")
                lines.add(
                    "mac#${idx + 1}: link=${mac.link.name.lowercase(Locale.ROOT)} " +
                        "pending=${mac.pendingCount} slot=($slotDesc) " +
                        "push=${mac.pushStatus ?: "unknown"} caps=[$capFlags]",
                )
            }
            lines.add(
                "inbox=${engine.inbox.size} agents=${engine.agents.size} " +
                    "watches=${engine.watches.size} tasks=${engine.tasks.size}",
            )
            engine.traffic?.let { t ->
                lines.add(
                    "phoneTraffic(${t.month}): in=${TrafficByteFormatter.format(t.bytesIn)} " +
                        "out=${TrafficByteFormatter.format(t.bytesOut)} msgs=${t.totalMsgs}",
                )
            }
            engine.brokerTraffic?.let { bt ->
                lines.add(
                    "brokerTraffic(${bt.month}): devices=${bt.records.size} " +
                        "total=${TrafficByteFormatter.format(bt.totalBytes)} " +
                        "storageIssue=${engine.trafficStorageIssue}",
                )
            }
            return lines.joinToString("\n")
        }
    }
}
