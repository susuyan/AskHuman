package com.naituw.humaninloop.mock

import com.naituw.humaninloop.crypto.AhCrypto
import com.naituw.humaninloop.crypto.Bytes
import com.naituw.humaninloop.engine.AgentItem
import com.naituw.humaninloop.engine.BrokerTraffic
import com.naituw.humaninloop.engine.HistoryEntry
import com.naituw.humaninloop.engine.HistoryOutcome
import com.naituw.humaninloop.engine.InboxItem
import com.naituw.humaninloop.engine.MacLink
import com.naituw.humaninloop.engine.MacState
import com.naituw.humaninloop.engine.RequestState
import com.naituw.humaninloop.engine.TaskProgress
import com.naituw.humaninloop.engine.TrafficStats
import com.naituw.humaninloop.engine.WatchFrameData
import com.naituw.humaninloop.engine.WatchLatestText
import com.naituw.humaninloop.engine.WatchStep
import com.naituw.humaninloop.engine.WatchTodo
import com.naituw.humaninloop.engine.previewLine
import com.naituw.humaninloop.protocol.AgentOption
import com.naituw.humaninloop.protocol.AgentRef
import com.naituw.humaninloop.protocol.AgentTurnResult
import com.naituw.humaninloop.protocol.AgentView
import com.naituw.humaninloop.protocol.AskView
import com.naituw.humaninloop.protocol.AssetRef
import com.naituw.humaninloop.protocol.AwayGlobal
import com.naituw.humaninloop.protocol.AwaySession
import com.naituw.humaninloop.protocol.AwayState
import com.naituw.humaninloop.protocol.CanInterject
import com.naituw.humaninloop.protocol.Caps
import com.naituw.humaninloop.protocol.ConfirmChoiceView
import com.naituw.humaninloop.protocol.ConfirmDetailView
import com.naituw.humaninloop.protocol.ConfirmFieldView
import com.naituw.humaninloop.protocol.ConfirmInputView
import com.naituw.humaninloop.protocol.ConfirmView
import com.naituw.humaninloop.protocol.ContextUsageView
import com.naituw.humaninloop.protocol.DefaultModel
import com.naituw.humaninloop.protocol.DeviceIcon
import com.naituw.humaninloop.protocol.MarkBook
import com.naituw.humaninloop.protocol.MarkEntry
import com.naituw.humaninloop.protocol.MessageView
import com.naituw.humaninloop.protocol.ModelOption
import com.naituw.humaninloop.protocol.OptionView
import com.naituw.humaninloop.protocol.PairCode
import com.naituw.humaninloop.protocol.ProjectRef
import com.naituw.humaninloop.protocol.ProjectTodos
import com.naituw.humaninloop.protocol.QuestionView
import com.naituw.humaninloop.protocol.RefView
import com.naituw.humaninloop.protocol.RequestSessionInfo
import com.naituw.humaninloop.protocol.RequestSummary
import com.naituw.humaninloop.protocol.RequestView
import com.naituw.humaninloop.protocol.SessionAttachmentAnnotation
import com.naituw.humaninloop.protocol.SessionExchange
import com.naituw.humaninloop.protocol.SessionNoteReply
import com.naituw.humaninloop.protocol.SessionNoteReplyDelivery
import com.naituw.humaninloop.protocol.SessionQuestion
import com.naituw.humaninloop.protocol.SessionTextAnnotation
import com.naituw.humaninloop.protocol.SessionTitleChange
import com.naituw.humaninloop.protocol.SkillDeliveryMode
import com.naituw.humaninloop.protocol.SkillOption
import com.naituw.humaninloop.protocol.SkillScope
import com.naituw.humaninloop.protocol.SlotInfo
import com.naituw.humaninloop.protocol.TaskOptions
import com.naituw.humaninloop.protocol.TaskSkills
import com.naituw.humaninloop.protocol.TaskSpeed
import com.naituw.humaninloop.protocol.TodoDoneItem
import com.naituw.humaninloop.protocol.TodoItem
import com.naituw.humaninloop.protocol.TodoOption
import com.naituw.humaninloop.protocol.TodoProjectRow
import com.naituw.humaninloop.protocol.TodoSyncDevice
import com.naituw.humaninloop.protocol.TodoSyncInfo
import com.naituw.humaninloop.protocol.TodoThreadAnswer
import com.naituw.humaninloop.protocol.TodoThreadEntry
import com.naituw.humaninloop.protocol.TodoThreadOption
import com.naituw.humaninloop.protocol.TrafficRecord
import com.naituw.humaninloop.protocol.Wire
import com.naituw.humaninloop.protocol.WorkspaceOption
import java.time.Instant
import java.time.ZoneOffset

/**
 * Overlay metadata for todo collaboration (claim, reminder flag, agent completion, and thread).
 */
data class MockTodoCollab(
    val claimedBy: String? = null,
    val claimUntilMs: Long = 0L,
    val reminderOnly: Boolean = false,
    val doneBy: String? = null,
    val thread: List<TodoThreadEntry> = emptyList(),
) {
    val waiting: Boolean get() = thread.any { it.kind == "question" && it.answer == null }
}

/**
 * Complete sample dataset for multi-Mac / iCloud todo projects and lists.
 */
data class MockTodoSample(
    val rows: Map<String, List<TodoProjectRow>>,
    val syncedRows: Map<String, List<TodoProjectRow>>,
    val lists: Map<String, ProjectTodos>,
    val collab: Map<String, MockTodoCollab>,
)

/**
 * Rich, synthetic, deterministic fixtures powering [MockBackend] for automated UI tests, Compose
 * previews, and interactive Android Demo Mode.
 */
object MockData {
    // Stable valid 26-char lowercase base32 IDs matching Wire.ID rules.
    const val HOME_MAC_ID = "aaaaaaaaaaaaaaaaaaaaaaaaaa"
    const val STUDIO_MAC_ID = "bbbbbbbbbbbbbbbbbbbbbbbbbb"
    const val PAIRED_MAC_ID = "cccccccccccccccccccccccccc"

    // Stable agent keys.
    const val WORKING_AGENT_KEY = "claude:cc-flaky"
    const val SILENT_CHILD_AGENT_KEY = "claude:cc-flaky-sub"
    const val ADOPTED_CHILD_AGENT_KEY = "codex:cdx-audit"
    const val DETACHED_CHILD_AGENT_KEY = "cursor:cur-detached"
    const val WAITING_AGENT_KEY = "cursor:cur-migrate"
    const val IDLE_AGENT_KEY = "codex:cdx-notes"
    const val ENDED_AGENT_KEY = "cursor:cur-docs"
    const val STUDIO_AGENT_KEY = "claude:cc-billing"
    const val FOLD_SESSION_AGENT_KEY = "codex:cdx-timeout"
    const val NOTES_ONLY_AGENT_KEY = "claude:cc-notes-only"

    // Stable request IDs.
    const val REQ_MIGRATION_ID = "req-migration"
    const val REQ_FOLD_NOTE_1_ID = "req-fold-note-1"
    const val REQ_FOLD_REPORT_2_ID = "req-fold-report-2"
    const val REQ_FOLD_QUESTION_3_ID = "req-fold-question-3"
    const val REQ_CONFIRM_DEPLOY_ID = "req-confirm-deploy"
    const val REQ_NOTES_ONLY_1_ID = "req-notes-only-1"
    const val REQ_NOTES_ONLY_2_ID = "req-notes-only-2"

    // Stable asset IDs (valid 26-char base32 IDs so AssetCache works cleanly).
    const val ASSET_PLAN_MD_ID = "ddddddddddddddddddddddddd1"
    const val ASSET_REPORT_HTML_ID = "ddddddddddddddddddddddddd2"
    const val ASSET_CHART_PNG_ID = "ddddddddddddddddddddddddd3"
    const val ASSET_BRIEF_PDF_ID = "ddddddddddddddddddddddddd4"
    const val ASSET_SCHEMA_DIFF_ID = "ddddddddddddddddddddddddd5"
    const val ASSET_HISTORY_PIC_OK_ID = "ddddddddddddddddddddddddd6"
    const val ASSET_HISTORY_PIC_GONE_ID = "ddddddddddddddddddddddddd7"

    // Stable todo project & item IDs.
    const val TODO_PROJECT_SAMPLE_APP = "a1b2c3d4e5f60001"
    const val TODO_PROJECT_BILLING = "a1b2c3d4e5f60002"
    const val TODO_PROJECT_DOCS = "a1b2c3d4e5f60003"
    const val TODO_PROJECT_EMPTY = "a1b2c3d4e5f60004"
    const val TODO_PROJECT_STUDIO_LOCAL = "b1b2c3d4e5f60001"
    const val TODO_PROJECT_STUDIO_SANDBOX = "b1b2c3d4e5f60002"

