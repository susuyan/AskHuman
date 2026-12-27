package com.naituw.humaninloop.feature.history

import com.naituw.humaninloop.engine.AppUiSnapshot
import com.naituw.humaninloop.engine.HistoryEntry
import com.naituw.humaninloop.engine.HistoryMatch
import com.naituw.humaninloop.engine.HistoryOutcome
import com.naituw.humaninloop.engine.MacLink
import com.naituw.humaninloop.engine.MacState
import com.naituw.humaninloop.engine.SessionTitleTimeline
import com.naituw.humaninloop.markdown.PreviewLine
import com.naituw.humaninloop.protocol.AgentRef
import com.naituw.humaninloop.protocol.AskView
import com.naituw.humaninloop.protocol.AnswerItem
import com.naituw.humaninloop.protocol.AnnotationItem
import com.naituw.humaninloop.protocol.AttachmentAnnotationGroup
import com.naituw.humaninloop.protocol.AttachmentAnnotationTarget
import com.naituw.humaninloop.protocol.TextAttachmentEntry
import com.naituw.humaninloop.protocol.AssetRef
import com.naituw.humaninloop.protocol.Caps
import com.naituw.humaninloop.protocol.ConfirmChoiceView
import com.naituw.humaninloop.protocol.ConfirmDetailView
import com.naituw.humaninloop.protocol.ConfirmView
import com.naituw.humaninloop.protocol.ImageMark
import com.naituw.humaninloop.protocol.ImageMarkGeometry
import com.naituw.humaninloop.protocol.InlineAssetRef
import com.naituw.humaninloop.webview.InlineAssetClickEvent
import com.naituw.humaninloop.webview.LineRange
import com.naituw.humaninloop.protocol.InlineAssetStatus
import com.naituw.humaninloop.protocol.MessageView
import com.naituw.humaninloop.protocol.OptionView
import com.naituw.humaninloop.protocol.ProjectRef
import com.naituw.humaninloop.protocol.QuestionView
import com.naituw.humaninloop.protocol.RequestView
import com.naituw.humaninloop.protocol.SessionAttachmentAnnotation
import com.naituw.humaninloop.protocol.SessionExchange
import com.naituw.humaninloop.protocol.SessionHistory
import com.naituw.humaninloop.protocol.SessionQuestion
import com.naituw.humaninloop.protocol.SessionTitleChange
import com.naituw.humaninloop.protocol.decodeThumbnailBytes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale

class HistoryLogicTest {

    @Test
    fun thumbnailsUseTheEncodingOfTheirSource() {
        val expected = byteArrayOf(0xfb.toByte(), 0xff.toByte())
        org.junit.Assert.assertArrayEquals(expected, decodeThumbnailBytes("-_8"))
        org.junit.Assert.assertArrayEquals(expected, decodeThumbnailBytes("data:image/png;base64,+/8="))
        assertNull(decodeThumbnailBytes("data:image/png;base64,-_8"))
        assertNull(decodeThumbnailBytes("***"))
        assertEquals("photo.png", historyExportName("../../photo.png"))
        assertEquals("attachment", historyExportName(".."))
    }

    private val utc: ZoneId = ZoneId.of("UTC")
    private val nowMs: Long = ZonedDateTime.of(2026, 6, 15, 14, 30, 0, 0, utc).toInstant().toEpochMilli()

    private fun msUtc(year: Int, month: Int, day: Int, hour: Int, minute: Int = 0): Long =
        ZonedDateTime.of(year, month, day, hour, minute, 0, 0, utc).toInstant().toEpochMilli()

