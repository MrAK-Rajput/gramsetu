package com.gramsetu.feature.grievance

import com.gramsetu.core.domain.audio.AudioPromptPlayer
import com.gramsetu.core.domain.grievance.DuplicateCandidate
import com.gramsetu.core.domain.grievance.DuplicateCheckInput
import com.gramsetu.core.domain.grievance.GrievanceTimelineEvent
import com.gramsetu.core.domain.grievance.TrackedGrievanceResult
import com.gramsetu.core.domain.model.LanguageCode
import com.gramsetu.core.domain.model.OnboardingPreferences
import com.gramsetu.core.domain.model.SessionMode
import com.gramsetu.core.domain.model.SyncStatus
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
            assertEquals(GrievanceTab.TRACK_COMPLAINTS, vm.uiState.value.selectedTab)
            assertNotNull(vm.uiState.value.lastSavedDraft)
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

    private fun createViewModel(
        session: SessionMode,
        outbox: FakeOutboxRepository = FakeOutboxRepository(),
        scheduler: CountingScheduler = CountingScheduler(),
        audio: RecordingAudioPromptPlayer = RecordingAudioPromptPlayer(),
    ): GrievanceViewModel {
        return GrievanceViewModel(
            outboxRepository = outbox,
            outboxScheduler = scheduler,
            trackingRepository = FakeTrackingRepository(),
            onboardingRepository = FakeOnboardingRepository(LanguageCode.ENGLISH),
            sessionRepository = FakeSessionRepository(session),
            audioPromptPlayer = audio,
        )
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
    override suspend fun trackByTrackingId(trackingId: String): TrackedGrievanceResult {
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

private class FakeOnboardingRepository(initialLang: LanguageCode) : OnboardingRepository {
    override val preferences: Flow<OnboardingPreferences> =
        MutableStateFlow(OnboardingPreferences(selectedLanguage = initialLang))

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
}
