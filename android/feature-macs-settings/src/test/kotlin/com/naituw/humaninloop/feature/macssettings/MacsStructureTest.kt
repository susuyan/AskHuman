package com.naituw.humaninloop.feature.macssettings

import com.naituw.humaninloop.protocol.TrafficRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MacsStructureTest {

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