    private fun sampleAskEntry(
        id: String,
        macId: String = "mac-a",
        macName: String = "Studio Mac",
        projectName: String = "SampleApp",
        agentKind: String = "claude",
        agentLabel: String = "Claude Code",
        sessionTitle: String? = "Refactor parser",
        agentKey: String? = "claude:sess-1",
        createdAtMs: Long = msUtc(2026, 6, 15, 10, 0),
        answeredAtMs: Long = msUtc(2026, 6, 15, 10, 5),
        outcome: HistoryOutcome = HistoryOutcome.ANSWERED,
        answeredBy: String? = null,
        messageText: String = "Should we keep strict validation?",
        questions: List<QuestionView> = listOf(
            QuestionView(
                text = "Pick validation mode",
                options = listOf(OptionView("Strict", recommended = true), OptionView("Lenient", recommended = false)),
            ),
        ),
        files: List<AssetRef> = emptyList(),
        inlineAssets: List<InlineAssetRef> = emptyList(),
        isNote: Boolean = false,
        answerSummary: String? = "Strict",
    ): HistoryEntry = HistoryEntry(
        id = id,
        macId = macId,
        macName = macName,
        request = RequestView(
            id = "req-$id",
            kind = "ask",
            createdAt = createdAtMs,
            agent = AgentRef(kind = agentKind, label = agentLabel),
            project = ProjectRef(key = projectName.lowercase(), name = projectName),
            sessionTitle = sessionTitle,
            agentKey = agentKey,
            source = "hook",
            contentHash = "hash-$id",
            ask = AskView(
                isMarkdown = true,
                message = MessageView(text = messageText, files = files),
                questions = questions,
                selectOnly = false,
                single = true,
                isNote = isNote,
            ),
            inlineAssets = inlineAssets,
        ),
        outcome = outcome,
        answeredBy = answeredBy,
        answeredAtMs = answeredAtMs,
        answerSummary = answerSummary,
    )

    private fun sampleConfirmEntry(
        id: String,
        macId: String = "mac-a",
        macName: String = "Studio Mac",
        answeredAtMs: Long = msUtc(2026, 6, 15, 9, 0),
        outcome: HistoryOutcome = HistoryOutcome.ANSWERED,
        answeredBy: String? = null,
        title: String = "Run database migration?",
        summary: String = "Applies migration 0042 to local dev database.",
        answerSummary: String? = "Approve",
    ): HistoryEntry = HistoryEntry(
        id = id,
        macId = macId,
        macName = macName,
        request = RequestView(
            id = "req-$id",
            kind = "confirm",
            createdAt = answeredAtMs - 60_000L,
            agent = AgentRef(kind = "codex", label = "Codex"),
            project = ProjectRef(key = "sampleapp", name = "SampleApp"),
            sessionTitle = "Migration review",
            agentKey = "codex:sess-2",
            source = "hook",
            contentHash = "hash-$id",
            confirm = ConfirmView(
                title = title,
                context = emptyList(),
                detail = ConfirmDetailView(summary = summary, bodyMd = ""),
                choices = listOf(
                    ConfirmChoiceView(0, "Approve", "Run migration", "primary", recommended = true),
                    ConfirmChoiceView(1, "Deny", "Skip migration", "destructive", recommended = false),
                ),
                submitLabel = "Submit",
                expiresAt = answeredAtMs + 60_000L,
            ),
        ),
        outcome = outcome,
        answeredBy = answeredBy,
        answeredAtMs = answeredAtMs,
        answerSummary = answerSummary,
    )

    @Test
    fun confirmationUsesWireIndexAndKeepsFreeTextSeparate() {
        val legacy = sampleConfirmEntry("1", answerSummary = "Do not Approve")
        assertNull(legacy.confirmReplay().wireIndex)
        val replay = legacy.copy(confirmWireIndex = 1, confirmChoice = "Deny", confirmInput = "Do not Approve").confirmReplay()
        assertEquals(1, replay.wireIndex)
        assertEquals("Deny", replay.label)
        assertEquals("Do not Approve", replay.note)
        assertEquals(0, legacy.copy(confirmChoice = "Approve").confirmReplay().wireIndex)
    }

