package com.gramsetu.feature.field

import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import com.gramsetu.core.domain.field.FieldTaskStatus
import com.gramsetu.core.domain.field.InspectionTaskItem
import com.gramsetu.core.ui.theme.GramSetuTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class FieldScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `renders interactive checklist and offline submit when authorized`() {
        var submitted = false
        val tasks =
            listOf(
                InspectionTaskItem(
                    id = "t-1",
                    tenantId = "gp-alpha",
                    assigneeId = "fw-1",
                    title = "Ward 2 Handpump",
                    checklistItems = listOf("Check flow"),
                    status = FieldTaskStatus.ASSIGNED,
                    updatedAtIso = "2026-12-09T09:00:00Z",
                    fetchedAtEpochMs = 1L,
                ),
            )
        var capturedNotes = ""
        composeRule.setContent {
            GramSetuTheme {
                FieldScreen(
                    uiState =
                        FieldUiState(
                            isFieldAuthorized = true,
                            tasks = tasks,
                            selectedTaskId = "t-1",
                        ),
                    callbacks =
                        FieldFormCallbacks(
                            onSelectTask = {},
                            onToggleChecklistItem = {},
                            onNotesChanged = { capturedNotes = it },
                            onAttachEvidencePath = {},
                            onToggleLocation = {},
                            onLatitudeChanged = {},
                            onLongitudeChanged = {},
                            onToggleMarkCompleted = {},
                            onSubmitOffline = { submitted = true },
                            onRefreshTasks = {},
                            onBack = {},
                        ),
                )
            }
        }

        composeRule.onNodeWithText("Ward 2 Handpump").assertIsDisplayed()
        composeRule.onNodeWithText("Check flow").assertIsDisplayed()
        composeRule.onNodeWithTag("field_submit_btn").assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("field_notes_input").performScrollTo().performTextInput("Pump fixed")
        composeRule.onNodeWithTag("field_submit_btn").performScrollTo().performClick()
        composeRule.waitForIdle()

        assertTrue(submitted)
        assertTrue(capturedNotes.contains("Pump fixed"))
    }

    @Test
    @Config(qualifiers = "hi")
    fun `renders localized hindi labels when hi locale active`() {
        val tasks =
            listOf(
                InspectionTaskItem(
                    id = "t-hi",
                    tenantId = "gp-alpha",
                    assigneeId = "fw-1",
                    title = "वार्ड 2 हैंडपंप",
                    checklistItems = listOf("प्रवाह जांच"),
                    status = FieldTaskStatus.ASSIGNED,
                    updatedAtIso = "2026-12-09T09:00:00Z",
                    fetchedAtEpochMs = 1L,
                ),
            )
        composeRule.setContent {
            GramSetuTheme {
                FieldScreen(
                    uiState =
                        FieldUiState(
                            isFieldAuthorized = true,
                            tasks = tasks,
                            selectedTaskId = "t-hi",
                        ),
                    callbacks =
                        FieldFormCallbacks(
                            onSelectTask = {},
                            onToggleChecklistItem = {},
                            onNotesChanged = {},
                            onAttachEvidencePath = {},
                            onToggleLocation = {},
                            onLatitudeChanged = {},
                            onLongitudeChanged = {},
                            onToggleMarkCompleted = {},
                            onSubmitOffline = {},
                            onRefreshTasks = {},
                            onBack = {},
                        ),
                )
            }
        }
        composeRule.onNodeWithText("चयनित").assertIsDisplayed()
        composeRule.onNodeWithTag("field_submit_btn").assertHeightIsAtLeast(48.dp)
    }

    @Test
    fun `renders restricted access card when user lacks field role`() {
        composeRule.setContent {
            GramSetuTheme {
                FieldScreen(
                    uiState = FieldUiState(isFieldAuthorized = false),
                    callbacks =
                        FieldFormCallbacks(
                            onSelectTask = {},
                            onToggleChecklistItem = {},
                            onNotesChanged = {},
                            onAttachEvidencePath = {},
                            onToggleLocation = {},
                            onLatitudeChanged = {},
                            onLongitudeChanged = {},
                            onToggleMarkCompleted = {},
                            onSubmitOffline = {},
                            onRefreshTasks = {},
                            onBack = {},
                        ),
                )
            }
        }
        composeRule.onNodeWithTag("field_restricted_card").assertIsDisplayed()
    }
}