    const val TODO_ID_WAITING = "todo-app-1"
    const val TODO_ID_CLAIMED = "todo-app-2"
    const val TODO_ID_REMINDER = "todo-app-3"
    const val TODO_ID_NOTED = "todo-app-4"
    const val TODO_ID_DONE_AGENT = "todo-app-d1"
    const val TODO_ID_DONE_PLAIN = "todo-app-d2"
    const val TODO_ID_GONE = "todo-gone-1"

    const val LONG_SESSION_COUNT = 20

    private val projectSampleApp = ProjectRef("proj-sample-app", "SampleApp", repo = "github.com/example/sample-app")
    private val projectBilling = ProjectRef("proj-billing", "Billing Service", repo = "github.com/example/billing-service")
    private val projectDocs = ProjectRef("proj-docs", "Docs Site", repo = "github.com/example/docs-site")

    private val agentCursor = AgentRef("cursor", "Cursor")
    private val agentClaude = AgentRef("claude", "Claude Code")
    private val agentCodex = AgentRef("codex", "Codex")

    val chartThumbBase64: String by lazy { MockPayloads.pngThumbnailBase64(Triple(59, 130, 246)) }
    val historyThumbBase64: String by lazy { MockPayloads.pngThumbnailBase64(Triple(16, 185, 129)) }

    val configuredAgents = listOf("claude", "codex", "cursor")

    val fullCaps = Caps(
        trafficUsage = true,
        liveUpdate = true,
        newTask = true,
        taskSkills = true,
        taskWorkspacesManage = true,
        taskWorkspaceBrowse = true,
        interject = true,
        watch = true,
        todos = true,
        answerTodos = true,
        away = true,
        agentMute = true,
        annotations = true,
        attachmentAnnotations = true,
        htmlAnnotations = true,
        notes = true,
        sessionHistory = true,
        historyPictures = true,
        leanAgents = true,
        binary = true,
        assetPreview = true,
        htmlBlocks = true,
        attachmentLinks = true,
        attachmentImages = true,
        inlineAssets = true,
        messageRefs = true,
        sessionMarks = true,
    )

    val outdatedCaps = Caps(
        trafficUsage = true,
        liveUpdate = true,
        newTask = true,
        interject = true,
        watch = true,
        todos = false,
        answerTodos = false,
        away = false,
        sessionMarks = false,
    )

    fun macs(
        nowMs: Long,
        link: MacLink = MacLink.ONLINE,
        caps: Caps = fullCaps,
        awayOnHome: Boolean = false,
        studioSlotHeldElsewhere: Boolean = false,
    ): List<MacState> {
        val homeAway = if (awayOnHome) {
            AwayState(
                rev = 3L,
                global = AwayGlobal(
                    sinceMs = nowMs - 40L * 60_000L,
                    note = "Away for lunch — pause destructive commands and escalate schema decisions.",
                    replies = 4,
                ),
                sessions = listOf(
                    AwaySession("cc-flaky", mode = "mute", sinceMs = nowMs - 25L * 60_000L),
                    AwaySession("cur-migrate", mode = "normal", sinceMs = nowMs - 15L * 60_000L),
                ),
            )
        } else {
            null
        }
        val studioAway = if (!awayOnHome && link == MacLink.ONLINE && caps.away) {
            AwayState(
                rev = 1L,
                global = null,
                sessions = listOf(
                    AwaySession("cc-billing", mode = "away", sinceMs = nowMs - 18L * 60_000L, note = "Auto-approve read-only checks."),
                ),
            )
        } else {
            null
        }
        fun withAgents(state: AwayState?): AwayState? = if (caps.agentMute) {
            (state ?: AwayState(rev = 0)).copy(configuredAgents = configuredAgents)
        } else {
            state
        }
        return listOf(
            MacState(
                id = HOME_MAC_ID,
                name = "MacBook Pro",
                macName = "MacBook Pro",
                alias = null,
                macIcon = DeviceIcon.MACBOOK.wireValue,
                link = link,
                caps = caps,
                slot = SlotInfo(active = true, autoActivation = true),
                pairedAtMs = nowMs - 12L * 86_400_000L,
                lastSeenAtMs = nowMs,
                pendingCount = 0,
                pushStatus = "ok",
                away = withAgents(homeAway),
            ),
            MacState(
                id = STUDIO_MAC_ID,
                name = "Mac Studio",
                macName = "Workstation Studio",
                alias = "Mac Studio",
                macIcon = DeviceIcon.MAC_STUDIO.wireValue,
                link = link,
                caps = caps,
                slot = SlotInfo(active = !studioSlotHeldElsewhere, autoActivation = false),
                pairedAtMs = nowMs - 3L * 86_400_000L,
                lastSeenAtMs = if (link == MacLink.ONLINE) nowMs else nowMs - 3_600_000L,
                pendingCount = 0,
                pushStatus = "ok",
                away = withAgents(studioAway),
            ),
        )
    }

    /** Generates a syntactically valid `ahpair1.` pairing string accepted by [MockBackend.startPairing]. */
    fun mockPairCode(nowMs: Long): String {
        val kp = AhCrypto.KeyPair()
        val secret = Bytes.random(32)
        val code = PairCode(
            v = 1,
            h = "broker.example.invalid",
            p = 8883,
            w = 8084,
            u = "demoacct",
            pw = "demo-secret-pass",
            r = Wire.DEFAULT_RELAY_URL,
            m = PAIRED_MAC_ID,
            mn = "Mac Mini Lab",
            t = Bytes.newId(),
            ts = Bytes.b64u(secret),
            ek = Bytes.b64u(kp.publicKey),
            x = (nowMs / 1_000L) + 300L,
        )
        return code.encode()
    }

    // MARK: Inbox Requests

    fun migrationShowcaseAsk(nowMs: Long, escalated: Boolean = false): RequestView {
        fun todoLink(label: String, id: String): String = "[$label](askhuman://todo/$id)"
        val message = """
            ## Users Table Migration Plan

            I audited `users` (~210M rows) and compared two rollout paths. Related todos:
            - Waiting on input: ${todoLink("Ship Android Todos detail view", TODO_ID_WAITING)}
            - In progress: ${todoLink("Document sync latency bounds", TODO_ID_CLAIMED)}
            - Completed: ${todoLink("Publish v0.9.3 release notes", TODO_ID_DONE_AGENT)}
            - Removed item: ${todoLink("Legacy cleanup task", TODO_ID_GONE)}

            ### Strategy Comparison

            | Strategy | Write Downtime | Rollback Risk | Notes |
            |:--|--:|:--|:--|
            | Online Dual-Write | 0 min | Medium | Backfill in batches of `5000`, verify checksums, then flip read flag |
            | Maintenance Window | ~8 min | Low | Single lock window; requires scheduled downtime notice |

            ### Rollout Flow

            ```mermaid
            flowchart TD
              A[Migration Request] --> B{Zero Downtime?}
              B -- Yes --> C[Enable Dual-Write]
              B -- No --> D[Announce Window]
              C --> E[Run Throttled Backfill]
              D --> E
              E --> F[Verify Row Checksums]
              F --> G((Cut Over Reads))
            ```

            ### Backfill Command

            ```bash
            ./scripts/migrate.sh --table users --batch 5000 --max-lag-sec 30 --dry-run
            ```

            > Previous table migration of similar scale completed in **7m 40s** on shadow hardware.
            > Full benchmark report, latency chart, rollout PDF, and SQL diff are attached below.
        """.trimIndent()

        val htmlBytes = MockPayloads.sampleHtmlReport()
        val mdBytes = MockPayloads.sampleMarkdownPlan()
        val pngBytes = MockPayloads.pngChart()
        val pdfBytes = MockPayloads.samplePdf()
        val diffBytes = MockPayloads.sampleDiff()

        return RequestView(
            id = REQ_MIGRATION_ID,
            sequence = 10L,
            kind = "ask",
            createdAt = nowMs - 95_000L,
            agent = agentCursor,
            project = projectSampleApp,
            sessionTitle = "Plan the users table migration",
            agentKey = WAITING_AGENT_KEY,
            source = "cursor",
            contentHash = "h-migration-showcase",
            escalated = escalated,
            ask = AskView(
                isMarkdown = true,
                message = MessageView(
                    text = message,
                    files = listOf(
                        AssetRef(
                            assetId = ASSET_CHART_PNG_ID,
                            name = "latency-chart.png",
                            size = pngBytes.size.toLong(),
                            mime = "image/png",
                            isImage = true,
                            thumb = chartThumbBase64,
                            preview = true,
                            sha256 = Bytes.sha256Hex(pngBytes),
                        ),
                        AssetRef(
                            assetId = ASSET_REPORT_HTML_ID,
                            name = "migration-benchmark.html",
                            size = htmlBytes.size.toLong(),
                            mime = "text/html",
                            isImage = false,
                            sha256 = Bytes.sha256Hex(htmlBytes),
                        ),
                        AssetRef(
                            assetId = ASSET_BRIEF_PDF_ID,
                            name = "rollout-brief.pdf",
                            size = pdfBytes.size.toLong(),
                            mime = "application/pdf",
                            isImage = false,
                            sha256 = Bytes.sha256Hex(pdfBytes),
                        ),
                        AssetRef(
                            assetId = ASSET_PLAN_MD_ID,
                            name = "migration-plan.md",
                            size = mdBytes.size.toLong(),
                            mime = "text/markdown",
                            isImage = false,
                            projectFileLinks = true,
                            sha256 = Bytes.sha256Hex(mdBytes),
                        ),
                        AssetRef(
                            assetId = ASSET_SCHEMA_DIFF_ID,
                            name = "schema.diff",
                            size = diffBytes.size.toLong(),
                            mime = "text/x-diff",
                            isImage = false,
                            sha256 = Bytes.sha256Hex(diffBytes),
                        ),
                    ),
                ),
                questions = listOf(
                    QuestionView(
                        text = "Which migration strategy should I execute?",
                        options = listOf(
                            OptionView("Online dual-write (zero downtime)", recommended = true),
                            OptionView("Scheduled maintenance cutover (~8 min)", recommended = false),
                            OptionView("Run another shadow replay first", recommended = false),
                        ),
                    ),
                    QuestionView(
                        text = "Which historical columns should be backfilled in the same pass?",
                        options = listOf(
                            OptionView("Backfill `locale`", recommended = true),
                            OptionView("Backfill `timezone`", recommended = false),
                            OptionView("Leave historical rows with defaults", recommended = false),
                        ),
                    ),
                    QuestionView(
                        text = "Any additional guardrails or notes before I open the PR?",
                        options = emptyList(),
                    ),
                ),
                selectOnly = false,
                single = false,
                quickReplies = listOf("Proceed with dual-write and batch 5000", "Hold until shadow lag is under 5s"),
                annotatable = true,
            ),
            sessionInfo = RequestSessionInfo(
                model = "claude-opus-4-1",
                reasoning = "high",
                speed = TaskSpeed.STANDARD,
                context = ContextUsageView(usedTokens = 82_400L, windowTokens = 200_000L, remainingPercent = 59),
                workspace = "~/Workspace/SampleApp",
                reportedAt = nowMs - 90_000L,
            ),
            refs = listOf(
                RefView(id = TODO_ID_WAITING, state = "waiting", project = TODO_PROJECT_SAMPLE_APP),
                RefView(id = TODO_ID_CLAIMED, state = "claimed", project = TODO_PROJECT_SAMPLE_APP),
                RefView(id = TODO_ID_DONE_AGENT, state = "done", project = TODO_PROJECT_SAMPLE_APP),
                RefView(id = TODO_ID_GONE, state = "gone"),
            ),
        )
    }

