package com.naituw.humaninloop.feature.macssettings

import com.naituw.humaninloop.engine.BrokerTraffic
import com.naituw.humaninloop.engine.ConnectionPhase
import com.naituw.humaninloop.engine.EngineState
import com.naituw.humaninloop.engine.MacLink
import com.naituw.humaninloop.engine.MacState
import com.naituw.humaninloop.engine.PushStatus
import com.naituw.humaninloop.engine.TrafficStats
import com.naituw.humaninloop.protocol.Caps
import com.naituw.humaninloop.protocol.SlotInfo
import com.naituw.humaninloop.protocol.TrafficRecord
import com.naituw.humaninloop.protocol.Wire
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset

class AppDiagnosticsTest {

    private class FakeClock(var nowMs: Long = 1_800_000_000_000L) {
        fun advanceMs(deltaMs: Long) {
            nowMs += deltaMs
        }
    }

    private fun makeDiagnostics(): Pair<AppDiagnostics, FakeClock> {
        val clock = FakeClock()
        val diagnostics = AppDiagnostics(
            nowMs = { clock.nowMs },
            processStartMs = clock.nowMs,
            zoneId = ZoneOffset.UTC,
        )
        return diagnostics to clock
    }

    @Test
    fun sharedAndClipboardReportIncludesWireVersionAndScrubsEvents() {
        val (diag, _) = makeDiagnostics()
        diag.note("test", "token=hidden-value")
        val engine = EngineState(phase = ConnectionPhase.Backoff(0L, "broker.example.invalid"))
        val report = diag.appReport(engine, "1.0", false, true, "macs")
        assertTrue(report.contains("phase=backoff"))
        assertFalse(report.contains("broker.example.invalid"))
        assertTrue(report.contains("protocolVersion=${Wire.PROTO}"))
        assertFalse(report.contains("hidden-value"))
        assertTrue(report.contains("token=<redacted>"))
    }

    @Test
    fun ringBufferDropsOldestBeyondCapacityAndRespectsEventLimit() {
        val (diag, _) = makeDiagnostics()
        val total = AppDiagnostics.CAPACITY + 25
        for (i in 0 until total) {
            diag.note("net", "event-$i-end")
        }

        val entries = diag.entries()
        assertEquals(AppDiagnostics.CAPACITY, entries.size)
        assertEquals("event-25-end", entries.first().text)
        assertEquals("event-${total - 1}-end", entries.last().text)

        val report = diag.report(eventLimit = 10)
        assertTrue(report.contains("(10 lines, oldest first; ${total - 10} older ones are gone;"))
        assertTrue(report.contains("event-${total - 1}-end"))
        assertFalse(report.contains("event-${total - 11}-end"))
    }

    @Test
    fun collapsesNewlinesAndTruncatesOverlongLines() {
        val (diag, _) = makeDiagnostics()
        diag.note("ui", "first\nsecond\r\nthird")
        diag.note("ui", "x".repeat(AppDiagnostics.LINE_LIMIT * 2))

        val entries = diag.entries()
        assertEquals("first \u23CE second \u23CE third", entries[0].text)
        assertEquals(AppDiagnostics.LINE_LIMIT, entries[1].text.length)
        assertTrue(entries[1].text.endsWith("\u2026"))
    }

    @Test
    fun sectionsPreserveOrderReadLazilyAndReplaceInPlace() {
        val (diag, clock) = makeDiagnostics()
        var dynamic = "stale-value"
        diag.register("Alpha") { dynamic }
        diag.register("Beta") { "  \n " }
        diag.register("Alpha") { "replaced-$dynamic" }
        dynamic = "fresh-value"
        clock.advanceMs(3_725_000L)

        val report = diag.report()
        assertTrue(report.startsWith("AskHuman diagnostics\n"))
        assertTrue(report.contains("up 1h02m"))
        val alphaIdx = report.indexOf("## Alpha\nreplaced-fresh-value")
        val betaIdx = report.indexOf("## Beta\n(nothing to say)")
        val eventsIdx = report.indexOf("## Recent events")
        assertTrue(alphaIdx in 0 until betaIdx)
        assertTrue(betaIdx < eventsIdx)
        assertFalse(report.contains("stale-value"))
    }

    @Test
    fun formatsDurationsConcisely() {
        assertEquals("0s", AppDiagnostics.formatDuration(-5.0))
        assertEquals("5s", AppDiagnostics.formatDuration(5.9))
        assertEquals("1m05s", AppDiagnostics.formatDuration(65.0))
        assertEquals("1h02m", AppDiagnostics.formatDuration(3725.0))
    }

