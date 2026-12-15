package com.gramsetu.feature.onboarding

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.gramsetu.core.domain.model.LanguageCode
import com.gramsetu.core.ui.theme.GramSetuTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LanguageOnboardingScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `continue disabled until language selected and selecting Hindi triggers callback`() {
        var selected by mutableStateOf<LanguageCode?>(null)
        var continued = false

        composeRule.setContent {
            GramSetuTheme {
                LanguageOnboardingScreen(
                    selectedLanguage = selected,
                    onSelectLanguage = { lang, _ -> selected = lang },
                    onSpeakLanguage = { _, _ -> },
                    onContinue = { continued = true },
                )
            }
        }

        composeRule.onNodeWithTag("lang_continue_btn").performScrollTo().assertIsNotEnabled()
        composeRule.onNodeWithTag("lang_card_hi").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(LanguageCode.HINDI, selected)

        composeRule.onNodeWithTag("lang_continue_btn").performScrollTo().assertIsEnabled()
        composeRule.onNodeWithTag("lang_continue_btn").performClick()
        composeRule.waitForIdle()
        assertTrue(continued)
    }
}