    /**
     * Three requests in one session (`codex:cdx-timeout`, sequences 1..3) that fold into ONE
     * `RequestPageRow` containing 1 ordinary note, 1 away report, and 1 active question.
     */
    fun foldedSessionPageItems(nowMs: Long): List<InboxItem> {
        val note1 = RequestView(
            id = REQ_FOLD_NOTE_1_ID,
            sequence = 1L,
            kind = "ask",
            createdAt = nowMs - 480_000L,
            agent = agentCodex,
            project = projectSampleApp,
            sessionTitle = "Harden pairing timeout retries",
            agentKey = FOLD_SESSION_AGENT_KEY,
            source = "codex",
            contentHash = "h-fold-note-1",
            ask = AskView(
                isMarkdown = true,
                message = MessageView("Audited `PairingClient.submit()` timeout paths. Currently `TimeoutError` bypasses retry wrapper.", emptyList()),
                questions = emptyList(),
                selectOnly = false,
                single = false,
                isNote = true,
                replyMode = "interject",
            ),
        )
        val awayReport = RequestView(
            id = REQ_FOLD_REPORT_2_ID,
            sequence = 2L,
            kind = "ask",
            createdAt = nowMs - 300_000L,
            agent = agentCodex,
            project = projectSampleApp,
            sessionTitle = "Harden pairing timeout retries",
            agentKey = FOLD_SESSION_AGENT_KEY,
            source = "codex",
            contentHash = "h-fold-report-2",
            ask = AskView(
                isMarkdown = true,
                message = MessageView(
                    "**Away Report:** Ran 42 unit tests on `PairingSession` while you were away. All idempotent GET retries passed; `POST /pair` remains unretried pending idempotency key decision.",
                    emptyList(),
                ),
                questions = emptyList(),
                selectOnly = false,
                single = false,
                isNote = true,
                awayReport = true,
                replyMode = "interject",
            ),
        )
        val activeQuestion = RequestView(
            id = REQ_FOLD_QUESTION_3_ID,
            sequence = 3L,
            kind = "ask",
            createdAt = nowMs - 140_000L,
            agent = agentCodex,
            project = projectSampleApp,
            sessionTitle = "Harden pairing timeout retries",
            agentKey = FOLD_SESSION_AGENT_KEY,
            source = "codex",
            contentHash = "h-fold-question-3",
            escalated = true,
            ask = AskView(
                isMarkdown = true,
                message = MessageView(
                    "Adding automatic retries on `POST /pair` requires an explicit `Idempotency-Key` header on both client and relay.",
                    emptyList(),
                ),
                questions = listOf(
                    QuestionView(
                        text = "Should I add the idempotency key in this branch?",
                        options = listOf(
                            OptionView("Yes, add it in this branch", recommended = true),
                            OptionView("Track in a separate follow-up PR", recommended = false),
                            OptionView("Keep manual retry only", recommended = false),
                        ),
                    ),
                ),
                selectOnly = false,
                single = true,
                quickReplies = listOf("Add it in this branch"),
                annotatable = true,
            ),
            sessionInfo = RequestSessionInfo(
                model = "gpt-5.1-codex-max",
                reasoning = "high",
                speed = TaskSpeed.FAST,
                context = ContextUsageView(usedTokens = 44_000L, windowTokens = 200_000L, remainingPercent = 78),
                workspace = "~/Workspace/SampleApp",
                reportedAt = nowMs - 135_000L,
            ),
        )
        return listOf(
            toInboxItem(HOME_MAC_ID, "MacBook Pro", note1, unread = false, receivedAtMs = note1.createdAt),
            toInboxItem(HOME_MAC_ID, "MacBook Pro", awayReport, unread = true, receivedAtMs = awayReport.createdAt),
            toInboxItem(HOME_MAC_ID, "MacBook Pro", activeQuestion, unread = true, receivedAtMs = activeQuestion.createdAt),
        )
    }

    /** Confirmation request with context key-value grid, styled choices, conditional input, and expiry. */
    fun deployConfirm(nowMs: Long): RequestView = RequestView(
        id = REQ_CONFIRM_DEPLOY_ID,
        sequence = 1L,
        kind = "confirm",
        createdAt = nowMs - 45_000L,
        agent = agentClaude,
        project = projectBilling,
        sessionTitle = "Run billing ledger compaction",
        agentKey = STUDIO_AGENT_KEY,
        source = "claude",
        contentHash = "h-confirm-deploy",
        confirm = ConfirmView(
            title = "Approve Ledger Compaction",
            context = listOf(
                ConfirmFieldView("env", "Environment", "Staging Cluster", "badge"),
                ConfirmFieldView("cmd", "Command", "cargo run --bin compact -- --retention-days 90", "code"),
                ConfirmFieldView("impact", "Estimated Rows", "1.4M archived entries", "text"),
                ConfirmFieldView("workspace", "Workspace", "~/Workspace/billing-service", "path"),
            ),
            detail = ConfirmDetailView(
                summary = "Compacts settled ledger partitions older than 90 days into cold archive tables.",
                bodyMd = """
                    ### Safety Checks
                    - Active billing cycle partitions are **excluded**.
                    - Checksum manifest is verified before pruning source partitions.
                    - Reversible from nightly snapshot `snap-billing-2026-10`.
                """.trimIndent(),
            ),
            choices = listOf(
                ConfirmChoiceView(0, "Allow Once", "Run compaction for this staging window", "primary", recommended = true),
                ConfirmChoiceView(1, "Allow With Note", "Run with custom retention or scope constraints", "secondary", recommended = false),
                ConfirmChoiceView(2, "Deny Command", "Abort and keep partitions untouched", "destructive", recommended = false),
            ),
            defaultIndex = 0,
            input = ConfirmInputView(
                id = "confirm-note",
                label = "Constraint or reason",
                placeholder = "e.g. Limit batch to 200k rows...",
                maxChars = 240,
                visibleWhenIndices = listOf(1, 2),
                required = false,
            ),
            dismissIndex = 2,
            submitLabel = "Send Decision",
            expiresAt = nowMs + 10L * 60_000L,
        ),
    )

