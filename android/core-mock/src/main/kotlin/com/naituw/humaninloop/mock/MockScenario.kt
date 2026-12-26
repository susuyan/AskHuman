package com.naituw.humaninloop.mock

import com.naituw.humaninloop.protocol.AnnotationItem
import com.naituw.humaninloop.protocol.AnswerDirective
import com.naituw.humaninloop.protocol.AnswerItem
import com.naituw.humaninloop.protocol.AttachmentAnnotationGroup
import com.naituw.humaninloop.protocol.MarkView

/**
 * Built-in deterministic mock scenarios for automated UI tests, previews, and interactive Demo Mode.
 * Mirrors the scenario coverage of `ios/Packages/AskHumanKit/Sources/AHMock/MockBackend.swift`.
 */
enum class MockScenario {
    /** Two paired online Macs (`MacBook Pro` & `Mac Studio`), full mixed inbox, collaboration agents, marks, todos, and history. */
    DEMO,

    /** First-launch empty state with zero paired Macs (drives onboarding and QR pairing flow). */
    EMPTY,

    /** Two paired online Macs with an empty inbox (caught-up state). */
    CAUGHT_UP,

    /** Paired Macs that are currently unreachable/offline (exercises offline notices & "Remove for now"). */
    OFFLINE,

    /** Demo scenario with monthly broker traffic near the quota limit (85% reminder banner). */
    QUOTA,

    /** Demo scenario with a single Markdown showcase request (tables, Mermaid, fenced code, inline images). */
    MARKDOWN,

    /** Demo scenario showcasing a folded Session Page (notes + away report + active question in one row). */
    SESSION_PAGE,

    /** Demo scenario focused on a Confirm request with context grid, styled choices, conditional input, and expiry countdown. */
    CONFIRM,

    /** Demo scenario with notes-only rows supporting swipe "All received". */
    NOTES_ONLY,

    /** Demo scenario highlighting full Agent collaboration lineage (silent child, adopted child, detached child) and starting tasks. */
    AGENTS_COLLAB,

    /** Demo scenario with `MacBook Pro` already in Away mode (global away + muted session + escalated question). */
    AWAY_ON,

    /** Demo scenario showcasing multi-Mac / iCloud todos, collaboration threads, claims, reminders, and `askhuman://todo/` links. */
    TODOS_COLLAB,

    /** Demo scenario showcasing 20+ exchange paginated session history and former-title history search. */
    SESSION_HISTORY,

    /** Demo scenario highlighting Session Marks and per-layer Title Sync across both Macs. */
    MARKS,

    /** Initial connecting/syncing state before Macs settle (exercises loading skeleton rows). */
    SYNCING,

    /** Demo scenario where the second Mac's active slot is held by another device (exercises Slot Takeover). */
    SLOT_TAKEOVER,

    /** Paired Macs running an older protocol version without `todos` / `sessionMarks` / `away` capabilities. */
    OUTDATED,
}

/** Recorded request/confirm submission captured by [MockBackend] for assertions in UI and unit tests. */
data class MockSubmission(
    val macId: String,
    val requestId: String,
    val action: String,
    val answers: List<AnswerItem> = emptyList(),
    val wireIndex: Int? = null,
    val dismiss: Boolean = false,
    val input: String? = null,
    val todoIds: List<String> = emptyList(),
    val directive: AnswerDirective? = null,
    val annotations: List<AnnotationItem> = emptyList(),
    val attachmentAnnotations: List<AttachmentAnnotationGroup> = emptyList(),
    val wake: Boolean = false,
    val clientMsgId: String = "",
)

/** Recorded interjection captured by [MockBackend] for assertions. */
data class MockInterjectRecord(
    val macId: String,
    val agentKey: String,
    val text: String,
    val filesCount: Int,
)

/** Recorded away-mode mutation captured by [MockBackend] for assertions. */
data class MockAwayCall(
    val macId: String,
    val sessionId: String?,
    val setting: String,
    val note: String?,
)

/** Recorded session mark or title edit captured by [MockBackend] for assertions. */
data class MockSessionEditCall(
    val macId: String,
    val agentKey: String,
    val mark: MarkView?,
    val title: String?,
)

/** Recorded session-history page request captured by [MockBackend] for assertions. */
data class MockSessionHistoryCall(
    val macId: String,
    val agentKey: String,
    val beforeMs: Long,
    val beforeId: String?,
    val limit: Int,
)
