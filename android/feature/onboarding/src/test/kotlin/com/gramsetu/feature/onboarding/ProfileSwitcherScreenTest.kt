package com.gramsetu.feature.onboarding

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.gramsetu.core.domain.model.LanguageCode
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
class ProfileSwitcherScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `displays profiles, PIN prompt, registration without Aadhaar, and logout`() {
        val sita =
            UserProfile(
                id = "p1",
                tenantId = "gp-1",
                username = "sita",
                displayName = "Sita Devi",
                language = LanguageCode.HINDI,
                ward = "Ward 2",
                role = UserRole.RESIDENT,
                failedPinAttempts = 0,
                lockedUntilEpochMs = null,
                isActiveSession = true,
                createdAtEpochMs = 1L,
            )
        var unlockedPin: String? = null
        var loggedOut = false
        var registeredUsername: String? = null
        var enteredGuest = false

        composeRule.setContent {
            GramSetuTheme {
                ProfileSwitcherScreen(
                    state =
                        ProfileSwitcherUiState(
                            profiles = listOf(sita),
                            activeProfile = sita,
                        ),
                    actions =
                        ProfileSwitcherActions(
                            onRegisterResident = { username, _, _, _ -> registeredUsername = username },
                            onUnlockProfile = { _, pin -> unlockedPin = pin },
                            onEnterGuestMode = { enteredGuest = true },
                            onStartSahayakSession = { _, _ -> },
                            onSpeakConsentPrompt = {},
                            onLogout = { loggedOut = true },
                            onDismissError = {},
                        ),
                )
            }
        }

        composeRule.onNodeWithText("Sita Devi").assertIsDisplayed()
        composeRule.onNodeWithTag("guest_mode_btn").performScrollTo().performClick()
        assertTrue(enteredGuest)
        composeRule.onNodeWithTag("logout_btn").performScrollTo().performClick()
        composeRule.onNodeWithTag("sensitive_action_pin_input").performTextInput("1234")
        composeRule.onNodeWithTag("confirm_logout_btn").performClick()
        assertTrue(loggedOut)

        composeRule.onNodeWithTag("profile_card_sita").performScrollTo().performClick()
        composeRule.onNodeWithTag("unlock_pin_input").performTextInput("4821")
        composeRule.onNodeWithTag("unlock_submit_btn").performClick()
        assertEquals("4821", unlockedPin)

        composeRule.onNodeWithTag("create_profile_btn").performScrollTo().performClick()
        composeRule.onNodeWithTag("reg_name_input").performTextInput("Mohan")
        composeRule.onNodeWithTag("reg_username_input").performTextInput("mohan")
        composeRule.onNodeWithTag("reg_pin_input").performTextInput("1234")
        composeRule.onNodeWithTag("reg_submit_btn").performClick()
        assertEquals("mohan", registeredUsername)
    }
}