    /** Notes-only session row (2 notes, no active question) enabling swipe "All received". */
    fun notesOnlyItems(nowMs: Long): List<InboxItem> {
        val n1 = RequestView(
            id = REQ_NOTES_ONLY_1_ID,
            sequence = 1L,
            kind = "ask",
            createdAt = nowMs - 220_000L,
            agent = agentClaude,
            project = projectDocs,
            sessionTitle = "Refresh API changelog",
            agentKey = NOTES_ONLY_AGENT_KEY,
            source = "claude",
            contentHash = "h-notes-only-1",
            ask = AskView(
                isMarkdown = true,
                message = MessageView("Updated `docs/changelog.md` with wire v1 binary framing benchmarks.", emptyList()),
                questions = emptyList(),
                selectOnly = false,
                single = false,
                isNote = true,
                replyMode = "wake",
            ),
        )
        val n2 = RequestView(
            id = REQ_NOTES_ONLY_2_ID,
            sequence = 2L,
            kind = "ask",
            createdAt = nowMs - 110_000L,
            agent = agentClaude,
            project = projectDocs,
            sessionTitle = "Refresh API changelog",
            agentKey = NOTES_ONLY_AGENT_KEY,
            source = "claude",
            contentHash = "h-notes-only-2",
            ask = AskView(
                isMarkdown = true,
                message = MessageView("Broken anchor check passed across all 34 documentation pages.", emptyList()),
                questions = emptyList(),
                selectOnly = false,
                single = false,
                isNote = true,
                replyMode = "off",
            ),
        )
        return listOf(
            toInboxItem(HOME_MAC_ID, "MacBook Pro", n1, unread = true, receivedAtMs = n1.createdAt),
            toInboxItem(HOME_MAC_ID, "MacBook Pro", n2, unread = true, receivedAtMs = n2.createdAt),
        )
    }

    fun demoInbox(nowMs: Long, escalatedMigration: Boolean = false): List<InboxItem> = buildList {
        add(toInboxItem(HOME_MAC_ID, "MacBook Pro", migrationShowcaseAsk(nowMs, escalated = escalatedMigration), unread = true, receivedAtMs = nowMs - 95_000L))
        addAll(foldedSessionPageItems(nowMs))
        add(toInboxItem(STUDIO_MAC_ID, "Mac Studio", deployConfirm(nowMs), unread = true, receivedAtMs = nowMs - 45_000L))
        addAll(notesOnlyItems(nowMs))
    }

    fun toInboxItem(
        macId: String,
        macName: String,
        view: RequestView,
        unread: Boolean,
        receivedAtMs: Long,
        state: RequestState = RequestState.Pending,
    ): InboxItem = InboxItem(
        macId = macId,
        macName = macName,
        requestId = view.id,
        summary = RequestSummary(
            id = view.id,
            kind = view.kind,
            project = view.project,
            agent = view.agent,
            sessionTitle = view.sessionTitle,
            createdAt = view.createdAt,
            preview = view.previewLine(),
            contentHash = view.contentHash,
            size = 4_096L,
            escalated = view.escalated,
            noteAlert = view.noteAlert,
        ),
        view = view,
        receivedAtMs = receivedAtMs,
        unread = unread,
        state = state,
    )

    // MARK: Agents & Collaboration Hierarchy (Zero Emojis/Dingbats per D13)

    fun agents(nowMs: Long): List<AgentItem> {
        val canSend = CanInterject(ok = true)
        val notWorking = CanInterject(ok = false, reason = "notWorking")
        val ended = CanInterject(ok = false, reason = "ended")
        return listOf(
            // 1. Waiting agent linked directly to req-migration.
            AgentItem(
                macId = HOME_MAC_ID,
                macName = "MacBook Pro",
                view = AgentView(
                    key = WAITING_AGENT_KEY,
                    kind = "cursor",
                    kindLabel = "Cursor",
                    sessionId = "cur-migrate",
                    title = "Plan the users table migration",
                    project = projectSampleApp,
                    state = "waiting",
                    startedAt = nowMs - 2_400_000L,
                    lastActivityAt = nowMs - 95_000L,
                    activeElapsedSecs = 1_800L,
                    turnSteps = 9L,
                    waitingRequestId = REQ_MIGRATION_ID,
                    waitingPreview = "Which migration strategy should I execute?",
                    canInterject = notWorking,
                    followed = true,
                ),
            ),
            // 2. Root working agent with child workers underneath it.
            AgentItem(
                macId = HOME_MAC_ID,
                macName = "MacBook Pro",
                view = AgentView(
                    key = WORKING_AGENT_KEY,
                    kind = "claude",
                    kindLabel = "Claude Code",
                    sessionId = "cc-flaky",
                    title = "Fix flaky popup tests",
                    project = projectSampleApp,
                    state = "working",
                    startedAt = nowMs - 1_080_000L,
                    lastActivityAt = nowMs - 6_000L,
                    activeElapsedSecs = 1_020L,
                    turnSteps = 14L,
                    currentTool = "Edit: src/views/InboxSidebar.kt",
                    canInterject = canSend,
                    followed = true,
                ),
            ),
            // 3. Silent child nested under cc-flaky (solid collaboration rail, never detached).
            AgentItem(
                macId = HOME_MAC_ID,
                macName = "MacBook Pro",
                view = AgentView(
                    key = SILENT_CHILD_AGENT_KEY,
                    kind = "claude",
                    kindLabel = "Claude Code",
                    sessionId = "cc-flaky-sub",
                    title = "Run flaky regression matrix",
                    project = projectSampleApp,
                    state = "working",
                    startedAt = nowMs - 420_000L,
                    lastActivityAt = nowMs - 4_000L,
                    activeElapsedSecs = 390L,
                    turnSteps = 7L,
                    currentTool = "Shell: ./gradlew :core-engine:test",
                    canInterject = canSend,
                    parentSessionId = "cc-flaky",
                    spawnLabel = "Test Runner",
                    silent = true,
                ),
            ),
            // 4. Adopted child supervised by cc-flaky (dashed collaboration rail).
            AgentItem(
                macId = HOME_MAC_ID,
                macName = "MacBook Pro",
                view = AgentView(
                    key = ADOPTED_CHILD_AGENT_KEY,
                    kind = "codex",
                    kindLabel = "Codex",
                    sessionId = "cdx-audit",
                    title = "Verify E2E replay window bounds",
                    project = projectSampleApp,
                    state = "working",
                    startedAt = nowMs - 640_000L,
                    lastActivityAt = nowMs - 11_000L,
                    activeElapsedSecs = 510L,
                    turnSteps = 11L,
                    currentTool = "Read: ReplayTable.kt",
                    canInterject = canSend,
                    parentSessionId = "ended-origin-99",
                    supervisorSessionId = "cc-flaky",
                    spawnLabel = "Security Audit",
                    silent = false,
                ),
            ),
            // 5. Detached child promoted to top-level with provenance chip.
            AgentItem(
                macId = HOME_MAC_ID,
                macName = "MacBook Pro",
                view = AgentView(
                    key = DETACHED_CHILD_AGENT_KEY,
                    kind = "cursor",
                    kindLabel = "Cursor",
                    sessionId = "cur-detached",
                    title = "Compare shadow schema indexes",
                    project = projectSampleApp,
                    state = "idle",
                    startedAt = nowMs - 3_100_000L,
                    lastActivityAt = nowMs - 410_000L,
                    activeElapsedSecs = 820L,
                    turnSteps = 8L,
                    canInterject = notWorking,
                    parentSessionId = "archived-parent-01",
                    spawnLabel = "Schema Check",
                    silent = false,
                ),
            ),
            // 6. Idle agent on Home Mac.
            AgentItem(
                macId = HOME_MAC_ID,
                macName = "MacBook Pro",
                view = AgentView(
                    key = IDLE_AGENT_KEY,
                    kind = "codex",
                    kindLabel = "Codex",
                    sessionId = "cdx-notes",
                    title = "Write v1.0 release notes",
                    project = projectDocs,
                    state = "idle",
                    startedAt = nowMs - 5_400_000L,
                    lastActivityAt = nowMs - 720_000L,
                    activeElapsedSecs = 900L,
                    turnSteps = 5L,
                    canInterject = notWorking,
                    followed = true,
                    lastTurnResult = AgentTurnResult(outcome = "completed", summary = "Drafted release highlights and migration notes.", at = nowMs - 720_000L),
                ),
            ),
            // 7. Ended agent with failed turn result.
            AgentItem(
                macId = HOME_MAC_ID,
                macName = "MacBook Pro",
                view = AgentView(
                    key = ENDED_AGENT_KEY,
                    kind = "cursor",
                    kindLabel = "Cursor",
                    sessionId = "cur-docs",
                    title = "Regenerate docs screenshots",
                    project = projectDocs,
                    state = "ended",
                    startedAt = nowMs - 14_400_000L,
                    lastActivityAt = nowMs - 7_200_000L,
                    activeElapsedSecs = 2_100L,
                    turnSteps = 31L,
                    lastTurnFailed = true,
                    lastTurnResult = AgentTurnResult(outcome = "failed", summary = "Screenshot script exited 1: headless browser timed out.", at = nowMs - 7_200_000L),
                    canInterject = ended,
                ),
            ),
            // 8. Working agent on Mac Studio.
            AgentItem(
                macId = STUDIO_MAC_ID,
                macName = "Mac Studio",
                view = AgentView(
                    key = STUDIO_AGENT_KEY,
                    kind = "claude",
                    kindLabel = "Claude Code",
                    sessionId = "cc-billing",
                    title = "Run billing ledger compaction",
                    project = projectBilling,
                    state = "working",
                    startedAt = nowMs - 540_000L,
                    lastActivityAt = nowMs - 12_000L,
                    activeElapsedSecs = 480L,
                    turnSteps = 6L,
                    currentTool = "Shell: cargo test --manifest-path Cargo.toml billing::compact",
                    canInterject = canSend,
                    followed = true,
                ),
            ),
        )
    }

