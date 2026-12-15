package com.gramsetu.feature.onboarding

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.gramsetu.core.domain.model.LanguageCode
import com.gramsetu.core.domain.model.SessionMode
import com.gramsetu.core.ui.theme.GramSetuTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h640dp-xxhdpi")
class LargeFontAccessibilityTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `home tiles and top controls remain unclipped with 200 percent font scale and 48dp targets`() {
        composeRule.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density = base.density, fontScale = 2.0f)) {
                GramSetuTheme {
                    OnboardingShellScreen(
                        selectedLanguage = LanguageCode.HINDI,
                        sessionMode = SessionMode.Guest("gp-1", "Rampur GP"),
                        syncOverview = OnboardingSyncOverview(nowEpochMs = 1_765_000_000_000L),
                        actions = OnboardingShellActions({}, {}, {}, {}),
                    )
                }
            }
        }

        composeRule.onNodeWithTag("home_profile_btn").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("home_lang_btn").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("refresh_sync_btn").performScrollTo().assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("sync_expand_btn").performScrollTo().assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("home_tile_report_problem").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("home_tile_my_complaints").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("home_tile_notices").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("home_tile_ask_sahayak").performScrollTo().assertIsDisplayed()
    }
}
