package com.gramsetu.feature.hub

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gramsetu.core.domain.audio.AudioPromptPlayer
import com.gramsetu.core.domain.audio.NoticeAudioPlayer
import com.gramsetu.core.domain.hub.CachedCharter
import com.gramsetu.core.domain.hub.DirectoryItem
import com.gramsetu.core.domain.hub.MandiFeedCard
import com.gramsetu.core.domain.hub.PortalFeedCard
import com.gramsetu.core.domain.hub.PublicWorkItem
import com.gramsetu.core.domain.hub.WeatherFeedCard
import com.gramsetu.core.domain.model.LanguageCode
import com.gramsetu.core.domain.model.SessionMode
import com.gramsetu.core.domain.repository.HubRepository
import com.gramsetu.core.domain.repository.OnboardingRepository
import com.gramsetu.core.domain.repository.SessionRepository
import com.gramsetu.core.domain.sync.CachedNotice
import com.gramsetu.core.domain.sync.FreshnessRecord
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

private data class HubContentBundle(
    val notices: List<CachedNotice>,
    val directory: List<DirectoryItem>,
    val works: List<PublicWorkItem>,
    val charter: CachedCharter?,
    val weather: WeatherFeedCard?,
    val mandi: MandiFeedCard?,
    val portals: PortalFeedCard?,
    val freshness: FreshnessRecord?,
)