    fun initialStartingTasks(nowMs: Long): List<TaskProgress> = listOf(
        TaskProgress(
            id = "task-starting-demo",
            macId = HOME_MAC_ID,
            workspace = "SampleApp",
            agentLabel = "Codex",
            text = "Audit Kotlin WebView bridge CSP headers and add unit coverage",
            stage = "starting",
            createdAtMs = nowMs - 18_000L,
            modelLabel = "GPT-5.1-Codex-Max",
            effort = "high",
            speed = TaskSpeed.FAST,
            skills = listOf("review", "test"),
        ),
    )

    fun watchFrame(agent: AgentView, tick: Int, nowMs: Long): WatchFrameData {
        val atSec = nowMs / 1_000L
        return when (agent.state) {
            "working" -> {
                val allSteps = listOf(
                    WatchStep("read", objectLabel = "src/views/InboxSidebar.kt", state = "done"),
                    WatchStep("run", objectLabel = "./gradlew :core-engine:test", state = "done"),
                    WatchStep("write", objectLabel = "src/views/InboxSidebar.kt", state = "done"),
                    WatchStep("run", objectLabel = "./gradlew :core-engine:test --rerun-tasks", state = "done"),
                    WatchStep("other", name = "Grep", objectLabel = "rememberSaveable", state = "done"),
                    WatchStep("write", objectLabel = "src/test/InboxSidebarTest.kt", state = "running"),
                )
                val shown = minOf(allSteps.size, 3 + tick)
                val window = allSteps.subList(maxOf(0, shown - 3), shown).mapIndexed { idx, step ->
                    if (shown < allSteps.size && idx == (shown - maxOf(0, shown - 3) - 1)) {
                        step.copy(state = "running")
                    } else {
                        step
                    }
                }
                val thoughts = listOf(
                    "Isolated the flake: `InboxSidebar` read the projected list before the first snapshot landed. Moving collection into `collectAsStateWithLifecycle()` fixes the race cleanly.",
                    "Patch written. Running the engine and sidebar tests three times consecutively to confirm zero nondeterminism before opening a summary note.",
                    "All three consecutive runs passed with zero flakes. Checking edge case when a folded session page resolves mid-scroll.",
                )
                val thought = thoughts[minOf(tick / 2, thoughts.lastIndex)]
                WatchFrameData(
                    phase = "working",
                    title = agent.title,
                    project = agent.project.name,
                    text = thought,
                    latestText = WatchLatestText(
                        id = "watch-${agent.sessionId}",
                        revision = "rev-$tick",
                        kind = if (tick % 2 == 0) "thinking" else "assistant",
                        text = thought,
                    ),
                    supportsLatestText = true,
                    steps = window,
                    stepsOmitted = maxOf(0, shown - 3),
                    todos = listOf(
                        WatchTodo("Reproduce sidebar race condition", "completed"),
                        WatchTodo("Move state observation behind ready gate", if (tick >= 2) "completed" else "inProgress"),
                        WatchTodo("Run 3x repeat suite and verify green", if (tick >= 2) "inProgress" else "pending"),
                    ),
                    activeElapsedSecs = agent.activeElapsedSecs + tick * 2L,
                    atSec = atSec,
                    model = "claude-opus-4-1",
                    reasoning = "high",
                    speed = TaskSpeed.STANDARD,
                )
            }
            "waiting" -> WatchFrameData(
                phase = "waiting",
                title = agent.title,
                project = agent.project.name,
                text = "Evaluated online dual-write vs maintenance window. Waiting for your strategy choice.",
                latestText = WatchLatestText(
                    id = "wait-${agent.sessionId}",
                    revision = "rev-0",
                    kind = "assistant",
                    text = "Evaluated online dual-write vs maintenance window. Waiting for your strategy choice.",
                ),
                supportsLatestText = true,
                steps = listOf(WatchStep("read", objectLabel = "migrations/0042_users_locale.sql", state = "done")),
                stepsOmitted = 6,
                activeElapsedSecs = agent.activeElapsedSecs,
                atSec = atSec - 95L,
                model = "composer-1",
            )
            "ended" -> WatchFrameData(
                phase = "ended",
                title = agent.title,
                project = agent.project.name,
                text = "Screenshot script exited 1 at step 31: headless browser timed out.",
                steps = listOf(WatchStep("run", objectLabel = "node scripts/screenshots.mjs", state = "failed")),
                activeElapsedSecs = agent.activeElapsedSecs,
                atSec = atSec - 7_200L,
            )
            else -> WatchFrameData(
                phase = "idle",
                title = agent.title,
                project = agent.project.name,
                text = "Drafted v1.0 release highlights:\n\n- Wire v1 binary framing\n- Folded session pages\n- Session marks & title sync",
                latestText = WatchLatestText(
                    id = "idle-${agent.sessionId}",
                    revision = "rev-0",
                    kind = "assistant",
                    text = "Drafted v1.0 release highlights and ready for review.",
                ),
                supportsLatestText = true,
                activeElapsedSecs = agent.activeElapsedSecs,
                atSec = atSec - 720L,
                model = "gpt-5.1-codex-max",
                reasoning = "xhigh",
            )
        }
    }

    // MARK: New Task Options, Skills & Workspace Todos

    fun taskOptions(macId: String, nowMs: Long, includeModels: Boolean = true): TaskOptions {
        val claudeEfforts = listOf("low", "medium", "high", "xhigh", "max")
        val claudeModels = listOf(
            ModelOption("opus", "Opus", note = "claude-opus-4-1", efforts = claudeEfforts),
            ModelOption("sonnet", "Sonnet", efforts = claudeEfforts),
            ModelOption("haiku", "Haiku", efforts = claudeEfforts),
        )
        val codexModels = listOf(
            ModelOption("gpt-5.1-codex-max", "GPT-5.1-Codex-Max", note = "Most capable coding model.", efforts = listOf("low", "medium", "high", "xhigh"), defaultEffort = "high", fastSupported = true),
            ModelOption("gpt-5.1-codex-mini", "GPT-5.1-Codex-Mini", note = "Faster and lighter.", efforts = listOf("medium", "high"), defaultEffort = "medium"),
        )
        val cursorModels = listOf(
            ModelOption("auto", "Auto", maxRequired = false),
            ModelOption("composer-1", "Composer 1", maxRequired = false),
            ModelOption("opus-4.1", "Opus 4.1", maxRequired = true),
            ModelOption("sonnet-4.5", "Sonnet 4.5", maxRequired = false),
        )
        val rawAgents = listOf(
            AgentOption(
                kind = "claude",
                label = "Claude Code",
                ready = true,
                subtitle = "Terminal · Ghostty",
                permissionSelectable = true,
                models = if (includeModels) claudeModels else null,
                defaultModel = if (includeModels) DefaultModel("opus", efforts = claudeEfforts, defaultEffort = "high") else null,
                markPreset = true,
            ),
            AgentOption(
                kind = "codex",
                label = "Codex",
                ready = true,
                subtitle = "Codex App",
                permissionSelectable = true,
                models = if (includeModels) codexModels else null,
                defaultModel = if (includeModels) DefaultModel("GPT-5.1-Codex-Max", efforts = listOf("low", "medium", "high", "xhigh"), defaultEffort = "high", fastSupported = true) else null,
                speedControl = if (includeModels) true else null,
                markPreset = true,
            ),
            AgentOption(
                kind = "cursor",
                label = "Cursor",
                ready = true,
                subtitle = "Terminal · Ghostty",
                permissionSelectable = false,
                models = if (includeModels) cursorModels else null,
                defaultModel = if (includeModels) DefaultModel("Auto", maxRequired = false) else null,
                maxControl = if (includeModels) true else null,
                markPreset = false,
            ),
            AgentOption(
                kind = "grok",
                label = "Grok",
                ready = false,
                subtitle = "Terminal · Ghostty",
                permissionSelectable = true,
                reason = "Grok CLI is not installed on this Mac.",
            ),
        )
        val workspaces = if (macId == STUDIO_MAC_ID) {
            listOf(
                WorkspaceOption("ws-billing", "Billing Service", "~/Workspace/billing-service", pinned = true, lastUsedAt = nowMs - 600_000L),
                WorkspaceOption(TODO_PROJECT_STUDIO_LOCAL, "SampleApp", "~/Workspace/SampleApp", pinned = false, lastUsedAt = nowMs - 7_200_000L),
            )
        } else {
            listOf(
                WorkspaceOption(TODO_PROJECT_SAMPLE_APP, "SampleApp", "~/Workspace/SampleApp", pinned = true, lastUsedAt = nowMs),
                WorkspaceOption("ws-docs", "Docs Site", "~/Workspace/docs-site", pinned = false, lastUsedAt = nowMs - 3_600_000L),
                WorkspaceOption("ws-dotfiles", "dotfiles", "~/.dotfiles", pinned = false, lastUsedAt = nowMs - 86_400_000L),
            )
        }
        return TaskOptions(
            attachmentsSupported = true,
            enabled = true,
            permissionMode = "ask",
            workspaces = workspaces,
            agents = rawAgents,
            browseSupported = true,
        )
    }

