package com.naituw.humaninloop.feature.history

import com.naituw.humaninloop.engine.AppUiSnapshot
import com.naituw.humaninloop.engine.HistoryEntry
import com.naituw.humaninloop.engine.HistoryMatch
import com.naituw.humaninloop.engine.HistoryOutcome
import com.naituw.humaninloop.engine.MacState
import com.naituw.humaninloop.engine.previewLine
import com.naituw.humaninloop.markdown.PreviewLine
import com.naituw.humaninloop.protocol.AssetRef
import com.naituw.humaninloop.protocol.AttachmentAnnotationGroup
import com.naituw.humaninloop.protocol.AttachmentAnnotationTarget
import com.naituw.humaninloop.protocol.SessionQuestion
import com.naituw.humaninloop.protocol.TextAttachmentEntry
import com.naituw.humaninloop.protocol.HtmlAnnotationEntry
import com.naituw.humaninloop.protocol.HtmlAnnotationKind
import com.naituw.humaninloop.protocol.ImageMark
import com.naituw.humaninloop.protocol.ImageMarkGeometry
import com.naituw.humaninloop.protocol.InlineAssetStatus
import com.naituw.humaninloop.protocol.PreviewLimits
import com.naituw.humaninloop.protocol.RequestView
import com.naituw.humaninloop.protocol.SessionAttachmentAnnotation
import com.naituw.humaninloop.protocol.SessionExchange
import com.naituw.humaninloop.protocol.SessionHistory
import com.naituw.humaninloop.protocol.SessionTitle
import com.naituw.humaninloop.protocol.Wire
import com.naituw.humaninloop.webview.HtmlAnnotationEntry as WebHtmlAnnotationEntry
import com.naituw.humaninloop.webview.HtmlAnnotationKind as WebHtmlAnnotationKind
import com.naituw.humaninloop.webview.HtmlAreaElement as WebHtmlAreaElement
import com.naituw.humaninloop.webview.HtmlRect as WebHtmlRect
import com.naituw.humaninloop.webview.HtmlViewport as WebHtmlViewport
import com.naituw.humaninloop.webview.ImageMark as WebImageMark
import com.naituw.humaninloop.webview.ImageMarkGeometry as WebImageMarkGeometry
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/**
 * Outcome filter chip options for [HistoryScreen].
 *
 * The five specific filters partition every [HistoryEntry] cleanly so each entry belongs to
 * exactly one outcome category, and [ALL] matches the union of all categories.
 */
enum class HistoryOutcomeFilter {
    ALL,
    ANSWERED,
    CONFIRMED,
    HANDLED_ELSEWHERE,
    EXPIRED,
    CANCELLED;

    fun matches(entry: HistoryEntry): Boolean = when (this) {
        ALL -> true
        ANSWERED -> entry.outcome == HistoryOutcome.ANSWERED && entry.request.confirm == null
        CONFIRMED -> entry.outcome == HistoryOutcome.ANSWERED && entry.request.confirm != null
        HANDLED_ELSEWHERE -> entry.outcome == HistoryOutcome.ANSWERED_ELSEWHERE
        EXPIRED -> entry.outcome == HistoryOutcome.EXPIRED
        CANCELLED -> entry.outcome == HistoryOutcome.CANCELLED
    }
}

/**
 * Active query, Mac, and outcome filter state for [HistoryScreen].
 */
data class HistoryFilterState(
    val query: String = "",
    val macId: String? = null,
    val outcome: HistoryOutcomeFilter = HistoryOutcomeFilter.ALL,
) {
    val trimmedQuery: String get() = query.trim()
    val hasActiveFilters: Boolean get() = macId != null || outcome != HistoryOutcomeFilter.ALL
    val hasQueryOrFilters: Boolean get() = trimmedQuery.isNotEmpty() || hasActiveFilters
}

/**
 * Chronological bucket header for grouped history entries.
 */
enum class HistoryTimeSection {
    TODAY,
    YESTERDAY,
    EARLIER,
}

/**
 * Presentation model for one row in [HistoryScreen].
 */
