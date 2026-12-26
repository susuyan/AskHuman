package com.naituw.humaninloop.feature.inbox

import com.naituw.humaninloop.design.SyncState
import com.naituw.humaninloop.engine.AppUiSnapshot
import com.naituw.humaninloop.engine.BrokerTraffic
import com.naituw.humaninloop.engine.ConnectionPhase
import com.naituw.humaninloop.engine.EngineState
import com.naituw.humaninloop.engine.InboxFilter
import com.naituw.humaninloop.engine.InboxItem
import com.naituw.humaninloop.engine.InboxTypeFilter
import com.naituw.humaninloop.engine.MacLink
import com.naituw.humaninloop.engine.MacState
import com.naituw.humaninloop.engine.RequestPageRow
import com.naituw.humaninloop.engine.RequestState
import com.naituw.humaninloop.engine.SyncStatus
import com.naituw.humaninloop.engine.TrafficStats
import com.naituw.humaninloop.engine.projectRequestPages
import com.naituw.humaninloop.protocol.AgentRef
import com.naituw.humaninloop.protocol.AskView
import com.naituw.humaninloop.protocol.Caps
import com.naituw.humaninloop.protocol.ConfirmDetailView
import com.naituw.humaninloop.protocol.ConfirmView
import com.naituw.humaninloop.protocol.MarkBook
import com.naituw.humaninloop.protocol.MarkEntry
import com.naituw.humaninloop.protocol.MarkView
import com.naituw.humaninloop.protocol.MessageView
import com.naituw.humaninloop.protocol.ProjectRef
import com.naituw.humaninloop.protocol.QuestionView
import com.naituw.humaninloop.protocol.RequestSummary
import com.naituw.humaninloop.protocol.RequestView
import com.naituw.humaninloop.protocol.TrafficRecord
import com.naituw.humaninloop.store.ClosedTrafficReminder
import com.naituw.humaninloop.store.TrafficReminder
import com.naituw.humaninloop.store.TrafficReminderStep
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InboxHelpersTest {

    @Test
    fun syncStatusMapsCleanlyToDesignSyncState() {
        assertEquals(SyncState.Idle, mapSyncStatus(SyncStatus.UP_TO_DATE))
        assertEquals(SyncState.Updating, mapSyncStatus(SyncStatus.UPDATING))
        assertEquals(SyncState.Reconnecting, mapSyncStatus(SyncStatus.RECONNECTING))
        assertEquals(SyncState.Refused, mapSyncStatus(SyncStatus.REFUSED))
    }

    @Test
    fun sessionMarkNormalizesProtocolIconPrefix() {
        val iconMark = MarkView(glyph = "i:rocket", color = "cobalt", label = "Deploy").toSessionMarkDisplay()
        assertEquals("icon:rocket", iconMark.glyph)
        assertEquals("cobalt", iconMark.color)
        assertEquals("Deploy", iconMark.label)

        val textMark = MarkView(glyph = "A", color = "slate", label = "").toSessionMarkDisplay()
        assertEquals("A", textMark.glyph)
    }

    @Test
    fun resolveSessionMarkLooksUpAgentKeyInMarkBook() {
        val item = sampleAskItem(macId = "m1", requestId = "r1", agentKey = "claude:sess-1")
        val marks = MarkBook().withMacEntries(
            "m1",
            listOf(MarkEntry(key = "claude:sess-1", glyph = "i:bolt", color = "amber", label = "API", updatedAtMs = 1L)),
        )
        val engine = EngineState(marks = marks)
        val resolved = resolveSessionMark(engine, item)
        assertNotNull(resolved)
        assertEquals("icon:bolt", resolved!!.glyph)
        assertEquals("API", resolved.label)
    }

    @Test
    fun formatInboxPreviewStripsMarkdownAndCapsAt100Chars() {
        val longMd = "# Heading\n\n**Bold** text with `inline_code` and a [link](https://example.invalid) " +
            "followed by plenty of filler words so the preview definitely exceeds one hundred characters."
        val item = sampleAskItem(macId = "m1", requestId = "r1", preview = longMd)
        val result = formatInboxPreview(item)
        assertTrue(result.isNotEmpty())
        assertTrue(result.endsWith("…"))
        assertTrue(result.length <= 101)
        assertFalse(result.contains("**"))
        assertFalse(result.contains("https://example.invalid"))
    }

    @Test
    fun buildInboxNoticesFollowsPriorityAndFiltersOfflineMacsByPendingItems() {
        val macOnline = sampleMac(id = "m1", name = "Studio", link = MacLink.ONLINE)
        val macOfflineWithPending = sampleMac(id = "m2", name = "Book", link = MacLink.MAC_OFFLINE)
        val macOfflineEmpty = sampleMac(id = "m3", name = "Mini", link = MacLink.MAC_OFFLINE)

        val engine = EngineState(
            phase = ConnectionPhase.Refused("quota"),
            macs = listOf(macOnline, macOfflineWithPending, macOfflineEmpty),
            inbox = listOf(sampleAskItem(macId = "m2", requestId = "r1")),
            clockSkew = true,
            brokerTraffic = BrokerTraffic(
                broker = "broker.example.invalid",
                month = "2026-12",
                records = listOf(
                    TrafficRecord(
                        broker = "broker.example.invalid",
                        month = "2026-12",
                        macId = "0102030405060708",
                        bytesIn = (TrafficReminder.GIGABYTE * 9L) / 10L, // 90% of 1 GiB
                        bytesOut = 0L,
                        msgsIn = 10L,
                        msgsOut = 0L,
                        updatedAt = 1_000L,
                    ),
                ),
            ),
        )

        val notices = buildInboxNotices(
            engine = engine,
            brokerTrouble = true,
            trafficStep = TrafficReminderStep.GB_1,
            closedTrafficReminder = null,
        )

        assertEquals(4, notices.size)
        assertTrue(notices[0] is InboxNotice.BrokerRefused)
        val traffic = notices[1] as InboxNotice.MonthlyTrafficReminder
        assertEquals(1, traffic.reminder.gigabytes)
        assertFalse(traffic.reminder.reached)
        assertTrue(notices[2] is InboxNotice.ClockSkew)
        val offline = notices[3] as InboxNotice.MacOffline
        assertEquals("m2", offline.macId)
    }

    @Test
    fun trafficReminderRespectsDismissalAndReappearsAtNextStepOrMonth() {
        val engine = EngineState(
            phase = ConnectionPhase.Connected("direct"),
            macs = listOf(sampleMac(id = "m1", name = "Studio", link = MacLink.ONLINE)),
            traffic = TrafficStats(
                month = "2026-12",
                bytesIn = TrafficReminder.GIGABYTE + 1_024L, // > 1 GiB (100% reached)
                bytesOut = 0L,
                msgsIn = 1L,
                msgsOut = 0L,
            ),
        )

        val active = computeActiveTrafficReminder(engine, TrafficReminderStep.GB_1, closed = null)
        assertNotNull(active)
        assertTrue(active!!.reminder.reached)
        assertEquals(1, active.reminder.gigabytes)

        // Dismissed for 1 GB in 2026-12 -> hidden
        val hidden = computeActiveTrafficReminder(
            engine,
            TrafficReminderStep.GB_1,
            closed = ClosedTrafficReminder("2026-12", 1),
        )
        assertNull(hidden)

        // Dismissed in prior month -> shows again in 2026-12
        val nextMonth = computeActiveTrafficReminder(
            engine,
            TrafficReminderStep.GB_1,
            closed = ClosedTrafficReminder("2026-11", 1),
        )
        assertNotNull(nextMonth)

        // Usage crosses 80% of 2 GB -> reappears even if 1 GB was dismissed
        val approachingTwoGb = engine.copy(
            traffic = engine.traffic!!.copy(bytesIn = (TrafficReminder.GIGABYTE * 19L) / 10L),
        )
        val nextStep = computeActiveTrafficReminder(
            approachingTwoGb,
            TrafficReminderStep.GB_1,
            closed = ClosedTrafficReminder("2026-12", 1),
        )
        assertNotNull(nextStep)
        assertEquals(2, nextStep!!.reminder.gigabytes)
        assertFalse(nextStep.reminder.reached)
    }

    @Test
    fun brokerTroubleNoticeAppearsOnlyWhenReconnectingAndTriggered() {
        val mac = sampleMac(id = "m1", name = "Studio", link = MacLink.BROKER_DOWN)
        val engine = EngineState(
            phase = ConnectionPhase.Backoff(retryAtMs = 99_999L, reason = "timeout"),
            troubleNotice = false,
            macs = listOf(mac),
        )

        assertTrue(buildInboxNotices(engine, brokerTrouble = false).isEmpty())
        val after10s = buildInboxNotices(engine, brokerTrouble = true)
        assertEquals(listOf(InboxNotice.BrokerTrouble), after10s)

        val viaEngineFlag = buildInboxNotices(engine.copy(troubleNotice = true), brokerTrouble = false)
        assertEquals(listOf(InboxNotice.BrokerTrouble), viaEngineFlag)
    }

    @Test
    fun swipeActionsMatchOfflineRemoveAndOnlineNotesOnlyPrecedence() {
        val offlineMac = sampleMac(id = "m-off", name = "OfflineBook", link = MacLink.MAC_OFFLINE)
        val onlineMac = sampleMac(id = "m-on", name = "OnlineStudio", link = MacLink.ONLINE)

        val offlineAsk = sampleAskItem(macId = "m-off", requestId = "r-off")
        val onlineNote1 = sampleAskItem(macId = "m-on", requestId = "n1", isNote = true, sequence = 1L)
        val onlineNote2 = sampleAskItem(macId = "m-on", requestId = "n2", isNote = true, sequence = 2L)
        val onlineAsk = sampleAskItem(macId = "m-on", requestId = "q1", isNote = false, sequence = 3L)
        val onlineConfirm = sampleConfirmItem(macId = "m-on", requestId = "c1")

        val engine = EngineState(
            macs = listOf(offlineMac, onlineMac),
            inbox = listOf(offlineAsk, onlineNote1, onlineNote2, onlineAsk, onlineConfirm),
        )

        // Offline Mac -> Remove for now
        val offlineRow = projectRequestPages(listOf(offlineAsk)).rows.single()
        assertEquals(InboxSwipeAction.REMOVE_FOR_NOW, resolveSwipeAction(offlineRow, engine))

        // Online notes-only folded row -> All received
        val notesOnlyRow = projectRequestPages(listOf(onlineNote1, onlineNote2)).rows.single()
        assertTrue(notesOnlyRow.isGroup)
        assertEquals(InboxSwipeAction.MARK_ALL_RECEIVED, resolveSwipeAction(notesOnlyRow, engine))

        val single = projectRequestPages(listOf(onlineNote1)).rows.single()
        assertEquals(InboxSwipeAction.NONE, resolveSwipeAction(single, engine))
        assertFalse(canMarkAllReceived(notesOnlyRow, engine.copy(inbox = listOf(onlineNote1))))
        assertFalse(canMarkAllReceived(notesOnlyRow, engine.copy(inbox = listOf(
            onlineNote1, onlineNote2.copy(state = RequestState.Sending("sending", 1)),
        ))))

        // Notes-only row with local draft -> no swipe action (never discard a draft silently)
        val notesWithDraft = projectRequestPages(
            listOf(onlineNote1, onlineNote2),
            hasDraft = { it.requestId == "n1" },
        ).rows.single()
        assertEquals(InboxSwipeAction.NONE, resolveSwipeAction(notesWithDraft, engine))

        // Mixed notes + active question row -> no swipe action
        val mixedRow = projectRequestPages(listOf(onlineNote1, onlineAsk)).rows.single()
        assertEquals(InboxSwipeAction.NONE, resolveSwipeAction(mixedRow, engine))
        val filtered = AppUiSnapshot(
            engine = engine,
            orderedRows = listOf(notesOnlyRow),
            unfilteredRows = projectRequestPages(listOf(onlineNote1, onlineNote2, onlineAsk)).rows,
        )
        assertEquals(InboxSwipeAction.NONE, filtered.swipeActionFor(notesOnlyRow))
        assertEquals(onlineAsk.id, filtered.rowForMember(onlineNote1.id)?.question?.id)
        val pure = filtered.copy(unfilteredRows = listOf(notesOnlyRow))
        assertEquals(InboxSwipeAction.MARK_ALL_RECEIVED, pure.swipeActionFor(notesOnlyRow))
        assertEquals(InboxSwipeAction.NONE, pure.copy(activeRow = notesOnlyRow).swipeActionFor(notesOnlyRow))
        assertEquals(InboxSwipeAction.NONE, pure.copy(unfilteredRows = listOf(notesWithDraft)).swipeActionFor(notesOnlyRow))

        // Confirmation row while online -> no swipe action
        val confirmRow = projectRequestPages(listOf(onlineConfirm)).rows.single()
        assertEquals(InboxSwipeAction.NONE, resolveSwipeAction(confirmRow, engine))
    }

    @Test
    fun filterActiveAndTotalUnfilteredRowCountFoldSessionPages() {
        assertFalse(InboxFilter().isActive())
        assertTrue(InboxFilter(type = InboxTypeFilter.NOTES).isActive())
        assertTrue(InboxFilter(macId = "m1").isActive())

        val n1 = sampleAskItem(macId = "m1", requestId = "n1", isNote = true, sequence = 1L)
        val n2 = sampleAskItem(macId = "m1", requestId = "n2", isNote = true, sequence = 2L)
        val q1 = sampleAskItem(macId = "m1", requestId = "q1", isNote = false, sequence = 3L)
        val other = sampleAskItem(macId = "m1", requestId = "q2", agentKey = "codex:sess-2")
        val engine = EngineState(inbox = listOf(n1, n2, q1, other))

        // n1 + n2 + q1 fold into 1 session page row; q2 is a second row -> 2 total rows
        assertEquals(2, totalUnfilteredRowCount(engine))
    }

    @Test
    fun escalationAndUrgentAttentionDetection() {
        val normal = sampleAskItem(macId = "m1", requestId = "r1")
        val escalated = sampleAskItem(macId = "m1", requestId = "r2", escalated = true)
        val alertNote = sampleAskItem(macId = "m1", requestId = "r3", isNote = true, noteAlert = true)

        val normalRow: RequestPageRow = projectRequestPages(listOf(normal)).rows.single()
        val escalatedRow: RequestPageRow = projectRequestPages(listOf(escalated)).rows.single()
        val alertRow: RequestPageRow = projectRequestPages(listOf(alertNote)).rows.single()

        assertFalse(isRowEscalated(normalRow))
        assertFalse(rowRequiresUrgentAttention(normalRow))

        assertTrue(isRowEscalated(escalatedRow))
        assertTrue(rowRequiresUrgentAttention(escalatedRow))

        assertFalse(isRowEscalated(alertRow))
        assertTrue(rowRequiresUrgentAttention(alertRow))
    }

    private fun sampleMac(id: String, name: String, link: MacLink): MacState = MacState(
        id = id,
        name = name,
        macName = name,
        link = link,
        caps = Caps(newTask = true, interject = true, watch = true, away = true),
        pairedAtMs = 1_000L,
    )

    private fun sampleAskItem(
        macId: String,
        requestId: String,
        agentKey: String = "claude:sess-1",
        preview: String = "Should we proceed?",
        isNote: Boolean = false,
        escalated: Boolean = false,
        noteAlert: Boolean = false,
        sequence: Long? = null,
    ): InboxItem {
        val project = ProjectRef(key = "proj-1", name = "SampleApp")
        val agent = AgentRef(kind = "claude", label = "Claude Code")
        val view = RequestView(
            id = requestId,
            sequence = sequence,
            kind = "ask",
            createdAt = 10_000L,
            agent = agent,
            project = project,
            agentKey = agentKey,
            source = "mcp",
            contentHash = "hash-$requestId",
            escalated = escalated,
            noteAlert = noteAlert,
            ask = AskView(
                isMarkdown = true,
                message = MessageView(text = preview, files = emptyList()),
                questions = if (isNote) emptyList() else listOf(QuestionView("Pick one", emptyList())),
                selectOnly = false,
                single = true,
                isNote = isNote,
            ),
        )
        return InboxItem(
            macId = macId,
            macName = "Studio",
            requestId = requestId,
            summary = RequestSummary(
                id = requestId,
                kind = "ask",
                project = project,
                agent = agent,
                createdAt = 10_000L,
                preview = preview,
                contentHash = "hash-$requestId",
                size = 128L,
                escalated = escalated,
                noteAlert = noteAlert,
            ),
            view = view,
            receivedAtMs = 10_000L,
            unread = true,
            state = RequestState.Pending,
        )
    }

    private fun sampleConfirmItem(macId: String, requestId: String): InboxItem {
        val project = ProjectRef(key = "proj-1", name = "SampleApp")
        val agent = AgentRef(kind = "codex", label = "Codex")
        val view = RequestView(
            id = requestId,
            kind = "confirm",
            createdAt = 10_000L,
            agent = agent,
            project = project,
            source = "hook",
            contentHash = "hash-$requestId",
            confirm = ConfirmView(
                title = "Run command?",
                context = emptyList(),
                detail = ConfirmDetailView(summary = "git status", bodyMd = ""),
                choices = emptyList(),
                submitLabel = "Submit",
                expiresAt = 999_999L,
            ),
        )
        return InboxItem(
            macId = macId,
            macName = "Studio",
            requestId = requestId,
            summary = RequestSummary(
                id = requestId,
                kind = "confirm",
                project = project,
                agent = agent,
                createdAt = 10_000L,
                preview = "Run command?",
                contentHash = "hash-$requestId",
                size = 64L,
            ),
            view = view,
            receivedAtMs = 10_000L,
            unread = true,
            state = RequestState.Pending,
        )
    }
}