    fun taskSkills(reqId: String, workspaceId: String, agentKind: String): TaskSkills {
        // 9 skills so max-8 slash-autocomplete filtering is directly testable.
        val skills = buildList {
            add(SkillOption("review", "Code Review", "Review staged diff and call out regressions.", SkillScope.USER))
            add(SkillOption("test", "Run Tests", "Execute unit and integration test suites.", SkillScope.PROJECT))
            add(SkillOption("fix", "Root-Cause Fix", "Diagnose failure and patch root cause.", SkillScope.PROJECT))
            add(SkillOption("perf", "Profile Performance", "Benchmark latency and memory allocations.", SkillScope.PROJECT))
            add(SkillOption("security", "Security Audit", "Check auth, crypto, and input validation.", SkillScope.PLUGIN))
            add(SkillOption("docs", "Update Docs", "Sync specs and changelog entries.", SkillScope.PROJECT))
            add(SkillOption("triage", "Issue Triage", "Reproduce and categorize bug report.", SkillScope.USER))
            add(SkillOption("migrate", "Schema Migration", "Plan and dry-run database migrations.", SkillScope.PROJECT))
            add(SkillOption("release", "Release Checklist", "Verify artifacts, tags, and release notes.", SkillScope.BUILTIN))
        }
        val mode = when (agentKind) {
            "codex" -> SkillDeliveryMode.NATIVE_MULTI
            "claude" -> SkillDeliveryMode.FIRST_NATIVE_REST_GUIDED
            else -> SkillDeliveryMode.GUIDED_ALL
        }
        return TaskSkills(
            reqId = reqId,
            workspaceId = workspaceId,
            agentKind = agentKind,
            status = "ok",
            deliveryMode = mode,
            skills = skills,
        )
    }

    fun taskTodos(workspaceId: String): List<TodoOption> = when (workspaceId) {
        TODO_PROJECT_SAMPLE_APP, "ws-sample-app" -> listOf(
            TodoOption(TODO_ID_WAITING, "Ship Android Todos detail view", auto = false, attachments = 1L),
            TodoOption(TODO_ID_CLAIMED, "Document sync latency bounds", auto = true, attachments = 0L),
            TodoOption(TODO_ID_NOTED, "Fix dark-mode divider contrast on Settings", auto = false, attachments = 0L),
        )
        "ws-billing" -> listOf(
            TodoOption("todo-bill-1", "Backfill invoices issued during outage", auto = false, attachments = 0L),
        )
        else -> emptyList()
    }

    // MARK: Session Marks

    fun marks(nowMs: Long): MarkBook = MarkBook()
        .withMacEntries(
            HOME_MAC_ID,
            listOf(
                MarkEntry(WORKING_AGENT_KEY, glyph = "T", color = "green", label = "tests", updatedAtMs = nowMs - 5_000L),
                MarkEntry(WAITING_AGENT_KEY, glyph = "i:rocket", color = "orange", updatedAtMs = nowMs - 4_000L),
                MarkEntry(IDLE_AGENT_KEY, glyph = "R", color = "teal", label = "release", updatedAtMs = nowMs - 3_000L),
                MarkEntry(ENDED_AGENT_KEY, glyph = "i:bug", color = "red", label = "docs", updatedAtMs = nowMs - 2_000L),
            ),
        )
        .withMacEntries(
            STUDIO_MAC_ID,
            listOf(
                MarkEntry(STUDIO_AGENT_KEY, glyph = "M", color = "violet", label = "billing", updatedAtMs = nowMs - 1_000L),
            ),
        )

    // MARK: Todos & Collaboration Threads

    fun todoSample(nowMs: Long): MockTodoSample {
        fun ago(secs: Long) = nowMs - secs * 1_000L
        val leaseUntil = nowMs + 5_400_000L

        val collab = mapOf(
            TODO_ID_WAITING to MockTodoCollab(
                claimedBy = "Cursor",
                claimUntilMs = leaseUntil,
                thread = listOf(
                    TodoThreadEntry(
                        id = "entry-1",
                        atMs = ago(3_000L),
                        by = "Cursor",
                        kind = "note",
                        text = "Audited the todo sync layout. Implemented project rows first; moving onto detail sheet next.",
                    ),
                    TodoThreadEntry(
                        id = "entry-2",
                        atMs = ago(2_400L),
                        by = "Cursor",
                        kind = "question",
                        text = "Should the todo tab keep compact rows or use elevated cards?",
                        options = listOf(
                            TodoThreadOption("Keep compact rows", recommended = true),
                            TodoThreadOption("Use elevated cards"),
                        ),
                        answer = TodoThreadAnswer(atMs = ago(1_800L), human = true, selected = listOf("Keep compact rows")),
                    ),
                    TodoThreadEntry(
                        id = "entry-3",
                        atMs = ago(1_200L),
                        human = true,
                        kind = "note",
                        text = "Match the desktop sidebar density so scanning 20+ items feels effortless.",
                    ),
                    TodoThreadEntry(
                        id = "entry-4",
                        atMs = ago(420L),
                        by = "Cursor",
                        kind = "question",
                        text = "Where should todo attachments render inside the detail sheet?",
                        options = listOf(
                            TodoThreadOption("Compact chip strip above thread", recommended = true),
                            TodoThreadOption("Collapsible section at bottom"),
                        ),
                    ),
                ),
            ),
            TODO_ID_CLAIMED to MockTodoCollab(
                claimedBy = "Claude Code",
                claimUntilMs = leaseUntil,
            ),
            TODO_ID_REMINDER to MockTodoCollab(
                reminderOnly = true,
            ),
            TODO_ID_NOTED to MockTodoCollab(
                thread = listOf(
                    TodoThreadEntry(
                        id = "entry-5",
                        atMs = ago(900L),
                        human = true,
                        kind = "note",
                        text = "Divider alpha only looks faint on OLED dark theme; light mode is crisp.",
                    ),
                ),
            ),
            TODO_ID_DONE_AGENT to MockTodoCollab(
                doneBy = "Cursor",
                thread = listOf(
                    TodoThreadEntry(
                        id = "entry-6",
                        atMs = ago(9_000L),
                        by = "Cursor",
                        kind = "note",
                        text = "Published release notes in `docs/release/0.9.3.md`.",
                    ),
                ),
            ),
        )

        val homeAppPending = listOf(
            TodoItem(TODO_ID_WAITING, "Ship Android Todos detail view", ago(7_200L), claimedBy = "Cursor", waiting = true, thread = 4L, att = 1L),
            TodoItem(TODO_ID_CLAIMED, "Document sync latency bounds", ago(5_400L), agent = "claude", claimedBy = "Claude Code"),
            TodoItem(TODO_ID_REMINDER, "Verify foreground notification icon on Android 14", ago(3_600L), reminderOnly = true),
            TodoItem(TODO_ID_NOTED, "Fix dark-mode divider contrast on Settings", ago(1_800L), by = "Mac Studio", thread = 1L),
        )
        val homeAppDone = listOf(
            TodoDoneItem(TODO_ID_DONE_AGENT, "Publish v0.9.3 release notes", ago(90_000L), ago(7_000L), doneBy = "Cursor", thread = 1L),
            TodoDoneItem(TODO_ID_DONE_PLAIN, "Add crash recovery to sync helper", ago(100_000L), ago(40_000L), doneOn = "Mac Studio"),
        )
        val homeBillingPending = listOf(
            TodoItem("todo-bill-1", "Backfill invoices issued during outage", ago(20_000L)),
            TodoItem("todo-bill-2", "Add idempotency key to reconciliation script", ago(10_000L)),
        )
        val homeBillingDone = listOf(
            TodoDoneItem("todo-bill-d1", "Upgrade payment SDK dependency", ago(300_000L), ago(250_000L)),
        )
        val homeDocsPending = listOf(
            TodoItem("todo-docs-1", "Add Android Foreground Service architecture note", ago(45_000L)),
        )
        val studioLocalPending = listOf(
            TodoItem("todo-studio-1", "Profile daemon startup on cold disk", ago(32_000L)),
            TodoItem("todo-studio-2", "Add --json flag to diagnostics CLI", ago(18_000L)),
        )

        val lists = mapOf(
            "$HOME_MAC_ID|$TODO_PROJECT_SAMPLE_APP" to ProjectTodos(
                id = TODO_PROJECT_SAMPLE_APP,
                rev = 1L,
                name = "SampleApp",
                canAuto = true,
                pending = homeAppPending,
                history = homeAppDone,
            ),
            "$HOME_MAC_ID|$TODO_PROJECT_BILLING" to ProjectTodos(
                id = TODO_PROJECT_BILLING,
                rev = 1L,
                name = "Billing Service",
                canAuto = true,
                pending = homeBillingPending,
                history = homeBillingDone,
            ),
            "$HOME_MAC_ID|$TODO_PROJECT_DOCS" to ProjectTodos(
                id = TODO_PROJECT_DOCS,
                rev = 1L,
                name = "Docs Site",
                canAuto = true,
                pending = homeDocsPending,
                history = emptyList(),
            ),
            "$HOME_MAC_ID|$TODO_PROJECT_EMPTY" to ProjectTodos(
                id = TODO_PROJECT_EMPTY,
                rev = 1L,
                name = "Scratchpad",
                canAuto = false,
                pending = emptyList(),
                history = emptyList(),
            ),
            "$STUDIO_MAC_ID|$TODO_PROJECT_STUDIO_LOCAL" to ProjectTodos(
                id = TODO_PROJECT_STUDIO_LOCAL,
                rev = 1L,
                name = "SampleApp",
                canAuto = true,
                pending = studioLocalPending,
                history = emptyList(),
            ),
            "$STUDIO_MAC_ID|$TODO_PROJECT_STUDIO_SANDBOX" to ProjectTodos(
                id = TODO_PROJECT_STUDIO_SANDBOX,
                rev = 1L,
                name = "Sandbox",
                canAuto = false,
                pending = emptyList(),
                history = emptyList(),
            ),
        )

        val homeRows = listOf(
            TodoProjectRow(
                id = TODO_PROJECT_SAMPLE_APP,
                name = "SampleApp",
                repo = "github.com/example/sample-app",
                pending = homeAppPending.size.toLong(),
                history = homeAppDone.size.toLong(),
                scope = "synced",
                section = "synced",
                agent = "working",
                macs = listOf("MacBook Pro", "Mac Studio"),
            ),
            TodoProjectRow(
                id = TODO_PROJECT_BILLING,
                name = "Billing Service",
                repo = "github.com/example/billing-service",
                pending = homeBillingPending.size.toLong(),
                history = homeBillingDone.size.toLong(),
                scope = "synced",
                section = "synced",
                agent = "idle",
                macs = listOf("MacBook Pro"),
            ),
            TodoProjectRow(
                id = TODO_PROJECT_DOCS,
                name = "Docs Site",
                repo = "github.com/example/docs-site",
                pending = homeDocsPending.size.toLong(),
                history = 0L,
                scope = "synced",
                section = "synced",
                macs = listOf("MacBook Pro"),
            ),
            TodoProjectRow(
                id = TODO_PROJECT_EMPTY,
                name = "Scratchpad",
                pending = 0L,
                history = 0L,
                scope = "localOnly",
                section = "empty",
            ),
        )

        val studioRows = listOf(
            TodoProjectRow(
                id = TODO_PROJECT_STUDIO_LOCAL,
                name = "SampleApp",
                hint = "studio",
                pending = studioLocalPending.size.toLong(),
                history = 0L,
                scope = "local",
                section = "withTodos",
                agent = "working",
            ),
            TodoProjectRow(
                id = TODO_PROJECT_STUDIO_SANDBOX,
                name = "Sandbox",
                pending = 0L,
                history = 0L,
                scope = "local",
                section = "empty",
            ),
        )

        return MockTodoSample(
            rows = mapOf(HOME_MAC_ID to homeRows, STUDIO_MAC_ID to studioRows),
            syncedRows = mapOf(STUDIO_MAC_ID to studioRows),
            lists = lists,
            collab = collab,
        )
    }