    @Test
    fun structuredAnswersPreserveSelectionsTextAndAttachmentOnlyReplies() {
        val legacy = sampleAskEntry("1", answerSummary = "Strict")
        assertTrue(legacy.replyAt(0, null).selected.isEmpty())
        val entry = legacy.copy(answers = listOf(AnswerItem(q = 0, sel = listOf(1), text = "Strict")))
        val reply = entry.replyAt(0, null)
        assertEquals(listOf("Lenient"), reply.selected)
        assertEquals("Strict", reply.input)
        assertTrue(legacy.copy(answers = listOf(AnswerItem(q = 0, files = listOf("f")))).replyAt(0, null).hasAnswer)
        assertTrue(SessionQuestion("q", images = 1).hasAnswer)
        assertTrue(SessionQuestion("q", files = 1).hasAnswer)
        assertFalse(SessionQuestion("q", input = "  ").hasAnswer)
        assertEquals(SessionChannelKind.MOBILE, SessionChannelKind.fromWire("ios"))
    }

    @Test
    fun fileAnnotationsRequireTheirOwnTargetEvenWhenTheQuoteMatchesTheMessage() {
        val entry = sampleAskEntry("1", messageText = "shared").copy(
            annotations = listOf(AnnotationItem("shared", "prompt")),
            attachmentAnnotations = listOf(
                AttachmentAnnotationGroup.Text(
                    AttachmentAnnotationTarget.Attachment(assetId = "a"),
                    listOf(TextAttachmentEntry("shared", "file")),
                ),
                AttachmentAnnotationGroup.Text(
                    AttachmentAnnotationTarget.LinkedFile("a"),
                    listOf(TextAttachmentEntry("shared", "linked")),
                ),
            ),
        )
        assertEquals(listOf("prompt"), entry.promptNotes().map { it.second })
        assertTrue(entry.copy(annotations = emptyList()).promptNotes().isEmpty())
        assertEquals(listOf("file"), entry.fileNotes("a").map { it.note })
        assertTrue(entry.fileNotes("b").isEmpty())
    }

    // ---- 1. Chronological grouping tests ----

    @Test
    fun chronologicalGrouping_bucketsTodayYesterdayEarlierAndSortsNewestFirst() {
        val todayEarly = sampleAskEntry("t1", answeredAtMs = msUtc(2026, 6, 15, 0, 5))
        val todayLate = sampleAskEntry("t2", answeredAtMs = msUtc(2026, 6, 15, 13, 55))
        val todayFutureSkew = sampleAskEntry("t3", answeredAtMs = msUtc(2026, 6, 15, 16, 0))
        val yesterdayLate = sampleAskEntry("y2", answeredAtMs = msUtc(2026, 6, 14, 23, 59))
        val yesterdayEarly = sampleAskEntry("y1", answeredAtMs = msUtc(2026, 6, 14, 0, 1))
        val twoDaysAgo = sampleAskEntry("e1", answeredAtMs = msUtc(2026, 6, 13, 23, 59))
        val lastYear = sampleAskEntry("e2", answeredAtMs = msUtc(2025, 12, 20, 10, 0))

        val matches = listOf(lastYear, yesterdayEarly, todayEarly, twoDaysAgo, todayLate, yesterdayLate, todayFutureSkew)
            .map { HistoryMatch(it) }

        val sections = HistoryListLogic.groupChronologically(matches, nowMs, utc)

        assertEquals(
            listOf(HistoryTimeSection.TODAY, HistoryTimeSection.YESTERDAY, HistoryTimeSection.EARLIER),
            sections.map { it.section },
        )
        assertEquals(listOf("t3", "t2", "t1"), sections[0].items.map { it.id })
        assertEquals(listOf("y2", "y1"), sections[1].items.map { it.id })
        assertEquals(listOf("e1", "e2"), sections[2].items.map { it.id })
    }

