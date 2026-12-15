package com.gramsetu.feature.field

import com.gramsetu.core.domain.field.FieldTaskStatus
import com.gramsetu.core.domain.field.FieldTaskSyncOutcome
import com.gramsetu.core.domain.field.InspectionReportSubmission
import com.gramsetu.core.domain.field.InspectionTaskItem
import com.gramsetu.core.domain.model.LanguageCode
import com.gramsetu.core.domain.model.SessionMode
import com.gramsetu.core.domain.model.SyncStatus
import com.gramsetu.core.domain.model.UserProfile
import com.gramsetu.core.domain.model.UserRole
import com.gramsetu.core.domain.repository.FieldInspectionRepository
import com.gramsetu.core.domain.repository.SessionRepository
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class FieldViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `field worker syncs tasks, checks checklist items, attaches evidence and saves offline`() =
        runTest(dispatcher) {
            val profile =
                UserProfile(
                    id = "fw-1",
                    tenantId = "gp-alpha",
                    username = "fw_rampur",
                    displayName = "Ramesh Field",
                    language = LanguageCode.ENGLISH,
                    ward = null,
                    role = UserRole.FIELD_WORKER,
                    failedPinAttempts = 0,
                    lockedUntilEpochMs = null,
                    isActiveSession = true,
                    createdAtEpochMs = 1L,
                )
            val repo = FakeFieldRepository()
            val vm = FieldViewModel(repo, FakeSessionRepository(SessionMode.Resident(profile)))
            val job = backgroundScope.launch { vm.uiState.collect() }
            advanceUntilIdle()

            assertTrue(vm.uiState.value.isFieldAuthorized)
            assertEquals("t-1", vm.uiState.value.selectedTaskId)

            vm.refreshTasks()
            advanceUntilIdle()
            assertTrue(vm.uiState.value.statusBanner?.contains("Synced 1") == true)

            vm.toggleChecklistItem("Check water flow")
            vm.onNotesChanged("Flow restored cleanly.")
            vm.attachEvidencePath("/tmp/photo_1.jpg")
            vm.toggleLocation(true)
            advanceUntilIdle()
            vm.submitOfflineInspection()
            advanceUntilIdle()

            assertEquals(1, repo.savedReports.size)
            assertEquals(listOf("/tmp/photo_1.jpg"), repo.savedReports.first().localEvidencePaths)
            assertEquals(SyncStatus.SAVED_ON_DEVICE, repo.savedReports.first().syncStatus)
            assertTrue(vm.uiState.value.statusBanner?.contains("SAVED_ON_DEVICE") == true)
            job.cancel()
        }

    private class FakeSessionRepository(initialMode: SessionMode?) : SessionRepository {
        override val sessionMode = MutableStateFlow(initialMode)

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

        override suspend fun endAssistedOrGuestSession() = Unit
    }

    private class FakeFieldRepository : FieldInspectionRepository {
        private val tasksFlow =
            MutableStateFlow(
                listOf(
                    InspectionTaskItem(
                        id = "t-1",
                        tenantId = "gp-alpha",
                        assigneeId = "fw-1",
                        title = "Inspect Ward 2 Handpump",
                        checklistItems = listOf("Check water flow", "Inspect platform"),
                        status = FieldTaskStatus.ASSIGNED,
                        updatedAtIso = "2026-12-09T09:00:00Z",
                        fetchedAtEpochMs = 100L,
                    ),
                ),
            )
        val savedReports = mutableListOf<InspectionReportSubmission>()
        private val reportsFlow = MutableStateFlow<List<InspectionReportSubmission>>(emptyList())

        override fun observeAssignedTasks(
            tenantId: String,
            assigneeId: String,
        ): Flow<List<InspectionTaskItem>> = tasksFlow

        override fun observeReportsForTask(taskId: String): Flow<List<InspectionReportSubmission>> = reportsFlow

        override suspend fun refreshAssignedTasks(
            tenantId: String,
            assigneeId: String,
        ): FieldTaskSyncOutcome = FieldTaskSyncOutcome.Synced(1)

        override suspend fun queueOfflineInspectionReport(
            taskId: String,
            tenantId: String,
            authorId: String,
            notes: String,
            checklistCompleted: List<String>,
            localEvidencePaths: List<String>,
            latitude: Double?,
            longitude: Double?,
            markCompleted: Boolean,
        ): InspectionReportSubmission {
            val report =
                InspectionReportSubmission(
                    clientUuid = "c-1",
                    taskId = taskId,
                    tenantId = tenantId,
                    authorId = authorId,
                    notes = notes,
                    localEvidencePaths = localEvidencePaths,
                    checklistCompleted = checklistCompleted,
                    latitude = latitude,
                    longitude = longitude,
                    markCompleted = markCompleted,
                    syncStatus = SyncStatus.SAVED_ON_DEVICE,
                    createdAtEpochMs = 200L,
                )
            savedReports += report
            reportsFlow.value = savedReports.toList()
            return report
        }
    }
}