data class HistoryRowItem(
    val entry: HistoryEntry,
    /** Non-null only when the active search query matched via a previous session title. */
    val matchedFormerTitle: String? = null,
    /** Clean 100-char single-line snippet via [PreviewLine]. */
    val previewLine: String,
    /** Number of attached files / inline file assets carried by the request. */
    val attachmentCount: Int,
) {
    val id: String get() = entry.id
    val sessionTitle: String? get() = SessionTitle.clean(entry.request.sessionTitle)
    val displayTitle: String get() = sessionTitle ?: entry.request.agent.label
    val isNote: Boolean get() = entry.request.ask?.isNote == true
    val isAwayReport: Boolean get() = entry.request.ask?.awayReport == true
    val isConfirmation: Boolean get() = entry.request.confirm != null
}

/**
 * One chronological group rendered in [HistoryScreen].
 */
data class HistorySectionGroup(
    val section: HistoryTimeSection,
    val items: List<HistoryRowItem>,
)

/**
 * Known channel identifiers reported by Mac in [SessionExchange.channel].
 */
enum class SessionChannelKind {
    MAC_POPUP,
    DINGTALK,
    FEISHU,
    TELEGRAM,
    SLACK,
    MOBILE,
    AWAY_MODE,
    MUTE_MODE,
    CUSTOM;

    val isAutomatic: Boolean get() = this == AWAY_MODE || this == MUTE_MODE

    companion object {
        fun fromWire(channel: String): SessionChannelKind = when (channel) {
            "popup" -> MAC_POPUP
            "dingding" -> DINGTALK
            "feishu" -> FEISHU
            "telegram" -> TELEGRAM
            "slack" -> SLACK
            "ios", "mobile" -> MOBILE
            "away" -> AWAY_MODE
            "mute" -> MUTE_MODE
            else -> CUSTOM
        }
    }
}

/**
 * Pictures carried by a historical exchange, ordered identically to iOS `HistoryPictures`:
 * message pictures first, then each question's reply pictures in question order.
 */
data class HistoryPictures(
    val message: List<AssetRef>,
    val replies: List<List<AssetRef>>,
) {
    constructor(exchange: SessionExchange?) : this(
        message = exchange?.pictures.orEmpty(),
        replies = exchange?.qs?.map { it.pictures }.orEmpty(),
    )

    /** Every picture including entries whose file has been pruned on the Mac. */
    val all: List<AssetRef> get() = message + replies.flatten()

    /** Pictures the Mac still holds and that can be opened in the image gallery. */
    val viewable: List<AssetRef> get() = all.filter { !it.gone }

    val isEmpty: Boolean get() = message.isEmpty() && replies.none { it.isNotEmpty() }

    fun repliesOf(questionIndex: Int): List<AssetRef> =
        if (questionIndex in replies.indices) replies[questionIndex] else emptyList()

    companion object {
        /**
         * Resolves pictures from a hydrated [exchange], or falls back to cached/thumbnail-bearing
         * image attachments already present on [request] when offline.
         */
        fun resolve(exchange: SessionExchange?, request: RequestView): HistoryPictures {
            if (exchange != null) return HistoryPictures(exchange)
            val fallbackImages = request.ask?.message?.files
                .orEmpty()
                .filter { it.isImage && (it.thumb != null || it.gone) }
                .distinctBy { it.assetId }
            return HistoryPictures(message = fallbackImages, replies = emptyList())
        }
    }
}

/**
 * Classification for routing read-only attachments in [HistoryAttachmentViewerDialog].
 */
enum class HistoryAttachmentKind {
    IMAGE,
    HTML,
    PDF,
    MARKDOWN,
    DIFF,
    CODE,
    PLAIN_TEXT,
    BINARY;

    fun previewLimitKindOrNull(): PreviewLimits.Kind? = when (this) {
        HTML -> PreviewLimits.Kind.HTML
        MARKDOWN -> PreviewLimits.Kind.MARKDOWN
        DIFF -> PreviewLimits.Kind.DIFF
        CODE, PLAIN_TEXT -> PreviewLimits.Kind.TEXT
        IMAGE, PDF, BINARY -> null
    }

