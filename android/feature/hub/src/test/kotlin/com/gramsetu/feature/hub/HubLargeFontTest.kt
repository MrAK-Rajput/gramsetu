package com.gramsetu.feature.hub

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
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
class HubLargeFontTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `hub tabs and filters render without clipping at 200 percent font scale`() {
        val state =
            PanchayatHubUiState(
                language = LanguageCode.HINDI,
                sessionMode = SessionMode.Guest("gp-1", "Rampur GP"),
                selectedTab = HubTab.NOTICES,
                errorMessage = "Offline mode",
            )
        composeRule.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density = base.density, fontScale = 2.0f)) {
                GramSetuTheme {
                    PanchayatHubScreen(
                        state = state,
                        showBackButton = false,
                        actions =
                            PanchayatHubActions(
                                onBack = {},
                                onEndAssistedOrGuest = {},
                                onRefresh = {},
                                onSelectTab = {},
                                onSelectCategory = {},
                                onToggleListenNotice = {},
                                onOpenPortalUrl = {},
                            ),
                    )
                }
            }
        }

        composeRule.onNodeWithTag("slim_offline_strip").assertIsDisplayed()
        composeRule.onNodeWithTag("hub_tab_notices").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("hub_tab_weather_mandi").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("hub_tab_directory_works").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("hub_tab_portals_charter").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("cat_all").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
    }
}
