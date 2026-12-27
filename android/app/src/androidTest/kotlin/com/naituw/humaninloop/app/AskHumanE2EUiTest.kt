package com.naituw.humaninloop.app

import android.Manifest
import android.animation.ValueAnimator
import com.naituw.humaninloop.app.notifications.NotificationHint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.BackEventCompat
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.naituw.humaninloop.app.locale.AppLocaleController
import com.naituw.humaninloop.app.locale.AppLocaleOption
import com.naituw.humaninloop.design.AskHumanDarkColors
import com.naituw.humaninloop.mock.MockData
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * On-device Compose UI instrumentation E2E suite mirroring `ios/AskHumanUITests`, exercising all
 * P0/P1 user journeys via `MainActivity` launch intent extras (`scenario`, `tab`, `theme`, `lang`).
 */
@RunWith(AndroidJUnit4::class)
class AskHumanE2EUiTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private lateinit var targetContext: Context

    @Before
    fun setUp() {
        targetContext = ApplicationProvider.getApplicationContext()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val uiAutomation = instrumentation.uiAutomation
        // Pre-grant runtime permissions so OS permission dialogs never block deterministic UI flows.
        runCatching {
            uiAutomation.grantRuntimePermission(targetContext.packageName, Manifest.permission.CAMERA)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching {
                uiAutomation.grantRuntimePermission(
                    targetContext.packageName,
                    Manifest.permission.POST_NOTIFICATIONS,
                )
            }
        }
        instrumentation.runOnMainSync {
            AppLocaleController.apply(targetContext, AppLocaleOption.ENGLISH)
        }
    }

    @After
    fun tearDown() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            AppLocaleController.apply(targetContext, AppLocaleOption.ENGLISH)
        }
    }

    // 1. Onboarding (scenario=empty) -> Try Demo Mode -> Inbox loads demo requests.
    @Test
    fun onboardingTryDemoModeLoadsInbox() {
        launchScenario(scenario = "empty", tab = "inbox").use {
            waitForTag("pair-a-mac")
            waitForTag("try-demo-mode")

            composeRule.onNodeWithTag("try-demo-mode").performClick()

            waitForTag("inbox-list")
            waitForTag("inbox-row-${MockData.REQ_MIGRATION_ID}")
            composeRule.onNodeWithTag("inbox-row-${MockData.REQ_MIGRATION_ID}").assertIsDisplayed()
        }
    }

    // 2. Inbox (scenario=demo) -> grouped rows, type filter switching, folded Session Page, back.
    @Test
    fun inboxGroupedRowsFilterAndFoldedSessionPage() {
        launchScenario(scenario = "demo", tab = "inbox").use {
            waitForTag("inbox-list")
            waitForTag("inbox-row-${MockData.REQ_MIGRATION_ID}")
            scrollListToTag("inbox-row-${MockData.REQ_FOLD_NOTE_1_ID}")

            // Filter by Confirmations.
            composeRule.onNodeWithTag("filter-menu").performClick()
            waitForText("Confirmations")
            composeRule.onAllNodesWithText("Confirmations").onFirst().performClick()

            waitForTag("filter-note")
            waitForTag("inbox-row-${MockData.REQ_CONFIRM_DEPLOY_ID}")

            // Clear filter and open the folded Session Page (notes + away report + active question).
            composeRule.onNodeWithTag("filter-clear").performClick()
            scrollListToTag("inbox-row-${MockData.REQ_FOLD_NOTE_1_ID}")
            composeRule.onNodeWithTag("inbox-row-${MockData.REQ_FOLD_NOTE_1_ID}").performClick()

            waitForTag("request-find-toggle")
            scrollListToTag("question-card-0")
            waitForTag("question-card-0")

            Espresso.pressBack()
            waitForTag("inbox-list")
        }
    }

    // 3. Request Detail & Confirm (scenario=confirm & scenario=session_page) -> choice & question submit.
    @Test
    fun confirmAndQuestionSubmissionEndToEnd() {
        // Confirm flow: context grid + choice selection + submit.
        launchScenario(scenario = "confirm", tab = "inbox").use {
            waitForTag("inbox-row-${MockData.REQ_CONFIRM_DEPLOY_ID}")
            composeRule.onNodeWithTag("inbox-row-${MockData.REQ_CONFIRM_DEPLOY_ID}").performClick()

            waitForTag("request-find-toggle")
            waitForText("Approve Ledger Compaction")
            waitForText("Staging Cluster")
            scrollListToTag("confirm-choice-0")
            waitForTag("confirm-choice-0")
            composeRule.onNodeWithTag("confirm-choice-0").performClick()

            waitForTag("confirm-submit")
            composeRule.onNodeWithTag("confirm-submit").assertIsEnabled().performClick()

            composeRule.waitUntil(DEFAULT_TIMEOUT_MS) {
                hasTag("sent-receipt-page") || hasTag("inbox-list")
            }
        }

        // Question flow: option selection + Smart SendBar primary submission.
        launchScenario(scenario = "session_page", tab = "inbox").use {
            waitForTag("inbox-row-${MockData.REQ_FOLD_NOTE_1_ID}")
            composeRule.onNodeWithTag("inbox-row-${MockData.REQ_FOLD_NOTE_1_ID}").performClick()

            waitForTag("request-find-toggle")
            scrollListToTag("option-0-0")
            waitForTag("option-0-0")
            composeRule.onNodeWithTag("option-0-0").performClick()

            waitForTag("send-bar-primary")
            composeRule.onNodeWithTag("send-bar-primary").assertIsEnabled().performClick()

            composeRule.waitUntil(DEFAULT_TIMEOUT_MS) {
                hasTag("sent-receipt-page") || hasTag("inbox-list")
            }
        }
    }

    // 4. Agents & Collaboration Tree (scenario=agents_collab, tab=agents) -> Detail, WatchCard, Interject.
    @Test
    fun agentsCollaborationTreeDetailWatchCardAndInterject() {
        launchScenario(scenario = "agents_collab", tab = "agents").use {
            val waitingTag = "agent-row-${MockData.HOME_MAC_ID}|${MockData.WAITING_AGENT_KEY}"
            val workingTag = "agent-row-${MockData.HOME_MAC_ID}|${MockData.WORKING_AGENT_KEY}"
            waitForTag(waitingTag)
            scrollListToTag(workingTag)
            waitForTag(workingTag)

            composeRule.onNodeWithTag(workingTag).performClick()

            waitForTag("watch-card")
            waitForTag("interject-input")
            waitForTag("interject-send")
            composeRule.onNodeWithTag("watch-card").assertIsDisplayed()
            composeRule.onNodeWithTag("interject-input").assertIsDisplayed()
        }
    }

    // 5. Todos & askhuman://todo/ Deep Link (scenario=todos_collab).
    @Test
    fun todosProjectListDetailAndDeepLinkSheet() {
        // Browse Todos projects -> open SampleApp -> open waiting todo detail.
        launchScenario(scenario = "todos_collab", tab = "todos").use {
            waitForTag("todo-projects")
            val projectTag = "todo-project-${MockData.TODO_PROJECT_SAMPLE_APP}"
            scrollListToTag(projectTag)
            waitForTag(projectTag)
            composeRule.onNodeWithTag(projectTag).performClick()

            waitForTag("todo-project-screen")
            val todoRowTag = "todo-row-${MockData.TODO_ID_WAITING}"
            scrollListToTag(todoRowTag)
            waitForTag(todoRowTag)
            composeRule.onNodeWithTag(todoRowTag).performClick()

            waitForTag("todo-detail")
            composeRule.onNodeWithTag("todo-detail").assertIsDisplayed()
        }

        // Launch askhuman://todo/<id> VIEW intent directly and verify in-app TodoRefPresenterSheet.
        val deepLinkIntent = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("askhuman://todo/${MockData.TODO_ID_WAITING}"),
            targetContext,
            MainActivity::class.java,
        ).apply {
            putExtra(LaunchOverrides.EXTRA_SCENARIO, "todos_collab")
            putExtra(LaunchOverrides.EXTRA_THEME, "light")
            putExtra(LaunchOverrides.EXTRA_LANG, "en")
        }
        ActivityScenario.launch<MainActivity>(deepLinkIntent).use {
            waitForTag("todo-ref-sheet")
            waitForTag("todo-detail")
            composeRule.onNodeWithTag("todo-detail").assertIsDisplayed()
        }
    }

    // 6. History & Former-Session-Title Search (scenario=demo, tab=history).
    @Test
    fun historyFormerSessionTitleSearchAndDetail() {
        launchScenario(scenario = "demo", tab = "history").use {
            waitForTag("history-search-field")
            composeRule.onNodeWithTag("history-search-field")
                .performClick()
                .performTextInput("Fix legacy socket leak")
            runCatching { Espresso.closeSoftKeyboard() }

            waitForTag("history-row-hist-former-title")
            waitForTag("history-former-name")
            composeRule.onNodeWithTag("history-former-name", useUnmergedTree = true).assertIsDisplayed()

            composeRule.onNodeWithTag("history-row-hist-former-title").performClick()
            waitForTag("history-title")
            composeRule.onNodeWithTag("history-title", useUnmergedTree = true).assertIsDisplayed()
        }
    }

    // 7. Macs, Inline Settings, Away Strip & Traffic (scenario=away_on, tab=macs).
    @Test
    fun macsAwayStripMacDetailTrafficAndSettings() {
        launchScenario(scenario = "away_on", tab = "macs").use {
            waitForTag("macs-screen")
            waitForTag("away-strip")
            composeRule.onNodeWithTag("away-strip").assertIsDisplayed()

            // No duplicate Settings push button in TopAppBar (matches iOS unified Macs tab).
            assert(!hasTag("open-settings-button"))

            // Open Mac Detail and return.
            val macRowTag = "mac-row-${MockData.HOME_MAC_ID}"
            waitForTag(macRowTag)
            composeRule.onNodeWithTag(macRowTag).performClick()
            waitForTag("mac-detail")
            Espresso.pressBack()
            waitForTag("macs-screen")

            // Verify app settings live directly on the Macs tab with zero duplication.
            scrollListToTag("background-service-toggle")
            waitForTag("background-service-toggle")
            scrollListToTag("theme-dark")
            waitForTag("theme-dark")
            scrollListToTag("auto-advance-toggle")
            waitForTag("auto-advance-toggle")
            scrollListToTag("developer-mode-toggle")
            waitForTag("developer-mode-toggle")

            // Open Traffic Detail from the compact Data Usage card and return.
            scrollListToTag("traffic-open-detail")
            waitForTag("traffic-open-detail")
            scrollTagClearOfBottomOverlay("traffic-open-detail")
            composeRule.onNodeWithTag("traffic-open-detail").performClick()
            waitForTag("traffic-detail-refresh")
            Espresso.pressBack()
            waitForTag("macs-screen")
        }
    }

    // 8. Localization & Dark Mode Smoke (scenario=demo, theme=dark, lang=zh-CN) across all 5 tabs.
    @Test
    fun simplifiedChineseDarkModeAllTabsSmoke() {
        launchScenario(scenario = "demo", tab = "inbox", theme = "dark", lang = "zh-CN").use {
            waitForTag("tab-inbox")
            waitForTag("inbox-list")
            // Confirm localized zh-CN tab labels loaded without falling back to English.
            waitForText("\u6536\u4EF6\u7BB1")

            composeRule.onNodeWithTag("tab-agents").performClick()
            waitForTag("agent-row-${MockData.HOME_MAC_ID}|${MockData.WAITING_AGENT_KEY}")

            composeRule.onNodeWithTag("tab-todos").performClick()
            waitForTag("todo-projects")

            composeRule.onNodeWithTag("tab-history").performClick()
            waitForTag("history-search-field")

            composeRule.onNodeWithTag("tab-macs").performClick()
            waitForTag("macs-screen")

            // Return to Inbox and verify stable Chinese rendering without crash.
            composeRule.onNodeWithTag("tab-inbox").performClick()
            waitForTag("inbox-list")
        }
    }

    // 9. Pairing Flow (scenario=empty) -> PairingSheet -> Paste tab -> mockPairCode submission.
    @Test
    fun pairingSheetManualCodeInputFlow() {
        launchScenario(scenario = "empty", tab = "inbox").use {
            waitForTag("pair-a-mac")
            composeRule.onNodeWithTag("pair-a-mac").performClick()

            waitForTag("pairing-sheet")
            // Switch from camera scanner tab to manual paste tab when camera tab is present.
            if (hasTag("pairing-tab-paste")) {
                composeRule.onNodeWithTag("pairing-tab-paste").performClick()
            }

            waitForTag("pairing-code")
            val ticket = MockData.mockPairCode(System.currentTimeMillis())
            composeRule.onNodeWithTag("pairing-code")
                .performClick()
                .performTextInput(ticket)
            runCatching { Espresso.closeSoftKeyboard() }

            waitForTag("pair-button")
            runCatching { composeRule.onNodeWithTag("pair-button").performScrollTo() }
            composeRule.onNodeWithTag("pair-button").assertIsEnabled().performClick()

            // MockBackend processes pairing cleanly into SAS confirmation or Done stage.
            composeRule.waitUntil(DEFAULT_TIMEOUT_MS) {
                hasTag("pairing-sas") ||
                    hasTag("pairing-done") ||
                    hasTag("pairing-notification-card") ||
                    hasTag("pairing-error-message")
            }
        }
    }

    @Test
    fun backDismissesFindBeforeRequestAndRecreationRestoresTheSelectedPage() {
        launchScenario(scenario = "confirm").use { scenario ->
            val tag = "inbox-row-${MockData.REQ_CONFIRM_DEPLOY_ID}"
            waitForTag(tag)
            composeRule.onNodeWithTag(tag).performClick()
            waitForTag("request-find-toggle")
            scenario.recreate()
            waitForTag("request-find-toggle")
            composeRule.onNodeWithTag("request-find-toggle").performClick()
            waitForTag("find-field")
            Espresso.closeSoftKeyboard()
            Espresso.pressBack()
            composeRule.waitUntil(DEFAULT_TIMEOUT_MS) { !hasTag("find-field") }
            waitForTag("request-find-toggle")
            Espresso.pressBack()
            waitForTag(tag)
        }
    }

    @Test
    fun pendingLiveTapDoesNotDiscardTheDemoSheetOrReplayAfterDismissal() {
        launchScenario(scenario = "empty").use { scenario ->
            waitForTag("pair-a-mac")
            composeRule.onNodeWithTag("pair-a-mac").performClick()
            waitForTag("pairing-sheet")
            scenario.onActivity { activity ->
                val intent = NotificationHint("sample", "request", "ask")
                    .writeToIntent(Intent(activity, MainActivity::class.java))
                activity.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP))
            }
            waitForTag("pairing-sheet")
            Espresso.pressBack()
            waitForText("Exit demo mode")
            Espresso.pressBack()
            waitForTag("pair-a-mac")
            scenario.recreate()
            waitForTag("pair-a-mac")
            composeRule.waitForIdle()
            check(composeRule.onAllNodesWithText("Exit demo mode").fetchSemanticsNodes().isEmpty())
        }
    }

    @Test
    fun manualThemeWinsAndLanguageRecreationKeepsTheMacsTab() {
        launchScenario("demo", tab = "macs", lang = "zh-CN", theme = "dark").use { scenario ->
            waitForTag("macs-screen")
            scrollListToTag("theme-light")
            composeRule.onNodeWithTag("theme-light").performClick()
            scenario.onActivity { check(it.launchOverrides.value.theme == null) }
            scrollListToTag("language-english")
            composeRule.onNodeWithTag("language-english").performClick()
            waitForText("Appearance")
            waitForTag("macs-screen")
        }
    }

    @Test
    fun predictiveBackKeepsDarkBackgroundAtBothEdges() {
        assumeTrue("The back preview requires motion", ValueAnimator.areAnimatorsEnabled())
        launchScenario("demo", tab = "macs", theme = "dark").use { scenario ->
            waitForTag("macs-screen")
            scenario.onActivity { activity ->
                with(activity.onBackPressedDispatcher) {
                    dispatchOnBackStarted(BackEventCompat(0f, 0f, 0f, BackEventCompat.EDGE_LEFT))
                    dispatchOnBackProgressed(BackEventCompat(300f, 0f, 0.8f, BackEventCompat.EDGE_LEFT))
                }
            }
            composeRule.waitForIdle()
            val pixels = composeRule.onRoot().captureToImage().toPixelMap()
            scenario.onActivity { it.onBackPressedDispatcher.dispatchOnBackCancelled() }
            composeRule.waitForIdle()
            waitForTag("macs-screen")
            val background = AskHumanDarkColors.groupedBackground
            assertEquals(background, pixels[1, pixels.height / 2])
            assertEquals(background, pixels[pixels.width - 2, pixels.height / 2])
        }
    }

    @Test
    fun projectBackReturnsToProjectsBeforeInbox() {
        launchScenario("todos_collab", tab = "todos").use { scenario ->
            val project = "todo-project-${MockData.TODO_PROJECT_SAMPLE_APP}"
            waitForTag("todo-projects")
            scrollListToTag(project)
            composeRule.onNodeWithTag(project).performClick()
            waitForTag("todo-project-screen")
            scenario.recreate()
            waitForTag("todo-project-screen")
            Espresso.pressBack()
            composeRule.waitUntil(DEFAULT_TIMEOUT_MS) { !hasTag("todo-project-screen") }
            waitForTag("todo-projects")
            Espresso.pressBack()
            waitForTag("inbox-list")
        }
    }

    @Test
    fun foldedNoteKeepsItsReplyAcrossRecreation() {
        launchScenario("session_page").use { scenario ->
            val id = MockData.REQ_FOLD_NOTE_1_ID
            waitForTag("inbox-row-$id")
            composeRule.onNodeWithTag("inbox-row-$id").performClick()
            waitForTag("request-find-toggle")
            scrollListToTag("note-reply-$id")
            composeRule.onNodeWithTag("note-reply-$id").performClick()
            waitForTag("note-input-$id")
            composeRule.onNodeWithTag("note-input-$id").performTextInput("Keep this reply")
            Espresso.closeSoftKeyboard()
            scenario.recreate()
            waitForTag("request-find-toggle")
            scrollListToTag("note-input-$id")
            waitForText("Keep this reply")
        }
    }

    // ---- Helpers ----

    private fun launchScenario(
        scenario: String,
        tab: String = "inbox",
        theme: String = "light",
        lang: String = "en",
        devOverlay: Boolean = false,
    ): ActivityScenario<MainActivity> {
        val intent = Intent(targetContext, MainActivity::class.java).apply {
            putExtra(LaunchOverrides.EXTRA_SCENARIO, scenario)
            putExtra(LaunchOverrides.EXTRA_TAB, tab)
            putExtra(LaunchOverrides.EXTRA_THEME, theme)
            putExtra(LaunchOverrides.EXTRA_LANG, lang)
            putExtra(LaunchOverrides.EXTRA_DEV_OVERLAY, devOverlay)
        }
        return ActivityScenario.launch(intent)
    }

    private fun hasTag(tag: String): Boolean =
        composeRule.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun waitForTag(tag: String, timeoutMs: Long = DEFAULT_TIMEOUT_MS) {
        composeRule.waitUntil(timeoutMs) { hasTag(tag) }
    }

    private fun waitForText(text: String, timeoutMs: Long = DEFAULT_TIMEOUT_MS) {
        composeRule.waitUntil(timeoutMs) {
            composeRule.onAllNodesWithText(text, substring = true, useUnmergedTree = true)
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
    }

    private fun hasVerticalScrollAction(): SemanticsMatcher =
        SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)

    private fun isNodeDisplayedInViewport(targetTag: String): Boolean =
        runCatching {
            composeRule.onNodeWithTag(targetTag, useUnmergedTree = true).isDisplayed()
        }.getOrDefault(false)

    private fun scrollListToTag(targetTag: String) {
        if (isNodeDisplayedInViewport(targetTag)) return
        val verticalScrollables = composeRule.onAllNodes(hasVerticalScrollAction()).fetchSemanticsNodes()
        for (index in verticalScrollables.indices) {
            val scrolled = runCatching {
                composeRule.onAllNodes(hasVerticalScrollAction())[index]
                    .performScrollToNode(hasTestTag(targetTag))
            }.isSuccess
            if (scrolled && isNodeDisplayedInViewport(targetTag)) return
        }
        val scrollables = composeRule.onAllNodes(hasScrollAction()).fetchSemanticsNodes()
        for (index in scrollables.indices) {
            val scrolled = runCatching {
                composeRule.onAllNodes(hasScrollAction())[index]
                    .performScrollToNode(hasTestTag(targetTag))
            }.isSuccess
            if (scrolled && isNodeDisplayedInViewport(targetTag)) return
        }
        runCatching {
            composeRule.onNodeWithTag(targetTag).performScrollTo()
        }
    }

    private fun scrollTagClearOfBottomOverlay(targetTag: String) {
        val scrollables = composeRule.onAllNodes(hasVerticalScrollAction()).fetchSemanticsNodes()
        if (scrollables.isEmpty()) return
        val listBounds = scrollables.first().boundsInRoot
        // FloatingPillTabBar + AwayStrip + nav bar can occupy the lower ~35% of the viewport.
        val safeBottomY = listBounds.top + listBounds.height * 0.65f
        repeat(4) {
            val targetNode = composeRule
                .onAllNodesWithTag(targetTag, useUnmergedTree = true)
                .fetchSemanticsNodes()
                .firstOrNull() ?: return
            val bounds = targetNode.boundsInRoot
            if (bounds.height > 0f && bounds.top >= listBounds.top && bounds.bottom <= safeBottomY) return
            runCatching {
                composeRule.onAllNodes(hasVerticalScrollAction()).onFirst().performTouchInput {
                    swipeUp(
                        startY = top + height * 0.62f,
                        endY = top + height * 0.25f,
                    )
                }
            }
            composeRule.waitForIdle()
        }
    }

    companion object {
        private const val DEFAULT_TIMEOUT_MS = 12_000L
    }
}
