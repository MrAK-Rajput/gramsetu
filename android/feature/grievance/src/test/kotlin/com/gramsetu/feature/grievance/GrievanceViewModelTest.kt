package com.gramsetu.feature.grievance

import androidx.lifecycle.SavedStateHandle
import com.gramsetu.core.domain.audio.AudioPromptPlayer
import com.gramsetu.core.domain.grievance.DuplicateCandidate
import com.gramsetu.core.domain.grievance.DuplicateCheckInput
import com.gramsetu.core.domain.grievance.GrievanceTimelineEvent
import com.gramsetu.core.domain.grievance.TrackedGrievanceResult
import com.gramsetu.core.domain.model.LanguageCode
import com.gramsetu.core.domain.model.OnboardingPreferences
import com.gramsetu.core.domain.model.SessionMode
import com.gramsetu.core.domain.model.SyncStatus
import com.gramsetu.core.domain.model.TenantBoundingBox
import com.gramsetu.core.domain.model.UserProfile
import com.gramsetu.core.domain.model.UserRole
import com.gramsetu.core.domain.repository.CreateGrievanceOfflineInput
import com.gramsetu.core.domain.repository.GrievanceTrackingRepository
import com.gramsetu.core.domain.repository.OnboardingRepository
import com.gramsetu.core.domain.repository.OutboxRepository
import com.gramsetu.core.domain.repository.OutboxScheduler
import com.gramsetu.core.domain.repository.SessionRepository
import com.gramsetu.core.domain.sync.GrievanceDraft
import com.gramsetu.core.domain.sync.OutboxEntityType
import com.gramsetu.core.domain.sync.OutboxItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class GrievanceViewModelTest {
    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `requestReadBack speaks confirmation before confirmAndSaveOffline queues outbox`() =
        runTest {
            val audio = RecordingAudioPromptPlayer()
            val outbox = FakeOutboxRepository()
            val scheduler = CountingScheduler()
            val vm =
                createViewModel(
                    session = SessionMode.Resident(sampleProfile("res-1", UserRole.RESIDENT)),
                    outbox = outbox,
                    scheduler = scheduler,
                    audio = audio,
                )
            val collectJob = backgroundScope.launch { vm.uiState.collect() }
            advanceUntilIdle()

            vm.selectCategory("water")
            vm.selectChannel("voice")
            vm.updateDescription("Main road handpump broken")
            vm.attachMediaPath("/cache/photo_1.jpg")
            vm.setLocationEnabled(true)
            vm.updateLatitude("26.85")
            vm.updateLongitude("80.95")
            advanceUntilIdle()

            vm.requestReadBack()
            advanceUntilIdle()

            assertTrue(vm.uiState.value.showReadBackConfirm)
            assertEquals(1, audio.spokenTexts.size)
            assertTrue(outbox.savedInputs.isEmpty())

            vm.checkSimilarGrievances()
            advanceUntilIdle()
            assertEquals(1, vm.uiState.value.duplicateWarnings.size)
            assertEquals("GS-DUP-001", vm.uiState.value.duplicateWarnings.single().trackingId)

            vm.confirmAndSaveOffline()
            advanceUntilIdle()
            assertTrue(vm.uiState.value.duplicateWarnings.isEmpty())

            assertEquals(1, outbox.savedInputs.size)
            val savedInput = outbox.savedInputs.single()
            assertEquals("water", savedInput.category)
            assertEquals("voice", savedInput.channel)
            assertEquals("res-1", savedInput.reporterId)
            assertEquals(listOf("/cache/photo_1.jpg"), savedInput.localMediaPaths)
            assertEquals(26.85, savedInput.latitude)
            assertEquals(80.95, savedInput.longitude)
            assertEquals(1, scheduler.scheduleCalls)
            assertFalse(vm.uiState.value.showReadBackConfirm)
            assertTrue(vm.uiState.value.showSubmissionSuccess)
            assertEquals(GrievanceTab.FILE_COMPLAINT, vm.uiState.value.selectedTab)
            assertNotNull(vm.uiState.value.lastSavedDraft)
            vm.trackLatestDraft("GS-2026-0001")
            advanceUntilIdle()
            assertFalse(vm.uiState.value.showSubmissionSuccess)
            assertEquals(GrievanceTab.TRACK_COMPLAINTS, vm.uiState.value.selectedTab)
            collectJob.cancel()
        }

    @Test
    fun `sahayak assisted session propagates operatorId and consentLogId while guest cannot save`() =
        runTest {
            val sahayakOutbox = FakeOutboxRepository()
            val sahayakVm =
                createViewModel(
                    session =
                        SessionMode.SahayakAssisted(
                            operatorProfile = sampleProfile("sahayak-1", UserRole.SAHAYAK),
                            beneficiaryId = "ben-1",
                            beneficiaryName = "Meera Devi",
                            consentLogId = "consent-123",
                        ),
                    outbox = sahayakOutbox,
                )
            val collectSahayak = backgroundScope.launch { sahayakVm.uiState.collect() }
            advanceUntilIdle()
            sahayakVm.updateDescription("Drain clogged near primary school")
            sahayakVm.confirmAndSaveOffline()
            advanceUntilIdle()

            assertEquals("sahayak-1", sahayakOutbox.savedInputs.single().operatorId)
            assertEquals("consent-123", sahayakOutbox.savedInputs.single().consentLogId)
            collectSahayak.cancel()

            val guestOutbox = FakeOutboxRepository()
            val guestVm =
                createViewModel(
                    session = SessionMode.Guest("gp-1", "Rampur GP"),
                    outbox = guestOutbox,
                )
            val collectGuest = backgroundScope.launch { guestVm.uiState.collect() }
            advanceUntilIdle()
            guestVm.updateDescription("Attempting guest filing")
            guestVm.confirmAndSaveOffline()
            guestVm.lookupTrackingId("GS-2026-00042")
            advanceUntilIdle()

            assertTrue(guestOutbox.savedInputs.isEmpty())
            assertEquals("GS-2026-00042", guestVm.uiState.value.trackedResult?.trackingId)
            collectGuest.cancel()

            val verifyOutbox = FakeOutboxRepository()
            val verifyVm =
                createViewModel(
                    session = SessionMode.Resident(sampleProfile("res-2", UserRole.RESIDENT)),
                    outbox = verifyOutbox,
                )
            val collectVerify = backgroundScope.launch { verifyVm.uiState.collect() }
            advanceUntilIdle()
            verifyVm.lookupTrackingId("GS-2026-00099")
            advanceUntilIdle()
            verifyVm.verifyResolution("g-99")
            advanceUntilIdle()
            assertEquals("VERIFIED_CLOSED", verifyVm.uiState.value.trackedResult?.status)
            assertEquals("Resolution verified & closed", verifyVm.uiState.value.statusFeedbackBanner)
            collectVerify.cancel()
        }

    @Suppress("LongParameterList")
    private fun createViewModel(
        session: SessionMode,
        outbox: FakeOutboxRepository = FakeOutboxRepository(),
        scheduler: CountingScheduler = CountingScheduler(),
        audio: RecordingAudioPromptPlayer = RecordingAudioPromptPlayer(),
        savedStateHandle: SavedStateHandle = SavedStateHandle(),
        bbox: TenantBoundingBox? = null,
        tracking: GrievanceTrackingRepository = FakeTrackingRepository(),
    ): GrievanceViewModel {
        return GrievanceViewModel(
            savedStateHandle = savedStateHandle,
            outboxRepository = outbox,
            outboxScheduler = scheduler,
            trackingRepository = tracking,
            onboardingRepository = FakeOnboardingRepository(LanguageCode.ENGLISH, bbox),
            sessionRepository = FakeSessionRepository(session),
            audioPromptPlayer = audio,
            profileRepository = null,
        )
    }

    @Test
    fun `optional location allows Ward fallback without GPS and rejects out-of-bounds coordinates`() =
        runTest {
            val outbox = FakeOutboxRepository()
            val rampurBbox =
                TenantBoundingBox(
                    minLat = 27.5600,
                    maxLat = 27.5800,
                    minLon = 80.6700,
                    maxLon = 80.6900,
                )
            val vm =
                createViewModel(
                    session = SessionMode.Resident(sampleProfile("res-1", UserRole.RESIDENT)),
                    outbox = outbox,
                    bbox = rampurBbox,
                )
            val job = backgroundScope.launch { vm.uiState.collect() }
            advanceUntilIdle()

            // Box checked + Ward fallback ONLY (no GPS lat/lon) saves cleanly!
            vm.updateDescription("Tap broken in Ward 2")
            vm.setLocationEnabled(true)
            vm.updateLocationLabel("Ward 2")
            advanceUntilIdle()
            vm.requestReadBack()
            advanceUntilIdle()
            assertTrue(vm.uiState.value.showReadBackConfirm)
            vm.confirmAndSaveOffline()
            advanceUntilIdle()
            assertEquals(1, outbox.savedInputs.size)
            assertEquals("Ward 2", outbox.savedInputs.single().locationLabel)

            // Out-of-bounds coordinates (65.0, 55.0) are rejected locally with gpsErrorMessage
            vm.applyGpsFix(65.0, 55.0, 12f)
            advanceUntilIdle()
            assertNotNull(vm.uiState.value.gpsErrorMessage)
            assertEquals("", vm.uiState.value.latitudeInput)

            // Inside Rampur GP bbox is accepted cleanly
            vm.applyGpsFix(27.5701, 80.6801, 9f)
            advanceUntilIdle()
            assertEquals(null, vm.uiState.value.gpsErrorMessage)
            assertEquals("27.570100", vm.uiState.value.latitudeInput)
            job.cancel()
        }

    @Test
    fun `camera capture and cancel preserve draft text, location toggle, and restore across recreation`() =
        runTest {
            val outbox = FakeOutboxRepository()
            val savedStateHandle = SavedStateHandle()
            val vm =
                createViewModel(
                    session = SessionMode.Resident(sampleProfile("res-1", UserRole.RESIDENT)),
                    outbox = outbox,
                    savedStateHandle = savedStateHandle,
                )
            val job1 = backgroundScope.launch { vm.uiState.collect() }
            advanceUntilIdle()

            val camPhoto1 =
                File.createTempFile("cam_photo_1", ".jpg").apply {
                    writeBytes(byteArrayOf(1, 2, 3, 4))
                }
            val camPhoto2 =
                File.createTempFile("cam_photo_2", ".jpg").apply {
                    writeBytes(byteArrayOf(5, 6, 7, 8))
                }
            try {
                vm.selectCategory("roads")
                vm.updateDescription("Culvert damaged near school")
                vm.setLocationEnabled(true)
                vm.prepareCameraCapture(camPhoto1.absolutePath)
                advanceUntilIdle()

                // Simulate activity/VM recreation after camera capture returns
                val recreatedVm =
                    createViewModel(
                        session = SessionMode.Resident(sampleProfile("res-1", UserRole.RESIDENT)),
                        outbox = outbox,
                        savedStateHandle = savedStateHandle,
                    )
                val job2 = backgroundScope.launch { recreatedVm.uiState.collect() }
                advanceUntilIdle()

                recreatedVm.completeCameraCapture()
                advanceUntilIdle()

                assertEquals("roads", recreatedVm.uiState.value.category)
                assertEquals("Culvert damaged near school", recreatedVm.uiState.value.description)
                assertTrue(recreatedVm.uiState.value.includeLocation)
                assertEquals(listOf(camPhoto1.absolutePath), recreatedVm.uiState.value.attachedMediaPaths)

                // Cancel a second camera attempt — existing draft & first photo must stay intact
                recreatedVm.prepareCameraCapture(camPhoto2.absolutePath)
                recreatedVm.cancelCameraCapture()
                advanceUntilIdle()
                assertEquals("Culvert damaged near school", recreatedVm.uiState.value.description)
                assertTrue(recreatedVm.uiState.value.includeLocation)
                assertEquals(listOf(camPhoto1.absolutePath), recreatedVm.uiState.value.attachedMediaPaths)

                job2.cancel()
            } finally {
                camPhoto1.delete()
                camPhoto2.delete()
            }
            job1.cancel()
        }

    @Test
    fun `switching active profile clears previous profile draft and isSessionLoaded starts true after emit`() =
        runTest {
            val sessionRepo = FakeSessionRepository(SessionMode.Resident(sampleProfile("res-1", UserRole.RESIDENT)))
            val outbox = FakeOutboxRepository()
            val vm =
                GrievanceViewModel(
                    savedStateHandle = SavedStateHandle(),
                    outboxRepository = outbox,
                    outboxScheduler = CountingScheduler(),
                    trackingRepository = FakeTrackingRepository(),
                    onboardingRepository = FakeOnboardingRepository(LanguageCode.ENGLISH),
                    sessionRepository = sessionRepo,
                    audioPromptPlayer = RecordingAudioPromptPlayer(),
                    profileRepository = null,
                )
            assertFalse(vm.uiState.value.isSessionLoaded)
            val job = backgroundScope.launch { vm.uiState.collect() }
            advanceUntilIdle()
            assertTrue(vm.uiState.value.isSessionLoaded)

            vm.updateDescription("Profile 1 draft")
            advanceUntilIdle()
            assertEquals("Profile 1 draft", vm.uiState.value.description)

            sessionRepo.setSession(SessionMode.Resident(sampleProfile("res-2", UserRole.RESIDENT)))
            advanceUntilIdle()
            assertEquals("", vm.uiState.value.description)
            job.cancel()
        }

    @Test
    fun `checkSimilarGrievances exposes NoMatch and OfflineOrSkipped states clearly`() =
        runTest {
            val tracking = FakeTrackingRepository()
            val vm =
                createViewModel(
                    session = SessionMode.Resident(sampleProfile("res-1", UserRole.RESIDENT)),
                    outbox = FakeOutboxRepository(),
                    scheduler = CountingScheduler(),
                    tracking = tracking,
                )
            val job = backgroundScope.launch { vm.uiState.collect() }
            advanceUntilIdle()

            vm.updateDescription("Pump repair needed")
            advanceUntilIdle()
            tracking.overrideDuplicates = emptyList()
            tracking.overrideLastError = null
            vm.checkSimilarGrievances()
            advanceUntilIdle()
            assertEquals(DuplicateCheckUiState.NoMatch, vm.uiState.value.duplicateCheckState)

            tracking.overrideLastError = "Server unreachable"
            vm.checkSimilarGrievances()
            advanceUntilIdle()
            assertTrue(vm.uiState.value.duplicateCheckState is DuplicateCheckUiState.OfflineOrSkipped)
            assertEquals(null, vm.uiState.value.errorMessage)
            job.cancel()
        }

    @Test
    fun `lookupTrackingId falls back to local draft with as-of status when server unreachable`() =
        runTest {
            val outbox = FakeOutboxRepository()
            val tracking =
                FakeTrackingRepository().apply {
                    overrideTrackNull = true
                    overrideLastError = "Server unreachable — showing saved information."
                }
            val vm =
                createViewModel(
                    session = SessionMode.Resident(sampleProfile("res-1", UserRole.RESIDENT)),
                    outbox = outbox,
                    scheduler = CountingScheduler(),
                    tracking = tracking,
                )
            val job = backgroundScope.launch { vm.uiState.collect() }
            advanceUntilIdle()

            vm.updateDescription("Local pump fault")
            advanceUntilIdle()
            vm.requestReadBack()
            advanceUntilIdle()
            vm.confirmAndSaveOffline()
            advanceUntilIdle()
            assertNotNull(vm.uiState.value.lastSavedDraft)
            vm.dismissSavedBanner()
            advanceUntilIdle()
            assertEquals(null, vm.uiState.value.lastSavedDraft)

            val savedUuid = outbox.savedInputs.indices.first().let { "uuid-1" }
            vm.lookupTrackingId(savedUuid)
            advanceUntilIdle()
            val tracked = vm.uiState.value.trackedResult
            assertNotNull(tracked)
            assertTrue(tracked!!.isCachedFallback)
            assertEquals(null, vm.uiState.value.errorMessage)
            job.cancel()
        }

    private fun sampleProfile(
        id: String,
        role: UserRole,
    ) = UserProfile(
        id = id,
        tenantId = "gp-1",
        username = "user_$id",
        displayName = "Test User",
        language = LanguageCode.ENGLISH,
        ward = "Ward 2",
        role = role,
        failedPinAttempts = 0,
        lockedUntilEpochMs = null,
        isActiveSession = true,
        createdAtEpochMs = 1_000L,
    )
}

