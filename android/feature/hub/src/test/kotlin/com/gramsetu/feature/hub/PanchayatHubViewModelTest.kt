package com.gramsetu.feature.hub

import com.gramsetu.core.domain.audio.AudioPromptPlayer
import com.gramsetu.core.domain.audio.NoticeAudioPlayer
import com.gramsetu.core.domain.hub.CachedCharter
import com.gramsetu.core.domain.hub.DirectoryItem
import com.gramsetu.core.domain.hub.HubRefreshResult
import com.gramsetu.core.domain.hub.MandiFeedCard
import com.gramsetu.core.domain.hub.PortalFeedCard
import com.gramsetu.core.domain.hub.PublicWorkItem
import com.gramsetu.core.domain.hub.WeatherFeedCard
import com.gramsetu.core.domain.model.LanguageCode
import com.gramsetu.core.domain.model.OnboardingPreferences
import com.gramsetu.core.domain.model.SessionMode
import com.gramsetu.core.domain.model.UserProfile
import com.gramsetu.core.domain.repository.HubRepository
import com.gramsetu.core.domain.repository.OnboardingRepository
import com.gramsetu.core.domain.repository.SessionRepository
import com.gramsetu.core.domain.sync.CachedNotice
import com.gramsetu.core.domain.sync.FreshnessRecord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

private class FakeHubRepository : HubRepository {
    val noticesFlow = MutableStateFlow<List<CachedNotice>>(emptyList())
    var refreshCalls = 0
    var purgeCalls = 0

    override fun observeActiveNotices(
        tenantId: String,
        nowEpochMs: Long,
    ): Flow<List<CachedNotice>> = noticesFlow

    override fun observeDirectory(tenantId: String): Flow<List<DirectoryItem>> = MutableStateFlow(emptyList())

    override fun observeWorks(tenantId: String): Flow<List<PublicWorkItem>> = MutableStateFlow(emptyList())

    override fun observeCharter(tenantId: String): Flow<CachedCharter?> = MutableStateFlow(null)

    override fun observeWeather(tenantId: String): Flow<WeatherFeedCard?> = MutableStateFlow(null)

    override fun observeMandi(tenantId: String): Flow<MandiFeedCard?> = MutableStateFlow(null)

    override fun observePortals(tenantId: String): Flow<PortalFeedCard?> = MutableStateFlow(null)

    override fun observeHubFreshness(tenantId: String): Flow<FreshnessRecord?> = MutableStateFlow(null)

    override suspend fun purgeExpiredNotices(
        tenantId: String,
        nowEpochMs: Long,
    ): Int {
        purgeCalls += 1
        return 0
    }

    override suspend fun refreshHub(
        tenantId: String,
        forceRefresh: Boolean,
    ): HubRefreshResult {
        refreshCalls += 1
        return HubRefreshResult(offlineFallback = false, fetchedAtEpochMs = 1_000L)
    }
}

private class FakeOnboardingRepo : OnboardingRepository {
    override val preferences: Flow<OnboardingPreferences> =
        MutableStateFlow(OnboardingPreferences(selectedLanguage = LanguageCode.HINDI))

    override suspend fun setLanguage(language: LanguageCode) = Unit

    override suspend fun setSelectedTenant(
        tenantId: String,
        tenantName: String,
    ) = Unit
}

private class FakeSessionRepo : SessionRepository {
    override val sessionMode: Flow<SessionMode?> =
        MutableStateFlow(SessionMode.Guest("gp-1", "Rampur GP"))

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

private class RecordingTtsPlayer : AudioPromptPlayer {
    val spoken = mutableListOf<Pair<String, LanguageCode>>()
    var stoppedCount = 0

    override fun speak(
        text: String,
        language: LanguageCode,
    ) {
        spoken.add(text to language)
    }

    override fun stop() {
        stoppedCount += 1
    }
}

private class RecordingAudioFilePlayer : NoticeAudioPlayer {
    val playedFiles = mutableListOf<String>()
    var triggerErrorFallback = false
    var stoppedCount = 0

    override fun playCachedFile(
        filePath: String,
        onErrorFallback: () -> Unit,
    ) {
        playedFiles.add(filePath)
        if (triggerErrorFallback) {
            onErrorFallback()
        }
    }

    override fun stop() {
        stoppedCount += 1
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class PanchayatHubViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setup() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `filters notices by category and plays cached audio or falls back to offline TTS`() =
        runTest {
            val hubRepo = FakeHubRepository()
            val textNotice =
                CachedNotice(
                    id = "n-text",
                    tenantId = "gp-1",
                    category = "water",
                    title = "पानी सप्लाई",
                    body = "सुबह 6 से 8 बजे",
                    audioAssetId = null,
                    publishAtIso = "2026-12-09T00:00:00Z",
                    expiresAtIso = null,
                    updatedAtIso = "2026-12-09T00:00:00Z",
                    fetchedAtEpochMs = 1_000L,
                    localAudioPath = null,
                )
            val audioNotice =
                textNotice.copy(
                    id = "n-audio",
                    category = "sanitation",
                    title = "सफाई अभियान",
                    localAudioPath = "/data/user/0/app/files/notice_audio/a1.audio",
                )
            hubRepo.noticesFlow.value = listOf(textNotice, audioNotice)

            val ttsPlayer = RecordingTtsPlayer()
            val filePlayer = RecordingAudioFilePlayer()
            val vm =
                PanchayatHubViewModel(
                    hubRepository = hubRepo,
                    onboardingRepository = FakeOnboardingRepo(),
                    sessionRepository = FakeSessionRepo(),
                    audioPromptPlayer = ttsPlayer,
                    noticeAudioPlayer = filePlayer,
                )

            val collector = backgroundScope.launch { vm.uiState.collect {} }
            advanceUntilIdle()

            assertEquals(1, hubRepo.purgeCalls)
            assertEquals(1, hubRepo.refreshCalls)
            assertEquals(2, vm.uiState.value.notices.size)

            // Filter by category
            vm.selectCategory("water")
            advanceUntilIdle()
            assertEquals(listOf("n-text"), vm.uiState.value.notices.map { it.id })

            // Text-only notice uses offline TTS in active Hindi language
            vm.toggleListenNotice(textNotice)
            advanceUntilIdle()
            assertEquals("n-text", vm.uiState.value.playingNoticeId)
            assertEquals("पानी सप्लाई. सुबह 6 से 8 बजे" to LanguageCode.HINDI, ttsPlayer.spoken.first())

            // Cached audio file notice plays via NoticeAudioPlayer first
            vm.toggleListenNotice(audioNotice)
            advanceUntilIdle()
            assertEquals(listOf("/data/user/0/app/files/notice_audio/a1.audio"), filePlayer.playedFiles)
            assertEquals("n-audio", vm.uiState.value.playingNoticeId)

            // Tapping active notice again stops playback
            vm.toggleListenNotice(audioNotice)
            advanceUntilIdle()
            assertNull(vm.uiState.value.playingNoticeId)

            vm.refresh()
            advanceUntilIdle()
            assertEquals(2, hubRepo.refreshCalls)
            collector.cancel()
        }
}
