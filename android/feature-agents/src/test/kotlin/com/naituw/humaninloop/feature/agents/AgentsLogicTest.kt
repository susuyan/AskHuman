package com.naituw.humaninloop.feature.agents

import com.naituw.humaninloop.design.CollaborationRailKind
import com.naituw.humaninloop.design.MarkIconRegistry
import com.naituw.humaninloop.design.R as DesignR
import com.naituw.humaninloop.engine.AgentItem
import com.naituw.humaninloop.engine.EngineState
import com.naituw.humaninloop.engine.MacLink
import com.naituw.humaninloop.engine.MacState
import com.naituw.humaninloop.engine.TaskDraft
import com.naituw.humaninloop.engine.TaskOptionsState
import com.naituw.humaninloop.engine.TaskProgress
import com.naituw.humaninloop.engine.TaskSkillsKey
import com.naituw.humaninloop.engine.TaskSkillsState
import com.naituw.humaninloop.engine.UploadSource
import com.naituw.humaninloop.engine.WatchFrameData
import com.naituw.humaninloop.engine.WatchLatestText
import com.naituw.humaninloop.engine.WatchTextPresentation
import com.naituw.humaninloop.protocol.AgentOption
import com.naituw.humaninloop.protocol.AgentView
import com.naituw.humaninloop.protocol.AwayState
import com.naituw.humaninloop.protocol.Caps
import com.naituw.humaninloop.protocol.DefaultModel
import com.naituw.humaninloop.protocol.MarkView
import com.naituw.humaninloop.protocol.ModelOption
import com.naituw.humaninloop.protocol.ProjectRef
import com.naituw.humaninloop.protocol.SkillDeliveryMode
import com.naituw.humaninloop.protocol.SkillOption
import com.naituw.humaninloop.protocol.SkillScope
import com.naituw.humaninloop.protocol.TaskCreate
import com.naituw.humaninloop.protocol.TaskOptions
import com.naituw.humaninloop.protocol.TaskSkills
import com.naituw.humaninloop.protocol.TaskSpeed
import com.naituw.humaninloop.protocol.TodoOption
import com.naituw.humaninloop.protocol.WorkspaceOption
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentsLogicTest {

    @Test
    fun resumeTargetsPreserveIndependentMutesUnlessAllAgentsAreSelected() {
        val base = makeMac()
        val muted = base.copy(
            caps = base.caps.copy(agentMute = true),
            away = AwayState(rev = 1, muteAll = true, mutedAgents = listOf("codex")),
        )
        val agents = muted.copy(id = "mac-2", away = AwayState(rev = 2, mutedAgents = listOf("claude", "codex", "claude")))
        val offline = muted.copy(id = "mac-3", link = MacLink.MAC_OFFLINE)
        val unsupported = muted.copy(id = "mac-4", caps = base.caps)
        assertEquals(
            listOf(
                ResumeTarget(muted), ResumeTarget(muted, allAgents = true),
                ResumeTarget(agents, "claude"), ResumeTarget(agents, "codex"), ResumeTarget(agents, allAgents = true),
            ),
            resumeTargets(listOf(muted, agents, offline, unsupported)),
        )
        val single = agents.copy(away = AwayState(rev = 3, mutedAgents = listOf("codex")))
        assertEquals(listOf(ResumeTarget(single, "codex")), resumeTargets(listOf(single)))
    }

    // MARK: Collaboration Tree Nesting & Flattening

    @Test
    fun silentChildNestsUnderBirthParentWithSolidRail() {
        val parent = makeAgent(
            key = "k-parent",
            sessionId = "s-parent",
            state = "working",
            lastActivityAt = 2_000L,
        )
        val silentChild = makeAgent(
            key = "k-child",
            sessionId = "s-child",
            state = "waiting",
            parentSessionId = "s-parent",
            silent = true,
            spawnLabel = "worker",
            lastActivityAt = 3_000L,
        )

        val sections = AgentTreeBuilder.buildSections(listOf(parent, silentChild))
        assertEquals(1, sections.size)
        assertEquals(AgentSectionKind.WORKING, sections[0].kind)

        val rows = sections[0].rows
        assertEquals(2, rows.size)

        assertEquals(parent.id, rows[0].agent.id)
        assertEquals(0, rows[0].depth)
        assertNull(rows[0].railKind)

        val childRow = rows[1]
        assertEquals(silentChild.id, childRow.agent.id)
        assertEquals(1, childRow.depth)
        assertEquals(CollaborationRailKind.Solid, childRow.railKind)
        assertFalse(childRow.hasMoreSiblings)
        assertTrue(childRow.isSilent)
        assertFalse(childRow.isDetachedProvenance)
        // Silent child must never raise orange human-attention alerts (Invariant D13).
        assertFalse(childRow.requiresHumanAttention)
        assertEquals("worker", childRow.spawnLabel)
    }

    @Test
    fun adoptedSupervisedChildNestsUnderSupervisorWithDashedRailAndRespectsD13AttentionRule() {
        val birthParent = makeAgent(
            key = "k-birth",
            sessionId = "s-birth",
            state = "idle",
            lastActivityAt = 1_000L,
        )
        val supervisor = makeAgent(
            key = "k-sup",
            sessionId = "s-sup",
            state = "working",
            lastActivityAt = 2_000L,
        )
        val adoptedChild = makeAgent(
            key = "k-adopted",
            sessionId = "s-adopted",
            state = "waiting",
            parentSessionId = "s-birth",
            supervisorSessionId = "s-sup",
            waitingSupervisor = true,
            lastActivityAt = 3_000L,
        )

        val sections = AgentTreeBuilder.buildSections(listOf(birthParent, supervisor, adoptedChild))
        val working = sections.first { it.kind == AgentSectionKind.WORKING }
        assertEquals(2, working.rows.size)
        assertEquals(supervisor.id, working.rows[0].agent.id)

        val adoptedRow = working.rows[1]
        assertEquals(adoptedChild.id, adoptedRow.agent.id)
        assertEquals(1, adoptedRow.depth)
        assertEquals(CollaborationRailKind.Dashed, adoptedRow.railKind)
        assertTrue(adoptedRow.isSupervised)
        assertTrue(adoptedRow.isWaitingForParent)
        assertFalse(adoptedRow.isDetachedProvenance)
        // Waiting on supervisor is NOT waiting on human -> orange attention must stay false (D13).
        assertFalse(adoptedRow.requiresHumanAttention)
    }

    @Test
    fun birthChildSupervisedByOwnParentUsesSolidRail() {
        val parent = makeAgent(key = "k-p", sessionId = "s-p", state = "working")
        val child = makeAgent(
            key = "k-c",
            sessionId = "s-c",
            state = "working",
            parentSessionId = "s-p",
            supervisorSessionId = "s-p",
        )

        val rows = AgentTreeBuilder.buildSections(listOf(parent, child)).single().rows
        assertEquals(2, rows.size)
        assertEquals(CollaborationRailKind.Solid, rows[1].railKind)
        assertEquals(1, rows[1].depth)
        assertTrue(rows[1].isSupervised)
    }

    @Test
    fun detachedChildPromotesToTopLevelWithProvenanceBadge() {
        val detached = makeAgent(
            key = "k-detached",
            sessionId = "s-detached",
            state = "waiting",
            parentSessionId = "s-missing-parent",
            spawnLabel = "review-bot",
            silent = false,
            waitingSupervisor = false,
        )

        val sections = AgentTreeBuilder.buildSections(listOf(detached))
        assertEquals(1, sections.size)
        assertEquals(AgentSectionKind.WAITING, sections[0].kind)

        val row = sections[0].rows.single()
        assertEquals(0, row.depth)
        assertNull(row.railKind)
        assertTrue(row.isDetachedProvenance)
        assertEquals("review-bot", row.spawnLabel)
        assertTrue(row.requiresHumanAttention)
    }

    @Test
    fun multiLevelNestingTracksDepthAndHasMoreSiblings() {
        val root = makeAgent(key = "k-r", sessionId = "s-r", state = "working")
        val child1 = makeAgent(key = "k-c1", sessionId = "s-c1", state = "working", parentSessionId = "s-r", silent = true)
        val grandchild = makeAgent(key = "k-gc", sessionId = "s-gc", state = "working", parentSessionId = "s-c1", silent = true)
        val child2 = makeAgent(key = "k-c2", sessionId = "s-c2", state = "working", parentSessionId = "s-r", silent = true)

        val rows = AgentTreeBuilder.buildSections(listOf(root, child1, grandchild, child2)).single().rows
        assertEquals(listOf(root.id, child1.id, grandchild.id, child2.id), rows.map { it.agent.id })
        assertEquals(listOf(0, 1, 2, 1), rows.map { it.depth })
        assertEquals(listOf(false, true, false, false), rows.map { it.hasMoreSiblings })
    }

    @Test
    fun cyclicParentReferencesBreakSafelyWithoutDroppingNodesOrLooping() {
        val a = makeAgent(
            key = "k-a",
            sessionId = "s-a",
            state = "working",
            parentSessionId = "s-b",
            silent = true,
            lastActivityAt = 200L,
        )
        val b = makeAgent(
            key = "k-b",
            sessionId = "s-b",
            state = "working",
            parentSessionId = "s-a",
            silent = true,
            lastActivityAt = 100L,
        )
        val tail = makeAgent(
            key = "k-tail",
            sessionId = "s-tail",
            state = "working",
            parentSessionId = "s-a",
            silent = true,
            lastActivityAt = 50L,
        )

        val rows = AgentTreeBuilder.buildSections(listOf(a, b, tail)).single().rows
        assertEquals(3, rows.size)
        assertTrue(rows.all { it.depth == 0 && it.railKind == null })
        assertEquals(setOf(a.id, b.id, tail.id), rows.map { it.agent.id }.toSet())
    }

    @Test
    fun nestingNeverCrossesDifferentMacs() {
        val parentMacA = makeAgent(macId = "mac-a", key = "k-p", sessionId = "shared-sid", state = "working")
        val childMacB = makeAgent(
            macId = "mac-b",
            key = "k-c",
            sessionId = "child-sid",
            state = "idle",
            parentSessionId = "shared-sid",
            silent = true,
        )

        val sections = AgentTreeBuilder.buildSections(listOf(parentMacA, childMacB))
        assertEquals(listOf(AgentSectionKind.WORKING, AgentSectionKind.IDLE), sections.map { it.kind })
        assertEquals(0, sections[1].rows.single().depth)
    }

    @Test
    fun sectionsIncludeStartingTasksAndRespectMacFilter() {
        val taskA = TaskProgress(
            id = "t-a",
            macId = "mac-a",
            workspace = "SampleApp",
            agentLabel = "Claude Code",
            text = "Fix layout",
            stage = "sending",
            createdAtMs = 1_000L,
        )
        val taskB = TaskProgress(
            id = "t-b",
            macId = "mac-b",
            workspace = "OtherApp",
            agentLabel = "Codex",
            text = "Run tests",
            stage = "sending",
            createdAtMs = 2_000L,
        )
        val waitingA = makeAgent(macId = "mac-a", key = "w-a", sessionId = "sw-a", state = "waiting")
        val endedB = makeAgent(macId = "mac-b", key = "e-b", sessionId = "se-b", state = "ended")

        val filtered = AgentTreeBuilder.buildSections(
            agents = listOf(waitingA, endedB),
            tasks = listOf(taskA, taskB),
            macFilterId = "mac-a",
        )
        assertEquals(listOf(AgentSectionKind.STARTING, AgentSectionKind.WAITING), filtered.map { it.kind })
        assertEquals(listOf("t-a"), filtered[0].startingTasks.map { it.id })
        assertEquals(listOf(waitingA.id), filtered[1].rows.map { it.agent.id })
    }

    // MARK: /skill Inline Slash Autocomplete

    @Test
    fun slashParserDetectsTokenAtStartAfterWhitespaceAndRejectsMidWordOrSelection() {
        val atStart = SkillSlashParser.detectQuery("/rev", cursorOffset = 4)
        assertNotNull(atStart)
        assertEquals(0, atStart!!.startIndex)
        assertEquals(4, atStart.endIndex)
        assertEquals("rev", atStart.query)

        val afterSpace = SkillSlashParser.detectQuery("please /dep", cursorOffset = 11)
        assertNotNull(afterSpace)
        assertEquals(7, afterSpace!!.startIndex)
        assertEquals("dep", afterSpace.query)

        val afterNewline = SkillSlashParser.detectQuery("line1\n/qa", cursorOffset = 9)
        assertNotNull(afterNewline)
        assertEquals(6, afterNewline!!.startIndex)
        assertEquals("qa", afterNewline.query)

        // Mid-word slash (file paths / URLs) must not trigger skill autocomplete.
        assertNull(SkillSlashParser.detectQuery("src/main", cursorOffset = 8))
        assertNull(SkillSlashParser.detectQuery("https://example.invalid/path", cursorOffset = 28))

        // Selection or active IME composition suppresses inline suggestions.
        assertNull(SkillSlashParser.detectQuery("/rev", cursorOffset = 4, hasSelection = true))
        assertNull(SkillSlashParser.detectQuery("/rev", cursorOffset = 4, hasComposition = true))
    }

    @Test
    fun slashFilterCapsSuggestionsAtEightAndExcludesAlreadySelected() {
        val skills = (1..12).map { i ->
            SkillOption(
                name = "skill-$i",
                displayName = "Skill $i",
                description = "Helps with test-$i",
                scope = SkillScope.PROJECT,
            )
        }

        val capped = SkillSlashParser.filterSuggestions(skills, query = "skill")
        assertEquals(8, capped.size)
        assertEquals(SkillSlashParser.MAX_INLINE_SUGGESTIONS, capped.size)

        val excludingSelected = SkillSlashParser.filterSuggestions(
            skills = skills,
            query = "skill",
            alreadySelected = setOf("skill-1", "skill-2"),
        )
        assertEquals(8, excludingSelected.size)
        assertFalse(excludingSelected.any { it.name == "skill-1" || it.name == "skill-2" })
        assertEquals("skill-3", excludingSelected.first().name)
    }

    @Test
    fun slashFilterMatchesDisplayNameAndDescriptionAndGroupsInCanonicalScopeOrder() {
        val skills = listOf(
            SkillOption(name = "b-one", description = "deploy helper", scope = SkillScope.BUILTIN),
            SkillOption(name = "p-one", displayName = "Release Check", scope = SkillScope.PLUGIN),
            SkillOption(name = "u-one", description = "release notes", scope = SkillScope.USER),
            SkillOption(name = "proj-one", displayName = "Project Release", scope = SkillScope.PROJECT),
        )

        val groups = SkillSlashParser.groupedSkills(skills, query = "release")
        assertEquals(
            listOf(SkillScope.PROJECT, SkillScope.USER, SkillScope.PLUGIN),
            groups.map { it.scope },
        )

        val (updatedText, newCursor) = SkillSlashParser.consumeSlashToken(
            text = "Run /rel now",
            slash = SkillSlashParser.SlashQuery(startIndex = 4, endIndex = 8, query = "rel"),
        )
        assertEquals("Run  now", updatedText)
        assertEquals(4, newCursor)
    }

    // MARK: Capability & markPreset Gating + Mark Prefix Bridge

    @Test
    fun markPresetRowIsStrictlyShownOnlyWhenMarkPresetIsTrue() {
        val withPreset = makeAgentOption(markPreset = true)
        val withoutPresetFalse = makeAgentOption(markPreset = false)
        val withoutPresetNull = makeAgentOption(markPreset = null)

        assertTrue(AgentCapabilityGating.showMarkPresetRow(withPreset))
        assertFalse(AgentCapabilityGating.showMarkPresetRow(withoutPresetFalse))
        assertFalse(AgentCapabilityGating.showMarkPresetRow(withoutPresetNull))
        assertFalse(AgentCapabilityGating.showMarkPresetRow(null))
    }

    @Test
    fun sessionMarkEditAvailabilityEnforcesOnlineAndSessionMarksCap() {
        val onlineSupported = makeMac(link = MacLink.ONLINE, sessionMarks = true)
        val onlineUnsupported = makeMac(link = MacLink.ONLINE, sessionMarks = false)
        val offlineSupported = makeMac(link = MacLink.MAC_OFFLINE, sessionMarks = true)

        assertEquals(true to null, AgentCapabilityGating.sessionMarkEditAvailability(onlineSupported))
        assertNull(AgentCapabilityGating.sessionMarkEditBlockReason(onlineSupported))
        assertNull(AgentCapabilityGating.sessionMarkDisabledReasonRes(onlineSupported))
        assertEquals(R.string.agents_mac_not_available, AgentCapabilityGating.sessionMarkDisabledReasonRes(null))
        assertEquals(
            R.string.agents_mark_edit_offline,
            AgentCapabilityGating.sessionMarkDisabledReasonRes(offlineSupported),
        )
        assertEquals(
            R.string.agents_mark_edit_unsupported,
            AgentCapabilityGating.sessionMarkDisabledReasonRes(onlineUnsupported),
        )

        val (unsupportedOk, unsupportedReason) = AgentCapabilityGating.sessionMarkEditAvailability(onlineUnsupported)
        assertFalse(unsupportedOk)
        assertNotNull(unsupportedReason)
        assertEquals(
            SessionMarkEditBlockReason.UNSUPPORTED_MAC,
            AgentCapabilityGating.sessionMarkEditBlockReason(onlineUnsupported),
        )

        val (offlineOk, offlineReason) = AgentCapabilityGating.sessionMarkEditAvailability(offlineSupported)
        assertFalse(offlineOk)
        assertNotNull(offlineReason)
        assertEquals(
            SessionMarkEditBlockReason.MAC_OFFLINE,
            AgentCapabilityGating.sessionMarkEditBlockReason(offlineSupported),
        )

        val (missingOk, missingReason) = AgentCapabilityGating.sessionMarkEditAvailability(null)
        assertFalse(missingOk)
        assertNotNull(missingReason)
        assertEquals(
            SessionMarkEditBlockReason.MAC_UNAVAILABLE,
            AgentCapabilityGating.sessionMarkEditBlockReason(null),
        )
    }

    @Test
    fun modelEffortSpeedAndMaxCapabilityHelpersResolveCorrectly() {
        val codexAgent = makeAgentOption(
            kind = "codex",
            models = listOf(
                ModelOption(id = "fast-m", label = "Fast", efforts = listOf("low", "high"), fastSupported = true),
                ModelOption(id = "std-m", label = "Standard", efforts = listOf("medium"), fastSupported = false),
            ),
            defaultModel = DefaultModel(efforts = listOf("medium", "high"), fastSupported = false),
            speedControl = true,
            maxControl = true,
        )
        val cursorAgent = makeAgentOption(
            kind = "cursor",
            speedControl = true,
            maxControl = true,
        )
        val claudeAgent = makeAgentOption(
            kind = "claude",
            speedControl = true,
            maxControl = true,
        )

        assertEquals(listOf("low", "high"), AgentCapabilityGating.availableEfforts(codexAgent, "fast-m"))
        assertEquals(listOf("medium", "high"), AgentCapabilityGating.availableEfforts(codexAgent, null))

        // Speed control is strictly limited to Codex (Rust tasks.rs rejects speed on non-codex agents).
        assertTrue(AgentCapabilityGating.supportsFastSpeed(codexAgent, "fast-m"))
        assertFalse(AgentCapabilityGating.supportsFastSpeed(codexAgent, "std-m"))
        assertEquals(TaskSpeed.FAST, AgentCapabilityGating.resolveTaskSpeed(codexAgent, "fast-m", fastMode = true))
        assertEquals(TaskSpeed.STANDARD, AgentCapabilityGating.resolveTaskSpeed(codexAgent, "fast-m", fastMode = false))
        assertEquals(TaskSpeed.STANDARD, AgentCapabilityGating.resolveTaskSpeed(codexAgent, "std-m", fastMode = true))
        assertFalse(AgentCapabilityGating.supportsFastSpeed(claudeAgent, "fast-m"))
        assertNull(AgentCapabilityGating.resolveTaskSpeed(claudeAgent, "fast-m", fastMode = true))
        assertNull(AgentCapabilityGating.resolveTaskSpeed(cursorAgent, "fast-m", fastMode = true))

        // Max mode is strictly limited to Cursor (Rust tasks.rs rejects allowMax on non-cursor agents).
        assertTrue(AgentCapabilityGating.supportsMaxMode(cursorAgent))
        assertTrue(AgentCapabilityGating.resolveAllowMax(cursorAgent, allowMax = true))
        assertFalse(AgentCapabilityGating.resolveAllowMax(cursorAgent, allowMax = false))
        assertFalse(AgentCapabilityGating.supportsMaxMode(codexAgent))
        assertFalse(AgentCapabilityGating.resolveAllowMax(codexAgent, allowMax = true))
        assertFalse(AgentCapabilityGating.supportsMaxMode(claudeAgent))
        assertFalse(AgentCapabilityGating.resolveAllowMax(claudeAgent, allowMax = true))
    }

    @Test
    fun taskPermissionResolutionAndSubmissionGatingMatchRustWireContract() {
        val selectable = makeAgentOption(kind = "claude", permissionSelectable = true)
        val nonSelectable = makeAgentOption(kind = "claude", permissionSelectable = false)

        val askOpts = TaskOptions(enabled = true, permissionMode = "ask", workspaces = emptyList(), agents = listOf(selectable))
        val yoloOpts = askOpts.copy(permissionMode = "yolo")
        val agentDefaultOpts = askOpts.copy(permissionMode = "agentDefault")

        assertTrue(AgentCapabilityGating.offersPermissionChoice(askOpts, selectable))
        assertFalse(AgentCapabilityGating.offersPermissionChoice(askOpts, nonSelectable))
        assertFalse(AgentCapabilityGating.offersPermissionChoice(yoloOpts, selectable))
        assertFalse(AgentCapabilityGating.offersPermissionChoice(agentDefaultOpts, selectable))

        // Wire permission MUST ALWAYS be "default" or "yolo", never "ask", "auto", or "agentDefault".
        assertEquals(TaskCreate.PERMISSION_DEFAULT, AgentCapabilityGating.resolveTaskPermission(askOpts, selectable, "ask"))
        assertEquals(TaskCreate.PERMISSION_DEFAULT, AgentCapabilityGating.resolveTaskPermission(askOpts, selectable, "auto"))
        assertEquals(TaskCreate.PERMISSION_DEFAULT, AgentCapabilityGating.resolveTaskPermission(askOpts, selectable, "agentDefault"))
        assertEquals(TaskCreate.PERMISSION_DEFAULT, AgentCapabilityGating.resolveTaskPermission(askOpts, selectable, "default"))
        assertEquals(TaskCreate.PERMISSION_YOLO, AgentCapabilityGating.resolveTaskPermission(askOpts, selectable, "yolo"))
        assertEquals(TaskCreate.PERMISSION_DEFAULT, AgentCapabilityGating.resolveTaskPermission(askOpts, nonSelectable, "yolo"))
        assertEquals(TaskCreate.PERMISSION_YOLO, AgentCapabilityGating.resolveTaskPermission(yoloOpts, selectable, "default"))
        assertEquals(TaskCreate.PERMISSION_DEFAULT, AgentCapabilityGating.resolveTaskPermission(agentDefaultOpts, selectable, "yolo"))

        // Skill-only tasks are submittable (matching Rust gateway/tasks.rs empty check).
        assertFalse(AgentCapabilityGating.canSubmitTask(askOpts, true, selectable, "", null, emptyList(), false))
        assertTrue(AgentCapabilityGating.canSubmitTask(askOpts, true, selectable, "", null, listOf("review"), false))
        assertTrue(AgentCapabilityGating.canSubmitTask(askOpts, true, selectable, "", "todo-1", emptyList(), false))
        assertTrue(AgentCapabilityGating.canSubmitTask(askOpts, true, selectable, "Fix bug", null, emptyList(), false))
    }

    @Test
    fun markViewToMarkDisplayPassesWireIconGlyphDirectlyToMarkIconRegistry() {
        val iconMark = MarkView(glyph = "i:rocket", color = "coral", label = "Beta")
        val iconDisplay = iconMark.toMarkDisplay()
        assertEquals("i:rocket", iconDisplay.glyph)
        assertTrue(MarkIconRegistry.isIconGlyph(iconDisplay.glyph))
        assertEquals("rocket", MarkIconRegistry.iconNameOf(iconDisplay.glyph))
        assertEquals("coral", iconDisplay.color)
        assertEquals("Beta", iconDisplay.label)

        val letterMark = MarkView(glyph = "A", color = "blue", label = "Alpha")
        val letterDisplay = letterMark.toMarkDisplay()
        assertEquals("A", letterDisplay.glyph)
        assertFalse(MarkIconRegistry.isIconGlyph(letterDisplay.glyph))
        assertEquals("blue", letterDisplay.color)
    }

    @Test
    fun pinnedMacSurvivesDisconnectionAndUnrelatedChanges() {
        val a = makeMac("a")
        val b = makeMac("b")
        assertEquals("a", taskDestinationId(null, listOf(a, b)))
        assertEquals("b", taskDestinationId("b", listOf(a.copy(pendingCount = 4), b)))
        assertEquals("b", taskDestinationId("b", listOf(a, b.copy(link = MacLink.MAC_OFFLINE))))
        assertEquals("b", taskDestinationId("b", listOf(a)))
        assertEquals("b", taskDestinationId("b", listOf(a, makeMac("b", newTask = false))))
    }

    @Test
    fun humanWaitsHaveTheirOwnCountAndLinkToAWorkingSupervisor() {
        val root = makeAgent(key = "root", sessionId = "r", state = "working")
        val waiting = makeAgent(key = "wait", sessionId = "w", state = "waiting", supervisorSessionId = "r")
        val worker = makeAgent(key = "worker", sessionId = "s", state = "working", parentSessionId = "w", silent = true)
        val silent = makeAgent(key = "silent", sessionId = "a", state = "waiting", silent = true)
        val sections = AgentTreeBuilder.buildSections(listOf(root, waiting, worker, silent))
        val group = sections.single { it.kind == AgentSectionKind.WAITING }
        assertEquals(1, group.count)
        assertEquals(listOf(waiting, worker), group.rows.map { it.agent })
        assertEquals(root, group.rows.first().lineageParent)
        assertEquals(4, sections.sumOf { it.rows.size })
    }

    @Test
    fun ancestorRailsStopAtLastBranchAndKeepAdoptionStyle() {
        val root = makeAgent(key = "r", sessionId = "r", state = "working")
        fun child(id: String, parent: String) =
            makeAgent(key = id, sessionId = id, state = "working", supervisorSessionId = parent)
        val rows = AgentTreeBuilder.buildSections(
            listOf(root, child("a", "r"), child("aa", "a"), child("b", "r"), child("bb", "b")),
        ).single().rows
        assertEquals(listOf(CollaborationRailKind.Dashed), rows[2].ancestorRails)
        assertEquals(listOf(null), rows[4].ancestorRails)
    }

    @Test
    fun permissionAndMarkChoicesStayWithTheirMacAndAgent() {
        val choices = TaskAgentChoices()
        val mark = MarkView("A", "red")
        choices.save("one", "codex", TaskCreate.PERMISSION_YOLO, mark)
        assertEquals(TaskCreate.PERMISSION_DEFAULT, choices["two", "codex"].permission)
        assertEquals(TaskCreate.PERMISSION_DEFAULT, choices["one", "claude"].permission)
        assertNull(choices["one", "claude"].mark)
        assertEquals(TaskCreate.PERMISSION_YOLO, choices["one", "codex"].permission)
        assertEquals(mark, choices["one", "codex"].mark)
    }

    @Test
    fun aNinthSkillCannotConsumeTheSlashToken() {
        val selected = (1..8).map { "skill-$it" }.toMutableList()
        val query = SkillSlashParser.detectQuery("do /next", 8)!!
        assertNull(SkillSlashParser.pick(selected, "next", "do /next", query))
        assertEquals(8, selected.size)
        selected.removeAt(0)
        assertEquals("do " to 3, SkillSlashParser.pick(selected, "next", "do /next", query))
        assertEquals("next", selected.last())
    }

    @Test
    fun titleSyncOnlyReportsSuccessWhenEveryLayerIsDone() {
        assertEquals(TitleSyncState.DONE, titleSyncState("done"))
        assertEquals(TitleSyncState.FAILED, titleSyncState("failed"))
        assertEquals(TitleSyncState.SKIPPED, titleSyncState("skipped"))
        assertEquals(TitleSyncState.UNSUPPORTED, titleSyncState("unsupported"))
        assertEquals(TitleSyncState.UNKNOWN, titleSyncState("future"))
        assertEquals(TitleSyncSummary.SYNCED, titleSyncSummary(listOf("done", "done")))
        assertEquals(TitleSyncSummary.FAILED, titleSyncSummary(listOf("done", "failed")))
        assertEquals(TitleSyncSummary.PARTIAL, titleSyncSummary(listOf("done", "unsupported")))
        assertEquals(TitleSyncSummary.SAVED, titleSyncSummary(listOf("skipped")))
        assertEquals(TitleSyncSummary.SAVED, titleSyncSummary(emptyList()))
    }

    @Test
    fun unmatchedStaysInStartingWithoutRetry() {
        val task = TaskProgress("id", "mac", "app", "agent", "text", "unmatched", createdAtMs = 0)
        assertFalse(task.canRetry)
        assertEquals(task, AgentTreeBuilder.buildSections(emptyList(), listOf(task)).single().startingTasks.single())
    }

    @Test
    fun startupBlockerReasonsResolveSpecificWaitingAndUnmatchedStrings() {
        assertNotNull(taskWaitingHintRes("codexTrust"))
        assertNotNull(taskWaitingHintRes("codexHooks"))
        assertNotNull(taskWaitingHintRes("codexTrustAndHooks"))
        assertNotNull(taskWaitingHintRes("terminalBlocked"))
        assertNull(taskWaitingHintRes(null))

        assertTrue(
            taskUnmatchedReasonRes("codexTrust", com.naituw.humaninloop.engine.TaskLaunchLocation.TERMINAL) !=
                taskUnmatchedReasonRes(null, com.naituw.humaninloop.engine.TaskLaunchLocation.TERMINAL),
        )
        assertTrue(
            taskUnmatchedReasonRes("codexHooks", com.naituw.humaninloop.engine.TaskLaunchLocation.TERMINAL) !=
                taskUnmatchedReasonRes("codexTrust", com.naituw.humaninloop.engine.TaskLaunchLocation.TERMINAL),
        )
    }

    @Test
    fun todoLaunchKeepsItsIntentUntilTheSelectedWorkspaceResolves() {
        val matching = listOf(TodoOption("initial", "Start here"))
        val other = listOf(TodoOption("other", "Unrelated"))
        assertEquals("initial", workspaceTodoId("initial", "initial", null))
        assertEquals("initial", workspaceTodoId("initial", "initial", matching))
        assertNull(workspaceTodoId("initial", "initial", other))
        assertNull(workspaceTodoId("initial", "initial", emptyList()))
        assertNull(workspaceTodoId(null, "initial", matching))
        assertEquals("other", workspaceTodoId("other", "initial", other))
    }

    @Test
    fun preflightRequiresTheExactMacProjectAgentAndCatalog() {
        val mac = makeMac("a").let { it.copy(caps = it.caps.copy(taskSkills = true)) }
        val agent = makeAgentOption(kind = "cursor", maxControl = true,
            models = listOf(ModelOption("big", "Big", maxRequired = true)))
        val options = TaskOptions(
            enabled = true, permissionMode = "ask", agents = listOf(agent),
            workspaces = listOf(WorkspaceOption("one", "One", ""), WorkspaceOption("two", "Two", "")),
            attachmentsSupported = true,
        )
        val key = TaskSkillsKey("a", "one", "cursor")
        val catalog = TaskSkills(
            "query", "one", "cursor", "ok", SkillDeliveryMode.GUIDED_ALL,
            skills = listOf(SkillOption(name = "check", scope = SkillScope.PROJECT)),
        )
        val state = EngineState(
            macs = listOf(mac),
            taskOptions = mapOf("a" to TaskOptionsState.Ready(options)),
            taskTodos = mapOf(EngineState.todosKey("a", "one") to listOf(TodoOption("todo", "Do this"))),
            taskSkills = mapOf(key to TaskSkillsState.Ready(catalog)),
        )
        val draft = TaskDraft(
            "one", "One", "cursor", "Cursor", TaskCreate.PERMISSION_DEFAULT,
            text = "Check", todoId = "todo", skills = listOf("check"),
            files = listOf(UploadSource("file", "text/plain", byteArrayOf(1), false)),
        )
        assertNull(taskIssue(state, "a", draft))
        assertEquals(TaskIssue.DESTINATION, taskIssue(state, "b", draft))
        assertEquals(TaskIssue.TODO, taskIssue(state, "a", draft.copy(workspaceId = "two")))
        assertEquals(TaskIssue.SKILLS, taskIssue(state, "a", draft.copy(workspaceId = "two", todoId = null)))
        assertEquals(TaskIssue.SKILLS, taskIssue(state, "a", draft.copy(skills = listOf("absent"))))
        assertEquals(TaskIssue.SKILLS, taskIssue(state.copy(taskSkills = mapOf(key to TaskSkillsState.Loading)), "a", draft))
        val wrongCatalog = state.copy(taskSkills = mapOf(key to TaskSkillsState.Ready(catalog.copy(agentKind = "other"))))
        assertEquals(TaskIssue.SKILLS, taskIssue(wrongCatalog, "a", draft))
        val disabled = state.copy(taskOptions = mapOf("a" to TaskOptionsState.Ready(options.copy(attachmentsSupported = false))))
        assertEquals(TaskIssue.ATTACHMENTS, taskIssue(disabled, "a", draft))
        assertEquals(TaskIssue.MAX, taskIssue(state, "a", draft.copy(model = "big")))
        assertNull(taskIssue(state, "a", draft.copy(model = "big", allowMax = true)))
        assertEquals(TaskIssue.PROMPT, taskIssue(state, "a", draft.copy(text = "x".repeat(3001))))
        assertTrue(validPrompt("\uD840\uDC00".repeat(3000)))
        assertFalse(validPrompt("a\u0000b"))
    }

    @Test
    fun structuredAndLegacyTextBothWaitThreeSecondsAfterAQuickSwipe() {
        val structured = WatchLatestText("message", "1", "assistant", "New")
        val legacy = WatchFrameData("working", text = "New")
        for (frame in listOf(legacy, legacy.copy(latestText = structured, text = "Old fallback"))) {
            val initial = WatchTextPresentation().receive(WatchFrameData("working", text = "Old").readingText(), 0)
            val held = initial.touchBegan().receive(frame.readingText(), 11_000).touchEnded(11_050)
            assertEquals("Old", held.tick(14_049).displayed?.text)
            assertEquals("New", held.tick(14_050).displayed?.text)
        }
    }

    @Test
    fun onlyConfirmedRejectionsCanBeEditedAsNewTasks() {
        val failed = TaskProgress("task", "mac", "app", "Agent", "", "failed", createdAtMs = 0)
        assertTrue(failed.copy(reason = "workspaceExpired").isConfirmedRejection)
        assertFalse(failed.copy(reason = "interrupted").isConfirmedRejection)
        assertFalse(failed.copy(reason = "conflict").isConfirmedRejection)
        assertFalse(failed.copy(reason = "connection").isConfirmedRejection)
    }

    @Test
    fun resolveTaskWorkspaceIdRemembersAndFallsBackCleanly() {
        val unpinnedA = WorkspaceOption("ws-a", "Alpha", "~/code/alpha", pinned = false)
        val pinnedB = WorkspaceOption("ws-b", "Beta", "~/work/beta", pinned = true)
        val unpinnedC = WorkspaceOption("ws-c", "Gamma", "~/code/gamma", pinned = false)
        val all = listOf(unpinnedA, pinnedB, unpinnedC)

        // Valid current choice is preserved over remembered preference.
        assertEquals("ws-c", resolveTaskWorkspaceId("ws-c", "ws-a", all))
        // Empty current choice restores remembered workspace when still offered.
        assertEquals("ws-a", resolveTaskWorkspaceId(null, "ws-a", all))
        // Stale draft workspace falls back to remembered workspace, then pinned, then first.
        assertEquals("ws-c", resolveTaskWorkspaceId("ws-deleted", "ws-c", all))
        assertEquals("ws-b", resolveTaskWorkspaceId("ws-deleted", "ws-gone", all))
        assertEquals("ws-b", resolveTaskWorkspaceId(null, null, all))
        assertEquals("ws-a", resolveTaskWorkspaceId(null, null, listOf(unpinnedA, unpinnedC)))
        assertNull(resolveTaskWorkspaceId("ws-deleted", "ws-a", emptyList()))
        // Todo-pinned launch keeps missing project ID instead of silently retargeting another repo.
        assertEquals(
            "ws-missing-todo",
            resolveTaskWorkspaceId("ws-missing-todo", "ws-a", all, preserveMissingCurrent = true),
        )
    }

    @Test
    fun groupWorkspacesFiltersByLabelAndSubtitleAndSplitsPinnedFirst() {
        val pinnedFirst = WorkspaceOption("ws-1", "Billing Service", "~/work/billing", pinned = true)
        val recentOne = WorkspaceOption("ws-2", "SampleApp", "~/github/SampleApp", pinned = false)
        val pinnedSecond = WorkspaceOption("ws-3", "Docs Site", "~/github/docs-site", pinned = true)
        val recentTwo = WorkspaceOption("ws-4", "Dotfiles", "~/.dotfiles", pinned = false)
        val all = listOf(pinnedFirst, recentOne, pinnedSecond, recentTwo)

        val full = groupWorkspaces(all, "")
        assertEquals(2, full.size)
        assertTrue(full[0].pinned)
        assertEquals(listOf("ws-1", "ws-3"), full[0].workspaces.map { it.id })
        assertFalse(full[1].pinned)
        assertEquals(listOf("ws-2", "ws-4"), full[1].workspaces.map { it.id })

        // Matches subtitle case-insensitively and preserves pinned-first grouping.
        val github = groupWorkspaces(all, "  GITHUB ")
        assertEquals(2, github.size)
        assertEquals(listOf("ws-3"), github[0].workspaces.map { it.id })
        assertEquals(listOf("ws-2"), github[1].workspaces.map { it.id })

        // Matches label only in recent section -> pinned section omitted.
        val dot = groupWorkspaces(all, "dot")
        assertEquals(1, dot.size)
        assertFalse(dot.single().pinned)
        assertEquals(listOf("ws-4"), dot.single().workspaces.map { it.id })

        assertTrue(groupWorkspaces(all, "nonexistent").isEmpty())
    }

    @Test
    fun blockedAndFailureReasonCodesMapToLocalizedResources() {
        assertEquals(DesignR.string.agent_tasks_are_turned_off_in_askhuman_settings_on_505b8f, taskBlockedReasonRes("disabled"))
        assertEquals(DesignR.string.to_start_tasks_run_the_askhuman_background_service_58493f, taskBlockedReasonRes("notReady"))
        assertEquals(DesignR.string.no_supported_terminal_desktop_app_or_connected_b38af8, taskBlockedReasonRes("noTerminal"))
        assertEquals(DesignR.string.this_computer_has_no_workspace_to_start_a_task_in_ab1c78, taskBlockedReasonRes("noWorkspace"))
        assertEquals(DesignR.string.no_agent_on_this_computer_is_ready_to_start_tasks, taskBlockedReasonRes("noAgent"))
        assertEquals(DesignR.string.the_computer_did_not_answer_in_time, taskBlockedReasonRes("timeout"))
        assertEquals(DesignR.string.the_computer_is_offline_try_again_when_it_is_back, taskBlockedReasonRes("Mac is offline"))
        assertEquals(DesignR.string.this_computer_cannot_start_tasks_right_now, taskBlockedReasonRes("unknown"))
        assertEquals(DesignR.string.this_computer_cannot_start_tasks_right_now, taskBlockedReasonRes(null))

        assertEquals(DesignR.string.the_workspace_folder_no_longer_exists_on_the_29e02e, taskFailureReasonRes("workspaceGone"))
        assertEquals(R.string.agents_workspace_expired, taskFailureReasonRes("workspaceExpired"))
        assertEquals(DesignR.string.the_agent_on_the_computer_no_longer_offers_that_0eebdb, taskFailureReasonRes("modelUnavailable"))
        assertEquals(DesignR.string.that_model_needs_max_which_this_task_does_not_allow_c7a48f, taskFailureReasonRes("maxRequired"))
        assertEquals(DesignR.string.a_selected_skill_is_no_longer_available_on_your_7ad3be, taskFailureReasonRes("skillUnavailable"))
        assertEquals(DesignR.string.the_computer_did_not_accept_this_task, taskFailureReasonRes("invalid"))
        assertEquals(DesignR.string.the_agent_could_not_be_started, taskFailureReasonRes(null))
        assertNull(taskFailureReasonRes("Custom host diagnostic"))
    }

    // MARK: Fixtures

    private fun makeAgent(
        macId: String = "mac-1",
        key: String,
        sessionId: String,
        state: String,
        parentSessionId: String? = null,
        supervisorSessionId: String? = null,
        silent: Boolean = false,
        waitingSupervisor: Boolean = false,
        spawnLabel: String? = null,
        lastActivityAt: Long = 1_000L,
    ): AgentItem = AgentItem(
        macId = macId,
        macName = "Studio Mac",
        view = AgentView(
            key = key,
            kind = "claude",
            kindLabel = "Claude Code",
            sessionId = sessionId,
            title = "Session $key",
            project = ProjectRef(key = "sample", name = "SampleApp"),
            state = state,
            startedAt = 500L,
            lastActivityAt = lastActivityAt,
            parentSessionId = parentSessionId,
            spawnLabel = spawnLabel,
            supervisorSessionId = supervisorSessionId,
            waitingSupervisor = waitingSupervisor,
            silent = silent,
        ),
    )

    private fun makeAgentOption(
        kind: String = "claude",
        permissionSelectable: Boolean = true,
        models: List<ModelOption>? = null,
        defaultModel: DefaultModel? = null,
        speedControl: Boolean? = null,
        maxControl: Boolean? = null,
        markPreset: Boolean? = null,
    ): AgentOption = AgentOption(
        kind = kind,
        label = "Claude Code",
        ready = true,
        subtitle = "Ready",
        permissionSelectable = permissionSelectable,
        models = models,
        defaultModel = defaultModel,
        speedControl = speedControl,
        maxControl = maxControl,
        markPreset = markPreset,
    )

    private fun makeMac(
        id: String = "mac-1",
        link: MacLink = MacLink.ONLINE,
        newTask: Boolean = true,
        sessionMarks: Boolean = true,
    ): MacState = MacState(
        id = id,
        name = "Studio Mac",
        macName = "Studio Mac",
        link = link,
        caps = Caps(
            newTask = newTask,
            interject = true,
            watch = true,
            sessionMarks = sessionMarks,
        ),
        pairedAtMs = 1_000L,
    )
}