    @Test
    fun chronologicalGrouping_omitsEmptySectionsAndRespectsTimezoneBoundary() {
        // 2026-06-15 01:00 UTC is still 2026-06-14 21:00 in America/New_York (UTC-4).
        val nyZone = ZoneId.of("America/New_York")
        val refNowMs = msUtc(2026, 6, 15, 14, 0) // 2026-06-15 10:00 EDT
        val crossMidnightEntry = sampleAskEntry("ny", answeredAtMs = msUtc(2026, 6, 15, 1, 0))

        assertEquals(HistoryTimeSection.TODAY, HistoryListLogic.timeSectionFor(crossMidnightEntry.answeredAtMs, refNowMs, utc))
        assertEquals(HistoryTimeSection.YESTERDAY, HistoryListLogic.timeSectionFor(crossMidnightEntry.answeredAtMs, refNowMs, nyZone))

        val groups = HistoryListLogic.groupChronologically(listOf(HistoryMatch(crossMidnightEntry)), refNowMs, nyZone)
        assertEquals(1, groups.size)
        assertEquals(HistoryTimeSection.YESTERDAY, groups.single().section)
    }

    // ---- 2. Filter logic tests (Mac + all 6 outcome categories) ----

    @Test
    fun outcomeFilters_partitionEveryOutcomeCategoryDisjointly() {
        val answeredAsk = sampleAskEntry("ask-ans", outcome = HistoryOutcome.ANSWERED)
        val confirmed = sampleConfirmEntry("cfm-ans", outcome = HistoryOutcome.ANSWERED)
        val elsewhere = sampleAskEntry("else", outcome = HistoryOutcome.ANSWERED_ELSEWHERE, answeredBy = "Slack")
        val elsewhereConfirm = sampleConfirmEntry("cfm-else", outcome = HistoryOutcome.ANSWERED_ELSEWHERE, answeredBy = "Mac popup")
        val expired = sampleAskEntry("exp", outcome = HistoryOutcome.EXPIRED)
        val cancelled = sampleAskEntry("can", outcome = HistoryOutcome.CANCELLED)

        val allEntries = listOf(answeredAsk, confirmed, elsewhere, elsewhereConfirm, expired, cancelled)
        val snapshot = AppUiSnapshot(history = allEntries)

        fun idsFor(outcome: HistoryOutcomeFilter): List<String> =
            HistoryListLogic.searchAndFilter(snapshot, HistoryFilterState(outcome = outcome)).map { it.entry.id }

        assertEquals(allEntries.map { it.id }, idsFor(HistoryOutcomeFilter.ALL))
        assertEquals(listOf("ask-ans"), idsFor(HistoryOutcomeFilter.ANSWERED))
        assertEquals(listOf("cfm-ans"), idsFor(HistoryOutcomeFilter.CONFIRMED))
        assertEquals(listOf("else", "cfm-else"), idsFor(HistoryOutcomeFilter.HANDLED_ELSEWHERE))
        assertEquals(listOf("exp"), idsFor(HistoryOutcomeFilter.EXPIRED))
        assertEquals(listOf("can"), idsFor(HistoryOutcomeFilter.CANCELLED))

        // Verify union of the 5 specific filters covers every entry with zero overlap.
        val specificIds = listOf(
            HistoryOutcomeFilter.ANSWERED,
            HistoryOutcomeFilter.CONFIRMED,
            HistoryOutcomeFilter.HANDLED_ELSEWHERE,
            HistoryOutcomeFilter.EXPIRED,
            HistoryOutcomeFilter.CANCELLED,
        ).flatMap { idsFor(it) }
        assertEquals(allEntries.size, specificIds.size)
        assertEquals(allEntries.map { it.id }.toSet(), specificIds.toSet())
    }

    @Test
    fun macAndOutcomeAndQueryFilters_combineCleanly() {
        val macA1 = sampleAskEntry("a1", macId = "mac-a", macName = "Mac Studio", messageText = "Deploy canary build?")
        val macA2 = sampleAskEntry("a2", macId = "mac-a", macName = "Mac Studio", outcome = HistoryOutcome.CANCELLED, messageText = "Deploy staging build?")
        val macB1 = sampleAskEntry("b1", macId = "mac-b", macName = "MacBook Air", messageText = "Deploy canary build?")

        val snapshot = AppUiSnapshot(history = listOf(macA1, macA2, macB1))

        val filtered = HistoryListLogic.searchAndFilter(
            snapshot = snapshot,
            filter = HistoryFilterState(
                query = "deploy",
                macId = "mac-a",
                outcome = HistoryOutcomeFilter.CANCELLED,
            ),
        )
        assertEquals(listOf("a2"), filtered.map { it.entry.id })
        assertNull(filtered.single().matchedFormerTitle)
    }