    companion object {
        private val CODE_EXTENSIONS = setOf(
            "kt", "kts", "java", "swift", "rs", "ts", "tsx", "js", "jsx", "mjs", "cjs",
            "py", "rb", "go", "c", "h", "cc", "cpp", "hpp", "m", "mm", "cs", "php",
            "sh", "bash", "zsh", "fish", "sql", "json", "yaml", "yml", "toml", "xml",
            "gradle", "css", "scss", "less", "vue", "svelte", "proto", "dockerfile", "makefile",
        )

        fun detect(asset: AssetRef): HistoryAttachmentKind {
            if (asset.isImage || asset.mime.startsWith("image/", ignoreCase = true)) {
                return IMAGE
            }
            val ext = asset.name.substringAfterLast('.', "").lowercase(Locale.US)
            val mime = asset.mime.lowercase(Locale.US)
            return when {
                mime == "application/pdf" || ext == "pdf" -> PDF
                mime == "text/html" || ext == "html" || ext == "htm" -> HTML
                mime == "text/markdown" || ext == "md" || ext == "markdown" -> MARKDOWN
                mime == "text/x-diff" || mime == "text/x-patch" || ext == "diff" || ext == "patch" -> DIFF
                ext in CODE_EXTENSIONS || mime == "application/json" || mime == "application/xml" ||
                    mime.contains("javascript") || mime.contains("typescript") -> CODE
                mime.startsWith("text/") || ext in setOf("txt", "log", "csv", "tsv", "env", "ini", "cfg", "conf") -> PLAIN_TEXT
                else -> BINARY
            }
        }

        fun languageHint(name: String): String? {
            val ext = name.substringAfterLast('.', "").lowercase(Locale.US)
            return when (ext) {
                "kt", "kts" -> "kotlin"
                "java" -> "java"
                "swift" -> "swift"
                "rs" -> "rust"
                "ts", "tsx" -> "typescript"
                "js", "jsx", "mjs", "cjs" -> "javascript"
                "py" -> "python"
                "rb" -> "ruby"
                "go" -> "go"
                "c", "h" -> "c"
                "cc", "cpp", "hpp" -> "cpp"
                "json" -> "json"
                "yaml", "yml" -> "yaml"
                "toml" -> "toml"
                "xml" -> "xml"
                "html", "htm" -> "html"
                "css", "scss", "less" -> "css"
                "sh", "bash", "zsh" -> "bash"
                "sql" -> "sql"
                "md", "markdown" -> "markdown"
                "diff", "patch" -> "diff"
                else -> ext.takeIf { it.isNotEmpty() && it != name.lowercase(Locale.US) }
            }
        }
    }
}

/**
 * Pure JVM business logic for history search, filtering, chronological grouping, formatting,
 * and annotation conversion — unit-tested without Android framework dependencies.
 */
object HistoryListLogic {

    /**
     * Searches [snapshot] via [AppUiSnapshot.searchHistory] (preserving former-session-title match
     * attribution from [com.naituw.humaninloop.engine.SessionTitleTimeline]), extends direct
     * content matching to full ask/confirm text beyond the 100-char headline, and applies the
     * active Mac and outcome filters.
     */
    fun searchAndFilter(
        snapshot: AppUiSnapshot,
        filter: HistoryFilterState,
    ): List<HistoryMatch> {
        val query = filter.trimmedQuery
        val baseMatches = snapshot.searchHistory(query)
        val merged: List<HistoryMatch> = if (query.isEmpty()) {
            baseMatches
        } else {
            val byId = LinkedHashMap<String, HistoryMatch>(baseMatches.size)
            for (match in baseMatches) {
                val upgraded = if (match.matchedFormerTitle != null && matchesExtendedDirectText(match.entry, query)) {
                    match.copy(matchedFormerTitle = null)
                } else {
                    match
                }
                byId[match.entry.id] = upgraded
            }
            // Preserve original snapshot history ordering while picking up extended body/question hits.
            val ordered = ArrayList<HistoryMatch>(snapshot.history.size)
            for (entry in snapshot.history) {
                val existing = byId[entry.id]
                if (existing != null) {
                    ordered.add(existing)
                } else if (matchesExtendedDirectText(entry, query)) {
                    ordered.add(HistoryMatch(entry = entry, matchedFormerTitle = null))
                }
            }
            ordered
        }

        return merged.filter { match ->
            val entry = match.entry
            if (filter.macId != null && entry.macId != filter.macId) return@filter false
            filter.outcome.matches(entry)
        }
    }