    fun todoSyncInfo(nowMs: Long, problem: String? = null): TodoSyncInfo = TodoSyncInfo(
        syncing = problem == "running",
        paused = if (problem == "running") null else problem,
        helper = "running",
        unsynced = 0L,
        lastPullMs = nowMs - 40_000L,
        lastPushMs = nowMs - 120_000L,
        devices = listOf(
            TodoSyncDevice("MacBook Pro", nowMs - 40_000L, thisMac = true),
            TodoSyncDevice("Mac Studio", nowMs - 240_000L, thisMac = false),
        ),
    )

    // MARK: Global History, Title Timelines & Paginated Session History

    fun titleTimelines(nowMs: Long): Map<String, List<SessionTitleChange>> {
        fun hoursAgo(h: Long) = nowMs - h * 3_600_000L
        return mapOf(
            "$HOME_MAC_ID|$WORKING_AGENT_KEY" to listOf(
                SessionTitleChange(hoursAgo(48L), "Investigate sidebar timeout", "backfill"),
                SessionTitleChange(hoursAgo(28L), "Fix legacy socket leak", "agent"),
                SessionTitleChange(hoursAgo(8L), "Popup test stabilization", "manual"),
                SessionTitleChange(hoursAgo(1L), "Fix flaky popup tests", "agent"),
            ),
            "$HOME_MAC_ID|$WAITING_AGENT_KEY" to listOf(
                SessionTitleChange(hoursAgo(36L), "Audit users schema indexes", "backfill"),
                SessionTitleChange(hoursAgo(14L), "Zero-downtime migration draft", "manual"),
                SessionTitleChange(hoursAgo(2L), "Plan the users table migration", "agent"),
            ),
        )
    }

    fun historyEntries(nowMs: Long): List<HistoryEntry> {
        val picBytes = MockPayloads.pngChart(accentRgb = Triple(16, 185, 129))
        val okPic = AssetRef(
            assetId = ASSET_HISTORY_PIC_OK_ID,
            name = "before-after-trace.png",
            size = picBytes.size.toLong(),
            mime = "image/png",
            isImage = true,
            thumb = historyThumbBase64,
            preview = true,
            sha256 = Bytes.sha256Hex(picBytes),
        )
        val gonePic = AssetRef(
            assetId = ASSET_HISTORY_PIC_GONE_ID,
            name = "expired-heap-dump.png",
            size = 94_210L,
            mime = "image/png",
            isImage = true,
            gone = true,
        )

        // Entry 1: created 24h ago while WORKING_AGENT_KEY was named "Fix legacy socket leak",
        // carrying the current snapshot title "Fix flaky popup tests" so former-title search hits!
        val formerTitleReq = RequestView(
            id = "hist-former-title",
            kind = "ask",
            createdAt = nowMs - 24L * 3_600_000L,
            agent = agentClaude,
            project = projectSampleApp,
            sessionTitle = "Fix flaky popup tests",
            agentKey = WORKING_AGENT_KEY,
            source = "claude",
            contentHash = "h-hist-former",
            ask = AskView(
                isMarkdown = true,
                message = MessageView(
                    text = "Captured heap flamegraph before and after closing idle WebSocket channels. Ready to ship the socket cleanup?",
                    files = listOf(okPic, gonePic),
                ),
                questions = listOf(
                    QuestionView("Ship the cleanup patch?", listOf(OptionView("Yes, merge it", recommended = true), OptionView("Keep profiling", recommended = false))),
                ),
                selectOnly = false,
                single = true,
            ),
        )

        // Entry 2: answered elsewhere (on Desktop Mac) today.
        val desktopAnsweredReq = RequestView(
            id = "hist-desktop-answered",
            kind = "ask",
            createdAt = nowMs - 2L * 3_600_000L,
            agent = agentCodex,
            project = projectDocs,
            sessionTitle = "Write v1.0 release notes",
            agentKey = IDLE_AGENT_KEY,
            source = "codex",
            contentHash = "h-hist-desktop",
            ask = AskView(
                isMarkdown = true,
                message = MessageView("Should the release notes highlight Android Foreground Service support in the top bullet?", emptyList()),
                questions = listOf(QuestionView("Include in top highlights?", listOf(OptionView("Yes", recommended = true), OptionView("Put under details", recommended = false)))),
                selectOnly = true,
                single = true,
            ),
        )

        // Entry 3: expired request yesterday on Mac Studio.
        val expiredReq = RequestView(
            id = "hist-expired",
            kind = "confirm",
            createdAt = nowMs - 30L * 3_600_000L,
            agent = agentClaude,
            project = projectBilling,
            sessionTitle = "Run billing ledger compaction",
            agentKey = STUDIO_AGENT_KEY,
            source = "claude",
            contentHash = "h-hist-expired",
            confirm = ConfirmView(
                title = "Clear Staging Cache",
                context = listOf(ConfirmFieldView("cmd", "Command", "redis-cli FLUSHDB", "code")),
                detail = ConfirmDetailView("Flush staging Redis cache before replay.", "Clears staging keys only."),
                choices = listOf(ConfirmChoiceView(0, "Allow", "Flush staging", "primary", recommended = true)),
                submitLabel = "Confirm",
                expiresAt = nowMs - 29L * 3_600_000L,
            ),
        )

        // Entry 4: cancelled earlier entry.
        val cancelledReq = RequestView(
            id = "hist-cancelled",
            kind = "ask",
            createdAt = nowMs - 72L * 3_600_000L,
            agent = agentCursor,
            project = projectSampleApp,
            sessionTitle = "Plan the users table migration",
            agentKey = WAITING_AGENT_KEY,
            source = "cursor",
            contentHash = "h-hist-cancelled",
            ask = AskView(
                isMarkdown = true,
                message = MessageView("Want me to drop the deprecated `legacy_flags` column in the same migration?", emptyList()),
                questions = listOf(QuestionView("Drop column now?", listOf(OptionView("Yes", recommended = false), OptionView("Defer", recommended = true)))),
                selectOnly = false,
                single = true,
            ),
        )

        return listOf(
            HistoryEntry(
                id = InboxItem.key(HOME_MAC_ID, desktopAnsweredReq.id),
                macId = HOME_MAC_ID,
                macName = "MacBook Pro",
                request = desktopAnsweredReq,
                outcome = HistoryOutcome.ANSWERED_ELSEWHERE,
                answeredBy = "Desktop Popup",
                answeredAtMs = nowMs - 115L * 60_000L,
                answerSummary = "Yes",
            ),
            HistoryEntry(
                id = InboxItem.key(HOME_MAC_ID, formerTitleReq.id),
                macId = HOME_MAC_ID,
                macName = "MacBook Pro",
                request = formerTitleReq,
                outcome = HistoryOutcome.ANSWERED,
                answeredBy = "Phone",
                answeredAtMs = nowMs - 23L * 3_600_000L,
                answerSummary = "Yes, merge it",
            ),
            HistoryEntry(
                id = InboxItem.key(STUDIO_MAC_ID, expiredReq.id),
                macId = STUDIO_MAC_ID,
                macName = "Mac Studio",
                request = expiredReq,
                outcome = HistoryOutcome.EXPIRED,
                answeredAtMs = nowMs - 29L * 3_600_000L,
            ),
            HistoryEntry(
                id = InboxItem.key(HOME_MAC_ID, cancelledReq.id),
                macId = HOME_MAC_ID,
                macName = "MacBook Pro",
                request = cancelledReq,
                outcome = HistoryOutcome.CANCELLED,
                answeredAtMs = nowMs - 71L * 3_600_000L,
                answerSummary = "Cancelled",
            ),
        )
    }

