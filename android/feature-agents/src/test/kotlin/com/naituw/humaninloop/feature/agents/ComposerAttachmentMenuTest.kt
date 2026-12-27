package com.naituw.humaninloop.feature.agents

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.naituw.humaninloop.design.AskHumanTheme
import com.naituw.humaninloop.mock.MockBackend
import com.naituw.humaninloop.mock.MockData
import com.naituw.humaninloop.mock.MockScenario
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ComposerAttachmentMenuTest {
    @get:Rule
    val compose = createComposeRule()

    private lateinit var scope: CoroutineScope
    private lateinit var backend: MockBackend

    @Before
    fun setUp() {
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        backend = MockBackend(MockScenario.DEMO, scope, latencyScale = 0.0)
        runBlocking { backend.start() }
    }

    @After
    fun tearDown() {
        runBlocking { backend.close() }
        scope.cancel()
    }

    @Test
    fun newTaskPlusOpensAttachmentActions() {
        compose.setContent {
            val engine by backend.state.collectAsState()
            AskHumanTheme(darkTheme = true, reduceMotion = true) {
                NewTaskSheet(
                    engineState = engine,
                    backend = backend,
                    onDismiss = {},
                    onTaskCreated = {},
                )
            }
        }

        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodesWithContentDescription("Attachments").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithContentDescription("Attachments").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Photo Library").assertIsDisplayed()
        compose.onNodeWithText("Take Photo").assertIsDisplayed()
        compose.onNodeWithText("Choose File").assertIsDisplayed()
    }

    @Test
    fun interjectPlusOpensAttachmentActions() {
        compose.setContent {
            val engine by backend.state.collectAsState()
            AskHumanTheme(darkTheme = true, reduceMotion = true) {
                AgentDetailScreen(
                    macId = MockData.HOME_MAC_ID,
                    agentKey = MockData.WORKING_AGENT_KEY,
                    engineState = engine,
                    backend = backend,
                    onBack = {},
                    onOpenPendingRequest = { _, _ -> },
                    onOpenSessionHistory = { _, _ -> },
                    onEditMarkAndTitle = {},
                )
            }
        }

        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodesWithContentDescription("Attachments").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithContentDescription("Attachments").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Photo Library").assertIsDisplayed()
        compose.onNodeWithText("Take Photo").assertIsDisplayed()
        compose.onNodeWithText("Choose File").assertIsDisplayed()
    }
}
