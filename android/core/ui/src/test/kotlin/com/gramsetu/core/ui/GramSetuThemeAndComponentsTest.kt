package com.gramsetu.core.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.gramsetu.core.domain.model.SyncStatus
import com.gramsetu.core.ui.components.GramSetuAvatar
import com.gramsetu.core.ui.components.GramSetuCategoryBadge
import com.gramsetu.core.ui.components.GramSetuDestructiveButton
import com.gramsetu.core.ui.components.GramSetuEmptyStateCard
import com.gramsetu.core.ui.components.GramSetuIconActionButton
import com.gramsetu.core.ui.components.GramSetuSecondaryButton
import com.gramsetu.core.ui.components.GramSetuStatusPill
import com.gramsetu.core.ui.components.GramSetuStepIndicator
import com.gramsetu.core.ui.components.GramSetuTextField
import com.gramsetu.core.ui.components.GramSetuTimelineItem
import com.gramsetu.core.ui.components.GramSetuTimelineStyle
import com.gramsetu.core.ui.components.GramSetuTonalButton
import com.gramsetu.core.ui.components.GramSetuTone
import com.gramsetu.core.ui.components.GramSetuTopHeader
import com.gramsetu.core.ui.components.GramSetuVoiceButtonState
import com.gramsetu.core.ui.components.GramSetuVoicePushToTalkButton
import com.gramsetu.core.ui.components.LargeActionButton
import com.gramsetu.core.ui.components.SyncStatusBadge
import com.gramsetu.core.ui.theme.GramSetuTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class GramSetuThemeAndComponentsTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `theme exposes distinct typography hierarchy and spacing tokens`() {
        var bodyLargeSp = 0f
        var bodyMediumSp = 0f
        var touchMinDp = 0f
        var primaryMinDp = 0f

        composeRule.setContent {
            GramSetuTheme {
                bodyLargeSp = MaterialTheme.typography.bodyLarge.fontSize.value
                bodyMediumSp = MaterialTheme.typography.bodyMedium.fontSize.value
                touchMinDp = GramSetuTheme.spacing.touchTargetMin.value
                primaryMinDp = GramSetuTheme.spacing.primaryButtonMin.value
                Text(text = "Rampur GP")
            }
        }

        assertTrue(bodyLargeSp > bodyMediumSp)
        assertTrue(touchMinDp >= 48f)
        assertTrue(primaryMinDp >= 56f)
    }

    @Test
    fun `all root theme buttons satisfy minimum accessible touch targets`() {
        var clicks = 0

        composeRule.setContent {
            GramSetuTheme {
                Column(verticalArrangement = Arrangement.spacedBy(GramSetuTheme.spacing.sm)) {
                    LargeActionButton(
                        text = "Submit",
                        onClick = { clicks += 1 },
                        modifier = Modifier.testTag("btn_primary"),
                    )
                    GramSetuTonalButton(
                        text = "Listen",
                        onClick = { clicks += 1 },
                        modifier = Modifier.testTag("btn_tonal"),
                    )
                    GramSetuSecondaryButton(
                        text = "Cancel",
                        onClick = { clicks += 1 },
                        modifier = Modifier.testTag("btn_secondary"),
                    )
                    GramSetuDestructiveButton(
                        text = "Erase",
                        icon = Icons.Default.Delete,
                        onClick = { clicks += 1 },
                        modifier = Modifier.testTag("btn_destructive"),
                    )
                    GramSetuIconActionButton(
                        onClick = { clicks += 1 },
                        contentDescription = "Info",
                        icon = Icons.Default.Info,
                        modifier = Modifier.testTag("btn_icon"),
                    )
                }
            }
        }

        composeRule.onNodeWithTag("btn_primary").assertHeightIsAtLeast(56.dp).performClick()
        composeRule.onNodeWithTag("btn_tonal").assertHeightIsAtLeast(48.dp).performClick()
        composeRule.onNodeWithTag("btn_secondary").assertHeightIsAtLeast(48.dp).performClick()
        composeRule.onNodeWithTag("btn_destructive").assertHeightIsAtLeast(48.dp).performClick()
        composeRule.onNodeWithTag("btn_icon").assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(5, clicks)
    }

    @Test
    @Config(qualifiers = "hi")
    fun `core elements render cleanly in Hindi at 200 percent font scale`() {
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(baseDensity.density, fontScale = 2.0f)) {
                GramSetuTheme {
                    DesignSystemShowcase()
                }
            }
        }

        composeRule.onNodeWithText("ग्रामसेतु").assertIsDisplayed()
        composeRule.onNodeWithText("पेयजल").assertIsDisplayed()
        composeRule.onNodeWithTag("voice_ptt").performScrollTo().assertIsDisplayed()
    }
}

@Composable
private fun DesignSystemShowcase() {
    Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(GramSetuTheme.spacing.sm),
    ) {
        GramSetuTopHeader(title = "ग्रामसेतु", subtitle = "रामपुर पंचायत")
        GramSetuStepIndicator(
            steps = listOf("श्रेणी", "विवरण", "फोटो", "समीक्षा"),
            activeIndex = 1,
        )
        GramSetuCategoryBadge(categoryKey = "water", label = "पेयजल")
        GramSetuStatusPill(text = "सक्रिय", tone = GramSetuTone.SUCCESS, icon = Icons.Default.Check)
        SyncStatusBadge(status = SyncStatus.SERVER_ACKNOWLEDGED)
        GramSetuAvatar(displayName = "सीता देवी", isActive = true)
        GramSetuTextField(value = "", onValueChange = {}, label = "विवरण लिखें")
        GramSetuTimelineItem(
            title = "दर्ज की गई",
            timestamp = "16 Dec 2026",
            style = GramSetuTimelineStyle(isLast = true, isHighlighted = true),
        )
        GramSetuVoicePushToTalkButton(
            state = GramSetuVoiceButtonState.IDLE,
            onClick = {},
            modifier = Modifier.testTag("voice_ptt"),
        )
        GramSetuEmptyStateCard(title = "कोई सूचना नहीं", body = "अभी कोई सक्रिय सूचना नहीं है।")
    }
}
