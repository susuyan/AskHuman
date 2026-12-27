package com.naituw.humaninloop.feature.inbox

import com.naituw.humaninloop.engine.AwayOverview
import com.naituw.humaninloop.engine.EndAwayResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AwaySheetStateTest {

    private val sampleOverview = AwayOverview(
        macs = listOf(
            AwayOverview.Entry(
                id = "m-online-1",
                name = "Studio",
                online = true,
                supported = true,
                global = null,
                awaySessions = 0,
                muteSessions = 0,
                escalatedWaiting = 0,
            ),
            AwayOverview.Entry(
                id = "m-online-2",
                name = "Laptop",
                online = true,
                supported = true,
                global = null,
                awaySessions = 0,
                muteSessions = 0,
                escalatedWaiting = 0,
            ),
            AwayOverview.Entry(
                id = "m-offline",
                name = "Mini",
                online = false,
                supported = true,
                global = null,
                awaySessions = 0,
                muteSessions = 0,
                escalatedWaiting = 0,
            ),
            AwayOverview.Entry(
                id = "m-legacy",
                name = "OldMac",
                online = true,
                supported = false,
                global = null,
                awaySessions = 0,
                muteSessions = 0,
                escalatedWaiting = 0,
            ),
        ),
    )

    @Test
    fun seedSelectsOnlyOnlineSupportedMacsOnce() {
        val seeded = AwaySheetState().seedIfNeeded(sampleOverview)
        assertTrue(seeded.seeded)
        assertEquals(setOf("m-online-1", "m-online-2"), seeded.selectedMacIds)

        // User unchecks one Mac; subsequent seed calls preserve user choice.
        val edited = seeded.toggleMac("m-online-2", sampleOverview)
        assertEquals(setOf("m-online-1"), edited.selectedMacIds)
        assertEquals(setOf("m-online-1"), edited.seedIfNeeded(sampleOverview).selectedMacIds)
    }

    @Test
    fun soleMacReconnectsAndEndAllFailuresKeepMacNames() {
        val offline = sampleOverview.macs[2]
        val seeded = AwaySheetState().seedIfNeeded(AwayOverview(listOf(offline)))
        val connected = seeded.seedIfNeeded(AwayOverview(listOf(offline.copy(online = true))))
        assertEquals(setOf(offline.id), connected.selectedMacIds)
        val results = mapOf(
            "m-online-1" to EndAwayResult.PUBLISHED,
            "m-offline" to EndAwayResult.OFFLINE,
            "m-online-2" to EndAwayResult.FAILED,
            "m-legacy" to EndAwayResult.UNSUPPORTED,
        )
        assertEquals(
            listOf("Mini" to EndAwayResult.OFFLINE, "Laptop" to EndAwayResult.FAILED, "OldMac" to EndAwayResult.UNSUPPORTED),
            endAwayFailures(sampleOverview, results),
        )
    }

    @Test
    fun toggleMacIgnoresOfflineAndUnsupportedEntries() {
        val state = AwaySheetState().seedIfNeeded(sampleOverview)
        assertEquals(state.selectedMacIds, state.toggleMac("m-offline", sampleOverview).selectedMacIds)
        assertEquals(state.selectedMacIds, state.toggleMac("m-legacy", sampleOverview).selectedMacIds)
        assertEquals(state.selectedMacIds, state.toggleMac("missing", sampleOverview).selectedMacIds)
    }

    @Test
    fun hostMuteExcludesASelectedMacAndBlocksManualAndSelectAllActions() {
        val first = sampleOverview.macs.first()
        val muted = first.copy(isHostMuted = true)
        val mixed = AwayOverview(listOf(muted, sampleOverview.macs[1]))
        val beforeMute = AwaySheetState().seedIfNeeded(sampleOverview)
        assertEquals(listOf("m-online-2"), beforeMute.selectedOrderedIds(mixed))
        val selected = AwaySheetState().selectAllOnline(mixed)
        assertEquals(setOf("m-online-2"), selected.selectedMacIds)
        assertEquals(selected, selected.toggleMac(muted.id, mixed))
        assertEquals(AwayMacUnavailableReason.HOST_MUTED, awayMacUnavailableReason(muted))

        val sole = AwayOverview(listOf(muted))
        val seeded = AwaySheetState().seedIfNeeded(sole)
        assertTrue(sole.canStart)
        assertTrue(seeded.selectedMacIds.isEmpty())
        assertTrue(sole.startable.isEmpty())
        assertEquals(setOf(first.id), seeded.seedIfNeeded(AwayOverview(listOf(first))).selectedMacIds)
    }

    @Test
    fun selectAllOnlineTogglesBetweenAllStartableAndEmpty() {
        val initial = AwaySheetState().seedIfNeeded(sampleOverview)
        // Already all selected -> clears selection
        val cleared = initial.selectAllOnline(sampleOverview)
        assertTrue(cleared.selectedMacIds.isEmpty())

        // Re-selects all startable
        val reselected = cleared.selectAllOnline(sampleOverview)
        assertEquals(setOf("m-online-1", "m-online-2"), reselected.selectedMacIds)
        assertEquals(listOf("m-online-1", "m-online-2"), reselected.selectedOrderedIds(sampleOverview))
    }

    @Test
    fun noteUpdatesPresetsAndWireCompositionRespect500CharCap() {
        val longText = "a".repeat(AWAY_NOTE_MAX_CHARS + 50)
        val state = AwaySheetState().updateNote(longText)
        assertEquals(AWAY_NOTE_MAX_CHARS, state.note.length)

        assertTrue(state.composeWireNote("Back in 1h.")!!.endsWith(" Back in 1h."))
        assertEquals(488, awayNoteLimit("Back in 1h."))
        val preset = state.applyPreset("In a meeting; proceed safely")
        assertEquals("In a meeting; proceed safely", preset.note)

        assertNull(AwaySheetState().composeWireNote(durationSuffix = null))
        assertEquals("Back in 1h.", AwaySheetState().composeWireNote(durationSuffix = "Back in 1h."))
        assertEquals(
            "In a meeting; proceed safely Back in 1h.",
            preset.composeWireNote(durationSuffix = "Back in 1h."),
        )
        assertEquals(
            AWAY_NOTE_MAX_CHARS,
            state.composeWireNote(durationSuffix = "Back in 1h.")!!.length,
        )
    }

    @Test
    fun failureResultRemovesSucceededMacsAndFlagsAllFailed() {
        val state = AwaySheetState().seedIfNeeded(sampleOverview).copy(sending = true)
        val attempted = listOf("m-online-1", "m-online-2")

        // Partial failure: m-online-1 succeeded, m-online-2 failed
        val partial = state.withFailureResult(attempted, failedIds = listOf("m-online-2"))
        assertFalse(partial.sending)
        assertFalse(partial.allFailed)
        assertEquals(listOf("m-online-2"), partial.errorMacIds)
        assertEquals(setOf("m-online-2"), partial.selectedMacIds)

        // All failed
        val allFailed = state.withFailureResult(attempted, failedIds = attempted)
        assertTrue(allFailed.allFailed)
        assertEquals(attempted, allFailed.errorMacIds)
        assertEquals(setOf("m-online-1", "m-online-2"), allFailed.selectedMacIds)

        // All succeeded
        val ok = state.withFailureResult(attempted, failedIds = emptyList())
        assertFalse(ok.allFailed)
        assertTrue(ok.errorMacIds.isEmpty())
    }

    @Test
    fun formatAwayDurationAndUnavailableReasonsMatchSpec() {
        assertEquals("less than a minute", formatAwayDuration(1_000L, 45_000L, "less than a minute"))
        assertEquals("12m", formatAwayDuration(0L, 12 * 60_000L, "less than a minute"))
        assertEquals("1h 23m", formatAwayDuration(0L, (60 + 23) * 60_000L, "less than a minute"))
        assertEquals("2d 3h", formatAwayDuration(0L, (2 * 86_400L + 3 * 3_600L + 15 * 60L) * 1000L, "less than a minute"))

        assertNull(awayMacUnavailableReason(sampleOverview.macs[0]))
        assertEquals(AwayMacUnavailableReason.OFFLINE, awayMacUnavailableReason(sampleOverview.macs[2]))
        assertEquals(AwayMacUnavailableReason.UPDATE_REQUIRED, awayMacUnavailableReason(sampleOverview.macs[3]))
    }
}