    /** Generates 20 newest-first exchanges per rich session so 8/page pull-to-load traverses 3 pages. */
    fun sessionHistories(nowMs: Long): Map<String, List<SessionExchange>> {
        val channels = listOf("android", "popup", "away", "ios", "mute", "slack")
        val picBytes = MockPayloads.pngChart(accentRgb = Triple(16, 185, 129))
        val okPic = AssetRef(
            assetId = ASSET_HISTORY_PIC_OK_ID,
            name = "trace-capture.png",
            size = picBytes.size.toLong(),
            mime = "image/png",
            isImage = true,
            thumb = historyThumbBase64,
            preview = true,
            sha256 = Bytes.sha256Hex(picBytes),
        )
        val gonePic = AssetRef(
            assetId = ASSET_HISTORY_PIC_GONE_ID,
            name = "pruned-screenshot.png",
            size = 48_120L,
            mime = "image/png",
            isImage = true,
            gone = true,
        )

        fun buildSeries(prefix: String, count: Int): List<SessionExchange> = (0 until count).map { idx ->
            val number = count - idx
            val at = nowMs - 180_000L - idx * 3_600_000L
            val channel = channels[idx % channels.size]
            when (idx % 5) {
                0 -> SessionExchange(
                    id = "ex-$prefix-${"%02d".format(number)}",
                    at = at,
                    channel = channel,
                    markdown = true,
                    message = "Checked cache hit ratio on batch #$number: steady at **92.4%** with zero lock contention.",
                    qs = listOf(SessionQuestion("Keep batch size at 5000? #$number", selected = listOf("Yes, keep 5000"))),
                    notes = 1L,
                )
                1 -> SessionExchange(
                    id = "ex-$prefix-${"%02d".format(number)}",
                    at = at,
                    channel = channel,
                    markdown = true,
                    message = "Captured visual latency trace and archived snapshot for run #$number.",
                    attachments = 2L,
                    pictures = listOf(okPic, gonePic),
                    qs = listOf(
                        SessionQuestion("Approve snapshot #$number?", selected = listOf("Approve"), input = "Looks stable.", pictures = listOf(okPic)),
                    ),
                    attachmentAnnotations = listOf(
                        SessionAttachmentAnnotation(
                            kind = "image",
                            name = "trace-capture.png",
                            pictureId = ASSET_HISTORY_PIC_OK_ID,
                            entries = listOf(SessionTextAnnotation("p99 spike", "Expected during warmup")),
                        ),
                    ),
                )
                2 -> SessionExchange(
                    id = "ex-$prefix-${"%02d".format(number)}",
                    at = at,
                    channel = channel,
                    markdown = true,
                    message = "Background progress note #$number: replay verification completed cleanly.",
                    qs = emptyList(),
                    isNote = true,
                    noteReply = SessionNoteReply(SessionNoteReplyDelivery.Interject, "Also check backoff jitter.", attachments = 0L, notes = 0L),
                )
                3 -> SessionExchange(
                    id = "ex-$prefix-${"%02d".format(number)}",
                    at = at,
                    channel = channel,
                    markdown = true,
                    message = "Async note #$number: tests finished on idle worker.",
                    qs = emptyList(),
                    isNote = true,
                    noteReply = SessionNoteReply(SessionNoteReplyDelivery.Wake, "Re-run with strict mode enabled."),
                )
                else -> SessionExchange(
                    id = "ex-$prefix-${"%02d".format(number)}",
                    at = at,
                    channel = channel,
                    markdown = true,
                    message = "Two checkpoints before updating schema migration #$number.",
                    qs = listOf(
                        SessionQuestion("Target cluster #$number?", selected = listOf("Shadow Postgres")),
                        SessionQuestion("Extra guardrails?", input = "Throttle above 25s lag"),
                    ),
                )
            }
        }

        return mapOf(
            WAITING_AGENT_KEY to buildSeries("migrate", LONG_SESSION_COUNT),
            WORKING_AGENT_KEY to buildSeries("flaky", LONG_SESSION_COUNT),
            FOLD_SESSION_AGENT_KEY to buildSeries("timeout", 4),
            IDLE_AGENT_KEY to buildSeries("notes", 3),
        )
    }

    // MARK: Traffic Ledger

    fun trafficSnapshot(nowMs: Long, nearQuota: Boolean = false): Pair<TrafficStats, BrokerTraffic> {
        val zdt = Instant.ofEpochMilli(nowMs).atZone(ZoneOffset.UTC)
        val month = "%04d-%02d".format(zdt.year, zdt.monthValue)
        val brokerId = TrafficRecord.brokerId("broker.example.invalid")
        val phoneIn = if (nearQuota) 310_000_000L else 18_420_000L
        val phoneOut = if (nearQuota) 95_000_000L else 4_180_000L
        val homeIn = if (nearQuota) 280_000_000L else 12_650_000L
        val homeOut = if (nearQuota) 205_000_000L else 39_200_000L
        val studioIn = if (nearQuota) 20_000_000L else 5_100_000L
        val studioOut = if (nearQuota) 15_000_000L else 11_400_000L

        val phoneStats = TrafficStats(
            month = month,
            bytesIn = phoneIn,
            bytesOut = phoneOut,
            msgsIn = 1_420L,
            msgsOut = 386L,
        )
        val limit = 1_000_000_000L // 1 GB
        val records = listOf(
            TrafficRecord(
                deviceKind = "phone",
                broker = brokerId,
                month = month,
                macId = "mockphone00000000000000001",
                bytesIn = phoneIn,
                bytesOut = phoneOut,
                msgsIn = 1_420L,
                msgsOut = 386L,
                updatedAt = nowMs,
            ),
            TrafficRecord(
                deviceKind = "mac",
                broker = brokerId,
                month = month,
                macId = HOME_MAC_ID,
                bytesIn = homeIn,
                bytesOut = homeOut,
                msgsIn = 980L,
                msgsOut = 1_640L,
                updatedAt = nowMs - 30_000L,
                macName = "MacBook Pro",
            ),
            TrafficRecord(
                deviceKind = "mac",
                broker = brokerId,
                month = month,
                macId = STUDIO_MAC_ID,
                bytesIn = studioIn,
                bytesOut = studioOut,
                msgsIn = 410L,
                msgsOut = 620L,
                updatedAt = nowMs - 90_000L,
                macName = "Mac Studio",
            ),
        )
        val brokerTraffic = BrokerTraffic(
            broker = brokerId,
            month = month,
            records = records,
            limitBytes = limit,
            reminderPercent = if (nearQuota) 80 else null,
        )
        return phoneStats to brokerTraffic
    }
}