    /**
     * Checks full message, question, option, and confirmation fields for direct text hits beyond
     * the clipped 100-char headline.
     */
    internal fun matchesExtendedDirectText(entry: HistoryEntry, query: String): Boolean {
        val ask = entry.request.ask
        if (ask != null) {
            if (ask.message.text.contains(query, ignoreCase = true)) return true
            for (q in ask.questions) {
                if (q.text.contains(query, ignoreCase = true)) return true
                if (q.options.any { it.text.contains(query, ignoreCase = true) }) return true
            }
        }
        val confirm = entry.request.confirm
        if (confirm != null) {
            if (confirm.title.contains(query, ignoreCase = true)) return true
            if (confirm.detail.summary.contains(query, ignoreCase = true)) return true
            if (confirm.detail.bodyMd.contains(query, ignoreCase = true)) return true
            if (confirm.choices.any { it.label.contains(query, ignoreCase = true) || it.description.contains(query, ignoreCase = true) }) {
                return true
            }
        }
        return false
    }

    /**
     * Maps a [HistoryMatch] to a [HistoryRowItem] with a 100-char [PreviewLine], attachment count,
     * and former-session-title match badge text.
     */
    fun mapRowItem(match: HistoryMatch): HistoryRowItem {
        val entry = match.entry
        val rawHeadline = entry.headline.ifBlank { entry.request.previewLine() }
        val clippedPreview = PreviewLine.make(rawHeadline, max = PreviewLine.MAX_CHARS)
        val attachmentCount = countAttachments(entry.request)
        return HistoryRowItem(
            entry = entry,
            matchedFormerTitle = match.matchedFormerTitle?.takeIf { it.isNotBlank() },
            previewLine = clippedPreview,
            attachmentCount = attachmentCount,
        )
    }

    /**
     * Counts distinct file attachments carried by [request] (explicit message files plus any
     * resolved inline file assets not already counted by asset ID).
     */
    fun countAttachments(request: RequestView): Int {
        val seenIds = HashSet<String>()
        var count = 0
        for (file in request.ask?.message?.files.orEmpty()) {
            if (seenIds.add(file.assetId)) {
                count += 1
            }
        }
        for (inline in request.inlineAssets) {
            val asset = inline.asset
            if (inline.status == InlineAssetStatus.FILE && asset != null) {
                if (seenIds.add(asset.assetId)) {
                    count += 1
                }
            }
        }
        return count
    }

    /**
     * Classifies [timestampMs] into [HistoryTimeSection.TODAY], [HistoryTimeSection.YESTERDAY], or
     * [HistoryTimeSection.EARLIER] relative to [nowMs] in [zoneId].
     */
    fun timeSectionFor(
        timestampMs: Long,
        nowMs: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): HistoryTimeSection {
        val today = Instant.ofEpochMilli(nowMs).atZone(zoneId).toLocalDate()
        val yesterday = today.minusDays(1)
        val date = Instant.ofEpochMilli(timestampMs).atZone(zoneId).toLocalDate()
        return when {
            !date.isBefore(today) -> HistoryTimeSection.TODAY
            date == yesterday -> HistoryTimeSection.YESTERDAY
            else -> HistoryTimeSection.EARLIER
        }
    }

    /**
     * Groups [matches] chronologically into non-empty Today / Yesterday / Earlier sections, with
     * items ordered newest-first inside each section.
     */
    fun groupChronologically(
        matches: List<HistoryMatch>,
        nowMs: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): List<HistorySectionGroup> {
        if (matches.isEmpty()) return emptyList()
        val buckets = LinkedHashMap<HistoryTimeSection, MutableList<HistoryRowItem>>(3).apply {
            put(HistoryTimeSection.TODAY, mutableListOf())
            put(HistoryTimeSection.YESTERDAY, mutableListOf())
            put(HistoryTimeSection.EARLIER, mutableListOf())
        }
        val sorted = matches.sortedByDescending { it.entry.answeredAtMs }
        for (match in sorted) {
            val section = timeSectionFor(match.entry.answeredAtMs, nowMs, zoneId)
            buckets.getValue(section).add(mapRowItem(match))
        }
        return buckets.entries
            .filter { it.value.isNotEmpty() }
            .map { (section, items) -> HistorySectionGroup(section = section, items = items) }
    }

    /**
     * Deduplicated `(macId, macName)` list covering both paired Macs and any Macs referenced by
     * saved history entries.
     */
    fun availableMacs(
        entries: List<HistoryEntry>,
        pairedMacs: List<MacState>,
    ): List<Pair<String, String>> {
        val map = LinkedHashMap<String, String>()
        for (mac in pairedMacs) {
            map[mac.id] = mac.name
        }
        for (entry in entries) {
            if (entry.macId !in map) {
                map[entry.macId] = entry.macName
            }
        }
        return map.entries.map { it.key to it.value }
    }