    @Test
    fun availableMacs_combinesPairedMacsAndUnpairedHistoryMacsWithoutDuplicates() {
        val paired = listOf(
            MacState(
                id = "mac-a",
                name = "Workstation",
                macName = "Workstation",
                link = MacLink.ONLINE,
                caps = Caps(newTask = true, interject = true, watch = true),
                pairedAtMs = 1L,
            ),
        )
        val history = listOf(
            sampleAskEntry("h1", macId = "mac-a", macName = "Old Alias"),
            sampleAskEntry("h2", macId = "mac-legacy", macName = "Archived Laptop"),
        )
        val macs = HistoryListLogic.availableMacs(history, paired)
        assertEquals(listOf("mac-a" to "Workstation", "mac-legacy" to "Archived Laptop"), macs)
    }

    // ---- 3. Former-session-title match badge mapping tests ----

    @Test
    fun formerSessionTitleSearch_mapsMatchedFormerTitleBadgeOnlyWhenMatchCameFromTimeline() {
        val timeline = SessionTitleTimeline.cleaned(
            listOf(
                SessionTitleChange(t = msUtc(2026, 6, 15, 8, 0), title = "Initial OAuth Investigation", src = "auto"),
                SessionTitleChange(t = msUtc(2026, 6, 15, 11, 0), title = "Finalize Auth Cleanup", src = "manual"),
            ),
        )
        // Entry asked at 09:00 (when timeline title was "Initial OAuth Investigation"), but its snapshot carries the newer title.
        val entryAskedDuringOldTitle = sampleAskEntry(
            id = "e-old",
            macId = "mac-a",
            agentKey = "claude:sess-auth",
            sessionTitle = "Finalize Auth Cleanup",
            createdAtMs = msUtc(2026, 6, 15, 9, 0),
            answeredAtMs = msUtc(2026, 6, 15, 9, 5),
            messageText = "Ready to ship token refresh?",
        )
        // Entry asked at 12:00 (after rename, so timeline title at 12:00 is "Finalize Auth Cleanup").
        val entryAskedAfterRename = sampleAskEntry(
            id = "e-new",
            macId = "mac-a",
            agentKey = "claude:sess-auth",
            sessionTitle = "Finalize Auth Cleanup",
            createdAtMs = msUtc(2026, 6, 15, 12, 0),
            answeredAtMs = msUtc(2026, 6, 15, 12, 5),
            messageText = "Ready to merge PR?",
        )

        val snapshot = AppUiSnapshot(
            history = listOf(entryAskedAfterRename, entryAskedDuringOldTitle),
            titleTimelines = mapOf("mac-a|claude:sess-auth" to timeline),
        )

        // Searching "OAuth" matches ONLY e-old via its former session title, and populates matchedFormerTitle!
        val formerHits = HistoryListLogic.searchAndFilter(snapshot, HistoryFilterState(query = "oauth"))
        assertEquals(1, formerHits.size)
        assertEquals("e-old", formerHits.single().entry.id)
        assertEquals("Initial OAuth Investigation", formerHits.single().matchedFormerTitle)

        val grouped = HistoryListLogic.groupChronologically(formerHits, nowMs, utc)
        assertEquals("Initial OAuth Investigation", grouped.single().items.single().matchedFormerTitle)

        // Searching "token refresh" hits e-old directly -> matchedFormerTitle MUST be null (no former-name badge).
        val directHits = HistoryListLogic.searchAndFilter(snapshot, HistoryFilterState(query = "token refresh"))
        assertEquals(1, directHits.size)
        assertNull(directHits.single().matchedFormerTitle)

        val directRow = HistoryListLogic.mapRowItem(directHits.single())
        assertNull(directRow.matchedFormerTitle)
    }