    @Test
    fun neverIncludesSecretsKeysPasswordsPairingCodesOrIdentifyingNames() {
        val (diag, clock) = makeDiagnostics()

        val sensitiveMacName = "PrivateWorkstationName"
        val sensitiveMacId = "mac-secret-id-99887766"
        val sensitiveBrokerHost = "broker.private-example.invalid"
        val sensitiveM2pKey = "M2P_SUPER_SECRET_KEY_VALUE_1234567890"
        val sensitiveP2mKey = "P2M_SUPER_SECRET_KEY_VALUE_0987654321"
        val sensitivePassword = "VerySecretBrokerPassword99"
        val sensitivePairCode = "ahpair1.eyJ2IjoxLCJwdyI6InNlY3JldCJ9"
        val sensitiveBearer = "eyJhbGciOiJIUzI1NiJ9.payload.sig"
        val sensitivePushHandle = "push-handle-secret-xyz"
        val sensitivePath = "/Users/alice/Documents/secret-repo/key.pem"

        val engine = EngineState(
            phase = ConnectionPhase.Connected("tls"),
            uiForeground = true,
            serviceActive = true,
            brokerHost = sensitiveBrokerHost,
            push = PushStatus.Registered(expiresAtMs = clock.nowMs + 86_400_000L),
            historyRevision = 7,
            macs = listOf(
                MacState(
                    id = sensitiveMacId,
                    name = sensitiveMacName,
                    macName = sensitiveMacName,
                    alias = "MyCustomAlias",
                    link = MacLink.ONLINE,
                    caps = Caps(
                        trafficUsage = true,
                        newTask = true,
                        interject = true,
                        watch = true,
                        todos = true,
                        away = true,
                        annotations = true,
                        sessionMarks = true,
                        binary = true,
                    ),
                    slot = SlotInfo(active = true, autoActivation = true),
                    pairedAtMs = 1_700_000_000_000L,
                    pendingCount = 2,
                    pushStatus = "ok",
                ),
            ),
            traffic = TrafficStats(
                month = "2026-12",
                bytesIn = 2_048L,
                bytesOut = 1_024L,
                msgsIn = 4L,
                msgsOut = 3L,
            ),
            brokerTraffic = BrokerTraffic(
                broker = sensitiveBrokerHost,
                month = "2026-12",
                records = listOf(
                    TrafficRecord(
                        broker = sensitiveBrokerHost,
                        month = "2026-12",
                        macId = sensitiveMacId,
                        macName = sensitiveMacName,
                        bytesIn = 4_096L,
                        bytesOut = 2_048L,
                        msgsIn = 5L,
                        msgsOut = 5L,
                        updatedAt = clock.nowMs,
                    ),
                ),
            ),
        )

        // Simulate accidental secret logging from callers — scrubber must redact all of them.
        diag.note("pair", "scanned code=$sensitivePairCode")
        diag.note("auth", "m2p=$sensitiveM2pKey p2m=$sensitiveP2mKey password=$sensitivePassword")
        diag.note("http", "Authorization: Bearer $sensitiveBearer handle=$sensitivePushHandle")
        diag.note("fs", "failed reading $sensitivePath")

        val engineSummary = AppDiagnostics.formatEngineSummary(
            engine = engine,
            appVersion = "1.2.3 (45)",
            demoMode = false,
            backgroundServiceEnabled = true,
            activeRoute = "macs",
        )
        val report = diag.report(
            engine = engine,
            extraSections = listOf(
                "App state" to engineSummary,
                "Leaked attempt" to "k_m2p=$sensitiveM2pKey k_p2m=$sensitiveP2mKey pw=$sensitivePassword",
            ),
        )

        val forbidden = listOf(
            sensitiveMacName,
            "MyCustomAlias",
            sensitiveMacId,
            sensitiveBrokerHost,
            sensitiveM2pKey,
            sensitiveP2mKey,
            sensitivePassword,
            sensitivePairCode,
            sensitiveBearer,
            sensitivePushHandle,
            sensitivePath,
        )
        for (secret in forbidden) {
            assertFalse("Diagnostics report must never contain '$secret'", report.contains(secret))
        }

        // Verify expected non-sensitive structural diagnostics are present.
        assertTrue(report.contains("phase=connected(tls)"))
        assertTrue(report.contains("brokerConfigured=true"))
        assertTrue(report.contains("macs=1 online=1 away=0"))
        assertTrue(report.contains("historyRev=7"))
        assertTrue(report.contains("ahpair1.<redacted>"))
        assertTrue(report.contains("m2p=<redacted>"))
        assertTrue(report.contains("p2m=<redacted>"))
        assertTrue(report.contains("password=<redacted>"))
        assertTrue(report.contains("Bearer <redacted>"))
        assertTrue(report.contains("<redacted-path>"))
    }
}
