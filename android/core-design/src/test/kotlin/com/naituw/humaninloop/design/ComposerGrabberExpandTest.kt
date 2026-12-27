package com.naituw.humaninloop.design

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ComposerGrabberExpandTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun draggingTheGrabberUpExpandsTheComposerAndDraggingDownCollapsesIt() {
        setComposer()

        compose.onNodeWithContentDescription("Expand").assertIsDisplayed()
        val compactHeight = fieldHeight()

        compose.onNodeWithTag(COMPOSER_GRABBER_TAG).performTouchInput {
            swipe(
                start = center,
                end = Offset(center.x, center.y - 96f),
                durationMillis = 180,
            )
        }
        compose.waitForIdle()

        compose.onNodeWithContentDescription("Collapse").assertIsDisplayed()
        val expandedHeight = fieldHeight()
        assertTrue(
            "Expanded field should grow past the compact height ($compactHeight -> $expandedHeight)",
            expandedHeight > compactHeight + 40.dp,
        )

        compose.onNodeWithTag(COMPOSER_GRABBER_TAG).performTouchInput {
            swipe(
                start = center,
                end = Offset(center.x, center.y + 96f),
                durationMillis = 180,
            )
        }
        compose.waitForIdle()

        compose.onNodeWithContentDescription("Expand").assertIsDisplayed()
        val collapsedHeight = fieldHeight()
        assertTrue(
            "Collapsed field should return near the compact height ($expandedHeight -> $collapsedHeight)",
            collapsedHeight < expandedHeight - 40.dp,
        )
    }

    @Test
    fun tappingTheGrabberTogglesTheExpandedComposer() {
        setComposer()

        compose.onNodeWithTag(COMPOSER_GRABBER_TAG).performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Collapse").assertIsDisplayed()

        compose.onNodeWithTag(COMPOSER_GRABBER_TAG).performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Expand").assertIsDisplayed()
    }

    private fun setComposer() {
        compose.setContent {
            AskHumanTheme(darkTheme = true, reduceMotion = true) {
                Box(Modifier.fillMaxSize()) {
                    AHComposerCard(
                        focused = true,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(12.dp),
                    ) {
                        AHComposerTextField(
                            value = "",
                            onValueChange = {},
                            placeholder = "Message",
                            minLines = 1,
                            maxLines = 6,
                            modifier = Modifier.semantics { testTag = "composer-field" },
                        )
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun fieldHeight() =
        compose.onNodeWithTag("composer-field").getUnclippedBoundsInRoot().height
}
