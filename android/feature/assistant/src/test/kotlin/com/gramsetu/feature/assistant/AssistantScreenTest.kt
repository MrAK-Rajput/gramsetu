package com.gramsetu.feature.assistant

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import com.gramsetu.core.domain.assistant.AssistantAnswerResult
import com.gramsetu.core.domain.assistant.AssistantCitation
import com.gramsetu.core.domain.assistant.AssistantEscalation
import com.gramsetu.core.domain.audio.DeviceSpeechCapabilities
import com.gramsetu.core.domain.audio.HardwareSpeechTier
import com.gramsetu.core.domain.audio.SpeechPackState
import com.gramsetu.core.domain.model.LanguageCode
import com.gramsetu.core.domain.model.SessionMode
import com.gramsetu.core.ui.capture.LifecycleVoiceRecorderController
import com.gramsetu.core.ui.capture.MicUiState
import com.gramsetu.core.ui.capture.rememberLifecycleVoiceRecorderController
import com.gramsetu.core.ui.theme.GramSetuTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AssistantScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `renders cited answer with listen button and hardware tier badge`() {
        var spoke = false
        val state =
            AssistantUiState(
                language = LanguageCode.ENGLISH,
                sessionMode = SessionMode.Guest("gp-1", "Rampur GP"),
                capabilities =
                    DeviceSpeechCapabilities(
                        totalRamMb = 1_950L,
                        tier = HardwareSpeechTier.CLOUD_RECORDED_AUDIO_FALLBACK,
                        packState = SpeechPackState.NOT_INSTALLED,
                        supportsOnDeviceAsr = false,
                    ),
                queryInput = "How long does handpump repair take?",
                answerResult =
                    AssistantAnswerResult(
                        answer = "Target repair SLA is 72 hours.",
                        language = "en",
                        citations =
                            listOf(
                                AssistantCitation(
                                    docId = "d-1",
                                    title = "JJM Water SOP",
                                    url = "https://jaljeevanmission.gov.in/",
                                    verifiedAt = "2026-12-01T10:00:00Z",
                                    passageRef = "Sec 3.2",
                                ),
                            ),
                        confidence = 0.9,
                        escalation = AssistantEscalation(needed = false),
                    ),
            )
        composeRule.setContent {
            GramSetuTheme {
                AssistantScreen(
                    state = state,
                    actions = sampleActions(onSpeakAnswer = { spoke = true }),
                )
            }
        }

        composeRule.onNodeWithTag("hardware_tier_badge").assertIsDisplayed()
        composeRule.onNodeWithTag("assistant_answer_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("JJM Water SOP (Sec 3.2)", substring = true)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag("listen_answer_btn").performScrollTo().performClick()
        assertTrue(spoke)
    }

    @Test
    fun `renders escalation card and complaint fallback when refusal occurs`() {
        var openedGrievance = false
        val state =
            AssistantUiState(
                language = LanguageCode.ENGLISH,
                sessionMode = SessionMode.Guest("gp-1", "Rampur GP"),
                answerResult =
                    AssistantAnswerResult(
                        answer = null,
                        language = "en",
                        citations = emptyList(),
                        confidence = 0.0,
                        escalation =
                            AssistantEscalation(
                                needed = true,
                                reason = "Medical advice is not supported.",
                                contact = "Nearest PHC / GP Sachiv",
                            ),
                    ),
            )
        composeRule.setContent {
            GramSetuTheme {
                AssistantScreen(
                    state = state,
                    actions = sampleActions(onOpenGrievance = { openedGrievance = true }),
                )
            }
        }

        composeRule.onNodeWithTag("assistant_escalation_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Nearest PHC / GP Sachiv").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("File Formal Grievance Instead").performScrollTo().performClick()
        assertTrue(openedGrievance)
    }

    @Test
    fun `mic controller stops listening on background ON_STOP and transitions cleanly`() {
        lateinit var registry: LifecycleRegistry
        val lifecycleOwner =
            object : LifecycleOwner {
                override val lifecycle: Lifecycle
                    get() = registry
            }
        registry = LifecycleRegistry(lifecycleOwner).apply { currentState = Lifecycle.State.RESUMED }
        lateinit var controller: LifecycleVoiceRecorderController
        composeRule.setContent {
            GramSetuTheme {
                controller = rememberLifecycleVoiceRecorderController(lifecycleOwner)
            }
        }

        composeRule.runOnIdle {
            controller.markListening()
            assertEquals(MicUiState.LISTENING, controller.micState)
            registry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
            assertEquals(MicUiState.IDLE, controller.micState)
        }
    }

    private fun sampleActions(
        onSpeakAnswer: () -> Unit = {},
        onOpenGrievance: () -> Unit = {},
    ) = AssistantActions(
        onBack = {},
        onEndAssistedOrGuest = {},
        onQueryChange = {},
        onSubmitQuery = {},
        onSelectQuickPrompt = {},
        onPushToTalkAudio = {},
        onSpeakAnswer = onSpeakAnswer,
        onOpenGrievance = onOpenGrievance,
    )
}
