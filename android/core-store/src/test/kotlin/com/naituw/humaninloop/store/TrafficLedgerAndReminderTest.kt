package com.naituw.humaninloop.store

import com.naituw.humaninloop.protocol.TrafficRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.Instant

class TrafficLedgerAndReminderTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private val gb = TrafficReminder.GIGABYTE
    private fun lead(gigabytes: Long, step: Long = 1L): Long = gigabytes * gb - step * gb / 5L

    @Test
    fun ledgerMergesMonotonicallyAndTracksCompleteHistory() {
        val a = "a".repeat(26)
        val b = "b".repeat(26)
        fun rec(id: String, bytes: Long) =
            TrafficRecord(broker = "broker.test", month = "2026-11", macId = id, bytesOut = bytes, updatedAt = 1L)

        var (ledger, changed1) = TrafficLedger().merged(listOf(rec(a, 100L), rec(b, 50L)), "broker.test", "2026-11")
        assertTrue(changed1)
        val (ledger2, changed2) = ledger.merged(listOf(rec(a, 80L), rec(b, 50L)), "broker.test", "2026-11")
        assertFalse(changed2)
        val (_, wrongBroker) = ledger2.merged(listOf(rec(a, 200L)), "other.test", "2026-11")
        assertFalse(wrongBroker)
        val (_, wrongMonth) = ledger2.merged(listOf(rec(a, 200L)), "broker.test", "2026-12")
        assertFalse(wrongMonth)
        assertEquals(150L, BrokerTraffic("2026-11", ledger2.records).stats.brokerEstimateBytes)

        val start = TrafficRecord.monthStart("2026-11")!!
        val mac = TrafficRecord(broker = "b", month = "2026-11", macId = a, bytesOut = 100L, updatedAt = start, recordedFrom = start)
        val phone = TrafficRecord(broker = "b", month = "2026-11", macId = a, bytesIn = 100L, updatedAt = start, deviceKind = "phone", recordedFrom = start)
        val (l3, _) = TrafficLedger().merged(listOf(mac, phone, phone), "b", "2026-11")
        assertEquals(2, l3.records.size)
        val complete = BrokerTraffic("2026-11", l3.records)
        assertEquals(200L, complete.recordedBytes)
        assertTrue(complete.hasCompleteHistory)

        val (l4, _) = l3.merged(listOf(phone.copy(uncertain = true)), "b", "2026-11")
        assertFalse(BrokerTraffic("2026-11", l4.records).hasCompleteHistory)
    }

    @Test
    fun localTrafficRecordingSupportsDailyRollingSummaryAndCategories() {
        val phoneId = "p".repeat(26)
        val day1Ms = Instant.parse("2026-12-01T12:00:00Z").toEpochMilli()
        val day15Ms = Instant.parse("2026-12-15T12:00:00Z").toEpochMilli()
        val oldDayMs = Instant.parse("2026-11-01T12:00:00Z").toEpochMilli()

        var ledger = TrafficLedger()
        ledger = ledger.recordLocalTraffic(
            broker = "b.test", phoneId = phoneId, outbound = true,
            wireBytes = 1000L, payloadBytes = 900L, category = TrafficCategory.BROKER, nowMs = oldDayMs,
        )
        ledger = ledger.recordLocalTraffic(
            broker = "b.test", phoneId = phoneId, outbound = false,
            wireBytes = 5000L, payloadBytes = 4800L, category = TrafficCategory.ASSET, nowMs = day1Ms,
        )
        ledger = ledger.recordLocalTraffic(
            broker = "b.test", phoneId = phoneId, outbound = true,
            wireBytes = 2000L, payloadBytes = 1800L, category = TrafficCategory.BROKER, nowMs = day15Ms,
        )

        val summary30 = ledger.rollingSummary(broker = "b.test", days = 30, nowMs = day15Ms)
        // Nov 1 is >30 days before Dec 15, so only Dec 1 + Dec 15 are counted.
        assertEquals(5000L, summary30.wireBytesIn)
        assertEquals(2000L, summary30.wireBytesOut)
        assertEquals(7000L, summary30.totalWireBytes)
        assertEquals(6600L, summary30.totalPayloadBytes)
        assertEquals(4800L, summary30.assetBytesIn)
        assertEquals(0L, summary30.assetBytesOut)
        assertEquals(1L, summary30.msgsIn)
        assertEquals(1L, summary30.msgsOut)

        val root = tempFolder.newFolder("traffic-owner")
        val store = LocalStore(root)
        assertTrue(store.saveTrafficLedger(ledger))
        val reopened = LocalStore(root)
        val stats = reopened.traffic(month = "2026-12", broker = "b.test", phoneId = phoneId)
        assertEquals(2000L, stats.sentBytes)
        assertEquals(5000L, stats.receivedBytes)
        assertEquals(0L, reopened.traffic(month = "2026-12", broker = "b.test", phoneId = "z".repeat(26)).sentBytes)
    }

    @Test
    fun saveFailureIsReportedAndSaturatingAdditionDoesNotOverflow() {
        val blocker = File(tempFolder.root, "not-a-dir").apply { writeBytes(byteArrayOf(1)) }
        assertFalse(LocalStore(blocker).saveTraffic(TrafficStats("2026-12"), broker = "a.test"))
        assertEquals(Long.MAX_VALUE, TrafficStats("2026-12", sentBytes = Long.MAX_VALUE, receivedBytes = 1L).brokerEstimateBytes)
    }

    @Test
    fun trafficRemindersFireAt80PercentAnd100PercentAcrossAllSteps() {
        assertNull(TrafficReminder.due(0L, TrafficReminderStep.GB_1))
        assertNull(TrafficReminder.due(gb / 2L, TrafficReminderStep.GB_1))
        assertNull(TrafficReminder.due(lead(1L) - 1L, TrafficReminderStep.GB_1))

        assertEquals(TrafficReminder(1, reached = false), TrafficReminder.due(lead(1L), TrafficReminderStep.GB_1))
        assertEquals(TrafficReminder(1, reached = false), TrafficReminder.due(940_000_000L, TrafficReminderStep.GB_1))
        assertEquals(TrafficReminder(1, reached = true), TrafficReminder.due(gb, TrafficReminderStep.GB_1))
        assertEquals(TrafficReminder(1, reached = true), TrafficReminder.due(lead(2L) - 1L, TrafficReminderStep.GB_1))
        assertEquals(TrafficReminder(2, reached = false), TrafficReminder.due(lead(2L), TrafficReminderStep.GB_1))
        assertEquals(TrafficReminder(2, reached = true), TrafficReminder.due(2L * gb, TrafficReminderStep.GB_1))

        assertNull(TrafficReminder.due(lead(2L, step = 2L) - 1L, TrafficReminderStep.GB_2))
        assertEquals(TrafficReminder(2, reached = false), TrafficReminder.due(lead(2L, step = 2L), TrafficReminderStep.GB_2))
        assertEquals(TrafficReminder(2, reached = true), TrafficReminder.due(3L * gb, TrafficReminderStep.GB_2))
        assertEquals(TrafficReminder(4, reached = false), TrafficReminder.due(lead(4L, step = 2L), TrafficReminderStep.GB_2))

        assertNull(TrafficReminder.due(4L * gb - 1L, TrafficReminderStep.GB_5))
        assertEquals(TrafficReminder(5, reached = false), TrafficReminder.due(4L * gb, TrafficReminderStep.GB_5))
        assertEquals(TrafficReminder(10, reached = false), TrafficReminder.due(8L * gb, TrafficReminderStep.GB_10))
        assertEquals(TrafficReminder(20, reached = true), TrafficReminder.due(25L * gb, TrafficReminderStep.GB_10))

        assertNull(TrafficReminder.due(50L * gb, TrafficReminderStep.OFF))
        val huge = TrafficReminder.due(Long.MAX_VALUE, TrafficReminderStep.GB_1)
        assertNotNull(huge)
        assertTrue(huge!!.gigabytes > 1_000_000_000)
    }

    @Test
    fun closedTrafficReminderHidesCurrentAndLowerMultiplesInSameMonthOnly() {
        val closed = ClosedTrafficReminder("2026-11", 1)
        assertTrue(closed.hides(TrafficReminder(1, reached = false), "2026-11"))
        assertTrue(closed.hides(TrafficReminder(1, reached = true), "2026-11"))
        assertFalse(closed.hides(TrafficReminder(2, reached = false), "2026-11"))
        assertFalse(closed.hides(TrafficReminder(1, reached = false), "2026-12"))

        val stored = ClosedTrafficReminder("2026-11", 2).stored
        assertEquals("2026-11|2", stored)
        assertEquals(ClosedTrafficReminder("2026-11", 2), ClosedTrafficReminder.parse(stored))
        for (bad in listOf("", "2026-11", "|2", "2026-11|", "2026-11|0", "2026-11|-1", "2026-11|x", "2026-11|2|3")) {
            assertNull(bad, ClosedTrafficReminder.parse(bad))
        }
    }
}