    /**
     * Formats a compact row timestamp matching iOS `HistoryTimestamp.format`:
     * - Same day: localized short time (`10:58`)
     * - Same year: month and day (`Dec 6`, or localized year/month/day format for Chinese locales)
     * - Earlier year: year, month, and day (`Dec 6, 2025`, or localized equivalent)
     */
    fun formatCompactTimestamp(
        timestampMs: Long,
        nowMs: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
        locale: Locale = Locale.getDefault(),
    ): String {
        val target = Instant.ofEpochMilli(timestampMs).atZone(zoneId)
        val now = Instant.ofEpochMilli(nowMs).atZone(zoneId)
        val isZh = locale.language.equals("zh", ignoreCase = true)
        val formatter = when {
            target.toLocalDate() == now.toLocalDate() ->
                DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale)
            target.year == now.year ->
                DateTimeFormatter.ofPattern(if (isZh) "M月d日" else "MMM d", locale)
            else ->
                DateTimeFormatter.ofPattern(if (isZh) "yyyy年M月d日" else "MMM d, yyyy", locale)
        }
        return target.format(formatter)
    }

    /**
     * Formats a full month/day/time label for detail headers and title history captions.
     */
    fun formatDetailDateTime(
        timestampMs: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
        locale: Locale = Locale.getDefault(),
    ): String {
        val target = Instant.ofEpochMilli(timestampMs).atZone(zoneId)
        val isZh = locale.language.equals("zh", ignoreCase = true)
        val pattern = if (isZh) "M月d日 HH:mm" else "MMM d, HH:mm"
        return target.format(DateTimeFormatter.ofPattern(pattern, locale))
    }

    fun namesLeftAfterPictures(
        files: List<AssetRef>,
        shown: List<AssetRef>,
        hydrated: Boolean = false,
    ): List<AssetRef> {
        val visible = shown.mapTo(mutableSetOf()) { it.assetId }
        // The Mac assigns different IDs to history pictures, in original image order.
        var remaining = if (hydrated) shown.size else 0
        return files.filter { file ->
            if (file.isImage && remaining > 0) {
                remaining--
                false
            } else visible.add(file.assetId)
        }
    }

    /**
     * Compact model display string matching iOS `TaskTexts.compactModel`.
     */
    fun formatCompactModel(model: String?, reasoning: String?): String? {
        val cleanModel = model?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val cleanEffort = reasoning?.trim()?.takeIf { it.isNotEmpty() }
            ?.replaceFirstChar { it.titlecase(Locale.US) }
        return if (cleanEffort != null) "$cleanModel ($cleanEffort)" else cleanModel
    }

    /**
     * Compact token count formatter matching iOS `TaskTexts.tokenCount` (`56.0k`, `1.2M`).
     */
    fun formatTokenCount(tokens: Long): String = when {
        tokens >= 1_000_000L -> String.format(Locale.US, "%.1fM", tokens / 1_000_000.0)
        tokens >= 1_000L -> String.format(Locale.US, "%.1fk", tokens / 1_000.0)
        else -> tokens.toString()
    }

    /**
     * Extracts the session ID portion from a composite `agentKey` (`<kind>:<sessionId>`).
     */
    fun extractSessionId(agentKey: String?): String? {
        val trimmed = agentKey?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val idx = trimmed.indexOf(':')
        return if (idx >= 0 && idx + 1 < trimmed.length) {
            trimmed.substring(idx + 1)
        } else {
            trimmed
        }
    }

    /**
     * Formats a human-readable byte size (`512 B`, `14.2 KB`, `2.4 MB`).
     */
    fun formatByteSize(bytes: Long): String {
        if (bytes < 1024L) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
        val mb = kb / 1024.0
        return String.format(Locale.US, "%.1f MB", mb)
    }

    /**
     * Maps protocol [ImageMark] instances from [SessionAttachmentAnnotation] to `:core-webview`
     * read-only overlay marks indexed by `pictureId`.
     */
    fun readonlyWebImageMarksByAssetId(
        groups: List<SessionAttachmentAnnotation>,
    ): Map<String, List<WebImageMark>> {
        val map = LinkedHashMap<String, List<WebImageMark>>()
        for (group in groups) {
            if (group.kind != "image" || group.blockIndex != null) continue
            val pictureId = group.pictureId?.takeIf { it.isNotBlank() } ?: continue
            if (group.marks.isEmpty()) continue
            map[pictureId] = group.marks.map { it.toWebImageMark() }
        }
        return map
    }

    /**
     * Maps protocol [HtmlAnnotationEntry] instances from [SessionAttachmentAnnotation] to
     * `:core-webview` read-only HTML annotation entries indexed by inline HTML `blockIndex`.
     */
    fun readonlyWebHtmlEntriesByBlockIndex(
        groups: List<SessionAttachmentAnnotation>,
    ): Map<Int, List<WebHtmlAnnotationEntry>> {
        val map = LinkedHashMap<Int, List<WebHtmlAnnotationEntry>>()
        for (group in groups) {
            if (group.kind != "html" || group.pictureId != null) continue
            val blockIdx = group.blockIndex ?: continue
            if (group.htmlEntries.isEmpty()) continue
            val vp = group.viewport?.let { WebHtmlViewport(it.width, it.height) }
            map[blockIdx] = group.htmlEntries.map { it.toWebHtmlAnnotationEntry(vp) }
        }
        return map
    }

    /**
     * Counts all recorded annotations (message notes + attachment text/image/HTML entries).
     */
    fun totalAnnotationCount(exchange: SessionExchange?): Int {
        if (exchange == null) return 0
        val attachmentCount = exchange.attachmentAnnotations.sumOf { group ->
            when (group.kind) {
                "text" -> group.entries.size
                "html" -> group.htmlEntries.size
                else -> group.marks.size
            }
        }
        return exchange.notes.toInt() + attachmentCount
    }

    fun ImageMark.toWebImageMark(): WebImageMark = WebImageMark(
        number = number,
        geometry = when (val g = geometry) {
            is ImageMarkGeometry.Box -> WebImageMarkGeometry.Box(g.x, g.y, g.w, g.h)
            is ImageMarkGeometry.Arrow -> WebImageMarkGeometry.Arrow(g.x1, g.y1, g.x2, g.y2)
            is ImageMarkGeometry.Pin -> WebImageMarkGeometry.Pin(g.x, g.y)
        },
        note = note,
    )

    fun HtmlAnnotationEntry.toWebHtmlAnnotationEntry(viewport: WebHtmlViewport? = null): WebHtmlAnnotationEntry =
        WebHtmlAnnotationEntry(
            number = number,
            payload = when (val p = payload) {
                is HtmlAnnotationKind.Element -> WebHtmlAnnotationKind.Element(
                    label = p.label,
                    selector = p.selector,
                    htmlSnippet = p.htmlSnippet,
                    bbox = WebHtmlRect(p.bbox.x, p.bbox.y, p.bbox.w, p.bbox.h),
                )
                is HtmlAnnotationKind.Area -> WebHtmlAnnotationKind.Area(
                    bbox = WebHtmlRect(p.bbox.x, p.bbox.y, p.bbox.w, p.bbox.h),
                    container = p.container,
                    elements = p.elements.map { WebHtmlAreaElement(it.label, it.selector) },
                    totalElements = p.totalElements,
                )
                is HtmlAnnotationKind.Text -> WebHtmlAnnotationKind.Text(
                    quote = p.quote,
                    prefix = p.prefix,
                    suffix = p.suffix,
                    label = p.label,
                    selector = p.selector,
                    bbox = p.bbox?.let { WebHtmlRect(it.x, it.y, it.w, it.h) },
                )
            },
            note = note,
            viewport = viewport,
        )
}

