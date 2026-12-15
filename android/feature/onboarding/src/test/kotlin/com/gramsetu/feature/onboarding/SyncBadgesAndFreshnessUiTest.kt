package com.gramsetu.feature.onboarding

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.gramsetu.core.domain.model.LanguageCode
import com.gramsetu.core.domain.model.SessionMode
import com.gramsetu.core.domain.model.SyncStatus
import com.gramsetu.core.domain.model.UserProfile
import com.gramsetu.core.domain.model.UserRole
import com.gramsetu.core.domain.sync.CachedNotice
import com.gramsetu.core.domain.sync.FreshnessRecord
import com.gramsetu.core.domain.sync.GrievanceDraft
import com.gramsetu.core.ui.theme.GramSetuTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SyncBadgesAndFreshnessUiTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `renders freshness timestamp, pending count, and grievance sync status badges`() {
        var refreshTapped = false
        val now = 1_765_000_000_000L
        val overview = sampleSyncOverview(now)

        composeRule.setContent {
            GramSetuTheme {
                OnboardingShellScreen(
                    selectedLanguage = LanguageCode.ENGLISH,
                    sessionMode =
                        SessionMode.Resident(
                            UserProfile(
                                id = "u-1",
                                tenantId = "gp-1",
                                tenantName = "Rampur GP",
                                username = "sita",
                                displayName = "Sita Devi",
                                language = LanguageCode.ENGLISH,
                                ward = "Ward 1",
                                role = UserRole.RESIDENT,
                                failedPinAttempts = 0,
                                lockedUntilEpochMs = null,
                                isActiveSession = true,
                                createdAtEpochMs = 1_000L,
                            ),
                        ),
                    syncOverview = overview,
                    actions =
                        OnboardingShellActions(
                            onChangeLanguage = {},
                            onSwitchProfile = {},
                            onEndAssistedOrGuest = {},
                            onContinue = {},
                            onRefreshSync = { refreshTapped = true },
                        ),
                )
            }
        }

        composeRule.onNodeWithTag("sync_overview_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("freshness_label").assertIsDisplayed()
        composeRule.onNodeWithText("Updated: 3 min ago").assertIsDisplayed()
        composeRule.onNodeWithTag("sync_expand_btn").performClick()
        composeRule.onNodeWithText("Saved notices: 1").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("pending_outbox_label").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Waiting for network").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Received by Panchayat").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("refresh_sync_btn").performClick()
        assertTrue(refreshTapped)
        composeRule.onNodeWithTag("home_tile_report_problem").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("home_tile_my_complaints").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("home_tile_notices").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("home_tile_ask_sahayak").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("home_profile_btn").assertIsDisplayed()
        composeRule.onNodeWithTag("home_lang_btn").assertIsDisplayed()
    }

    @Test
    fun `guest mode hides resident pending outbox count and personal drafts`() {
        val now = 1_765_000_000_000L
        val overview = sampleSyncOverview(now)

        composeRule.setContent {
            GramSetuTheme {
                OnboardingShellScreen(
                    selectedLanguage = LanguageCode.ENGLISH,
                    sessionMode = SessionMode.Guest("gp-1", "Rampur GP"),
                    syncOverview = overview,
                    actions =
                        OnboardingShellActions(
                            onChangeLanguage = {},
                            onSwitchProfile = {},
                            onEndAssistedOrGuest = {},
                            onContinue = {},
                            onRefreshSync = {},
                        ),
                )
            }
        }

        composeRule.onNodeWithTag("sync_overview_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("sync_expand_btn").performClick()
        composeRule.onNodeWithText("Saved notices: 1").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("pending_outbox_label").assertDoesNotExist()
        composeRule.onNodeWithTag("sync_signin_btn").assertDoesNotExist()
    }

    @Test
    fun `renders offline fallback suffix when cached data sync failed`() {
        val now = 1_765_000_000_000L
        composeRule.setContent {
            GramSetuTheme {
                OnboardingShellScreen(
                    selectedLanguage = LanguageCode.ENGLISH,
                    sessionMode = SessionMode.Guest("gp-1", "Rampur GP"),
                    syncOverview =
                        OnboardingSyncOverview(
                            noticesFreshness =
                                FreshnessRecord(
                                    tenantId = "gp-1",
                                    resource = "notices",
                                    cursor = "c1",
                                    lastFetchedAtEpochMs = now - 2 * 3_600_000L,
                                    lastSyncError = "Airplane mode",
                                ),
                            nowEpochMs = now,
                        ),
                    actions = OnboardingShellActions({}, {}, {}, {}),
                )
            }
        }

        composeRule.onNodeWithTag("freshness_label").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Updated: 2 hr ago (Saved on phone)").assertIsDisplayed()
    }

    private fun sampleSyncOverview(now: Long): OnboardingSyncOverview {
        return OnboardingSyncOverview(
            noticesFreshness =
                FreshnessRecord(
                    tenantId = "gp-1",
                    resource = "notices",
                    cursor = "c1",
                    lastFetchedAtEpochMs = now - 3 * 60_000L,
                    lastSyncError = null,
                ),
            notices =
                listOf(
                    CachedNotice(
                        id = "n-1",
                        tenantId = "gp-1",
                        category = "water",
                        title = "Tank Cleaning",
                        body = "Sunday 8 AM",
                        audioAssetId = null,
                        publishAtIso = "2026-12-09T00:00:00Z",
                        expiresAtIso = null,
                        updatedAtIso = "2026-12-09T00:00:00Z",
                        fetchedAtEpochMs = now,
                    ),
                ),
            grievances =
                listOf(
                    GrievanceDraft(
                        clientUuid = "g-1",
                        tenantId = "gp-1",
                        reporterId = "u-1",
                        operatorId = null,
                        consentLogId = null,
                        channel = "app",
                        category = "water",
                        description = "Broken handpump",
                        syncStatus = SyncStatus.SAVED_ON_DEVICE,
                        createdAtEpochMs = now,
                        updatedAtEpochMs = now,
                    ),
                    GrievanceDraft(
                        clientUuid = "g-2",
                        tenantId = "gp-1",
                        reporterId = "u-1",
                        operatorId = null,
                        consentLogId = null,
                        channel = "app",
                        category = "sanitation",
                        description = "Blocked drain",
                        syncStatus = SyncStatus.SERVER_ACKNOWLEDGED,
                        serverTrackingId = "GS-2026-XYZ",
                        createdAtEpochMs = now,
                        updatedAtEpochMs = now,
                    ),
                ),
            pendingOutboxCount = 1,
            nowEpochMs = now,
        )
    }
}
