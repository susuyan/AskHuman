package com.naituw.humaninloop.feature.macssettings

import com.naituw.humaninloop.design.AgentBrandStyles
import com.naituw.humaninloop.engine.EngineState
import com.naituw.humaninloop.engine.InboxItem
import com.naituw.humaninloop.engine.MacLink
import com.naituw.humaninloop.engine.MacState
import com.naituw.humaninloop.engine.RequestState
import com.naituw.humaninloop.protocol.AgentRef
import com.naituw.humaninloop.protocol.AskView
import com.naituw.humaninloop.protocol.AwayState
import com.naituw.humaninloop.protocol.Caps
import com.naituw.humaninloop.protocol.MessageView
import com.naituw.humaninloop.protocol.ProjectRef
import com.naituw.humaninloop.protocol.RequestSummary
import com.naituw.humaninloop.protocol.RequestView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentTakeoverTest {
    private val mac = MacState(
        id = "m1", name = "Studio", macName = "Studio", link = MacLink.ONLINE, pairedAtMs = 1,
        caps = Caps(newTask = false, interject = false, watch = false, agentMute = true),
        away = AwayState(
            rev = 1, muteAll = true,
            configuredAgents = listOf("claude", "codex", "claude"),
            mutedAgents = listOf("codex", "dsh", "dsh"),
        ),
    )

    @Test
    fun hostAndIndividualSwitchesStayIndependentAndRetainUnconfiguredMutes() {
        val rows = muteControls(mac, EngineState())
        assertEquals(listOf(null, "claude", "codex", "dsh"), rows.map { it.agent })
        assertEquals(listOf(true, false, true, true), rows.map { it.muted })
        assertEquals("Claude Code", AgentBrandStyles.label("claude"))
        assertEquals("DeepSeek Harness", AgentBrandStyles.label("dsh"))
        assertNull(muteControls(mac.copy(away = null), EngineState()).single().agent)
        assertTrue(muteControls(mac.copy(caps = mac.caps.copy(agentMute = false)), EngineState()).isEmpty())
    }

    @Test
    fun pendingHintsExcludeNotesAndOtherMacsAndLinkToTheFirstMatchingRequest() {
        val alert = request("alert", "codex", note = true)
        val engine = EngineState(inbox = listOf(
            request("other", "claude", macId = "m2"),
            request("note", "claude", note = true),
            alert.copy(view = null, summary = alert.summary.copy(noteAlert = true)),
            request("approval", "codex", kind = "confirm"),
            request("question", "claude"),
            request("second", "claude"),
        ))
        val rows = muteControls(mac, engine)
        assertEquals(listOf(3, 2, 1, 0), rows.map { it.pendingCount })
        assertEquals(listOf("approval", "question", "approval", null), rows.map { it.firstRequestId })
    }

    private fun request(id: String, agent: String, macId: String = "m1", note: Boolean = false, kind: String = "ask"): InboxItem {
        val summary = RequestSummary(
            id, kind, ProjectRef("project", "SampleApp"), AgentRef(agent, agent),
            createdAt = 1, preview = "", contentHash = id, size = 1,
        )
        val view = RequestView(
            id = id, kind = kind, createdAt = 1, agent = summary.agent,
            project = summary.project, source = "mcp", contentHash = id,
            ask = if (kind == "ask") AskView(
                isMarkdown = false, message = MessageView("", emptyList()), questions = emptyList(),
                selectOnly = false, single = true, isNote = note,
            ) else null,
        )
        return InboxItem(macId, "Studio", id, summary, view, 1, true, RequestState.Pending)
    }
}