    @Test
    fun extendedDirectMatch_clearsFormerTitleBadgeWhenDeepBodyAlsoContainsQuery() {
        val longBody = "Intro ".repeat(30) + "unique_oauth_detail_after_100_chars"
        val timeline = SessionTitleTimeline.cleaned(
            listOf(
                SessionTitleChange(t = msUtc(2026, 6, 15, 8, 0), title = "unique_oauth_detail_after_100_chars", src = "auto"),
                SessionTitleChange(t = msUtc(2026, 6, 15, 11, 0), title = "Current Session", src = "manual"),
            ),
        )
        val entry = sampleAskEntry(
            id = "e-deep",
            macId = "mac-a",
            agentKey = "claude:sess-deep",
            sessionTitle = "Current Session",
            createdAtMs = msUtc(2026, 6, 15, 9, 0),
            messageText = longBody,
        )
        val snapshot = AppUiSnapshot(
            history = listOf(entry),
            titleTimelines = mapOf("mac-a|claude:sess-deep" to timeline),
        )

        val hits = HistoryListLogic.searchAndFilter(snapshot, HistoryFilterState(query = "unique_oauth_detail"))
        assertEquals(1, hits.size)
        assertNull(hits.single().matchedFormerTitle)
    }

    // ---- 4. PreviewLine clipping, attachment counts, HistoryPictures & SessionHistory pagination ----

    @Test
    fun rowMapping_clipsPreviewTo100CharsAndDeduplicatesAttachmentCount() {
        val longMarkdown = "**Heading** " + "word ".repeat(50)
        val file1 = AssetRef("a1", "diagram.png", 4096, "image/png", isImage = true)
        val file2 = AssetRef("a2", "report.pdf", 8192, "application/pdf", isImage = false)
        val inlineSameAsFile1 = InlineAssetRef(listOf("ref1"), InlineAssetStatus.FILE, asset = file1)
        val inlineExtra = InlineAssetRef(
            listOf("ref2"),
            InlineAssetStatus.FILE,
            asset = AssetRef("a3", "patch.diff", 1024, "text/x-diff", isImage = false),
        )
        val inlineMissing = InlineAssetRef(listOf("ref3"), InlineAssetStatus.MISSING, asset = null)

        val entry = sampleAskEntry(
            id = "clip",
            messageText = longMarkdown,
            files = listOf(file1, file2),
            inlineAssets = listOf(inlineSameAsFile1, inlineExtra, inlineMissing),
        )
        val row = HistoryListLogic.mapRowItem(HistoryMatch(entry))
        assertTrue(row.previewLine.codePointCount(0, row.previewLine.length) <= PreviewLine.MAX_CHARS + 1)
        assertTrue(row.previewLine.endsWith("…"))
        assertEquals(3, row.attachmentCount)
    }

    @Test
    fun inlineFilesOpenTheSelectedAssetAndPreserveItsLineRange() {
        val file = AssetRef("a", "sample.txt", 50, "text/plain", isImage = false)
        val ref = InlineAssetRef(listOf("file"), InlineAssetStatus.FILE, file)
        var opened: Pair<AssetRef, LineRange?>? = null
        val config = historyInlineFiles(listOf(ref), HistoryPictures(null), emptyMap()) { asset, lines ->
            opened = asset to lines
        }
        config.onOpenInlineAsset!!(InlineAssetClickEvent("file", "sample.txt#L2-L4"))
        assertEquals(file to LineRange(2, 4), opened)
    }