private class RecordingAudioPromptPlayer : AudioPromptPlayer {
    val spokenTexts = mutableListOf<String>()

    override fun speak(
        text: String,
        language: LanguageCode,
    ) {
        spokenTexts.add(text)
    }

    override fun stop() = Unit
}

private class CountingScheduler : OutboxScheduler {
    var scheduleCalls = 0

    override fun scheduleImmediateOrWhenOnline() {
        scheduleCalls++
    }
}

private class FakeOutboxRepository : OutboxRepository {
    val savedInputs = mutableListOf<CreateGrievanceOfflineInput>()
    private val draftsFlow = MutableStateFlow<List<GrievanceDraft>>(emptyList())

    override fun observeGrievances(tenantId: String): Flow<List<GrievanceDraft>> = draftsFlow

    override fun observePendingCount(): Flow<Int> = MutableStateFlow(savedInputs.size)

    override suspend fun saveGrievanceOffline(input: CreateGrievanceOfflineInput): GrievanceDraft {
        savedInputs.add(input)
        val draft =
            GrievanceDraft(
                clientUuid = "uuid-${savedInputs.size}",
                tenantId = input.tenantId,
                reporterId = input.reporterId,
                operatorId = input.operatorId,
                consentLogId = input.consentLogId,
                channel = input.channel,
                category = input.category,
                description = input.description,
                localMediaPaths = input.localMediaPaths,
                latitude = input.latitude,
                longitude = input.longitude,
                syncStatus = SyncStatus.SAVED_ON_DEVICE,
                createdAtEpochMs = 1_000L,
                updatedAtEpochMs = 1_000L,
            )
        draftsFlow.value = listOf(draft) + draftsFlow.value
        return draft
    }

