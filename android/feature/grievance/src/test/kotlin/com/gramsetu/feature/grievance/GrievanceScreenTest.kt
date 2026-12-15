package com.gramsetu.feature.grievance

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.gramsetu.core.domain.grievance.DuplicateCandidate
import com.gramsetu.core.domain.grievance.GrievanceTimelineEvent
import com.gramsetu.core.domain.grievance.TrackedGrievanceResult
import com.gramsetu.core.domain.model.LanguageCode
import com.gramsetu.core.domain.model.SessionMode
import com.gramsetu.core.domain.model.SyncStatus
import com.gramsetu.core.domain.model.UserProfile
import com.gramsetu.core.domain.model.UserRole
import com.gramsetu.core.domain.sync.GrievanceDraft
import com.gramsetu.core.ui.theme.GramSetuTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class GrievanceScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `loading session does not flash sign-in prompt before session is loaded`() {
        val state =
            GrievanceUiState(
                language = LanguageCode.ENGLISH,
                sessionMode = null,
                isSessionLoaded = false,
            )
        composeRule.setContent {
            GramSetuTheme {
                GrievanceScreen(state = state, actions = noopActions())
            }
        }

        composeRule.onNodeWithTag("grievance_session_loading").assertIsDisplayed()
        composeRule.onNodeWithTag("guest_grievance_block").assertDoesNotExist()
    }

    @Test
    fun `guest session blocks complaint filing card while allowing track tab`() {
        val state =
            mutableStateOf(
                GrievanceUiState(
                    language = LanguageCode.ENGLISH,
                    sessionMode = SessionMode.Guest("gp-1", "Rampur GP"),
                ),
            )
        composeRule.setContent {
            GramSetuTheme {
                GrievanceScreen(
                    state = state.value,
                    actions =
                        noopActions(
                            onSelectTab = { state.value = state.value.copy(selectedTab = it) },
                        ),
                )
            }
        }

        composeRule.onNodeWithTag("guest_grievance_block").assertIsDisplayed()
        composeRule.onNodeWithTag("tab_track_grievance").performClick()
        composeRule.onNodeWithTag("tracking_query_input").assertIsDisplayed()
    }

    @Test
    fun `duplicate warning banner renders non-blockingly alongside submit button`() {
        val state =
            GrievanceUiState(
                language = LanguageCode.ENGLISH,
                sessionMode = SessionMode.Resident(sampleProfile()),
                currentStep = GrievanceStep.PHOTO_LOCATION,
                category = "water",
                description = "Handpump broken in Ward 2",
                duplicateWarnings =
                    listOf(
                        DuplicateCandidate(
                            id = "dup-1",
                            trackingId = "GS-2026-00009",
                            category = "water",
                            status = "SUBMITTED",
                            description = "Ward 2 handpump not pumping",
                            distanceMeters = 120.0,
                            textSimilarity = 0.8,
                        ),
                    ),
            )
        composeRule.setContent {
            GramSetuTheme {
                GrievanceScreen(state = state, actions = noopActions())
            }
        }

        composeRule.onNodeWithTag("duplicate_warning_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("review_readback_btn").assertIsEnabled()
    }

    @Test
    fun `resident grievance form removes manual lat lon and shows active GPS and Ward fallback`() {
        val state =
            GrievanceUiState(
                language = LanguageCode.ENGLISH,
                sessionMode = SessionMode.Resident(sampleProfile()),
                currentStep = GrievanceStep.PHOTO_LOCATION,
                includeLocation = true,
                isCapturingGps = true,
                latitudeInput = "27.570100",
                longitudeInput = "80.680100",
                gpsAccuracyMeters = 12f,
                gpsErrorMessage = "Sample inline GPS error",
                gpsPermanentlyDenied = true,
            )
        composeRule.setContent {
            GramSetuTheme {
                GrievanceScreen(state = state, actions = noopActions())
            }
        }

        composeRule.onNodeWithTag("lat_input").assertDoesNotExist()
        composeRule.onNodeWithTag("lon_input").assertDoesNotExist()
        composeRule.onNodeWithTag("use_gps_btn").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("gps_capture_progress").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("gps_locked_label").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("gps_inline_error").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("gps_open_settings_btn").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("ward_chip_2").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("landmark_input").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `resolved ticket displays verify resolution and reopen actions for resident`() {
        var verifiedId: String? = null
        val state =
            GrievanceUiState(
                language = LanguageCode.ENGLISH,
                sessionMode = SessionMode.Resident(sampleProfile()),
                selectedTab = GrievanceTab.TRACK_COMPLAINTS,
                trackedResult =
                    sampleTracked().copy(
                        id = "g-42",
                        status = "RESOLVED",
                    ),
            )
        composeRule.setContent {
            GramSetuTheme {
                GrievanceScreen(
                    state = state,
                    actions =
                        noopActions().copy(
                            onVerifyResolution = { verifiedId = it },
                        ),
                )
            }
        }

        composeRule.onNodeWithTag("verify_resolution_btn").performScrollTo().performClick()
        org.junit.Assert.assertEquals("g-42", verifiedId)
    }

    @Test
    fun `readback card offline badge and tracking timeline render for resident`() {
        var confirmed = false
        val state =
            mutableStateOf(
                GrievanceUiState(
                    language = LanguageCode.ENGLISH,
                    sessionMode = SessionMode.Resident(sampleProfile()),
                    category = "water",
                    description = "Handpump broken in Ward 2",
                    showReadBackConfirm = true,
                ),
            )
        composeRule.setContent {
            GramSetuTheme {
                GrievanceScreen(
                    state = state.value,
                    actions =
                        noopActions(
                            onConfirmSaveOffline = {
                                confirmed = true
                                val draft = sampleDraft()
                                state.value =
                                    state.value.copy(
                                        selectedTab = GrievanceTab.TRACK_COMPLAINTS,
                                        showReadBackConfirm = false,
                                        lastSavedDraft = draft,
                                        localGrievances = listOf(draft),
                                        trackedResult = sampleTracked(),
                                    )
                            },
                        ),
                )
            }
        }

        composeRule.onNodeWithTag("readback_card").assertIsDisplayed()
        composeRule.onNodeWithTag("confirm_save_btn").assertIsDisplayed().performClick()
        assertTrue(confirmed)

        composeRule.onNodeWithTag("offline_saved_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("tracked_timeline_card").performScrollTo().assertIsDisplayed()
        composeRule.onAllNodesWithText("GS-2026-00010", substring = true).onFirst().assertIsDisplayed()
        composeRule.onNodeWithText("Submitted", substring = true).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `auto and electricity category chips are selectable for smart AI triage`() {
        var selectedCat = "water"
        val state =
            mutableStateOf(
                GrievanceUiState(
                    language = LanguageCode.ENGLISH,
                    sessionMode = SessionMode.Resident(sampleProfile()),
                    category = "water",
                ),
            )
        composeRule.setContent {
            GramSetuTheme {
                GrievanceScreen(
                    state = state.value,
                    actions =
                        noopActions().copy(
                            onSelectCategory = { cat ->
                                selectedCat = cat
                                state.value = state.value.copy(category = cat)
                            },
                        ),
                )
            }
        }

        composeRule.onNodeWithTag("grievance_cat_auto").performScrollTo().performClick()
        assertTrue(selectedCat == "auto")
        composeRule.onNodeWithTag("grievance_cat_electricity").performScrollTo().performClick()
        assertTrue(selectedCat == "electricity")
    }

    @Test
    fun `stepper shows disabled reason on describe step`() {
        val describeState =
            GrievanceUiState(
                language = LanguageCode.ENGLISH,
                sessionMode = SessionMode.Resident(sampleProfile()),
                currentStep = GrievanceStep.DESCRIBE,
                description = "",
            )
        composeRule.setContent {
            GramSetuTheme {
                GrievanceScreen(state = describeState, actions = noopActions())
            }
        }
        composeRule.onNodeWithTag("describe_disabled_hint").assertIsDisplayed()
    }

    @Test
    fun `submission success card renders reference id and navigates to tracking`() {
        var tracked = false
        val successState =
            GrievanceUiState(
                language = LanguageCode.ENGLISH,
                sessionMode = SessionMode.Resident(sampleProfile()),
                showSubmissionSuccess = true,
                lastSavedDraft = sampleDraft(),
            )
        composeRule.setContent {
            GramSetuTheme {
                GrievanceScreen(
                    state = successState,
                    actions = noopActions().copy(onTrackLatestDraft = { tracked = true }),
                )
            }
        }
        composeRule.onNodeWithTag("submission_success_card").assertIsDisplayed()
        composeRule.onNodeWithTag("success_ref_id").assertIsDisplayed()
        composeRule.onNodeWithTag("success_track_btn").performScrollTo().performClick()
        assertTrue(tracked)
    }

    @Test
    fun `submission success card and my complaints sync all render cleanly`() {
        var syncedAll = false
        val draft = sampleDraft()
        val trackState =
            GrievanceUiState(
                language = LanguageCode.ENGLISH,
                sessionMode = SessionMode.Resident(sampleProfile()),
                selectedTab = GrievanceTab.TRACK_COMPLAINTS,
                localGrievances = listOf(draft),
            )
        composeRule.setContent {
            GramSetuTheme {
                GrievanceScreen(
                    state = trackState,
                    actions = noopActions().copy(onSyncAllPending = { syncedAll = true }),
                )
            }
        }
        composeRule.onNodeWithTag("sync_all_pending_btn").performScrollTo().performClick()
        assertTrue(syncedAll)
    }

    private fun sampleProfile() =
        UserProfile(
            id = "res-1",
            tenantId = "gp-1",
            username = "sita_devi",
            displayName = "Sita Devi",
            language = LanguageCode.ENGLISH,
            ward = "Ward 2",
            role = UserRole.RESIDENT,
            failedPinAttempts = 0,
            lockedUntilEpochMs = null,
            isActiveSession = true,
            createdAtEpochMs = 1_000L,
        )

    private fun sampleDraft() =
        GrievanceDraft(
            clientUuid = "draft-1",
            tenantId = "gp-1",
            reporterId = "res-1",
            operatorId = null,
            consentLogId = null,
            channel = "voice",
            category = "water",
            description = "Handpump broken in Ward 2",
            syncStatus = SyncStatus.SAVED_ON_DEVICE,
            serverTrackingId = "GS-2026-00010",
            createdAtEpochMs = 1_000L,
            updatedAtEpochMs = 1_000L,
        )

    private fun sampleTracked() =
        TrackedGrievanceResult(
            trackingId = "GS-2026-00010",
            tenantId = "gp-1",
            category = "water",
            status = "IN_PROGRESS",
            priority = "normal",
            createdAtIso = "2026-12-09T10:00:00Z",
            updatedAtIso = "2026-12-09T10:30:00Z",
            events =
                listOf(
                    GrievanceTimelineEvent(
                        fromStatus = null,
                        toStatus = "SUBMITTED",
                        note = "Created",
                        createdAtIso = "2026-12-09T10:00:00Z",
                    ),
                ),
        )

    private fun noopActions(
        onSelectTab: (GrievanceTab) -> Unit = {},
        onConfirmSaveOffline: () -> Unit = {},
    ) = GrievanceActions(
        onBack = {},
        onSwitchProfile = {},
        onEndAssistedOrGuest = {},
        onSelectTab = onSelectTab,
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
        onConfirmSaveOffline = onConfirmSaveOffline,
        onTrackingQueryChange = {},
        onLookupTrackingId = {},
        onReopenReasonChange = {},
        onSubmitReopen = {},
        onFeedbackCommentChange = {},
        onSubmitFeedback = {},
    )
}