    @Test
    fun historyPicturesAndNamesLeft_preserveOrderAndHideShownImages() {
        val img1 = AssetRef("p1", "one.png", 1000, "image/png", isImage = true)
        val pdf1 = AssetRef("f1", "spec.pdf", 2000, "application/pdf", isImage = false)
        val img2Gone = AssetRef("p2", "two.png", 1000, "image/png", isImage = true, gone = true)
        val replyImg = AssetRef("r1", "reply.jpg", 1200, "image/jpeg", isImage = true)

        val exchange = SessionExchange(
            id = "ex-1",
            at = nowMs,
            channel = "ios",
            message = "Check screenshots",
            pictures = listOf(img1, img2Gone),
            qs = listOf(SessionQuestion(text = "Looks right?", selected = listOf("Yes"), pictures = listOf(replyImg))),
            attachmentAnnotations = listOf(
                SessionAttachmentAnnotation(
                    kind = "image",
                    name = "one.png",
                    pictureId = "p1",
                    marks = listOf(ImageMark(number = 1, geometry = ImageMarkGeometry.Pin(0.4, 0.6), note = "Check spacing")),
                ),
            ),
        )

        val pictures = HistoryPictures(exchange)
        assertEquals(listOf("p1", "p2", "r1"), pictures.all.map { it.assetId })
        assertEquals(listOf("p1", "r1"), pictures.viewable.map { it.assetId })
        assertEquals(listOf("r1"), pictures.repliesOf(0).map { it.assetId })
        assertTrue(pictures.repliesOf(1).isEmpty())

        // A thumbnail can be available only for the second image.
        val remaining = HistoryListLogic.namesLeftAfterPictures(listOf(img1, pdf1, img2Gone), shown = listOf(img2Gone))
        assertEquals(listOf("p1", "f1"), remaining.map { it.assetId })

        val webMarks = HistoryListLogic.readonlyWebImageMarksByAssetId(exchange.attachmentAnnotations)
        assertEquals(1, webMarks["p1"]?.size)
        assertEquals("Check spacing", webMarks["p1"]?.first()?.note)
    }

    @Test
    fun sessionHistoryPaginator_advancesCursorByOldestAndDeduplicatesAcrossPages() {
        val page1Items = (1..8).map { i ->
            SessionExchange(
                id = "ex-${20 - i}",
                at = nowMs - i * 60_000L,
                channel = "ios",
                message = "Message $i",
                qs = emptyList(),
            )
        }
        val state0 = SessionHistoryPageState()
        assertEquals(nowMs to null, state0.nextCursor(nowMs))

        val state1 = state0.mergePage(
            SessionHistory(reqId = "r1", agentKey = "claude:s1", items = page1Items, more = true),
        )
        assertEquals(8, state1.items.size)
        assertFalse(state1.reachedStart)
        val (cursorMs, cursorId) = state1.nextCursor(nowMs)
        assertEquals(nowMs - 8 * 60_000L, cursorMs)
        assertEquals("ex-12", cursorId)

        // Second page repeats ex-12 and adds two older exchanges, signaling more = false.
        val page2Items = listOf(
            page1Items.last(),
            SessionExchange(id = "ex-11", at = nowMs - 9 * 60_000L, channel = "popup", message = "Older 1", qs = emptyList()),
            SessionExchange(id = "ex-10", at = nowMs - 10 * 60_000L, channel = "away", message = "Older 2", qs = emptyList()),
        )
        val state2 = state1.mergePage(
            SessionHistory(reqId = "r2", agentKey = "claude:s1", items = page2Items, more = false),
        )
        assertEquals(10, state2.items.size)
        assertTrue(state2.reachedStart)
        assertEquals("ex-19", state2.items.first().id)
        assertEquals("ex-10", state2.items.last().id)

        // Hydrating a single exchange replaces it in place.
        val hydrated = state2.items.last().copy(message = "Hydrated older message")
        val state3 = state2.replaceExchange(hydrated)
        assertEquals("Hydrated older message", state3.items.last().message)
    }

