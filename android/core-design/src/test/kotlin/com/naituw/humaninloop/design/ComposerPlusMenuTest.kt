package com.naituw.humaninloop.design

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ComposerPlusMenuTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun plusInsideClippedComposerCardOpensAttachmentActions() {
        val picked = mutableListOf<String>()
        compose.setContent {
            AskHumanTheme(darkTheme = true, reduceMotion = true) {
                var expanded by remember { mutableStateOf(false) }
                Box(Modifier.fillMaxSize()) {
                    AHComposerCard(
                        focused = true,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(12.dp),
                        bottomActions = {
                            AHAnchoredComposerMenu(
                                expanded = expanded,
                                onDismiss = { expanded = false },
                                items = listOf(
                                    AHComposerMenuItem(
                                        label = "Photo Library",
                                        icon = Icons.Rounded.PhotoLibrary,
                                        onClick = { picked += "photos" },
                                    ),
                                    AHComposerMenuItem(
                                        label = "Take Photo",
                                        icon = Icons.Rounded.PhotoCamera,
                                        onClick = { picked += "camera" },
                                    ),
                                    AHComposerMenuItem(
                                        label = "Choose File",
                                        icon = Icons.Rounded.AttachFile,
                                        onClick = { picked += "files" },
                                    ),
                                ),
                            ) {
                                AHComposerPlusButton(
                                    onClick = { expanded = !expanded },
                                    contentDescription = "Attachments",
                                    active = expanded,
                                )
                            }
                        },
                    ) {}
                }
            }
        }

        compose.onNodeWithContentDescription("Attachments").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Photo Library").assertIsDisplayed()
        compose.onNodeWithText("Take Photo").assertIsDisplayed()
        compose.onNodeWithText("Choose File").assertIsDisplayed()

        compose.onNodeWithText("Photo Library").performClick()
        compose.runOnIdle {
            assertEquals(listOf("photos"), picked)
        }
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Test
    fun plusInsideModalBottomSheetOpensAttachmentActions() {
        compose.setContent {
            AskHumanTheme(darkTheme = true, reduceMotion = true) {
                var expanded by remember { mutableStateOf(false) }
                ModalBottomSheet(
                    onDismissRequest = {},
                    sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                ) {
                    AHComposerCard(
                        focused = true,
                        modifier = Modifier.padding(12.dp),
                        bottomActions = {
                            AHAnchoredComposerMenu(
                                expanded = expanded,
                                onDismiss = { expanded = false },
                                items = listOf(
                                    AHComposerMenuItem(
                                        label = "Photo Library",
                                        icon = Icons.Rounded.PhotoLibrary,
                                        onClick = {},
                                    ),
                                    AHComposerMenuItem(
                                        label = "Take Photo",
                                        icon = Icons.Rounded.PhotoCamera,
                                        onClick = {},
                                    ),
                                    AHComposerMenuItem(
                                        label = "Choose File",
                                        icon = Icons.Rounded.AttachFile,
                                        onClick = {},
                                    ),
                                ),
                            ) {
                                AHComposerPlusButton(
                                    onClick = { expanded = !expanded },
                                    contentDescription = "Attachments",
                                    active = expanded,
                                )
                            }
                        },
                    ) {}
                }
            }
        }

        compose.onNodeWithContentDescription("Attachments").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Photo Library").assertIsDisplayed()
        compose.onNodeWithText("Choose File").assertIsDisplayed()
    }

    @Test
    fun retappingAnchorTogglesAnchoredMenuClosedWithoutReopening() {
        compose.setContent {
            AskHumanTheme(darkTheme = true, reduceMotion = true) {
                var expanded by remember { mutableStateOf(false) }
                Box(Modifier.fillMaxSize()) {
                    AHComposerCard(
                        focused = true,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(12.dp),
                        bottomActions = {
                            AHAnchoredComposerMenu(
                                expanded = expanded,
                                onDismiss = { expanded = false },
                                items = listOf(
                                    AHComposerMenuItem(
                                        label = "Away mode",
                                        selected = true,
                                        onClick = {},
                                    ),
                                ),
                            ) {
                                AHComposerPlusButton(
                                    onClick = { expanded = !expanded },
                                    contentDescription = "Quick replies",
                                    active = expanded,
                                )
                            }
                        },
                    ) {}
                }
            }
        }

        compose.onNodeWithContentDescription("Quick replies").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Away mode").assertIsDisplayed()

        // Re-tapping the anchor while open must dismiss cleanly instead of re-opening.
        compose.onNodeWithContentDescription("Quick replies").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Away mode").assertDoesNotExist()

        // A subsequent tap opens it again cleanly.
        compose.onNodeWithContentDescription("Quick replies").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Away mode").assertIsDisplayed()
    }

    @Test
    fun sectionedAnchoredMenuDisplaysHeadersAndTrailingBadges() {
        compose.setContent {
            AskHumanTheme(darkTheme = true, reduceMotion = true) {
                var expanded by remember { mutableStateOf(false) }
                Box(Modifier.fillMaxSize()) {
                    AHComposerCard(
                        focused = true,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(12.dp),
                        bottomActions = {
                            AHAnchoredComposerMenu(
                                expanded = expanded,
                                onDismiss = { expanded = false },
                                items = listOf(
                                    AHComposerMenuItem(
                                        label = "Add skill",
                                        sectionHeader = "Context",
                                        trailingBadge = "2",
                                        onClick = {},
                                    ),
                                    AHComposerMenuItem(
                                        label = "Photo Library",
                                        sectionHeader = "Add",
                                        onClick = {},
                                    ),
                                ),
                            ) {
                                AHComposerPlusButton(
                                    onClick = { expanded = !expanded },
                                    contentDescription = "Attachments",
                                    active = expanded,
                                )
                            }
                        },
                    ) {}
                }
            }
        }

        compose.onNodeWithContentDescription("Attachments").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Context").assertIsDisplayed()
        compose.onNodeWithText("Add skill").assertIsDisplayed()
        compose.onNodeWithText("2").assertIsDisplayed()
        compose.onNodeWithText("Add").assertIsDisplayed()
        compose.onNodeWithText("Photo Library").assertIsDisplayed()
    }
}
