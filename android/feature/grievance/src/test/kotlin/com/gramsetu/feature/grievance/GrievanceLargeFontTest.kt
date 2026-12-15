package com.gramsetu.feature.grievance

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
import com.gramsetu.core.domain.model.UserProfile
import com.gramsetu.core.domain.model.UserRole
import com.gramsetu.core.ui.theme.GramSetuTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h640dp-xxhdpi")
class GrievanceLargeFontTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `stepper category tiles and sticky primary button keep at least 48dp at 200 percent font scale`() {
        val profile =
            UserProfile(
                id = "res-1",
                tenantId = "gp-1",
                username = "asha",
                displayName = "Asha",
                language = LanguageCode.HINDI,
                ward = "Ward 2",
                role = UserRole.RESIDENT,
                failedPinAttempts = 0,
                lockedUntilEpochMs = null,
                isActiveSession = true,
                createdAtEpochMs = 1_000L,
            )
        composeRule.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density = base.density, fontScale = 2.0f)) {
                GramSetuTheme {
                    GrievanceScreen(
                        state =
                            GrievanceUiState(
                                language = LanguageCode.HINDI,
                                sessionMode = SessionMode.Resident(profile),
                                currentStep = GrievanceStep.CATEGORY,
                            ),
                        showBackButton = false,
                        actions =
                            GrievanceActions(
                                onBack = {},
                                onSwitchProfile = {},
                                onEndAssistedOrGuest = {},
                                onSelectTab = {},
                                onSelectCategory = {},
                                onSelectChannel = {},
                                onDescriptionChange = {},
                                onAttachMediaPath = {},
                                onToggleLocation = {},
                                onLatitudeChange = {},
                                onLongitudeChange = {},
                                onRequestReadBack = {},
                                onReplayReadBack = {},
                                onDismissReadBack = {},
                                onConfirmSaveOffline = {},
                                onTrackingQueryChange = {},
                                onLookupTrackingId = {},
                                onReopenReasonChange = {},
                                onSubmitReopen = {},
                                onFeedbackCommentChange = {},
                                onSubmitFeedback = {},
                            ),
                    )
                }
            }
        }

        composeRule.onNodeWithTag("step_next_btn").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        composeRule
            .onNodeWithTag("grievance_cat_water")
            .performScrollTo()
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
    }
}
