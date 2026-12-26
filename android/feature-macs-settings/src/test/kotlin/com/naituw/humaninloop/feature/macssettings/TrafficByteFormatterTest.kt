package com.naituw.humaninloop.feature.macssettings

import com.naituw.humaninloop.engine.ConnectionPhase
import com.naituw.humaninloop.engine.MacLink
import com.naituw.humaninloop.engine.MacState
import com.naituw.humaninloop.protocol.Caps
import com.naituw.humaninloop.protocol.SlotInfo
import com.naituw.humaninloop.store.TrafficReminder
import com.naituw.humaninloop.store.TrafficReminderStep
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Locale

class TrafficByteFormatterTest {

    @Test
    fun formatsBytesZeroAndNegativeClamped() {
        assertEquals("0 B", TrafficByteFormatter.format(0L, Locale.US))
        assertEquals("0 B", TrafficByteFormatter.format(-512L, Locale.US))
        assertEquals("1 B", TrafficByteFormatter.format(1L, Locale.US))
        assertEquals("1023 B", TrafficByteFormatter.format(1_023L, Locale.US))
    }

    @Test
    fun formatsKilobytesMegabytesGigabytesAndTerabytes() {
        assertEquals("1.00 KB", TrafficByteFormatter.format(TrafficByteFormatter.KB, Locale.US))
        assertEquals("1.50 KB", TrafficByteFormatter.format(1_536L, Locale.US))
        assertEquals("12.5 KB", TrafficByteFormatter.format(12_800L, Locale.US))
        assertEquals("512 KB", TrafficByteFormatter.format(512L * TrafficByteFormatter.KB, Locale.US))

        assertEquals("1.00 MB", TrafficByteFormatter.format(TrafficByteFormatter.MB, Locale.US))
        assertEquals("2.50 MB", TrafficByteFormatter.format((2.5 * TrafficByteFormatter.MB).toLong(), Locale.US))
        assertEquals("42.5 MB", TrafficByteFormatter.format((42.5 * TrafficByteFormatter.MB).toLong(), Locale.US))
        assertEquals("250 MB", TrafficByteFormatter.format(250L * TrafficByteFormatter.MB, Locale.US))

        assertEquals("1.00 GB", TrafficByteFormatter.format(TrafficByteFormatter.GB, Locale.US))
        assertEquals("1.00 GB", TrafficByteFormatter.format(TrafficReminder.GIGABYTE, Locale.US))
        assertEquals("10.0 GB", TrafficByteFormatter.format(10L * TrafficByteFormatter.GB, Locale.US))

        assertEquals("1.00 TB", TrafficByteFormatter.format(TrafficByteFormatter.TB, Locale.US))
    }

    @Test
    fun alignsGigabyteFormattingWithTrafficReminderThresholds() {
        val step = TrafficReminderStep.GB_2
        val unit = 2L * TrafficReminder.GIGABYTE
        // Exact first byte at or past 80% matching `TrafficReminder.due` (`unit - unit / 5`).
        val eightyPct = unit - unit / 5L
        val dueNear = TrafficReminder.due(eightyPct, step)
        assertEquals(TrafficReminder(gigabytes = 2, reached = false), dueNear)
        assertEquals("1.60 GB", TrafficByteFormatter.format(eightyPct, Locale.US))

        val hundredPct = unit
        val dueReached = TrafficReminder.due(hundredPct, step)
        assertEquals(TrafficReminder(gigabytes = 2, reached = true), dueReached)
        assertEquals("2.00 GB", TrafficByteFormatter.format(hundredPct, Locale.US))
    }

    @Test
    fun resolvesMacStatusPillAndTransportLabels() {
        val baseCaps = Caps(newTask = true, interject = true, watch = true)
        val onlineMac = MacState(
            id = "mac-1",
            name = "Studio",
            macName = "Studio",
            link = MacLink.ONLINE,
            caps = baseCaps,
            slot = SlotInfo(active = true, autoActivation = true),
            pairedAtMs = 1_000L,
        )

        assertEquals(
            MacStatusPillKind.CONNECTED,
            resolveMacStatusPill(onlineMac, ConnectionPhase.Connected("tls")),
        )
        assertEquals(
            MacStatusPillKind.SLOT_TAKEN,
            resolveMacStatusPill(
                onlineMac.copy(slot = SlotInfo(active = false, autoActivation = true)),
                ConnectionPhase.Connected("wss"),
            ),
        )
        assertEquals(
            MacStatusPillKind.BROKER_REFUSED,
            resolveMacStatusPill(onlineMac, ConnectionPhase.Refused("quota")),
        )
        assertEquals(
            MacStatusPillKind.CONNECTING,
            resolveMacStatusPill(onlineMac.copy(link = MacLink.CONNECTING), ConnectionPhase.Connecting("tls")),
        )
        assertEquals(
            MacStatusPillKind.OFFLINE,
            resolveMacStatusPill(onlineMac.copy(link = MacLink.MAC_OFFLINE), ConnectionPhase.Connected("tls")),
        )
        assertEquals(
            MacStatusPillKind.UPDATING,
            resolveMacStatusPill(onlineMac.copy(update = "updating"), ConnectionPhase.Connected("tls")),
        )

        assertEquals("TLS", resolveTransportLabel(ConnectionPhase.Connected("tls")))
        assertEquals("WSS", resolveTransportLabel(ConnectionPhase.Connecting("wss")))
        assertEquals("TCP", resolveTransportLabel(ConnectionPhase.Idle, fallback = "tcp"))
        assertNull(resolveTransportLabel(ConnectionPhase.Idle))
    }
}
