package com.naituw.humaninloop.feature.macssettings

import com.naituw.humaninloop.protocol.TrafficRecord
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MacsStructureTest {

    @Test
    fun quickTodoRetriesReuseTheWireOperationAndTheActualICloudRoute() = runTest {
        val target = QuickTodoTarget("m1", "First", "p1", "Project", icloudRepo = "repo")
        val attempt = requireNotNull(quickTodoAttempt(null, target, "check") { "m2" to "p2" })
        assertEquals("m2", attempt.routeMacId)
        assertEquals("p2", attempt.operation.id)
        assertEquals("check", attempt.operation.text)
        val retry = quickTodoAttempt(attempt, target.copy(macName = "Renamed"), "check") {
            error("An unknown outcome must not pick another Mac")
        }
        assertSame(attempt, retry)
        val edited = requireNotNull(quickTodoAttempt(retry, target, "changed") { "m1" to "p1" })
        val moved = requireNotNull(quickTodoAttempt(retry, target.copy(projectId = "p3"), "check") { "m1" to "p3" })
        assertNotEquals(attempt.operation.clientMsgId, edited.operation.clientMsgId)
        assertNotEquals(attempt.operation.clientMsgId, moved.operation.clientMsgId)
    }

    @Test
    fun manualRefreshAlwaysReadsLocalUsageAndOnlyRemoteMergeConfirmsReceipt() = runTest {
        val state = TrafficRefreshState()
        val macs = listOf("m1")
        var calls = 0
        state.refresh(macs, manual = false, nowMs = 1_000) { calls++ }
        assertEquals(TrafficResult.WAITING, state.result.value)
        state.refresh(macs, manual = false, nowMs = 2_000) { calls++ }
        assertEquals(1, calls)
        state.refresh(macs, manual = true, nowMs = 3_000) { calls++ }
        assertEquals(2, calls)
        assertEquals(TrafficResult.THROTTLED, state.result.value)
        state.receivedUsage()
        assertEquals(TrafficResult.RECEIVED, state.result.value)
        state.refresh(macs, manual = true, nowMs = 61_000) { state.receivedUsage() }
        assertEquals(TrafficResult.RECEIVED, state.result.value)
        state.refresh(emptyList(), manual = true, nowMs = 62_000) { calls++ }
        assertEquals(TrafficResult.OFFLINE, state.result.value)
        state.refresh(macs, manual = false, nowMs = 63_000) { error("still throttled") }
        assertEquals(TrafficResult.THROTTLED, state.result.value)
        state.refresh(macs, manual = true) { error("storage failure") }
        assertEquals(TrafficResult.FAILED, state.result.value)
    }

    @Test
    fun undoQuickReplyPreservesNewEditsAndNeverDuplicatesAnExistingReply() {
        assertEquals(listOf("new", "original"), QuickReplyValidator.restore(listOf("new"), 2, "original"))
        assertNull(QuickReplyValidator.restore(listOf("original"), 0, "original"))
        val full = List(QuickReplyValidator.MAX_TEMPLATES) { "item-$it" }
        assertNull(QuickReplyValidator.restore(full, 0, "original"))
    }

    @Test
    fun macsTabSectionsAreUniqueAndFollowIosOrder() {
        val sections = MacsTabSection.entries
        assertEquals(
            listOf(
                MacsTabSection.PAIRED_MACS,
                MacsTabSection.BACKGROUND_NOTIFICATIONS,
                MacsTabSection.APPEARANCE,
                MacsTabSection.GENERAL,
                MacsTabSection.QUICK_REPLIES,
                MacsTabSection.DEVICE_IDENTITY,
                MacsTabSection.DEVELOPER,
                MacsTabSection.DATA_USAGE,
                MacsTabSection.ABOUT,
            ),
            sections,
        )
        assertEquals(sections.size, sections.map { it.key }.distinct().size)
        // Data usage sits cleanly between Developer and About, matching iOS MacsScreen.swift.
        assertTrue(sections.indexOf(MacsTabSection.DEVELOPER) < sections.indexOf(MacsTabSection.DATA_USAGE))
        assertTrue(sections.indexOf(MacsTabSection.DATA_USAGE) < sections.indexOf(MacsTabSection.ABOUT))
    }

    @Test
    fun detailTargetsExcludeDuplicateSettingsPushRoute() {
        val nestedTargets = MacsDetailTarget::class.java.declaredClasses.map { it.simpleName }.toSet()
        assertEquals(setOf("Mac", "Traffic"), nestedTargets)

        val targets: List<MacsDetailTarget> = listOf(MacsDetailTarget.Mac("m1"), MacsDetailTarget.Traffic)
        val labels = targets.map { target ->
            when (target) {
                is MacsDetailTarget.Mac -> "mac:${target.macId}"
                MacsDetailTarget.Traffic -> "traffic"
            }
        }
        assertEquals(listOf("mac:m1", "traffic"), labels)
    }

    @Test
    fun monthlyHistoryCompletenessRequiresPhoneRecordAndMonthStartCoverage() {
        val month = "2026-12"
        val start = TrafficRecord.monthStart(month)!!
        val completePhone = TrafficRecord(
            broker = "broker-1",
            month = month,
            macId = "phone-1",
            deviceKind = "phone",
            recordedFrom = start,
            updatedAt = start + 60_000L,
            uncertain = false,
        )
        val completeMac = TrafficRecord(
            broker = "broker-1",
            month = month,
            macId = "mac-1",
            deviceKind = "mac",
            recordedFrom = start - 1_000L,
            updatedAt = start + 60_000L,
            uncertain = false,
        )
        assertTrue(hasCompleteMonthlyHistory(month, listOf(completePhone, completeMac)))
        assertFalse(hasCompleteMonthlyHistory(month, listOf(completeMac)))
        assertFalse(hasCompleteMonthlyHistory(month, listOf(completePhone.copy(uncertain = true))))
        assertFalse(hasCompleteMonthlyHistory(month, listOf(completePhone.copy(recordedFrom = start + 1_000L))))
        assertFalse(hasCompleteMonthlyHistory(null, listOf(completePhone)))
    }
}