    override suspend fun getPendingItems(nowEpochMs: Long): List<OutboxItem> = emptyList()

    override suspend fun markSyncing(
        outboxId: Long,
        entityUuid: String,
    ) = Unit

    override suspend fun markAcknowledged(
        outboxId: Long,
        entityType: OutboxEntityType,
        entityUuid: String,
        serverTrackingId: String?,
        serverId: String?,
    ) = Unit

    override suspend fun markRetry(
        outboxId: Long,
        entityUuid: String,
        attempts: Int,
        nextRetryAtEpochMs: Long,
        error: String,
    ) = Unit
}

private class FakeTrackingRepository : GrievanceTrackingRepository {
    var overrideTrackNull: Boolean = false
    var overrideDuplicates: List<DuplicateCandidate>? = null
    var overrideLastError: String? = null

    override fun lastErrorMessage(): String? = overrideLastError

    override suspend fun trackByTrackingId(trackingId: String): TrackedGrievanceResult? {
        if (overrideTrackNull) return null
        return TrackedGrievanceResult(
            id = "g-99",
            trackingId = trackingId,
            tenantId = "gp-1",
            category = "water",
            status = "RESOLVED",
            priority = "normal",
            createdAtIso = "2026-12-09T10:00:00Z",
            updatedAtIso = "2026-12-09T11:00:00Z",
            events =
                listOf(
                    GrievanceTimelineEvent(
                        fromStatus = null,
                        toStatus = "SUBMITTED",
                        note = "Created",
                        createdAtIso = "2026-12-09T10:00:00Z",
                    ),
                    GrievanceTimelineEvent(
                        fromStatus = "SUBMITTED",
                        toStatus = "IN_PROGRESS",
                        note = "Pump team assigned",
                        createdAtIso = "2026-12-09T11:00:00Z",
                    ),
                ),
        )
    }