private data class HubUiControls(
    val selectedTab: HubTab = HubTab.NOTICES,
    val selectedCategory: String? = null,
    val playingNoticeId: String? = null,
    val isRefreshing: Boolean = false,
    val errorMessage: String? = null,
    val nowEpochMs: Long = System.currentTimeMillis(),
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class PanchayatHubViewModel
    @Inject
    constructor(
        private val hubRepository: HubRepository,
        onboardingRepository: OnboardingRepository,
        private val sessionRepository: SessionRepository,
        private val audioPromptPlayer: AudioPromptPlayer,
        private val noticeAudioPlayer: NoticeAudioPlayer,
    ) : ViewModel() {
        private val controls = MutableStateFlow(HubUiControls())

        private val tenantIdFlow: Flow<Pair<SessionMode?, String>> =
            combine(
                sessionRepository.sessionMode,
                onboardingRepository.preferences,
            ) { mode, prefs ->
                val tenant =
                    when (mode) {
                        is SessionMode.Guest -> mode.tenantId
                        is SessionMode.Resident -> mode.profile.tenantId
                        is SessionMode.SahayakAssisted -> mode.operatorProfile.tenantId
                        null -> prefs.selectedTenantId ?: DEFAULT_TENANT_ID
                    }
                mode to tenant
            }

        private val contentFlow: Flow<HubContentBundle> =
            combine(tenantIdFlow, controls) { (_, tenantId), ui ->
                tenantId to ui.nowEpochMs
            }.flatMapLatest { (tenantId, now) ->
                combine(
                    hubRepository.observeActiveNotices(tenantId, now),
                    hubRepository.observeDirectory(tenantId),
                    hubRepository.observeWorks(tenantId),
                    hubRepository.observeCharter(tenantId),
                    hubRepository.observeWeather(tenantId),
                    hubRepository.observeMandi(tenantId),
                    hubRepository.observePortals(tenantId),
                    hubRepository.observeHubFreshness(tenantId),
                ) { values ->
                    @Suppress("UNCHECKED_CAST")
                    HubContentBundle(
                        notices = values[0] as List<CachedNotice>,
                        directory = values[1] as List<DirectoryItem>,
                        works = values[2] as List<PublicWorkItem>,
                        charter = values[3] as CachedCharter?,
                        weather = values[4] as WeatherFeedCard?,
                        mandi = values[5] as MandiFeedCard?,
                        portals = values[6] as PortalFeedCard?,
                        freshness = values[7] as FreshnessRecord?,
                    )
                }
            }

        val uiState: StateFlow<PanchayatHubUiState> =
            combine(
                onboardingRepository.preferences,
                tenantIdFlow,
                contentFlow,
                controls,
            ) { prefs, (sessionMode, _), bundle, ui ->
                val activeNotices =
                    bundle.notices.filter { notice ->
                        val expires = notice.expiresAtEpochMs
                        expires == null || expires > ui.nowEpochMs
                    }
                val filteredNotices =
                    if (ui.selectedCategory == null) {
                        activeNotices
                    } else {
                        activeNotices.filter { it.category.equals(ui.selectedCategory, ignoreCase = true) }
                    }
                PanchayatHubUiState(
                    language = prefs.selectedLanguage ?: LanguageCode.HINDI,
                    sessionMode = sessionMode,
                    selectedTab = ui.selectedTab,
                    selectedCategory = ui.selectedCategory,
                    notices = filteredNotices,
                    directory = bundle.directory,
                    works = bundle.works,
                    charter = bundle.charter,
                    weather = bundle.weather,
                    mandi = bundle.mandi,
                    portals = bundle.portals,
                    freshness = bundle.freshness,
                    playingNoticeId = ui.playingNoticeId,
                    isCacheLoaded = true,
                    isRefreshing = ui.isRefreshing,
                    errorMessage = ui.errorMessage,
                    nowEpochMs = ui.nowEpochMs,
                )
            }.stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = PanchayatHubUiState(isCacheLoaded = false),
            )

        init {
            viewModelScope.launch {
                val (_, tenantId) = tenantIdFlow.first()
                executeRefresh(tenantId = tenantId, forceRefresh = false)
            }
        }

        fun selectTab(tab: HubTab) {
            controls.value =
                controls.value.copy(
                    selectedTab = tab,
                    nowEpochMs = System.currentTimeMillis(),
                )
        }

        fun selectCategory(category: String?) {
            controls.value =
                controls.value.copy(
                    selectedCategory = category,
                    nowEpochMs = System.currentTimeMillis(),
                )
        }

        fun refresh() {
            viewModelScope.launch {
                val (_, tenantId) = tenantIdFlow.first()
                executeRefresh(tenantId = tenantId, forceRefresh = true)
            }
        }

        private suspend fun executeRefresh(
            tenantId: String,
            forceRefresh: Boolean,
        ) {
            val now = System.currentTimeMillis()
            controls.value = controls.value.copy(isRefreshing = true, errorMessage = null, nowEpochMs = now)
            hubRepository.purgeExpiredNotices(tenantId, now)
            val result = hubRepository.refreshHub(tenantId, forceRefresh = forceRefresh)
            controls.value =
                controls.value.copy(
                    isRefreshing = false,
                    errorMessage = result.errorMessage,
                    nowEpochMs = System.currentTimeMillis(),
                )
        }

        fun toggleListenNotice(notice: CachedNotice) {
            if (controls.value.playingNoticeId == notice.id) {
                stopPlayback()
                return
            }
            stopPlayback()
            controls.value = controls.value.copy(playingNoticeId = notice.id)
            val language = uiState.value.language
            val localPath = notice.localAudioPath
            val spokenText = "${notice.title}. ${notice.body}"
            if (localPath != null) {
                noticeAudioPlayer.playCachedFile(
                    filePath = localPath,
                    onCompleted = { clearPlayingNotice(notice.id) },
                    onErrorFallback = {
                        audioPromptPlayer.speak(spokenText, language) {
                            clearPlayingNotice(notice.id)
                        }
                    },
                )
            } else {
                audioPromptPlayer.speak(spokenText, language) {
                    clearPlayingNotice(notice.id)
                }
            }
        }

        private fun clearPlayingNotice(noticeId: String) {
            if (controls.value.playingNoticeId == noticeId) {
                controls.value = controls.value.copy(playingNoticeId = null)
            }
        }

        fun dismissError() {
            controls.value = controls.value.copy(errorMessage = null)
        }

        fun endAssistedOrGuestSession() {
            stopPlayback()
            viewModelScope.launch {
                sessionRepository.endAssistedOrGuestSession()
            }
        }

        override fun onCleared() {
            stopPlayback()
            super.onCleared()
        }

        private fun stopPlayback() {
            noticeAudioPlayer.stop()
            audioPromptPlayer.stop()
            controls.value = controls.value.copy(playingNoticeId = null)
        }

        private companion object {
            const val DEFAULT_TENANT_ID = "0193a8f0-0000-7000-8000-000000000001"
        }
    }