    @Test
    fun findState_coordinatesWebAndNativeMatchesWithWrapAround() {
        var state = HistoryFindState(isOpen = true)
            .withQuery("alpha")
            .withCounts(webCount = 2, nativeCount = 3)

        assertEquals(5, state.totalMatches)
        assertEquals(1, state.displayPosition)
        assertEquals(0, state.activeWebIndex)
        assertNull(state.activeNativeIndex)

        // Step across WebView matches into native matches.
        state = state.next() // global 1 -> web 1
        assertEquals(1, state.activeWebIndex)
        assertNull(state.activeNativeIndex)

        state = state.next() // global 2 -> native 0
        assertNull(state.activeWebIndex)
        assertEquals(0, state.activeNativeIndex)
        assertEquals(3, state.displayPosition)

        // Wrap around backwards from 0 -> 4 (native 2).
        state = state.previous().previous().previous()
        assertEquals(5, state.displayPosition)
        assertEquals(2, state.activeNativeIndex)
    }

    @Test
    fun compactTimestamp_formatsSameDaySameYearAndEarlierYear() {
        val sameDay = HistoryListLogic.formatCompactTimestamp(msUtc(2026, 6, 15, 9, 15), nowMs, utc, Locale.US)
        val sameYear = HistoryListLogic.formatCompactTimestamp(msUtc(2026, 3, 4, 9, 15), nowMs, utc, Locale.US)
        val prevYear = HistoryListLogic.formatCompactTimestamp(msUtc(2025, 12, 6, 9, 15), nowMs, utc, Locale.US)
        val prevYearZh = HistoryListLogic.formatCompactTimestamp(msUtc(2025, 12, 6, 9, 15), nowMs, utc, Locale.SIMPLIFIED_CHINESE)

        assertTrue(sameDay.contains("9:15"))
        assertEquals("Mar 4", sameYear)
        assertEquals("Dec 6, 2025", prevYear)
        assertEquals("2025年12月6日", prevYearZh)
    }

    @Test
    fun attachmentKindDetection_routesHtmlPdfMarkdownDiffCodeTextAndImages() {
        assertEquals(
            HistoryAttachmentKind.IMAGE,
            HistoryAttachmentKind.detect(AssetRef("1", "photo.webp", 100, "image/webp", isImage = true)),
        )
        assertEquals(
            HistoryAttachmentKind.HTML,
            HistoryAttachmentKind.detect(AssetRef("2", "preview.html", 100, "text/html", isImage = false)),
        )
        assertEquals(
            HistoryAttachmentKind.PDF,
            HistoryAttachmentKind.detect(AssetRef("3", "design.pdf", 100, "application/pdf", isImage = false)),
        )
        assertEquals(
            HistoryAttachmentKind.MARKDOWN,
            HistoryAttachmentKind.detect(AssetRef("4", "README.md", 100, "text/markdown", isImage = false)),
        )
        assertEquals(
            HistoryAttachmentKind.DIFF,
            HistoryAttachmentKind.detect(AssetRef("5", "fix.patch", 100, "text/plain", isImage = false)),
        )
        assertEquals(
            HistoryAttachmentKind.CODE,
            HistoryAttachmentKind.detect(AssetRef("6", "Main.kt", 100, "text/plain", isImage = false)),
        )
        assertEquals(
            HistoryAttachmentKind.PLAIN_TEXT,
            HistoryAttachmentKind.detect(AssetRef("7", "notes.txt", 100, "text/plain", isImage = false)),
        )
        assertEquals(
            HistoryAttachmentKind.BINARY,
            HistoryAttachmentKind.detect(AssetRef("8", "archive.bin", 100, "application/octet-stream", isImage = false)),
        )
    }

    @Test
    fun prunedImageErrorClassifier_distinguishesMacPrunedErrorsFromOfflineErrors() {
        assertTrue(isPrunedImageError(com.naituw.humaninloop.engine.BackendException.UnknownRequest()))
        assertTrue(isPrunedImageError(com.naituw.humaninloop.engine.BackendException.Unavailable("file_not_found")))
        assertTrue(isPrunedImageError(com.naituw.humaninloop.engine.BackendException.Rejected("gone")))
        assertFalse(isPrunedImageError(com.naituw.humaninloop.engine.BackendException.MacOffline()))
        assertFalse(isPrunedImageError(com.naituw.humaninloop.engine.BackendException.TimedOut()))
    }
}
