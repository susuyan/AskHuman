package com.naituw.humaninloop.app

import com.naituw.humaninloop.app.locale.AppLocaleOption
import com.naituw.humaninloop.app.notifications.NotificationHint
import com.naituw.humaninloop.engine.ConnectionPhase
import com.naituw.humaninloop.engine.EngineState
import com.naituw.humaninloop.engine.InboxItem
import com.naituw.humaninloop.engine.MacLink
import com.naituw.humaninloop.engine.MacState
import com.naituw.humaninloop.engine.RequestState
import com.naituw.humaninloop.feature.macssettings.AppLanguageOption
import com.naituw.humaninloop.feature.macssettings.ThemeMode
import com.naituw.humaninloop.mock.MockScenario
import com.naituw.humaninloop.protocol.AgentRef
import com.naituw.humaninloop.protocol.AskView
import com.naituw.humaninloop.protocol.Caps
import com.naituw.humaninloop.protocol.FollowEvent
import com.naituw.humaninloop.protocol.MessageView
import com.naituw.humaninloop.protocol.ProjectRef
import com.naituw.humaninloop.protocol.RequestSummary
import com.naituw.humaninloop.protocol.RequestView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LaunchAndServiceRoutingTest {

    @Test
    fun parseScenarioHandlesAll17ScenariosCaseInsensitively() {
        for (scenario in MockScenario.entries) {
            val lower = scenario.name.lowercase()
            assertEquals(scenario, LaunchOverrides.parseScenario(lower))
            assertEquals(scenario, LaunchOverrides.parseScenario(lower.replace('_', '-')))
        }
        assertNull(LaunchOverrides.parseScenario(null))
        assertNull(LaunchOverrides.parseScenario("unknown_scenario"))
    }

    @Test
    fun parseTabThemeAndLanguageExtras() {
        assertEquals(AppTab.INBOX, AppTab.fromKey("inbox"))
        assertEquals(AppTab.AGENTS, AppTab.fromKey("AGENTS"))
        assertEquals(AppTab.TODOS, AppTab.fromKey("todos"))
        assertEquals(AppTab.HISTORY, AppTab.fromKey("history"))
        assertEquals(AppTab.MACS, AppTab.fromKey("macs"))
        assertNull(AppTab.fromKey("settings"))

        assertEquals(ThemeMode.LIGHT, LaunchOverrides.parseTheme("light"))
        assertEquals(ThemeMode.DARK, LaunchOverrides.parseTheme("DARK"))
        assertEquals(ThemeMode.SYSTEM, LaunchOverrides.parseTheme("system"))
        assertNull(LaunchOverrides.parseTheme("sepia"))

        assertEquals(AppLocaleOption.ENGLISH, LaunchOverrides.parseLanguage("en"))
        assertEquals(AppLocaleOption.SIMPLIFIED_CHINESE, LaunchOverrides.parseLanguage("zh-CN"))
        assertEquals(AppLocaleOption.SYSTEM, LaunchOverrides.parseLanguage("system"))
        assertNull(LaunchOverrides.parseLanguage("fr"))

        val overrides = LaunchOverrides.fromExtras(
            scenario = "session_page",
            tab = "agents",
            theme = "dark",
            lang = "zh-CN",
            devOverlay = true,
        )
        assertTrue(overrides.hasAny)
        assertEquals(MockScenario.SESSION_PAGE, overrides.scenario)
        assertEquals(AppTab.AGENTS, overrides.tab)
        assertEquals(ThemeMode.DARK, overrides.theme)
        assertEquals(AppLocaleOption.SIMPLIFIED_CHINESE, overrides.language)
        assertEquals(true, overrides.developerOverlay)
    }

    @Test
    fun languageOptionBridgeRoundTrips() {
        for (opt in AppLanguageOption.entries) {
            assertEquals(opt, opt.toAppLocaleOption().toFeatureLanguageOption())
        }
    }

    @Test
    fun connectionServiceStatusCountsOnlineMacsAndConnectingPhase() {
        val macOnline = sampleMac("m1", MacLink.ONLINE)
        val macConnecting = sampleMac("m2", MacLink.CONNECTING)
        val macOffline = sampleMac("m3", MacLink.MAC_OFFLINE)

        val status = buildConnectionServiceStatus(
            EngineState(
                phase = ConnectionPhase.Connected("tls"),
                macs = listOf(macOnline, macConnecting, macOffline),
            ),
        )
        assertEquals(1, status.connectedMacs)
        assertEquals(3, status.totalMacs)
        assertTrue(status.connecting)

        val settled = buildConnectionServiceStatus(
            EngineState(
                phase = ConnectionPhase.Connected("tls"),
                macs = listOf(macOnline, macOffline),
            ),
        )
        assertEquals(1, settled.connectedMacs)
        assertEquals(2, settled.totalMacs)
        assertFalse(settled.connecting)
    }

    @Test
    fun pairingLeavesDemoBeforeOpeningScannerAndDoesNotReplaceLiveSessions() {
        for (mode in listOf(BackendMode.Live, BackendMode.Demo(MockScenario.EMPTY), BackendMode.Demo(MockScenario.DEMO))) {
            var active: BackendMode = mode
            val events = mutableListOf<String>()
            openLivePairing(
                mode,
                exitDemo = {
                    events += "exit"
                    active = BackendMode.Live
                },
                open = {
                    assertEquals(BackendMode.Live, active)
                    events += "open"
                },
            )
            assertEquals(if (mode.isDemo) listOf("exit", "open") else listOf("open"), events)
        }
    }

    @Test
    fun brokerFailureTakesPriorityOverStaleMacLinkState() {
        val macs = listOf(sampleMac("m1", MacLink.ONLINE), sampleMac("m2", MacLink.CONNECTING))
        fun status(phase: ConnectionPhase) = buildConnectionServiceStatus(EngineState(phase = phase, macs = macs))
        for (phase in listOf(ConnectionPhase.Backoff(5, "failed"), ConnectionPhase.Refused("denied"))) {
            assertEquals(R.string.service_broker_unreachable, status(phase).brokerMessageRes)
            assertEquals(R.string.app_name, status(phase).titleRes)
        }
        assertEquals(R.string.service_disconnected, status(ConnectionPhase.Idle).brokerMessageRes)
        assertEquals(R.string.service_broker_connecting, status(ConnectionPhase.Connecting("tls")).brokerMessageRes)
        assertNull(status(ConnectionPhase.Connected("tls")).brokerMessageRes)
    }

    @Test
    fun notificationPayloadsMapAskNoteConfirmAndFollowEvents() {
        val askPlain = buildNotificationPlainForRequest(sampleInboxItem(kind = "ask", isNote = false), nowMs = 5_000L)
        assertEquals("ask", askPlain.k)
        assertEquals("r1", askPlain.rid)
        assertEquals("Studio", askPlain.mac)

        val notePlain = buildNotificationPlainForRequest(sampleInboxItem(kind = "ask", isNote = true), nowMs = 5_000L)
        assertEquals("note", notePlain.k)

        val note = sampleInboxItem(kind = "ask", isNote = true)
        val loud = note.copy(view = note.view!!.copy(noteAlert = true), summary = note.summary.copy(noteAlert = true))
        assertEquals("ask", buildNotificationPlainForRequest(loud).k)
        assertEquals("r1", buildNotificationPlainForRequest(loud).rid)
        val stub = note.copy(view = null)
        assertEquals("note", buildNotificationPlainForRequest(stub, glowOnly = true).k)
        assertEquals("ask", buildNotificationPlainForRequest(stub, glowOnly = false).k)

        val confirmPlain = buildNotificationPlainForRequest(sampleInboxItem(kind = "confirm", isNote = false), nowMs = 5_000L)
        assertEquals("confirm", confirmPlain.k)

        val followPlain = buildNotificationPlainForFollow(
            macName = "Studio",
            event = FollowEvent(
                agentKey = "claude:s1",
                kind = "waiting",
                title = "Refactor parser",
                project = "SampleApp",
                preview = "Need confirmation before migrating",
            ),
            agentLabel = "Claude Code",
            nowMs = 6_000L,
        )
        assertEquals("follow.waiting", followPlain.k)
        assertEquals("Refactor parser", followPlain.session)
        assertEquals("Claude Code", followPlain.agent)
    }

    @Test
    fun aDifferentRequestOrAnAgentOnAnotherTabStillNeedsABanner() {
        val request = NotificationHint("mac", requestId = "b", kind = "ask", agentKey = "agent")
        val follow = NotificationHint("mac", kind = "follow.failed", agentKey = "agent")
        assertFalse(shouldSuppressForegroundNotification(true, AppTab.INBOX, "mac|a", null, request))
        assertFalse(shouldSuppressForegroundNotification(true, AppTab.AGENTS, null, "mac|agent", request))
        assertFalse(shouldSuppressForegroundNotification(true, AppTab.TODOS, null, "mac|agent", follow))
        assertFalse(shouldSuppressForegroundNotification(true, AppTab.AGENTS, null, "other|agent", follow))
        assertTrue(shouldSuppressForegroundNotification(true, AppTab.AGENTS, null, "mac|agent", follow))
    }

    @Test
    fun foregroundSuppressionAllowsBackgroundAndSuppressesForeground() {
        val hint = NotificationHint(macId = "m1", requestId = "r1", kind = "ask")
        assertFalse(
            shouldSuppressForegroundNotification(
                uiForeground = false,
                viewingTab = AppTab.INBOX,
                viewingRequestCompositeId = InboxItem.key("m1", "r1"),
                viewingAgentCompositeId = null,
                hint = hint,
            ),
        )
        assertTrue(
            shouldSuppressForegroundNotification(
                uiForeground = true,
                viewingTab = AppTab.INBOX,
                viewingRequestCompositeId = InboxItem.key("m1", "r1"),
                viewingAgentCompositeId = null,
                hint = hint,
            ),
        )
        assertTrue(
            shouldSuppressForegroundNotification(
                uiForeground = true,
                viewingTab = AppTab.AGENTS,
                viewingRequestCompositeId = null,
                viewingAgentCompositeId = "m1|claude:s1",
                hint = NotificationHint(macId = "m1", kind = "follow.waiting", agentKey = "claude:s1"),
            ),
        )
    }

    private fun sampleMac(id: String, link: MacLink): MacState = MacState(
        id = id,
        name = "Studio",
        macName = "Studio",
        link = link,
        caps = Caps(newTask = true, interject = true, watch = true),
        pairedAtMs = 1_000L,
    )

    private fun sampleInboxItem(kind: String, isNote: Boolean): InboxItem {
        val project = ProjectRef(key = "p1", name = "SampleApp")
        val agent = AgentRef(kind = "claude", label = "Claude Code")
        val view = if (kind == "ask") {
            RequestView(
                id = "r1",
                kind = "ask",
                createdAt = 1_000L,
                agent = agent,
                project = project,
                source = "mcp",
                contentHash = "h1",
                ask = AskView(
                    isMarkdown = true,
                    message = MessageView("Hello **world**", emptyList()),
                    questions = emptyList(),
                    selectOnly = false,
                    single = true,
                    isNote = isNote,
                ),
            )
        } else {
            null
        }
        return InboxItem(
            macId = "m1",
            macName = "Studio",
            requestId = "r1",
            summary = RequestSummary(
                id = "r1",
                kind = kind,
                project = project,
                agent = agent,
                createdAt = 1_000L,
                preview = "Hello **world**",
                contentHash = "h1",
                size = 64L,
            ),
            view = view,
            receivedAtMs = 1_000L,
            unread = true,
            state = RequestState.Pending,
        )
    }
}