/**
 * Pure Kotlin pagination state machine for [SessionHistorySheet] / [SessionHistoryView].
 *
 * Fetches [Wire.SESSION_HISTORY_PAGE] (8) exchanges per page via `(beforeMs, beforeId, limit)`,
 * deduplicates across page boundaries, and tracks cursor progression cleanly.
 */
data class SessionHistoryPageState(
    val items: List<SessionExchange> = emptyList(),
    val isLoading: Boolean = false,
    val reachedStart: Boolean = false,
    val errorMessage: String? = null,
    val hasLoadedOnce: Boolean = false,
) {
    /**
     * Computes `(beforeMs, beforeId)` for the next older page fetch.
     */
    fun nextCursor(initialBeforeMs: Long): Pair<Long, String?> {
        val oldest = items.minWithOrNull(compareBy<SessionExchange> { it.at }.thenBy { it.id })
        return if (oldest != null) oldest.at to oldest.id else initialBeforeMs to null
    }

    /**
     * Merges a newly fetched [page] into [items], deduplicating by [SessionExchange.id] and
     * ordering newest-first for top-to-bottom browsing (or reversed when rendered oldest-first).
     */
    fun mergePage(page: SessionHistory): SessionHistoryPageState {
        val byId = LinkedHashMap<String, SessionExchange>(items.size + page.items.size)
        for (existing in items) {
            byId[existing.id] = existing
        }
        for (incoming in page.items) {
            byId[incoming.id] = incoming
        }
        val ordered = byId.values.sortedWith(
            compareByDescending<SessionExchange> { it.at }.thenByDescending { it.id },
        )
        return copy(
            items = ordered,
            isLoading = false,
            reachedStart = !page.more,
            errorMessage = null,
            hasLoadedOnce = true,
        )
    }

    /**
     * Replaces one exchange with a freshly hydrated copy from `backend.sessionExchange`.
     */
    fun replaceExchange(hydrated: SessionExchange): SessionHistoryPageState {
        val updated = items.map { if (it.id == hydrated.id) hydrated else it }
        return copy(items = updated)
    }

    companion object {
        const val PAGE_SIZE: Int = Wire.SESSION_HISTORY_PAGE
    }
}