    override suspend fun reopenGrievance(
        grievanceId: String,
        reason: String,
    ): Boolean = true

    override suspend fun submitFeedback(
        grievanceId: String,
        rating: Int,
        comment: String?,
    ): Boolean = true

    override suspend fun checkDuplicates(input: DuplicateCheckInput): List<DuplicateCandidate> {
        overrideDuplicates?.let { return it }
        return listOf(
            DuplicateCandidate(
                id = "dup-1",
                trackingId = "GS-DUP-001",
                category = input.category ?: "water",
                status = "SUBMITTED",
                description = "Main road handpump broken",
                distanceMeters = 120.0,
                textSimilarity = 0.85,
            ),
        )
    }

    override suspend fun verifyResolution(
        grievanceId: String,
        rating: Int,
        note: String?,
    ): Boolean = true
}

private class FakeOnboardingRepository(
    initialLang: LanguageCode,
    bbox: TenantBoundingBox? = null,
) : OnboardingRepository {
    override val preferences: Flow<OnboardingPreferences> =
        MutableStateFlow(
            OnboardingPreferences(
                selectedLanguage = initialLang,
                selectedTenantBbox = bbox,
            ),
        )

    override suspend fun setLanguage(language: LanguageCode) = Unit

    override suspend fun setSelectedTenant(
        tenantId: String,
        tenantName: String,
    ) = Unit
}

private class FakeSessionRepository(initialMode: SessionMode) : SessionRepository {
    private val state = MutableStateFlow<SessionMode?>(initialMode)
    override val sessionMode: Flow<SessionMode?> = state

    override suspend fun enterGuestMode(
        tenantId: String,
        tenantName: String,
    ) = Unit

    override suspend fun startSahayakSession(
        operator: UserProfile,
        beneficiaryId: String,
        beneficiaryName: String,
        consentLogId: String,
    ) = Unit

    override suspend fun endAssistedOrGuestSession() {
        state.value = null
    }

    fun setSession(mode: SessionMode?) {
        state.value = mode
    }
}
