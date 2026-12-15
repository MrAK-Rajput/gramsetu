package com.gramsetu.feature.onboarding

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.gramsetu.core.domain.model.ConsentMode
import com.gramsetu.core.domain.model.LanguageCode
import com.gramsetu.core.domain.model.SessionMode
import com.gramsetu.core.domain.model.UserProfile
import com.gramsetu.core.domain.model.UserRole
import com.gramsetu.core.ui.theme.GramSetuTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class GuestAndSahayakUiTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val operator =
        UserProfile(
            id = "op-1",
            tenantId = "gp-1",
            username = "ramesh",
            displayName = "Ramesh Sahayak",
            language = LanguageCode.HINDI,
            ward = "Ward 1",
            role = UserRole.SAHAYAK,
            failedPinAttempts = 0,
            lockedUntilEpochMs = null,
            isActiveSession = true,
            createdAtEpochMs = 1L,
        )

    @Test
    fun `sahayak consent dialog captures explicit mode and beneficiary`() {
        var capturedBeneficiary: String? = null
        var capturedMode: ConsentMode? = null

        composeRule.setContent {
            GramSetuTheme {
                ProfileSwitcherScreen(
                    state =
                        ProfileSwitcherUiState(
                            profiles = listOf(operator),
                            activeProfile = operator,
                        ),
                    actions =
                        ProfileSwitcherActions(
                            onRegisterResident = { _, _, _, _ -> },
                            onUnlockProfile = { _, _ -> },
                            onEnterGuestMode = {},
                            onStartSahayakSession = { beneficiary, mode ->
                                capturedBeneficiary = beneficiary
                                capturedMode = mode
                            },
                            onSpeakConsentPrompt = {},
                            onLogout = {},
                            onDismissError = {},
                        ),
                )
            }
        }

        composeRule.onNodeWithTag("sahayak_mode_btn").performScrollTo().performClick()
        composeRule.onNodeWithTag("sahayak_consent_submit_btn").assertIsNotEnabled()

        composeRule.onNodeWithTag("sahayak_beneficiary_input").performTextInput("Meena Devi")
        composeRule.onNodeWithTag("consent_mode_visual").performClick()
        composeRule.onNodeWithTag("sahayak_consent_checkbox").performClick()
        composeRule.onNodeWithTag("sahayak_consent_submit_btn").assertIsEnabled().performClick()

        assertEquals("Meena Devi", capturedBeneficiary)
        assertEquals(ConsentMode.VISUAL, capturedMode)
    }

    @Test
    fun `sahayak persistent banner displays beneficiary and ends assisted session`() {
        var ended = false

        composeRule.setContent {
            GramSetuTheme {
                OnboardingShellScreen(
                    selectedLanguage = LanguageCode.ENGLISH,
                    sessionMode =
                        SessionMode.SahayakAssisted(
                            operatorProfile = operator,
                            beneficiaryId = "b-1",
                            beneficiaryName = "Meena Devi",
                            consentLogId = "c-1",
                        ),
                    actions =
                        OnboardingShellActions(
                            onChangeLanguage = {},
                            onSwitchProfile = {},
                            onEndAssistedOrGuest = { ended = true },
                            onContinue = {},
                        ),
                )
            }
        }

        composeRule.onNodeWithTag("sahayak_banner").assertIsDisplayed()
        composeRule.onNodeWithText("Sahayak Assisted Mode — Assisting: Meena Devi").assertIsDisplayed()
        composeRule.onNodeWithTag("end_sahayak_btn").performClick()
        assertTrue(ended)
    }
}