internal data class ConfirmReplay(val wireIndex: Int?, val label: String?, val note: String?)

internal fun HistoryEntry.confirmReplay(): ConfirmReplay {
    val choices = request.confirm?.choices.orEmpty()
    val choice = if (confirmWireIndex != null) {
        choices.singleOrNull { it.wireIndex == confirmWireIndex }
    } else {
        choices.singleOrNull { it.label == confirmChoice }
    }
    // Legacy summaries have no reliable boundary between the decision and the user's note.
    val label = choice?.label ?: confirmChoice ?: confirmWireIndex?.let { "#$it" }
    val note = confirmInput ?: answerSummary?.takeIf { label == null }
    return ConfirmReplay(confirmWireIndex ?: choice?.wireIndex, label, note?.takeIf { it.isNotBlank() })
}

internal val SessionQuestion.hasAnswer: Boolean
    get() = selected.isNotEmpty() || !input.isNullOrBlank() || pictures.isNotEmpty() || files > 0 || images > 0

internal fun HistoryEntry.replyAt(index: Int, exchange: SessionExchange?): SessionQuestion {
    val remote = exchange?.qs?.getOrNull(index)
    val question = requireNotNull(request.ask).questions[index]
    val answer = answers.firstOrNull { it.q == index }
    val selected = answer?.sel?.mapNotNull { question.options.getOrNull(it)?.text }
        ?: remote?.selected.orEmpty()
    val legacy = if (exchange == null && answers.isEmpty() && request.ask?.questions?.size == 1) answerSummary else null
    return SessionQuestion(
        text = question.text,
        selected = selected,
        input = answer?.text ?: remote?.input ?: legacy,
        images = maxOf(remote?.images ?: 0L, answer?.images.orEmpty().size.toLong()),
        files = maxOf(remote?.files ?: 0L, answer?.files.orEmpty().size.toLong()),
        pictures = remote?.pictures.orEmpty(),
    )
}

internal fun HistoryEntry.fileNotes(assetId: String): List<TextAttachmentEntry> =
    attachmentAnnotations.filterIsInstance<AttachmentAnnotationGroup.Text>()
        .filter { (it.target as? AttachmentAnnotationTarget.Attachment)?.assetId == assetId && assetId.isNotBlank() }
        .flatMap { it.entries }

internal fun HistoryEntry.fileHtmlNotes(assetId: String): List<WebHtmlAnnotationEntry> =
    attachmentAnnotations.filterIsInstance<AttachmentAnnotationGroup.Html>()
        .filter { (it.target as? AttachmentAnnotationTarget.Attachment)?.assetId == assetId && assetId.isNotBlank() }
        .flatMap { group ->
            val viewport = group.viewport?.let { WebHtmlViewport(it.width, it.height) }
            group.entries.map { with(HistoryListLogic) { it.toWebHtmlAnnotationEntry(viewport) } }
        }
